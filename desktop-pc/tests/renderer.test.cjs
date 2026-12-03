const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const read = (file) => fs.readFileSync(path.join(__dirname, '..', file), 'utf8');

function loadFunctions(file, names, context, prelude = '') {
  const src = read(file);
  const definitions = names.map((name) => {
    const match = src.match(new RegExp('(?:async )?function ' + name + '\\([^\\n]*\\) \\{[\\s\\S]*?\\n\\}'));
    assert.ok(match, 'Missing function ' + name);
    return match[0];
  });
  return vm.runInNewContext([prelude, ...definitions, '({' + names.join(',') + '})'].join('\n'), context);
}

function deferred() {
  let resolve, reject;
  const promise = new Promise((ok, fail) => { resolve = ok; reject = fail; });
  return { promise, resolve, reject };
}

function element() {
  return { style: {}, dataset: {}, classList: { add() {}, remove() {}, toggle() {} } };
}

function renderer(api, audio, queueModel = {}) {
  const elements = new Map();
  const reports = [];
  const shown = [];
  const state = { index: -1, queue: [], quality: '128k', mode: 'all', resolveSeq: 0 };
  const timers = [];
  const context = {
    state, audio, INPUT: { value: '' }, searchCatalog: 'all', ...queueModel, toast() {},
    api: { markPlayback(...args) { reports.push(args); }, ...api },
    $: (key) => {
      if (!elements.has(key)) elements.set(key, element());
      return elements.get(key);
    },
    setFlow() {}, resetFlow() {}, closePanel() {}, pushHistory() {}, paintTrack() {},
    setPlaybackStatus() {}, resetLyrics() {}, renderProgress() {}, renderTrace() {}, setPlayUI() {},
    highlightPlaying() {}, paintFavForCurrent() {}, paintQuality() {}, loadLyrics() {},
    setTimeout(fn, ms) { timers.push({ fn, ms }); return timers.length; }, clearTimeout() {},
    renderSongs(songs) { shown.push(songs[0].title); },
  };
  const functions = loadFunctions('renderer/app.js', [
    'playFrom', 'playCurrent', 'attemptPlayback', 'resetAudio', 'handlePlaybackError',
    'nextSong', 'prevSong', 'moveInQueue', 'doSearch', 'addNext',
  ], context, 'let searchSeq = 0;');
  return { ...functions, state, reports, shown, timers, input: context.INPUT };
}

const songs = [
  { title: 'A', variants: [{ source: 'wy', sourceId: 'a' }] },
  { title: 'B', variants: [{ source: 'wy', sourceId: 'b' }] },
  { title: 'C', variants: [{ source: 'wy', sourceId: 'c' }] },
];
const source = (song, route = 'route') => ({
  ok: true, url: 'https://example.invalid/' + song.title, playbackId: song.title + route,
  songJson: song, quality: '128k', route,
});

function createAudio(play = async () => {}) {
  return {
    src: 'https://example.invalid/old', paused: false, currentTime: 21, volume: 0.5,
    play() { this.paused = false; return play(this.src); },
    pause() { this.paused = true; },
    removeAttribute() { this.src = ''; },
    load() { this.currentTime = 0; },
  };
}

test('switching to an unavailable song stops the old audio without scheduling a skip', async () => {
  const pending = deferred();
  const audio = createAudio();
  const app = renderer({ resolve: () => pending.promise }, audio);
  const selecting = app.playFrom(songs, 1);
  assert.equal(audio.src, '');
  assert.equal(audio.paused, true);
  pending.resolve({ ok: false, error: 'offline' });
  await selecting;
  assert.equal(app.state.index, 1);
  assert.equal(app.state.currentResult, null);
  assert.equal(app.timers.some(timer => timer.fn === app.nextSong), false);
});

