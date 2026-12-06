// Uploads the mod SDK's Maven repository (the site build's maven/ folder) to the R2 bucket the Worker serves /maven/
// from. Only new or changed files are sent (R2 etag = MD5 of a single-part upload); nothing is ever deleted, as
// published Maven versions must stay. Artifacts go first, then maven-metadata.xml, then index pages.
//
//   node scripts/sync-maven-r2.mjs <maven folder> [bucket]
//   node scripts/sync-maven-r2.mjs --pull-metadata <folder> [bucket]
//
// --pull-metadata downloads every maven-metadata.xml in the bucket into <folder> and uploads nothing. The public
// repository's release workflow runs it on an empty folder before publishSdk. Gradle adds the new version to the
// metadata it finds there, so the metadata it uploads still lists every earlier version. The public repository
// gets a copy of this file (.github/scripts/export-public-repo.py, PUBLIC_COPIES).
// Keep secrets (tokens, account IDs, personal paths) out of this file: it is published in the public repository.
//
// Auth: CLOUDFLARE_API_TOKEN (+ CLOUDFLARE_ACCOUNT_ID), or else the OAuth login of `wrangler login`.
// Tests point PLEXUS_CLOUDFLARE_API at a local server and shorten PLEXUS_R2_INTERVAL_MS.
import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {spawnSync} from 'node:child_process';
import {fileURLToPath} from 'node:url';

const workerDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const API = process.env.PLEXUS_CLOUDFLARE_API || 'https://api.cloudflare.com/client/v4';
const CONCURRENCY = 8;
// Cloudflare API limit: 1,200 requests per 5 minutes per user. Stay at ~900 to leave room for wrangler itself.
const MIN_INTERVAL_MS = Number(process.env.PLEXUS_R2_INTERVAL_MS || 334);
let nextSlot = 0;

async function throttle() {
  const now = Date.now();
  const wait = Math.max(0, nextSlot - now);
  nextSlot = Math.max(now, nextSlot) + MIN_INTERVAL_MS;
  if (wait > 0) await new Promise((resolve) => setTimeout(resolve, wait));
}

const TYPES = {
  html: 'text/html; charset=utf-8', xml: 'application/xml', pom: 'application/xml', jar: 'application/java-archive',
  zip: 'application/zip', module: 'application/json', md5: 'text/plain', sha1: 'text/plain', sha256: 'text/plain',
  sha512: 'text/plain', asc: 'text/plain',
};

function wranglerToken() {
  // `wrangler whoami` refreshes an expired OAuth token in its config file.
  const bin = path.join(workerDir, 'node_modules', 'wrangler', 'bin', 'wrangler.js');
  spawnSync(process.execPath, [bin, 'whoami'], {cwd: workerDir, stdio: 'ignore'});
  const candidates = [
    process.env.APPDATA && path.join(process.env.APPDATA, 'xdg.config', '.wrangler', 'config', 'default.toml'),
    path.join(process.env.XDG_CONFIG_HOME || path.join(os.homedir(), '.config'), '.wrangler', 'config', 'default.toml'),
    path.join(os.homedir(), 'Library', 'Preferences', '.wrangler', 'config', 'default.toml'),
  ].filter(Boolean);
  for (const file of candidates) {
    if (!fs.existsSync(file)) continue;
    const match = fs.readFileSync(file, 'utf8').match(/^oauth_token\s*=\s*"([^"]+)"/m);
    if (match) return match[1];
  }
  throw new Error('No Cloudflare credentials: set CLOUDFLARE_API_TOKEN or run `npx wrangler login`.');
}

let token = '';
const fromWrangler = !process.env.CLOUDFLARE_API_TOKEN;

/** Sends a request, retrying on 429 and 5xx, and returns the successful response. */
async function request(url, init = {}) {
  for (let attempt = 1; ; attempt += 1) {
    await throttle();
    const response = await fetch(url, {...init, headers: {Authorization: `Bearer ${token}`, ...(init.headers ?? {})}});
    if (response.ok) return response;
    // The wrangler OAuth token lives one hour; a long sync outlives it.
    if (response.status === 401 && fromWrangler && attempt < 8) {
      await response.body?.cancel();
      token = wranglerToken();
      continue;
    }
    if (attempt >= 8 || (response.status < 500 && response.status !== 429)) {
      throw new Error(`${init.method ?? 'GET'} ${url}: HTTP ${response.status} ${(await response.text()).slice(0, 300)}`);
    }
    await response.body?.cancel();
    await new Promise((resolve) => setTimeout(resolve, response.status === 429 ? 30000 * attempt : 500 * 2 ** attempt));
  }
}

async function api(url, init = {}) {
  return (await request(url, init)).json();
}

export function localFiles(root) {
  const files = [];
  const walk = (dir) => {
    for (const entry of fs.readdirSync(dir, {withFileTypes: true})) {
      const full = path.join(dir, entry.name);
      if (entry.isDirectory()) walk(full);
      else if (entry.isFile() && !entry.name.startsWith('.')) files.push(path.relative(root, full).split(path.sep).join('/'));
    }
  };
  walk(root);
  return files;
}

/** Upload order: artifacts, then metadata that lists them, then pages that link them. */
export function rank(key) {
  if (key.endsWith('.html')) return 2;
  return /maven-metadata\.xml(\.[a-z0-9]+)?$/.test(key) ? 1 : 0;
}

/** Whether `key` is a maven-metadata.xml, not one of its checksums: what --pull-metadata downloads. */
export function isMetadata(key) {
  return key === 'maven-metadata.xml' || key.endsWith('/maven-metadata.xml');
}

