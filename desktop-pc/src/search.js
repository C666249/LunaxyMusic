// SearchRanker + TrackVariantEnricher 移植
'use strict';
const netease = require('./catalog/netease');
const qq = require('./catalog/qq');
const kuwo = require('./catalog/kuwo');
const kugou = require('./catalog/kugou');
const matcher = require('./exact-match');
const models = require('./models');

const BAD_VERSION_MARKERS = [
  'live', '现场', '現場', '翻唱', 'cover', 'remix', 'dj', '伴奏', '纯音乐', '純音樂',
  'instrumental', 'karaoke', 'demo', 'sped up', 'spedup', 'slowed', '女声版', '女聲版',
  '男声版', '男聲版', '抖音版', '片段', '铃声', '鈴聲', '加速版', '慢速版',
  '说唱版', '說唱版', '完整版伴奏', '钢琴版', '鋼琴版',
];
const SUSPICIOUS_ALBUM_MARKERS = ['翻唱', 'cover', '抖音', '热歌', '熱歌', '网络', '網絡', '合集', '精选', '精選', 'dj', '伴奏', '铃声', '鈴聲'];
const AMBIGUITY_HINTS = (() => {
  const m = new Map();
  m.set(normalize('晴天'), ['周杰伦', '周杰倫']);
  m.set(normalize('不能说的秘密'), ['周杰伦', '周杰倫']);
  m.set(normalize('一样的月光'), ['徐佳莹', '徐佳瑩']);
  return m;
})();

function normalize(value) {
  let v = String(value == null ? '' : value).toLowerCase().trim();
  try { v = v.normalize('NFKC'); } catch {}
  return v.replace(/·|•/g, '').replace(/[\s\p{P}，。！？：；、“”‘’《》【】（）()]+/gu, '');
}

// 四目录并行搜索 + 精确合并成 canonical 轨道
async function searchAll(query, limit, catalogs) {
  const platforms = catalogs || ['wy', 'tx', 'kw', 'kg'];
  const jobs = [];
  const apiMap = { wy: netease, tx: qq, kw: kuwo, kg: kugou };
  for (const p of platforms) {
    jobs.push(
      Promise.race([
        apiMap[p].search(query, limit),
        new Promise((_, rej) => setTimeout(() => rej(new Error(p + ' 搜索超时')), 12000)),
      ]).then(r => [p, r, null]).catch(e => [p, [], String(e.message || e)])
    );
  }
  const results = await Promise.all(jobs);
  const catalogResults = {};
  const errors = {};
  for (const [p, songs, err] of results) {
    catalogResults[p] = songs;
    if (err) errors[p] = err;
  }
  const merged = mergeAndRank(query, catalogResults, limit);
  return { songs: merged, catalogs: catalogResults, errors };
}

function mergeAndRank(query, catalogs, limit) {
  const canonical = [];
  let insertion = 0;
  for (const [source, songs] of Object.entries(catalogs || {})) {
    (songs || []).forEach((s, i) => {
      if (!s || !s.variants.length) return;
      let c = findExact(canonical, s);
      if (!c) {
        c = { song: s, ranks: {}, sources: new Set(), insertion: insertion++ };
        canonical.push(c);
      } else {
        let mergedSong = models.withVariant(c.song, s);
        if ((mergedSong.coverUrl === '' && s.coverUrl) || (mergedSong.album === '' && s.album))
          mergedSong = models.withVariant(s, c.song);
        c.song = mergedSong;
      }
      c.sources.add(source);
      c.ranks[source] = Math.min(c.ranks[source] != null ? c.ranks[source] : 9999, i);
    });
  }
  const normalizedQuery = normalize(query);
  for (const c of canonical) c.score = score(normalizedQuery, query, c);
  canonical.sort((a, b) => {
    let x = b.score - a.score;
    if (x !== 0) return x;
    x = bestRank(a) - bestRank(b);
    if (x !== 0) return x;
    return a.insertion - b.insertion;
  });
  return canonical.slice(0, Math.max(1, limit)).map(c => c.song);
}

function bestRank(c) { return Math.min(...Object.values(c.ranks)); }

function findExact(candidates, s) {
  for (const c of candidates) if (matcher.confidence(c.song, s) >= 0.98) return c;
  return null;
}

