const assert = require('node:assert/strict');
const fs = require('node:fs');
const test = require('node:test');
const { Store } = require('../src/store');

test('playlist summaries use the first song cover for existing libraries', () => {
  const song = (title, coverUrl) => ({ title, artist: 'Artist', coverUrl, variants: [] });
  const library = { playlists: [
    { id: 'a', name: 'A', songs: [song('first', 'https://example.com/a.jpg'), song('second', 'https://example.com/b.jpg')] },
    { id: 'b', name: 'B', songs: [song('first', ''), song('second', 'https://example.com/b.jpg')] },
    { id: 'c', name: 'C', songs: [] },
  ] };
  const read = fs.readFileSync;
  let store;
  try {
    fs.readFileSync = () => JSON.stringify(library);
    store = new Store('fixture');
  } finally { fs.readFileSync = read; }
  assert.deepEqual(store.listPlaylists().map(p => p.coverUrl), ['https://example.com/a.jpg', '', '']);
});
