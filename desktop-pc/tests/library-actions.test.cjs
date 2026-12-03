const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');
const { Store } = require('../src/store');

const track = (title, artist, id, source = 'wy') => ({
  title, artist, album: '', durationMs: 200000, variants: [{ source, sourceId: id }],
});

test('play next retains the playing occurrence and moves an existing queued recording', async () => {
  const { insertNext } = await import('../renderer/player-model.mjs');
  const a = track('A', 'A', '1'), b = track('B', 'B', '2'), c = track('C', 'C', '3');
  assert.deepEqual(insertNext([a,b,c], 1, {...a}), { queue: [b,a,c], index: 0, next: 1 });
  assert.deepEqual(insertNext([a,b], 0, c), { queue: [a,c,b], index: 0, next: 1 });
  assert.deepEqual(insertNext([a,b], 0, a), { queue: [a,b], index: 0, next: 0 });
  assert.deepEqual(insertNext([], -1, a), { queue: [a], index: -1, next: 0 });
});

test('create, append and merge persist without modifying the two source playlists', t => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'lunaxy-library-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const store = new Store(dir);
  const original = track('同一首歌', '原唱', '1');
  const studio = track('同一首歌', '原唱', '11', 'tx');
  const cover = track('同一首歌（翻唱）', '其他歌手', '2');
  const a = store.createPlaylist(' A ', [cover, track('同名曲', '甲', '3')]);
  const b = store.createPlaylist('B', [original, studio, track('同名曲', '乙', '4')]);
  assert.equal(store.appendPlaylistSong(b.id, original).count, 2);
  const merged = store.mergePlaylists('合并', [a.id, b.id]);
  const reopened = new Store(dir);
  assert.deepEqual(reopened.getPlaylist(merged.id).songs.map(s=>s.artist), ['原唱','甲','乙']);
  assert.equal(reopened.getPlaylist(merged.id).songs[0].variants.length, 2);
  assert.deepEqual(reopened.getPlaylist(a.id).songs.map(s=>s.artist), ['其他歌手','甲']);
  assert.throws(() => store.mergePlaylists('合并', [a.id, a.id]), /两个/);
  assert.throws(() => store.createPlaylist(' ', []), /名称/);
});
