"""Announces a published release in a Discord channel with the project's bot (Discord REST API v10).

It posts one message with an embed: the version, whether it is a release or a preview (a version with "-"), the
release notes that release-notes.py wrote, and a link to the release. When the channel is an announcement channel
(type 5), the message is also published to the servers that follow it (crosspost).

A failed announcement never fails the release: the error is printed as a GitHub Actions warning and the script exits
with 0. Without DISCORD_BOT_TOKEN or DISCORD_CHANNEL_ID it prints a notice and sends nothing.

Usage: python -I announce-discord.py <version> <release-notes.md> <release-url> [--dry-run]
Environment: DISCORD_BOT_TOKEN (the bot's token; never printed), DISCORD_CHANNEL_ID (the channel's ID).
--dry-run prints the message body instead of sending it and needs neither.
"""
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request

API = 'https://discord.com/api/v10'
# Discord asks bots for a "DiscordBot (<url>, <version>)" user agent and refuses some others.
USER_AGENT = 'DiscordBot (https://github.com/rigelx2b/Plexus-Mod-Loader, 1)'
TIMEOUT_SECONDS = 30
ANNOUNCEMENT_CHANNEL = 5

# Embed limits (Discord's "Embed Limits"); the total counts title, description, field names and values, and footer.
DESCRIPTION_LIMIT = 4096
FIELD_VALUE_LIMIT = 1024
TOTAL_LIMIT = 6000
# Room for Discord counting characters differently from Python (emoji outside the BMP count twice in UTF-16).
MARGIN = 100

RELEASE_COLOR = 0x3BA55D
PREVIEW_COLOR = 0xF0B232

# Lines that release-notes.py adds around the notes; the embed shows them elsewhere or not at all.
MINECRAFT_PREFIX = 'Minecraft: '
SPONSOR_PREFIX = 'Support Plexus Mod Loader development: '
NOTICE = 'NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.'
FOOTER = 'Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.'
USAGE = 'Usage: python -I announce-discord.py <version> <release-notes.md> <release-url> [--dry-run]'


class AnnounceError(Exception):
    """A Discord request that failed; the message never holds the token."""


def is_preview(version):
    return '-' in version


def parse_notes(text):
    """Split release-notes.py output into (body, minecraft, sponsor). Its "### " headings become bold lines, which
    every Discord client shows in an embed.
    """
    minecraft = sponsor = ''
    body = []
    for line in text.splitlines():
        if line.startswith(MINECRAFT_PREFIX) and not minecraft and not body:
            minecraft = line[len(MINECRAFT_PREFIX):].strip()
        elif line.startswith(SPONSOR_PREFIX):
            sponsor = line[len(SPONSOR_PREFIX):].strip()
        elif line.strip() == NOTICE:
            continue
        elif line.startswith('### '):
            body.append(f'**{line[4:].strip()}**')
        else:
            body.append(line)
    return '\n'.join(body).strip(), minecraft, sponsor


def shorten(text, limit, more):
    """Return text when it fits in limit characters, otherwise its leading whole lines followed by more."""
    if len(text) <= limit:
        return text
    budget = limit - len(more) - 1
    cut = text.rfind('\n', 0, budget + 1)
    head = text[:cut] if cut > 0 else text[:budget]
    return head.rstrip() + '\n' + more


def build_message(version, notes, release_url):
    """The body of the create-message request for this release."""
    body, minecraft, sponsor = parse_notes(notes)
    preview = is_preview(version)
    title = f'Plexus Mod Loader v{version}' + (' (preview)' if preview else '')
    fields = [{'name': 'Type', 'value': 'Preview' if preview else 'Release', 'inline': True}]
    if minecraft:
        fields.append({'name': 'Minecraft', 'value': shorten(minecraft, FIELD_VALUE_LIMIT, '…'), 'inline': True})
    if sponsor:
        fields.append({'name': 'Support', 'value': shorten(sponsor, FIELD_VALUE_LIMIT, '…'), 'inline': False})
    used = len(title) + len(FOOTER) + sum(len(f['name']) + len(f['value']) for f in fields)
    more = f'… [Full release notes]({release_url})'
    limit = min(DESCRIPTION_LIMIT, TOTAL_LIMIT - used) - MARGIN
    description = shorten(body or 'See the release page.', limit, more)
    return {
        'content': f'Plexus Mod Loader v{version}' + (' preview' if preview else '') + ' is out.',
        'embeds': [{
            'title': title,
            'url': release_url,
            'description': description,
            'color': PREVIEW_COLOR if preview else RELEASE_COLOR,
            'fields': fields,
            'footer': {'text': FOOTER},
        }],
        # Text from the changelog must not ping anyone (@everyone, roles, users).
        'allowed_mentions': {'parse': []},
    }