test('late media rejection cannot fail or replace a newer successful selection', async () => {
  const old = deferred();
  const started = deferred();
  const audio = createAudio((url) => {
    if (!url.endsWith('/A')) return Promise.resolve();
    started.resolve();
    return old.promise;
  });
  const app = renderer({ resolve: async (song) => source(song) }, audio);
  const a = app.playFrom(songs, 0);
  await started.promise;
  await app.playFrom(songs, 2);
  old.reject(Object.assign(new Error('interrupted'), { name: 'AbortError' }));
  await a;
  assert.equal(app.state.currentResult.songJson.title, 'C');
  assert.deepEqual(app.reports.map(([id, ok]) => [id, ok]), [['Croute', true]]);
});

test('manual next works in single-track mode and media failures retry the same song', async () => {
  const attempts = [];
  const audio = createAudio();
  const app = renderer({ resolve: async (song, _quality, excluded) => {
    attempts.push([song.title, Array.from(excluded)]);
    return source(song, excluded.length ? 'backup' : 'route');
  } }, audio);
  app.state.mode = 'one';
  await app.playFrom(songs, 0);
  await app.nextSong();
  await app.handlePlaybackError(new Error('expired'));
  assert.deepEqual(attempts, [['A', []], ['B', []], ['B', ['route']]]);
  assert.equal(app.state.currentResult.route, 'backup');
});

test('only the latest search response is rendered', async () => {
  const a = deferred();
  const b = deferred();
  const app = renderer({ search: (query) => query === 'A' ? a.promise : b.promise }, createAudio());
  app.input.value = 'A';
  const old = app.doSearch();
  app.input.value = 'B';
  const recent = app.doSearch();
  b.resolve({ songs: [songs[1]] });
  await recent;
  a.resolve({ songs: [songs[0]] });
  await old;
  assert.deepEqual(app.shown, ['B']);
});

test('search starts only the chosen track and explicit play-next takes priority', async () => {
  const { insertNext } = await import('../renderer/player-model.mjs');
  const audio = createAudio();
  const app = renderer({ resolve: async song => source(song) }, audio, { insertNext });
  await app.playFrom(songs.slice(0, 2), 0);
  await app.addNext(songs[2], undefined, true);
  assert.deepEqual(Array.from(app.state.queue, song => song.title), ['A', 'C', 'B']);
  assert.ok(audio.src.endsWith('/C'));
  app.state.mode = 'one';
  app.addNext(songs[0]);
  assert.ok(audio.src.endsWith('/C'));
  await app.nextSong();
  assert.ok(audio.src.endsWith('/A'));
  assert.deepEqual(Array.from(app.state.queue, song => song.title), ['C', 'A', 'B']);
});

test('search history migrates null entries and retains usable queries', () => {
  let persisted = '[null,"  夜航 ",42,"","夜航","晴天"]';
  const localStorage = {
    getItem: () => persisted,
    setItem: (_, value) => { persisted = value; },
  };
  const { readHistory } = loadFunctions('renderer/app.js', ['readHistory'], { localStorage, HKEY: 'test' });
  assert.deepEqual(Array.from(readHistory()), ['夜航', '晴天']);
  assert.equal(persisted, '["夜航","晴天"]');
  persisted = '[null,null]';
  assert.deepEqual(Array.from(readHistory()), []);
  assert.equal(persisted, '[]');
  persisted = '["A","B","C","D","E","F"]';
  assert.deepEqual(Array.from(readHistory()), ['A','B','C','D','E']);
});

test('cache preserves playback identity and does not serve a different recording', async () => {
  const models = require('../src/models');
  let calls = 0;
  const { resolveForSong } = loadFunctions('main.js', ['resolveForSong'], {
    require: (name) => name === './src/models' ? models : { enrichIfNeeded: async (song) => song },
    hub: { resolveMatrix: async (song) => {
      calls++;
      return { url: 'https://example.invalid/' + song.sourceId, route: 'a', variant: song.variants[0] };
    } },
    urlCache: new Map(), playbackReports: new Map(),
  }, 'let playbackId = 0;');
  const song = { ...songs[0], artist: 'Same', durationMs: 90000 };
  const otherEdition = { ...song, variants: songs[1].variants };
  const first = await resolveForSong(song, '128k', []);
  const cached = await resolveForSong(song, '128k', []);
  const other = await resolveForSong(otherEdition, '128k', []);
  assert.equal(cached.playbackId, first.playbackId);
  assert.equal(cached.songJson.variants[0].sourceId, 'a');
  assert.equal(cached.quality, '128k');
  assert.equal(other.url, 'https://example.invalid/b');
  assert.equal(calls, 2);
});

