// 网易云音乐 Catalog 适配器（NeteaseApi 移植：eapi → weapi → legacy 三级回退）
'use strict';
const http = require('../http');
const { makeSong, makeVariant } = require('../models');
const { weapi, eapi } = require('../netease-crypto');

const UA = http.DEFAULT_UA;
let lastSearchTotal = 0;

function headers(extra = {}) {
  return {
    Referer: 'https://music.163.com/',
    Origin: 'https://music.163.com',
    Cookie: 'os=pc; appver=2.10.13; channel=netease;',
    Accept: 'application/json,text/plain,*/*',
    'Accept-Language': 'zh-CN,zh;q=0.9,en;q=0.7',
    ...extra,
  };
}

function firstPositive(...vs) { for (const v of vs) { const n = Number(v) || 0; if (n > 0) return n; } return 0; }

async function search(keyword, limit) {
  lastSearchTotal = 0;
  const q = String(keyword || '').trim();
  if (!q) return [];
  const n = Math.max(1, Math.min(limit, 50));
  const errors = [];
  try { const r = await searchEapi(q, n); if (r.length) return r; } catch (e) { errors.push('eapi=' + e.message); }
  try { const r = await searchWeapi(q, n); if (r.length) return r; } catch (e) { errors.push('weapi=' + e.message); }
  try { const r = await searchLegacy(q, n); if (r.length) return r; } catch (e) { errors.push('api=' + e.message); }
  if (errors.length) throw new Error('网易云搜索失败：' + errors.join('; '));
  return [];
}