def discord_sender(token):
    """A send(method, path, body) function that calls the Discord API as the bot and returns the decoded answer."""

    def send(method, path, body=None):
        data = None if body is None else json.dumps(body).encode('utf-8')
        headers = {'Authorization': f'Bot {token}', 'User-Agent': USER_AGENT}
        if data is not None:
            headers['Content-Type'] = 'application/json'
        for attempt in (1, 2):
            request = urllib.request.Request(API + path, data=data, headers=headers, method=method)
            try:
                with urllib.request.urlopen(request, timeout=TIMEOUT_SECONDS) as response:
                    answer = response.read().decode('utf-8', 'replace')
            except urllib.error.HTTPError as error:
                answer = error.read().decode('utf-8', 'replace')
                if error.code == 429 and attempt == 1:
                    time.sleep(min(float(_field(answer, 'retry_after') or 1), 10))
                    continue
                reason = _field(answer, 'message') or error.reason
                code = _field(answer, 'code')
                raise AnnounceError(f'{method} {path}: HTTP {error.code} {reason}' + (f' (code {code})' if code else ''))
            except OSError as error:  # no connection, timeout (URLError is one too)
                raise AnnounceError(f'{method} {path}: {getattr(error, "reason", error)}')
            try:
                return json.loads(answer) if answer else None
            except ValueError:
                raise AnnounceError(f'{method} {path}: the answer is not JSON')
        raise AnnounceError(f'{method} {path}: rate limited twice')

    return send


def _field(answer, name):
    try:
        value = json.loads(answer)
    except ValueError:
        return None
    return value.get(name) if isinstance(value, dict) else None


def announce(send, channel_id, message):
    """Post the message and publish it to following servers when the channel is an announcement channel. Return the
    warnings; an empty list means everything went through.
    """
    posted = send('POST', f'/channels/{channel_id}/messages', message)
    if not isinstance(posted, dict) or 'id' not in posted:
        return ['Posted on Discord, but the answer has no message ID, so it was not published to following servers']
    try:
        channel = send('GET', f'/channels/{channel_id}')
        if isinstance(channel, dict) and channel.get('type') == ANNOUNCEMENT_CHANNEL:
            send('POST', f'/channels/{channel_id}/messages/{posted["id"]}/crosspost')
    except AnnounceError as error:
        return [f'Posted on Discord, but publishing it to following servers failed: {error}']
    return []


def main(argv, environ, send_factory=discord_sender):
    args = [a for a in argv if a != '--dry-run']
    if len(args) != 3:
        print(USAGE, file=sys.stderr)
        return 2
    version, notes_path, release_url = args
    with open(notes_path, encoding='utf-8') as file:
        message = build_message(version, file.read(), release_url)
    if '--dry-run' in argv:
        print(json.dumps(message, ensure_ascii=False, indent=2))
        return 0
    token, channel_id = environ.get('DISCORD_BOT_TOKEN', ''), environ.get('DISCORD_CHANNEL_ID', '').strip()
    if not token or not channel_id:
        print('::notice::DISCORD_BOT_TOKEN or DISCORD_CHANNEL_ID is not set; the release is not announced on Discord')
        return 0
    if not re.fullmatch(r'\d{17,20}', channel_id):
        print('::warning::DISCORD_CHANNEL_ID is not a Discord channel ID; the release is not announced on Discord')
        return 0
    try:
        warnings = announce(send_factory(token), channel_id, message)
    except AnnounceError as error:
        print(f'::warning::The Discord announcement failed; the release itself is published: {error}')
        return 0
    for warning in warnings:
        print(f'::warning::{warning}')
    print(f'Announced v{version} on Discord.')
    return 0


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    sys.exit(main(sys.argv[1:], os.environ))