function score(normalizedQuery, originalQuery, c) {
  const s = c.song;
  const rawTitle = normalize(s.title);
  const artist = normalize(s.artist);
  let sc = 0;
  let queryTitle = normalizedQuery;
  let queryArtist = '';
  const tokens = String(originalQuery || '').trim().split(/\s+/).filter(Boolean);
  if (tokens.length >= 2) {
    queryArtist = normalize(tokens[tokens.length - 1]);
    queryTitle = normalize(tokens.slice(0, -1).join('')) || queryTitle;
  }
  if (queryTitle) {
    if (rawTitle === queryTitle) sc += 7000;
    else if (rawTitle.startsWith(queryTitle)) sc += 4300;
    else if (rawTitle.includes(queryTitle)) sc += 2800;
  }
  if (queryArtist) {
    if (artist === queryArtist) sc += 5200;
    else if (artist.includes(queryArtist)) sc += 3600;
    else sc -= 1800;
  }
  sc += Math.max(0, 2100 - bestRank(c) * 80);
  sc += Math.max(0, Math.min(4, c.sources.size) - 1) * 800;
  if (s.album) sc += 330;
  if (s.durationMs >= 90000 && s.durationMs <= 8 * 60000) sc += 180;
  if (s.durationMs > 0 && s.durationMs < 55000) sc -= 900;
  sc += recordingQualityBias(s);
  const preferred = AMBIGUITY_HINTS.get(queryTitle);
  if (preferred) for (const a of preferred) if (artist.includes(normalize(a))) { sc += 5400; break; }
  return sc;
}

function recordingQualityBias(s) {
  const rawTitle = normalize(s.title), artist = normalize(s.artist), album = normalize(s.album);
  const all = rawTitle + '|' + artist + '|' + album;
  let sc = 0;
  for (const marker of BAD_VERSION_MARKERS) if (all.includes(normalize(marker))) sc -= 2300;
  for (const marker of SUSPICIOUS_ALBUM_MARKERS) if (album.includes(normalize(marker))) sc -= 700;
  if (artist.includes(normalize('未知歌手')) || artist.includes(normalize('群星'))) sc -= 800;
  let q320 = false, q128 = false;
  for (const v of s.variants) { q320 = q320 || v.quality320; q128 = q128 || v.quality128; }
  if (q320) sc += 360; else if (q128) sc += 90;
  const canonicalArtists = AMBIGUITY_HINTS.get(normalize(s.title));
  if (canonicalArtists) for (const a of canonicalArtists) if (artist.includes(normalize(a))) { sc += 2700; break; }
  return sc;
}

// 播放前低并发跨目录身份补充（只补 kw/kg/wy 精确身份，7 秒预算）
// 已有 ≥3 个平台变体的合并轨道直接跳过：矩阵本身就有多条路线可走
async function enrichIfNeeded(song, trace) {
  if (!song) return song;
  if (song.variants.length >= 3) return song;
  const jobs = [];
  if (!models.variant(song, 'kw')) jobs.push(kuwo.search(queryOf(song), 12).catch(() => []));
  if (!models.variant(song, 'kg')) jobs.push(kugou.search(queryOf(song), 12).catch(() => []));
  if (song.source === 'tx' && !models.variant(song, 'wy')) jobs.push(netease.search(queryOf(song), 12).catch(() => []));
  if (!jobs.length) return song;
  const results = await Promise.race([
    Promise.all(jobs),
    new Promise(r => setTimeout(() => r(null), 7000)),
  ]);
  let current = song;
  if (results) {
    for (const candidates of results) {
      let best = null, bestScore = 0;
      for (const s of candidates || []) {
        const c = matcher.confidence(current, s);
        if (c >= 0.98 && c > bestScore) { bestScore = c; best = s; }
      }
      if (best) current = models.withVariant(current, best);
    }
  }
  current = matcher.sanitizeVariants(current);
  if (trace) trace.add('identity', 'exact variants ' + current.variants.map(v => v.source).join(','));
  return current;
}

function queryOf(s) {
  let artist = s.artist || '';
  if (artist.includes(' / ')) artist = artist.slice(0, artist.indexOf(' / '));
  return s.title + (artist.trim() ? ' ' + artist.trim() : '');
}

module.exports = { searchAll, mergeAndRank, enrichIfNeeded, recordingQualityBias };