test('lyrics preserve LRC offsets and actual YRC word timings', async () => {
  const { parseLyrics } = await import('../renderer/lyrics.mjs');
  const lrc = parseLyrics('[offset:+100]\n[00:01.5][00:04.25]测试');
  assert.deepEqual(lrc.map(line => line.time), [1.6, 4.35]);
  const yrc = parseLyrics('', '[1800,600](1800,200,0)你(2000,400,0)好吗');
  assert.equal(yrc[0].text, '你好吗');
  assert.deepEqual(yrc[0].words, [
    { text: '你', time: 1.8, duration: 0.2 }, { text: '好吗', time: 2, duration: 0.4 },
  ]);
});

test('queue edits preserve the playing occurrence unless that occurrence is removed', async () => {
  const { moveQueueItem, removeQueueItem } = await import('../renderer/player-model.mjs');
  const entries = ['A', 'B', 'A', 'C'];
  assert.deepEqual(moveQueueItem(entries, 2, 0, 3), { queue: ['B', 'A', 'C', 'A'], index: 1 });
  assert.deepEqual(moveQueueItem(entries, 2, 2, 0), { queue: ['A', 'A', 'B', 'C'], index: 0 });
  assert.deepEqual(removeQueueItem(entries, 2, 0), { queue: ['B', 'A', 'C'], index: 1, removedCurrent: false });
  assert.deepEqual(removeQueueItem(entries, 2, 2), { queue: ['A', 'B', 'C'], index: 2, removedCurrent: true });
  assert.deepEqual(removeQueueItem(entries, 3, 3), { queue: ['A', 'B', 'A'], index: 0, removedCurrent: true });
  assert.deepEqual(removeQueueItem(['A'], 0, 0), { queue: [], index: -1, removedCurrent: true });
});

test('bottom progress stays on the lower edge and ring progress closes one full lap', async () => {
  const { edgePath, closestProgress } = await import('../renderer/player-model.mjs');
  const bottom = edgePath(500, 66, 29, 'bottom');
  const ring = edgePath(500, 66, 29, 'ring');
  assert.match(bottom, /^M 1.5 37 A .* 29 64.5 H 471 A .* 498.5 37$/);
  assert.match(ring, /^M 250 64.5 .* V 29 A .* H 250 Z$/);
  const points = [[0, 0], [10, 0], [10, 10], [0, 10], [0, 0]];
  assert.equal(closestProgress(points, 0, 0), 0);
  assert.equal(closestProgress(points, 0, 0, .95), 1);
  assert.equal(closestProgress(points, 10, 2), .3);
});

test('glass preferences retain the approved default and safely normalize saved values', async () => {
  const { defaultGlass, normalizeGlass } = await import('../renderer/glass-material.mjs');
  assert.deepEqual(normalizeGlass(null), defaultGlass);
  const glass = normalizeGlass({ dispersionGain: 999, refractionIndex: 0, thickness: 18, rimWidth: '12', tint: Infinity, other: 4 });
  assert.equal(glass.dispersionGain, 4);
  assert.equal(glass.refractionIndex, 1);
  assert.equal(glass.thickness, 18);
  assert.equal(glass.rimWidth, 6);
  assert.equal(defaultGlass.highlight, .14);
  assert.equal(glass.tint, .28);
  assert.equal(Object.hasOwn(glass, 'other'), false);
});