/** The file below `root` that holds the object `key`; throws for a key that would land outside `root`. */
export function localPath(root, key) {
  const parts = key.split('/');
  if (parts.some((part) => part === '' || part === '.' || part === '..' || part.includes('\\'))) {
    throw new Error(`Refusing an R2 key outside the folder: ${key}`);
  }
  return path.join(path.resolve(root), ...parts);
}

async function accountId() {
  if (process.env.CLOUDFLARE_ACCOUNT_ID) return process.env.CLOUDFLARE_ACCOUNT_ID;
  const accounts = (await api(`${API}/accounts?per_page=50`)).result;
  if (accounts.length !== 1) throw new Error('Several Cloudflare accounts: set CLOUDFLARE_ACCOUNT_ID.');
  return accounts[0].id;
}

/** Every object of the bucket: key → etag. */
async function listRemote(objects) {
  const remote = new Map();
  let cursor = '';
  do {
    const page = await api(`${objects}?per_page=1000${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ''}`);
    for (const object of page.result) remote.set(object.key, object.etag);
    cursor = page.result_info?.is_truncated ? page.result_info.cursor : '';
  } while (cursor);
  return remote;
}

async function pullMetadata(objects, bucket, folder, remote) {
  const keys = [...remote.keys()].filter(isMetadata);
  for (const key of keys) {
    const target = localPath(folder, key);
    const body = Buffer.from(await (await request(`${objects}/${encodeURIComponent(key)}`)).arrayBuffer());
    fs.mkdirSync(path.dirname(target), {recursive: true});
    fs.writeFileSync(target, body);
  }
  console.log(`R2 ${bucket}: ${remote.size} objects, pulled ${keys.length} maven-metadata.xml into ${folder}`);
}

/** The versions a maven-metadata.xml lists. */
export function metadataVersions(xml) {
  return [...xml.matchAll(/<version>([^<]+)<\/version>/g)].map((match) => match[1].trim());
}

/**
 * The metadata files among `changed` that list fewer versions than their copy in R2, with the versions they would
 * drop. Uploading one would hide published versions, for example when a PC deploys an SDK folder that predates a
 * version the release workflow published.
 */
async function shrinkingMetadata(objects, mavenDir, changed, remote) {
  const problems = [];
  for (const key of changed.filter((key) => isMetadata(key) && remote.has(key))) {
    const local = new Set(metadataVersions(fs.readFileSync(path.join(mavenDir, key), 'utf8')));
    const remoteXml = await (await request(`${objects}/${encodeURIComponent(key)}`)).text();
    const missing = metadataVersions(remoteXml).filter((version) => !local.has(version));
    if (missing.length > 0) problems.push(`${key}: R2 lists ${missing.join(', ')}, the local copy does not`);
  }
  return problems;
}

async function push(objects, bucket, mavenDir, remote) {
  const changed = [];
  for (const key of localFiles(mavenDir)) {
    const md5 = crypto.createHash('md5').update(fs.readFileSync(path.join(mavenDir, key))).digest('hex');
    if (remote.get(key) !== md5) changed.push(key);
  }
  console.log(`R2 ${bucket}: ${remote.size} objects, ${changed.length} to upload`);
  const problems = await shrinkingMetadata(objects, mavenDir, changed, remote);
  if (problems.length > 0) {
    throw new Error(
      `Nothing uploaded: ${problems.length} maven-metadata.xml would drop versions R2 has.\n  ${problems.join('\n  ')}\n` +
        'Bring the SDK folder up to date first: node site/cloudflare-worker/scripts/sync-maven-r2.mjs ' +
        '--pull-metadata .plexus/sdk-maven (it replaces the local maven-metadata.xml files with the ones in R2).',
    );
  }

  for (const level of [0, 1, 2]) {
    const queue = changed.filter((key) => rank(key) === level);
    let done = 0;
    await Promise.all(
      Array.from({length: CONCURRENCY}, async () => {
        for (let key = queue.shift(); key; key = queue.shift()) {
          const extension = key.slice(key.lastIndexOf('.') + 1).toLowerCase();
          await request(`${objects}/${encodeURIComponent(key)}`, {
            method: 'PUT',
            headers: {'Content-Type': TYPES[extension] ?? 'application/octet-stream'},
            body: fs.readFileSync(path.join(mavenDir, key)),
          });
          done += 1;
          if (done % 500 === 0) console.log(`  uploaded ${done}`);
        }
      }),
    );
  }
  console.log(`R2 ${bucket}: up to date`);
}

export async function main(args) {
  const pull = args[0] === '--pull-metadata';
  const [folder, bucket = 'plexus-maven'] = pull ? args.slice(1) : args;
  if (!folder || (!pull && !fs.existsSync(folder))) {
    throw new Error('Usage: node sync-maven-r2.mjs [--pull-metadata] <maven folder> [bucket]');
  }
  token = process.env.CLOUDFLARE_API_TOKEN || wranglerToken();
  const objects = `${API}/accounts/${await accountId()}/r2/buckets/${bucket}/objects`;
  const remote = await listRemote(objects);
  if (pull) await pullMetadata(objects, bucket, folder, remote);
  else await push(objects, bucket, folder, remote);
}

// Run as a script, not when a test imports it. Windows paths compare without case (d:\ and D:\).
const invoked = process.argv[1] ? path.resolve(process.argv[1]) : '';
const self = fileURLToPath(import.meta.url);
if (process.platform === 'win32' ? invoked.toLowerCase() === self.toLowerCase() : invoked === self) {
  main(process.argv.slice(2)).catch((e) => {
    console.error(e.message);
    process.exit(1);
  });
}
