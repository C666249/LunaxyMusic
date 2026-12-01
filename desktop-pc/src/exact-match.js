// ExactTrackMatcher 移植：跨目录录制身份门（保守）
'use strict';
const { makeSong, normalizeIdentity } = require('./models');

const VERSION_MARKERS = [
  'live', '现场', '現場', '翻唱', 'cover', 'remix', 'dj', '伴奏', '纯音乐', '純音樂',
  'instrumental', 'karaoke', 'demo', 'acoustic', 'sped up', 'spedup', 'slowed',
  '女声版', '女聲版', '男声版', '男聲版', '抖音版', '片段', '铃声', '鈴聲', '加速版',
  '慢速版', '说唱版', '說唱版', '钢琴版', '鋼琴版', 'remastered', '重制', '重製',
];

function safe(s) { return s == null ? '' : String(s).trim(); }

function normalize(value) {
  let v = safe(value).toLowerCase();
  try { v = v.normalize('NFKC'); } catch {}
  return v.replace(/·|•/g, '').replace(/[\s\p{P}，。！？：；、“”‘’《》【】（）()]+/gu, '');
}

function versionSignature(title) {
  const n = normalize(title);
  const hits = [];
  for (const marker of VERSION_MARKERS) {
    const m = normalize(marker);
    if (m && n.includes(m)) hits.push(m);
  }
  return hits.sort().join('+');
}

function artistTokens(value) {
  const raw = safe(value).replace(/[、&，,]/g, '/');
  const out = new Set();
  for (const p of raw.split(/[/;|]+/)) {
    const n = normalize(p);
    if (n && n !== '未知歌手' && n !== '群星') out.add(n);
  }
  return out;
}

function albumCompatible(a, b) {
  const x = normalize(a && a.album);
  const y = normalize(b && b.album);
  if (!x || !y) return true;
  return x === y || x.includes(y) || y.includes(x);
}

function confidence(anchor, candidate) {
  if (!anchor || !candidate) return 0;
  const at = normalize(anchor.title);
  const bt = normalize(candidate.title);
  if (!at || at !== bt) return 0;
  if (versionSignature(anchor.title) !== versionSignature(candidate.title)) return 0;

  const aa = artistTokens(anchor.artist);
  const ba = artistTokens(candidate.artist);
  if (!aa.size || !ba.size) return 0;
  const aEq = aa.size === ba.size && [...aa].every(x => ba.has(x));
  if (!aEq) return 0;

  const ad = anchor.durationMs, bd = candidate.durationMs;
  if (ad > 0 && bd > 0) {
    const diff = Math.abs(ad - bd);
    if (diff <= 4000) return albumCompatible(anchor, candidate) ? 1.0 : 0.995;
    if (diff <= 8000) return albumCompatible(anchor, candidate) ? 0.995 : 0.99;
    if (diff <= 12000) return albumCompatible(anchor, candidate) ? 0.985 : 0.98;
    return 0;
  }
  if (albumCompatible(anchor, candidate) && safe(anchor.album) && safe(candidate.album)) return 0.97;
  return 0.90;
}

function isExact(anchor, candidate) { return confidence(anchor, candidate) >= 0.98; }

function identityKey(s) {
  if (!s) return '';
  return normalize(s.title) + '|' + [...artistTokens(s.artist)].join('/') + '|' + versionSignature(s.title);
}

// 用变体自带的原始目录元数据验证身份
function variantConfidence(anchor, v) {
  if (!anchor || !v) return 0;
  if (v.source === anchor.source && v.sourceId === anchor.sourceId) return 1;
  const o = v.rawMusicInfo;
  if (!o || typeof o !== 'object') return 0;
  const title = pick(o, ['name', 'title', 'songname', 'SongName']);
  const artist = rawArtist(o);
  if (!title || !artist) return 0;
  const album = rawAlbum(o);
  const duration = rawDurationMs(o);
  const candidate = makeSong(title, artist, album, '', duration, [v]);
  return confidence(anchor, candidate);
}

function pick(o, keys) {
  for (const k of keys) if (o[k] != null && String(o[k]).trim()) return String(o[k]).trim();
  return '';
}

function rawArtist(o) {
  if (Array.isArray(o.singer) && o.singer.length) return joinArtistArray(o.singer);
  if (typeof o.singer === 'string' && o.singer.trim() && !o.singer.startsWith('[')) return o.singer.trim();
  const ar = o.ar || o.artists;
  if (Array.isArray(ar)) { const j = joinArtistArray(ar); if (j) return j; }
  return pick(o, ['artist', 'SingerName', 'ARTIST']);
}

function joinArtistArray(a) {
  const b = [];
  for (const item of a || []) {
    if (!item || typeof item !== 'object') continue;
    const name = item.name || item.Name || '';
    if (String(name).trim()) b.push(String(name).trim());
  }
  return b.join(' / ');
}

function rawAlbum(o) {
  const direct = pick(o, ['albumName', 'ALBUM']);
  if (o.album && typeof o.album === 'object' && String(o.album.name || '').trim()) return String(o.album.name).trim();
  if (o.al && String(o.al.name || '').trim()) return String(o.al.name).trim();
  return direct;
}

function rawDurationMs(o) {
  let v = 0;
  for (const k of ['durationMs', 'dt', 'duration', 'DURATION', 'Duration', '_interval']) {
    const n = Number(o[k]);
    if (n > 0) { v = n; break; }
  }
  if (!v && o.interval) {
    const raw = o.interval;
    if (typeof raw === 'number') v = raw;
    else if (typeof raw === 'string' && /^\d+$/.test(raw)) v = Number(raw);
  }
  if (v > 0 && v < 20000) v *= 1000;
  if (!v) {
    const interval = pick(o, ['interval', 'time']);
    const parts = interval.split(':');
    if (parts.length === 2) {
      const mm = Number(parts[0]), ss = Number(parts[1]);
      if (!isNaN(mm) && !isNaN(ss)) v = (mm * 60 + ss) * 1000;
    }
  }
  return Math.max(0, Math.floor(v));
}

// 只保留通过 Exact 门或平台原生主变体
function sanitizeVariants(song) {
  if (!song) return null;
  const trusted = song.variants.filter(v =>
    (v.source === song.source && v.sourceId === song.sourceId) || variantConfidence(song, v) >= 0.98);
  return makeSong(song.title, song.artist, song.album, song.coverUrl, song.durationMs, trusted);
}

module.exports = { confidence, isExact, identityKey, variantConfidence, sanitizeVariants, normalize, versionSignature };
