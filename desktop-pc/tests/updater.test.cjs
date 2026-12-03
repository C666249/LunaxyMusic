const assert = require('node:assert/strict');
const { createHash } = require('node:crypto');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');
const { findUpdate, downloadUpdate, readableGitHubResponse, cleanupInstalledUpdates } = require('../src/updates');

const repo = 'C666249/LunaxyMusic';
const payload = Buffer.from('fixture update');
const digest = createHash('sha256').update(payload).digest('hex');
const release = (version, options = {}) => ({
  tag_name: 'pc-v' + version,
  assets: ['Lunaxy-PC-' + version + '-x64-portable.exe', 'Lunaxy-PC-Setup-' + version + '-x64.exe', 'SHA256SUMS.txt'].map(name => ({
    name, size: name.endsWith('.exe') ? payload.length : 200, state: 'uploaded',
    digest: 'sha256:' + digest,
  })),
  ...options,
});

test('selects a newer stable Windows PC release for the running package type', async () => {
  const list = [release('9.0.0', { tag_name: 'v9.0.0' }), release('7.0.0', { prerelease: true }),
    release('1.4.2'), release('1.11.0'), release('10.0.0', { draft: true }), release('2.0.0', { assets: [] })];
  const fetch = async (url) => {
    assert.equal(new URL(url).pathname, '/repos/' + repo + '/releases');
    return Response.json(list);
  };
  const update = await findUpdate(fetch, '1.4.0', 'portable');
  assert.equal(update.version, '1.11.0');
  assert.equal(update.name, 'Lunaxy-PC-1.11.0-x64-portable.exe');
  assert.equal(update.digest, digest);
  assert.equal((await findUpdate(fetch, '1.4.0', 'installer')).name, 'Lunaxy-PC-Setup-1.11.0-x64.exe');
  assert.equal(await findUpdate(fetch, '1.11.0', 'installer'), null);
});

test('older release manifests verify the selected filename only', async () => {
  const entry = release('1.4.0');
  entry.assets[0].digest = null;
  const called = [];
  const fetch = async (url) => {
    called.push(url);
    if (url.includes('api.github.com')) return Response.json([entry]);
    return new Response('0'.repeat(64) + '  Unrelated.exe\n' + digest + '  ' + entry.assets[0].name + '\n');
  };
  assert.equal((await findUpdate(fetch, '1.3.0', 'portable')).digest, digest);
  assert.equal(called[1], 'https://github.com/' + repo + '/releases/download/pc-v1.4.0/SHA256SUMS.txt');
});

test('uses the official release feed when anonymous API access is rate limited', async () => {
  const root = 'https://github.com/' + repo + '/releases';
  const fetch = async (url, options) => {
    if (url.startsWith('https://api.github.com/')) {
      return new Response('rate limited', { status: 403, headers: { 'x-ratelimit-remaining': '0' } });
    }
    if (url === root + '.atom') {
      return new Response(['v8.0.0', 'pc-v1.5.0', 'pc-v1.4.2'].map(tag =>
        '<entry><link href="' + root + '/tag/' + tag + '"/></entry>').join(''));
    }
    if (url === root + '/tag/pc-v1.5.0') return new Response('<span>Pre-release</span>');
    if (url === root + '/tag/pc-v1.4.2') return new Response('<h1>Lunaxy PC 1.4.2</h1>');
    if (options.method === 'HEAD') return new Response(null, { headers: { 'Content-Length': String(payload.length) } });
    return new Response(digest + '  Lunaxy-PC-1.4.2-x64-portable.exe\n');
  };
  const update = await findUpdate(fetch, '1.3.0', 'portable');
  assert.equal(update.version, '1.4.2');
  assert.equal(update.digest, digest);
  assert.equal(update.size, payload.length);
});

test('a redirect cannot send release downloads to an untrusted destination', async () => {
  let called = 0;
  const fetch = async () => {
    called++;
    return new Response(null, { status: 302, headers: { Location: 'https://example.invalid/package.exe' } });
  };
  await assert.rejects(readableGitHubResponse(fetch, 'https://github.com/' + repo + '/releases/download/pc-v1.4.0/test.exe', 1000));
  assert.equal(called, 1);
});

test('updates create a private cache beneath the app profile', async () => {
  const profile = await fs.mkdtemp(path.join(os.tmpdir(), 'lunaxy-update-profile-'));
  try {
    const entry = await findUpdate(async () => Response.json([release('1.4.0')]), '1.3.0', 'installer');
    const file = await downloadUpdate(async () => new Response(payload), entry, profile);
    assert.equal(file, path.join(profile, 'updates', entry.name));
    assert.deepEqual(await fs.readdir(profile), ['updates']);
    assert.deepEqual(await fs.readFile(file), payload);
  } finally { await fs.rm(profile, { recursive: true, force: true }); }
});

