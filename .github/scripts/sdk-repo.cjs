// Copies the mod SDK's Maven repository (`./gradlew publishSdk`, ADR-0008) into the site build as maven/,
// with an index page and an .htaccess that gives Maven files sensible content types.
//
//   node scripts/sdk-repo.js <sdk repository> <site output folder>   copy without a site build (testing)
//
// build-site.js calls copySdkRepository after the Docusaurus build.
// Keep secrets (tokens, account IDs, personal paths) out of this file: the public repository gets a copy of it
// (.github/scripts/export-public-repo.py, PUBLIC_COPIES).
'use strict';

const fs = require('fs');
const path = require('path');

const GROUP = 'dev.plexusmodloader';
const GROUP_PATH = GROUP.replace(/\./g, '/');
// Versions up to 1.4.2 were published as dev.polymodloader; they stay in the repository.
const LEGACY_GROUP_PATH = 'dev/polymodloader';
const TEMPLATE = 'plexus-mod-template';
const MOD_PLUGIN = 'dev.plexusmodloader.mod';

const escapeHtml = (value) =>
  String(value).replace(/[&<>"']/g, (c) => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'})[c]);

/** The versions maven-metadata.xml lists, oldest first, or [] without one. */
function versions(metadataFile) {
  if (!fs.existsSync(metadataFile)) {
    return [];
  }
  const xml = fs.readFileSync(metadataFile, 'utf8');
  return [...xml.matchAll(/<version>([^<]+)<\/version>/g)].map((match) => match[1]);
}

function indexPage(repository, siteUrl) {
  const repositoryUrl = `${siteUrl.replace(/\/+$/, '')}/maven/`;
  const pluginVersions = versions(
    path.join(repository, MOD_PLUGIN.replace(/\./g, '/'), `${MOD_PLUGIN}.gradle.plugin`, 'maven-metadata.xml'),
  );
  const latest = pluginVersions[pluginVersions.length - 1] || '<version>';
  // The current group's templates, newest first; a version only the former group has follows from there.
  const templates = new Map();
  for (const group of [GROUP_PATH, LEGACY_GROUP_PATH]) {
    for (const version of versions(path.join(repository, group, TEMPLATE, 'maven-metadata.xml')).reverse()) {
      if (!templates.has(version)) templates.set(version, group);
    }
  }
  const templateRows = [...templates]
    .map(([version, group]) => {
      const file = `${group}/${TEMPLATE}/${version}/${TEMPLATE}-${version}.zip`;
      return `<li><a href="${escapeHtml(file)}">${escapeHtml(`${TEMPLATE}-${version}.zip`)}</a></li>`;
    })
    .join('\n      ');
  const modules = fs.existsSync(path.join(repository, GROUP_PATH))
    ? fs
        .readdirSync(path.join(repository, GROUP_PATH), {withFileTypes: true})
        // Artifact folders only: dev/plexusmodloader/mod/ holds the plugin marker of group dev.plexusmodloader.mod.
        .filter((entry) => fs.existsSync(path.join(repository, GROUP_PATH, entry.name, 'maven-metadata.xml')))
        .map((entry) => entry.name)
        .sort()
    : [];
  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Plexus Mod Loader Maven</title>
  <style>
    :root { color-scheme: light dark; --fg: #1c1e21; --bg: #ffffff; --muted: #5f6368; --code: #f3f4f6; --accent: #2e7d32; }
    @media (prefers-color-scheme: dark) { :root { --fg: #e3e3e3; --bg: #1b1b1d; --muted: #a0a4a8; --code: #2a2b2e; --accent: #81c784; } }
    body { margin: 0 auto; max-width: 52rem; padding: 2rem 1rem; font: 16px/1.6 system-ui, sans-serif; color: var(--fg); background: var(--bg); }
    h1 { font-size: 1.6rem; margin-bottom: 0.25rem; }
    p.lead { color: var(--muted); margin-top: 0; }
    pre { background: var(--code); padding: 1rem; overflow-x: auto; border-radius: 6px; font-size: 0.9rem; }
    code { font-family: ui-monospace, Consolas, monospace; }
    a { color: var(--accent); }
    li code { font-size: 0.9rem; }
  </style>
</head>
<body>
  <h1>Plexus Mod Loader Maven repository</h1>
  <p class="lead">The SDK for Plexus mods: the <code>${MOD_PLUGIN}</code> Gradle plugin, the Plexus Mod Loader API and the runtime it runs your mod on. No sources are published here.</p>

  <h2>Start a mod</h2>
  <ol>
    <li>Download the mod template and unzip it:
      <ul>
      ${templateRows || '<li>No template published yet.</li>'}
      </ul>
    </li>
    <li>In the unzipped folder, name your mod: <code>./gradlew initPlexusMod -PmodId=ruby_tools "-PmodName=Ruby Tools" -PmodPackage=io.github.you.rubytools</code></li>
    <li>Build it and run its game tests: <code>./gradlew build gameTests "-PplexusTests=ruby_tools:*"</code>, or start the game with <code>./gradlew runClient</code></li>
  </ol>

  <h2>Use it in a Gradle project</h2>
  <p><code>settings.gradle.kts</code>:</p>
  <pre><code>pluginManagement {
    repositories {
        maven("${escapeHtml(repositoryUrl)}") { name = "Plexus Mod Loader" }
        gradlePluginPortal()
    }
}</code></pre>
  <p><code>build.gradle.kts</code>:</p>
  <pre><code>plugins {
    id("${MOD_PLUGIN}") version "${escapeHtml(latest)}"
}</code></pre>
  <p>The plugin adds this repository for the Plexus Mod Loader modules itself.</p>

  <h2>Published modules</h2>
  <ul>
    ${modules.map((name) => `<li><a href="${GROUP_PATH}/${escapeHtml(name)}/maven-metadata.xml"><code>${GROUP}:${escapeHtml(name)}</code></a></li>`).join('\n    ')}
  </ul>
</body>
</html>
`;
}

// Apache (dothome) sends unknown extensions without a useful type; Gradle does not need one, browsers do.
const HTACCESS = `# Written by scripts/sdk-repo.js
AddType application/xml .pom .xml
AddType application/json .module
AddType application/java-archive .jar
AddType application/zip .zip
AddType text/plain .md5 .sha1 .sha256 .sha512
`;

/**
 * Copies `repository` to `<outDir>/maven/` and writes its index.html and .htaccess. Returns the number of
 * files copied, or 0 (and copies nothing) when the repository folder does not exist.
 */
function copySdkRepository(repository, outDir, siteUrl) {
  if (![GROUP_PATH, LEGACY_GROUP_PATH].some((group) => fs.existsSync(path.join(repository, group)))) {
    return 0;
  }
  const target = path.join(outDir, 'maven');
  fs.rmSync(target, {recursive: true, force: true});
  fs.cpSync(repository, target, {recursive: true});
  fs.writeFileSync(path.join(target, 'index.html'), indexPage(repository, siteUrl));
  fs.writeFileSync(path.join(target, '.htaccess'), HTACCESS);
  let count = 0;
  const walk = (directory) => {
    for (const entry of fs.readdirSync(directory, {withFileTypes: true})) {
      if (entry.isDirectory()) walk(path.join(directory, entry.name));
      else count++;
    }
  };
  walk(target);
  return count;
}

module.exports = {copySdkRepository};

if (require.main === module) {
  const [repository, outDir, siteUrl = 'https://www.plexusmc.net'] = process.argv.slice(2);
  if (!repository || !outDir) {
    console.error('Usage: node scripts/sdk-repo.js <sdk repository> <site output folder> [site url]');
    process.exit(1);
  }
  const count = copySdkRepository(path.resolve(repository), path.resolve(outDir), siteUrl);
  console.log(count ? `Copied ${count} file(s) to ${path.join(outDir, 'maven')}` : `No SDK repository in ${repository}`);
}