async function searchEapi(keyword, limit) {
  const payload = JSON.stringify({
    keyword, needCorrect: '1', channel: 'typing', offset: 0,
    scene: 'normal', total: true, limit,
  });
  const route = '/api/search/song/list/page';
  const form = { params: eapi(route, payload) };
  const h = headers({ 'User-Agent': 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/60 Safari/537.36' });
  let r;
  try {
    r = await http.postForm('https://interface.music.163.com/eapi/batch', h, form);
    if (r.code < 200 || r.code >= 300) throw new Error('HTTPS ' + r.code);
  } catch (first) {
    r = await http.postForm('http://interface.music.163.com/eapi/batch', h, form);
    if (r.code < 200 || r.code >= 300) throw new Error('HTTP ' + r.code);
  }
  const root = JSON.parse(r.body);
  if (root.code !== 200) throw new Error('code=' + root.code);
  const resources = root.data && root.data.resources;
  const out = [];
  if (!resources) return out;
  lastSearchTotal = firstPositive(root.data.totalCount, root.data.total, resources.length);
  for (const item of resources) {
    const song = parseSong(item && item.baseInfo && item.baseInfo.simpleSongData);
    if (song) out.push(song);
  }
  return out;
}

async function weapiPost(path, payload) {
  const [params, encSecKey] = weapi(JSON.stringify(payload));
  const r = await http.postForm('https://music.163.com' + path, headers(), { params, encSecKey });
  if (r.code < 200 || r.code >= 300) throw new Error('网易云 HTTP ' + r.code);
  return JSON.parse(r.body);
}

async function searchWeapi(keyword, limit) {
  const root = await weapiPost('/weapi/cloudsearch/get/web', {
    s: keyword, type: '1', limit: String(limit), offset: '0', total: 'true', csrf_token: '',
  });
  const songs = root.result && root.result.songs;
  lastSearchTotal = firstPositive(root.result && root.result.songCount, songs ? songs.length : 0);
  return parseSongs(songs);
}

async function searchLegacy(keyword, limit) {
  const r = await http.postForm('https://music.163.com/api/search/get/', headers(), {
    s: keyword, type: '1', offset: '0', total: 'true', limit: String(limit),
  });
  if (r.code < 200 || r.code >= 300) throw new Error('HTTP ' + r.code);
  const root = JSON.parse(r.body);
  const songs = root.result && root.result.songs;
  lastSearchTotal = firstPositive(root.result && root.result.songCount, songs ? songs.length : 0);
  return parseSongs(songs);
}

function parseSongs(a) {
  const out = [];
  for (const o of a || []) { const s = parseSong(o); if (s) out.push(s); }
  return out;
}

function qualityPresent(o, key) {
  if (o[key] == null) return false;
  const q = o[key];
  if (typeof q !== 'object') return true;
  return Number(q.size || q.br || 0) > 0;
}

function parseSong(o) {
  if (!o) return null;
  const id = Number(o.id);
  if (!id || id <= 0) return null;
  const artists = o.ar || o.artists;
  const artist = (artists || []).map(a => a && a.name).filter(Boolean).join(' / ');
  const album = o.al || o.album;
  const cover = (album && album.picUrl) || '';
  const duration = o.dt != null ? Number(o.dt) : Number(o.duration) || 0;
  let q128 = ['l', 'm', 'h', 'sq', 'hr'].some(k => qualityPresent(o, k));
  let q320 = ['h', 'sq', 'hr'].some(k => qualityPresent(o, k));
  if (!['l', 'm', 'h', 'sq', 'hr'].some(k => k in o)) { q128 = true; q320 = true; }
  const variants = [makeVariant('wy', String(id), q128, q320, o)];
  return makeSong(o.name || '未知歌曲', artist || '未知歌手', (album && album.name) || '', cover, duration, variants);
}

// 歌单导入（weapi v6/playlist/detail + song/detail 批量）
async function playlist(input) {
  const id = extractId(input);
  if (!id) throw new Error('没有识别到网易云歌单 ID');
  const root = await weapiPost('/weapi/v6/playlist/detail', { id, n: '100000', s: '8', csrf_token: '' });
  const p = root.playlist;
  if (!p) throw new Error('网易云歌单读取失败');
  let songs = parseSongs(p.tracks);
  const ids = p.trackIds || [];
  if (ids.length > songs.length) {
    const allIds = ids.map(x => x && x.id).filter(x => x > 0).map(String);
    const details = await songDetails(allIds);
    if (details.length) songs = details;
  }
  return { id: 'wy:' + id, name: p.name || '网易云歌单', source: 'wy', songs };
}

function extractId(input) {
  const text = String(input || '').trim();
  if (/^\d+$/.test(text)) return text;
  let m = text.match(/(?:id|list)=([0-9]+)/i);
  if (m) return m[1];
  m = text.match(/playlist[^\d]*(\d{3,})/i);
  if (m) return m[1];
  return null;
}

async function songDetails(ids) {
  const out = [];
  for (let start = 0; start < ids.length; start += 200) {
    const chunk = ids.slice(start, start + 200);
    const c = chunk.map(id => ({ id }));
    const root = await weapiPost('/weapi/v3/song/detail', { ids: chunk, c: JSON.stringify(c), csrf_token: '' });
    out.push(...parseSongs(root.songs));
  }
  return out;
}

async function lyricData(id) {
  let firstError = null;
  try {
    const payload = JSON.stringify({ id, cp: false, tv: 0, lv: 0, rv: 0, kv: 0, yv: 0, ytv: 0, yrv: 0 });
    const route = '/api/song/lyric/v1';
    const h = headers({
      'User-Agent': 'NeteaseMusic/9.3.60 (Linux; Android 14; zh_CN)',
      Cookie: 'os=android; appver=9.3.60; channel=netease;',
    });
    const r = await http.postForm('https://interface.music.163.com/eapi/song/lyric/v1', h, { params: eapi(route, payload) });
    if (r.code >= 200 && r.code < 300) {
      const root = JSON.parse(r.body);
      const lrc = (root.lrc && root.lrc.lyric) || '';
      const yrc = (root.yrc && root.yrc.lyric) || '';
      if (lrc || yrc) return { lrc, yrc };
    }
  } catch (e) { firstError = e; }
  const r = await http.get('https://music.163.com/api/song/lyric?os=pc&id=' + encodeURIComponent(id) + '&lv=-1&kv=-1&tv=-1', headers());
  if (r.code < 200 || r.code >= 300) {
    if (firstError) throw firstError;
    return { lrc: '', yrc: '' };
  }
  const root = JSON.parse(r.body);
  return { lrc: (root.lrc && root.lrc.lyric) || '', yrc: (root.yrc && root.yrc.lyric) || '' };
}

module.exports = { search, playlist, lyricData, extractId };