test('startup removes cached installers through the installed version and preserves other downloads and data', async () => {
  const profile = await fs.mkdtemp(path.join(os.tmpdir(), 'lunaxy-update-clean-'));
  const cache = path.join(profile, 'updates');
  const old = 'Lunaxy-PC-Setup-1.4.9-x64.exe';
  const current = 'Lunaxy-PC-Setup-1.4.10-x64.exe';
  const keep = ['Lunaxy-PC-Setup-1.4.11-x64.exe', 'Lunaxy-PC-Setup-1.5.0-x64.exe',
    'Lunaxy-PC-1.4.10-x64-portable.exe', 'Uninstall Lunaxy PC.exe', '.lunaxy-downloading.part'];
  try {
    await cleanupInstalledUpdates(profile, '1.4.10');
    await fs.mkdir(cache);
    await fs.mkdir(path.join(cache, 'Lunaxy-PC-Setup-1.3.0-x64.exe'));
    await fs.writeFile(path.join(profile, old), payload);
    await Promise.all([old, current, ...keep].map(name => fs.writeFile(path.join(cache, name), payload)));
    await cleanupInstalledUpdates(profile, '1.4.10-preview.1');
    assert.ok((await fs.stat(path.join(cache, current))).isFile());
    await cleanupInstalledUpdates(profile, '1.4.10');
    assert.deepEqual((await fs.readdir(cache)).sort(), [...keep, 'Lunaxy-PC-Setup-1.3.0-x64.exe'].sort());
    assert.deepEqual(await fs.readFile(path.join(profile, old)), payload);
    await cleanupInstalledUpdates(profile, '1.4.10');
  } finally { await fs.rm(profile, { recursive: true, force: true }); }
});

test('startup does not clean a cache redirected to another directory', async (t) => {
  const profile = await fs.mkdtemp(path.join(os.tmpdir(), 'lunaxy-update-link-'));
  const cache = path.join(profile, 'updates');
  try {
    await fs.mkdir(cache);
    const file = path.join(cache, 'Lunaxy-PC-Setup-1.4.3-x64.exe');
    await fs.writeFile(file, payload);
    const lstat = fs.lstat;
    const redirected = t.mock.method(fs, 'lstat', async name =>
      name === cache ? { isDirectory: () => false, isSymbolicLink: () => true } : lstat(name));
    await cleanupInstalledUpdates(profile, '1.4.3');
    redirected.mock.restore();
    assert.deepEqual(await fs.readFile(file), payload);
  } finally { await fs.rm(profile, { recursive: true, force: true }); }
});

test('startup retries an installer still held open by Windows', async t => {
  const profile = await fs.mkdtemp(path.join(os.tmpdir(), 'lunaxy-update-lock-'));
  const cache = path.join(profile, 'updates');
  const file = path.join(cache, 'Lunaxy-PC-Setup-1.4.3-x64.exe');
  const unlink = fs.unlink;
  let attempts = 0;
  try {
    await fs.mkdir(cache);
    await fs.writeFile(file, payload);
    const mock = t.mock.method(fs, 'unlink', async name => {
      assert.equal(name, file);
      if (++attempts === 1) throw Object.assign(new Error('in use'), { code: 'EPERM' });
      return unlink(name);
    });
    await cleanupInstalledUpdates(profile, '1.4.3', { retryDelays: [0] });
    mock.mock.restore();
    assert.deepEqual(await fs.readdir(cache), []);
    assert.equal(mock.mock.callCount(), 2);
  } finally { await fs.rm(profile, { recursive: true, force: true }); }
});

test('only a complete and SHA-256 verified download becomes a runnable file', async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), 'lunaxy-update-'));
  const cache = path.join(dir, 'updates');
  try {
    const entry = await findUpdate(async () => Response.json([release('1.4.0')]), '1.3.0', 'portable');
    const bad = async () => new Response(Buffer.alloc(payload.length, 66));
    await assert.rejects(downloadUpdate(bad, entry, dir));
    assert.deepEqual(await fs.readdir(cache), []);
    const progress = [];
    const success = async (url) => url.startsWith('https://github.com/')
      ? new Response(null, { status: 302, headers: { Location: 'https://release-assets.githubusercontent.com/fixture' } })
      : new Response(payload);
    const file = await downloadUpdate(success, entry, dir, (current) => progress.push(current));
    assert.deepEqual(await fs.readFile(file), payload);
    assert.equal(progress.at(-1), payload.length);
    assert.equal(await downloadUpdate(() => { throw Error('should reuse verified bytes'); }, entry, dir), file);
    await fs.writeFile(file, 'existing-file');
    await assert.rejects(downloadUpdate(success, entry, dir), /同名文件/);
    assert.equal(await fs.readFile(file, 'utf8'), 'existing-file');
  } finally { await fs.rm(dir, { recursive: true, force: true }); }
});
