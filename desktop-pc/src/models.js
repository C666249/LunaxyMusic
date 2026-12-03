// Song / SourceVariant 模型（V140 移植）
'use strict';

function safe(v, fallback) {
  return v == null || String(v).trim() === '' ? fallback : String(v).trim();
}

function normalizeIdentity(s) {
  return safe(s, '')
    .toLowerCase()
    .replace(/[\s\p{P}，。！？：；、“”‘’《》【】（）()]+/gu, '');
}

function copyMusicInfo(raw) {
  if (!raw) return null;
  try {
    // Android exports rawMusicInfo as JSON text. PC catalogs supply an object.
    const info = typeof raw === 'string' ? JSON.parse(raw) : JSON.parse(JSON.stringify(raw));
    return info && typeof info === 'object' && !Array.isArray(info) ? info : null;
  } catch { return null; }
}

function makeVariant(source, sourceId, quality128, quality320, rawMusicInfo) {
  return {
    source: safe(source, ''),
    sourceId: safe(sourceId, ''),
    quality128: quality128 !== false,
    quality320: quality320 !== false,
    rawMusicInfo: copyMusicInfo(rawMusicInfo),
  };
}

function makeSong(title, artist, album, coverUrl, durationMs, variants) {
  const dedup = new Map();
  for (const v of variants || []) {
    if (!v || !v.source || !v.sourceId) continue;
    const k = v.source + ':' + v.sourceId;
    if (!dedup.has(k)) dedup.set(k, v);
    else {
      const old = dedup.get(k);
      old.quality128 = old.quality128 || v.quality128;
      old.quality320 = old.quality320 || v.quality320;
      if (JSON.stringify(v.rawMusicInfo || {}).length > JSON.stringify(old.rawMusicInfo || {}).length)
        old.rawMusicInfo = v.rawMusicInfo;
    }
  }
  const list = [...dedup.values()];
  const primary = list[0] || makeVariant('wy', '', true, true);
  return {
    title: safe(title, '未知歌曲'),
    artist: safe(artist, '未知歌手'),
    album: safe(album, ''),
    coverUrl: safe(coverUrl, '').replace(/^http:\/\//, 'https://'),
    durationMs: Math.max(Number(durationMs) || 0, 0),
    variants: list,
    source: primary.source,
    sourceId: primary.sourceId,
  };
}

function songKey(song) {
  return normalizeIdentity(song.title) + '|' + normalizeIdentity(song.artist) + '|' + Math.round(song.durationMs / 2000);
}

function variantKey(v) { return v.source + ':' + v.sourceId; }

function recordingKey(song) {
  return JSON.stringify([songKey(song), ...song.variants.map(variantKey).sort()]);
}

function variant(song, sourceName) {
  if (!sourceName) return null;
  return song.variants.find(v => v.source === sourceName) || null;
}

function withVariant(song, alt) {
  if (!alt) return song;
  return makeSong(song.title, song.artist,
    song.album || alt.album,
    song.coverUrl || alt.coverUrl,
    song.durationMs > 0 ? song.durationMs : alt.durationMs,
    [...song.variants, ...alt.variants]);
}

function preferSource(song, wanted) {
  if (!wanted || song.variants.length < 2) return song;
  const reordered = [
    ...song.variants.filter(v => wanted === v.source),
    ...song.variants.filter(v => wanted !== v.source),
  ];
  return makeSong(song.title, song.artist, song.album, song.coverUrl, song.durationMs, reordered);
}

function variantSupports(v, quality) {
  if (quality === '320k') return v.quality320;
  return v.quality128;
}

// 平台原生 musicInfo（V140 移植：保留原始对象，只补缺失别名）
function musicInfo(variant, song) {
  const out = copyMusicInfo(variant.rawMusicInfo) || {};
  const putIfMissing = (k, val) => { if (!Object.hasOwn(out, k) && val != null && val !== '') out[k] = val; };
  putIfMissing('id', variant.sourceId);
  putIfMissing('songmid', variant.sourceId);
  putIfMissing('songId', variant.sourceId);
  putIfMissing('mid', variant.sourceId);
  if (variant.source === 'kg') putIfMissing('hash', variant.sourceId);
  if (variant.source === 'mg') putIfMissing('copyrightId', variant.sourceId);
  if (song) {
    putIfMissing('name', song.title);
    putIfMissing('title', song.title);
    putIfMissing('songname', song.title);
    putIfMissing('artist', song.artist);
    putIfMissing('singer', song.artist);
    putIfMissing('albumName', song.album);
    if (!Object.hasOwn(out, 'album')) out.album = song.album;
    if (song.durationMs > 0) {
      const total = Math.max(0, Math.floor(song.durationMs / 1000));
      putIfMissing('interval', String(Math.floor(total / 60)).padStart(2, '0') + ':' + String(total % 60).padStart(2, '0'));
      putIfMissing('duration', song.durationMs);
      putIfMissing('durationMs', song.durationMs);
    }
  }
  return out;
}

function providerLabel(s) {
  const map = { tx: 'QQ', kw: '酷我', kg: '酷狗', mg: '咪咕', wy: '网易', ytm: 'YouTube Music', local: '本地' };
  return map[s] || (s ? String(s).trim().toUpperCase() : '未知来源');
}

function songToJson(song) {
  return {
    title: song.title, artist: song.artist, album: song.album,
    coverUrl: song.coverUrl, durationMs: song.durationMs,
    variants: song.variants.map(v => ({
      source: v.source, sourceId: v.sourceId,
      quality128: v.quality128, quality320: v.quality320,
      rawMusicInfo: v.rawMusicInfo || undefined,
    })),
  };
}

function songFromJson(o) {
  if (!o) return null;
  const vs = (o.variants || []).map(v => makeVariant(v.source, v.sourceId, v.quality128, v.quality320, v.rawMusicInfo))
    .filter(v => v.source && v.sourceId);
  if (!vs.length && o.sourceId) vs.push(makeVariant(o.source || 'wy', o.sourceId, true, true));
  return makeSong(o.title, o.artist, o.album, o.coverUrl, o.durationMs, vs);
}

module.exports = {
  makeSong, makeVariant, songKey, recordingKey, variantKey, variant, withVariant, preferSource,
  variantSupports, musicInfo, providerLabel, normalizeIdentity,
  songToJson, songFromJson,
};
