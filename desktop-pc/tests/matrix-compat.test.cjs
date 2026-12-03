const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const assert = require('node:assert/strict');
const test = require('node:test');
const { makeVariant, musicInfo, songFromJson } = require('../src/models');
const { ResolverFailure, KIND, HealthStore } = require('../src/matrix');
const { LxRuntime } = require('../src/lx-runtime');

test('Android string metadata reaches the LX handler as a fresh object with native fields', async () => {
  const song = songFromJson({ title: '测试', artist: '歌手', album: '专辑', durationMs: 197000, variants: [{
    source: 'wy', sourceId: '100', rawMusicInfo: JSON.stringify({ id: 100, name: '测试', ar: [{ name: '歌手', id: 77 }], bitrate: 320000 }),
  }] });
  const variant = song.variants[0];
  const runtime = new LxRuntime({ id: 'fixture', label: '测试' }, '.');
  runtime._awaitReady = async () => {};
  runtime._supports = () => true;
  runtime._handler = ({ info }) => {
    assert.equal(info.musicInfo.id, 100);
    assert.equal(info.musicInfo.songmid, '100');
    assert.deepEqual(info.musicInfo.ar, [{ name: '歌手', id: 77 }]);
    info.musicInfo.ar[0].name = '内部编辑';
    return 'https://example.invalid/audio.mp3';
  };
  assert.equal((await runtime.musicUrl(variant, song, '128k')).url, 'https://example.invalid/audio.mp3');
  assert.equal(musicInfo(variant,song).ar[0].name,'歌手');
  for (const invalid of ['{broken', '[]', '"text"', null]) {
    assert.equal(musicInfo(makeVariant('wy','100',true,true,invalid)).id,'100');
  }
});

test('rate classification requires evidence of throttling, not a serialized field or ID', () => {
  const typeError = `Cannot create property 'id' on string '{"bitrate":320000,"sourceId":"A42937"}'`;
  assert.equal(ResolverFailure.classify(typeError).kind, KIND.INVALID_CANDIDATE);
  assert.equal(ResolverFailure.classify('Failed to resolve bitrate for song 1429000').kind, KIND.UNKNOWN);
  for (const message of ['HTTP 429', 'statusCode: 429', '429 Too Many Requests', 'rate limit exceeded', '请求过于频繁']) {
    assert.equal(ResolverFailure.classify(message).kind, KIND.RATE_LIMITED, message);
  }
});

test('loading old health restores only mistaken string-metadata cooldowns', t => {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'lunaxy-health-'));
  t.after(() => fs.rmSync(directory, { recursive: true, force: true }));
  const filename = path.join(directory, 'health.json');
  const until = Date.now() + 120000;
  const broken = `Cannot create property 'id' on string '{"bitrate":320000}'`;
  const okRoute = { ok: 12, fail: 2, recent: [] };
  fs.writeFileSync(filename, JSON.stringify({ routes: {
    'global:qdy': { cooldownUntil: until, cooldownReason: broken },
    'global:huibq': { cooldownUntil: until, cooldownReason: '请求频率受限，已进入保护冷却' },
    'qdy/wy/128k': okRoute,
  }, readyAffinity: { sample: 1 }, trackRoutes: { sample: 2 } }));
  const store = new HealthStore(filename);
  assert.equal(store.cooling('qdy', 'wy', '128k'), false);
  assert.equal(store.cooling('huibq', 'wy', '128k'), true);
  assert.deepEqual(store.data.routes['qdy/wy/128k'], okRoute);
  assert.deepEqual(store.data.readyAffinity, { sample: 1 });
  assert.deepEqual(store.data.trackRoutes, { sample: 2 });
  assert.equal(JSON.parse(fs.readFileSync(filename, 'utf8')).routes['global:qdy'].cooldownUntil, 0);
});
