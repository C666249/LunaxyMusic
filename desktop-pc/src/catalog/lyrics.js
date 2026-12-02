// 歌词聚合：先按歌曲自带 sourceId 直取，失败再按「歌名 + 歌手 + 时长」搜索匹配
// 只读旁路，不参与解析 / 播放链
'use strict';
const { variant, normalizeIdentity } = require('../models');
const netease = require('./netease');
const qq = require('./qq');

const cache = new Map();        // title|artist -> { lrc, trans, source }
const inflight = new Map();

function stripBrackets(t) {
  return String(t || '')
    .replace(/\([^)]*\)|（[^）]*）|\[[^\]]*\]|【[^】]*】/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function normLoose(t) {
  return stripBrackets(t).toLowerCase().replace(/[\s·・,，.。!！?？'"`~\-_/\\|&+]/g, '');
}

function primaryArtist(a) {
  return String(a || '').split('/')[0].trim();
}

// 相似度打分：标题必须沾边，歌手 / 时长决定取舍
function scoreOf(song, cand) {
  const nt = normLoose(song.title);
  const ct = normLoose(cand.title);
  if (!nt || !ct) return -1;
  let s;
  if (ct === nt) s = 1.0;
  else if (ct.includes(nt) || nt.includes(ct)) s = 0.55;
  else return -1;

  const na = normLoose(primaryArtist(song.artist));
  const ca = normLoose(primaryArtist(cand.artist));
  if (na && ca) {
    if (ca === na) s += 0.6;
    else if (ca.includes(na) || na.includes(ca)) s += 0.4;
    else s -= 0.5;
  }

  const da = Number(song.durationMs) || 0;
  const db = Number(cand.durationMs) || 0;
  if (da && db) {
    const d = Math.abs(da - db);
    if (d <= 2500) s += 0.7;
    else if (d <= 6000) s += 0.3;
    else if (d > 40000) s -= 0.5;
  }
  return s;
}

async function pickBySearch(song, source) {
  const mod = source === 'wy' ? netease : qq;
  const kw = (song.title + ' ' + primaryArtist(song.artist)).trim();
  const list = await mod.search(kw, 20);
  let best = null;
  let bestScore = 0;
  for (const c of list) {
    const sc = scoreOf(song, c);
    if (sc > bestScore) { bestScore = sc; best = c; }
  }
  if (!best || bestScore < 1.2) return null;
  return best;
}

async function directByVariant(song, source) {
  const v = variant(song, source);
  if (!v || !v.sourceId) return null;
  if (source === 'tx') {
    const r = await qq.lyricData(v.sourceId);
    return r.lrc ? { lrc: r.lrc, trans: r.trans, source: 'tx' } : null;
  }
  const r = await netease.lyricData(v.sourceId);
  return r.lrc ? { lrc: r.lrc, trans: r.yrc || '', source: 'wy' } : null;
}

async function resolveSongLyrics(song) {
  const key = normalizeIdentity(song.title) + '|' + normalizeIdentity(song.artist);
  if (cache.has(key)) return cache.get(key);
  if (inflight.has(key)) return inflight.get(key);

  const job = (async () => {
    let out = { lrc: '', trans: '', source: '' };

    for (const src of ['tx', 'wy']) {
      try { const r = await directByVariant(song, src); if (r) { out = r; break; } } catch {}
    }

    if (!out.lrc) {
      for (const src of ['tx', 'wy']) {
        try {
          const best = await pickBySearch(song, src);
          if (!best) continue;
          const r = src === 'tx'
            ? await qq.lyricData(best.variants[0].sourceId)
            : await netease.lyricData(best.variants[0].sourceId);
          const lrc = r.lrc;
          if (lrc) { out = { lrc, trans: src === 'tx' ? r.trans : (r.yrc || ''), source: src + '-search' }; break; }
        } catch {}
      }
    }

    if (out.lrc) cache.set(key, out);
    return out;
  })();

  inflight.set(key, job);
  try { return await job; } finally { inflight.delete(key); }
}

module.exports = { resolveSongLyrics, scoreOf, normLoose };
