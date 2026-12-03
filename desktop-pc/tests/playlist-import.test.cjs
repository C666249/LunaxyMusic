const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');
const { Store } = require('../src/store');

const bundle = {
  format: 'lunaxy-playlist', version: 1, name: '网易+QQ', source: 'local',
  songs: [{ title: '测试歌曲', artist: '测试歌手', sourceId: '123', source: 'wy',
    fallbackSource: 'tx', fallbackSourceId: 'qq123',
    variants: [{ source: 'wy', sourceId: '123', quality128: true },
      { source: 'tx', sourceId: 'qq123', quality320: true }, { source: 'local', sourceId: '/data/track.mp3' }] }],
};

test('reads the Android export saved with a .lunaxyplaylist.json suffix', async t => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), 'lunaxy-mobile-import-'));
  t.after(() => fs.rm(dir, { recursive: true, force: true }));
  const file = path.join(dir, '网易+QQ.lunaxyplaylist.json');
  await fs.writeFile(file, '\uFEFF' + JSON.stringify(bundle));
  const store = new Store(dir);
  const result = await store.importPlaylistFile(file);
  assert.equal(result.name, '网易+QQ');
  assert.equal(result.count, 1);
  const imported = new Store(dir).getPlaylist(result.id);
  assert.deepEqual(imported.songs[0].variants.map(v => v.source), ['wy','tx']);
  assert.equal(imported.songs[0].variants[1].quality320, true);
  assert.deepEqual((await store.importFromInput(JSON.stringify(bundle))).count, 1);
  await assert.rejects(store.importFromInput(path.basename(file)), /导入文件/);
});

test('rejects malformed or unrelated local imports and preserves the library', async t => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), 'lunaxy-mobile-import-'));
  t.after(() => fs.rm(dir, { recursive: true, force: true }));
  const store = new Store(dir);
  const file = path.join(dir, 'invalid.json');
  await fs.writeFile(file, '{broken');
  await assert.rejects(store.importPlaylistFile(file), /JSON/);
  assert.throws(() => store.importBundleText(JSON.stringify({ ...bundle, version: 2 })), /版本/);
  assert.throws(() => store.importBundleText(JSON.stringify({ format: 'other' })), /Lunaxy/);
  assert.deepEqual(store.listPlaylists(), []);
});
