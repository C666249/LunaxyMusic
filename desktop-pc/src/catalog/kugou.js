// 酷狗 Catalog 适配器（KugouMusicApi + KugouPlaylistImportApi 移植）
'use strict';
const http = require('../http');
const crypto = require('crypto');
const { makeSong, makeVariant } = require('../models');

let lastSearchTotal = 0;
const SIGN_KEY = 'OIlwieks28dk2k092lksi2UIkp';
const MID = '239526275778893399526700786998289824956';

function headers(extra = {}) {
  return {
    Referer: 'https://www.kugou.com/',
    Accept: 'application/json,text/plain,*/*',
    ...extra,
  };
}

function decode(s) {
  return String(s || '').replace(/&amp;/g, '&').replace(/&quot;/g, '"').replace(/&#39;/g, "'").trim();
}

function firstNonEmpty(...vs) { for (const v of vs) if (v != null && String(v).trim()) return String(v).trim(); return ''; }

function formatDuration(ms) {
  const sec = Math.max(0, Math.floor(ms / 1000));
  return String(Math.floor(sec / 60)).padStart(2, '0') + ':' + String(sec % 60).padStart(2, '0');
}

async function search(keyword, limit) {
  const q = String(keyword || '').trim();
  if (!q) return [];
  const n = Math.max(1, Math.min(limit, 50));
  const url = 'https://songsearch.kugou.com/song_search_v2?keyword=' + encodeURIComponent(q)
    + '&page=1&pagesize=' + n
    + '&userid=0&clientver=&platform=WebFilter&filter=2&iscorrection=1&privilege_filter=0&area_code=1';
  const r = await http.get(url, headers());
  if (r.code < 200 || r.code >= 300) throw new Error('酷狗 HTTP ' + r.code);
  const root = JSON.parse(r.body);
  if (root.error_code !== 0) throw new Error('酷狗 code=' + root.error_code);
  const lists = root.data && root.data.lists;
  return parseList(lists);
}

function parseList(list) {
  const out = [];
  const seen = new Set();
  for (const item of list || []) {
    addSong(item, out, seen);
    for (const g of (item && item.Grp) || []) addSong(g, out, seen);
  }
  return out;
}

function addType(types, map, type, size, hash) {
  if (!(size > 0) && !hash) return;
  const entry = { type, size: String(size || 0) };
  if (hash) entry.hash = hash;
  types.push(entry);
  map[type] = { size: String(size || 0), ...(hash ? { hash } : {}) };
}

function addSong(o, out, seen) {
  if (!o) return;
  const audioId = String(o.Audioid || o.AudioID || 0);
  const fileHash = firstNonEmpty(o.FileHash, o.Hash);
  if ((audioId === '0' || !audioId) && !fileHash) return;
  const unique = audioId + '|' + fileHash;
  if (seen.has(unique)) return;
  seen.add(unique);
  const title = decode(firstNonEmpty(o.SongName, o.SongNameOri, '未知歌曲'));
  const artist = parseSingers(o.Singers, o.SingerName);
  const album = decode(o.AlbumName || '');
  const duration = (Number(o.Duration) || 0) * 1000;
  let q128 = (Number(o.FileSize) || 0) > 0 || !!fileHash;
  let q320 = (Number(o.HQFileSize) || 0) > 0 || (Number(o.SQFileSize) || 0) > 0 || (Number(o.ResFileSize) || 0) > 0;
  if (!q128 && !q320) { q128 = true; q320 = true; }
  const types = [];
  const typeMap = {};
  addType(types, typeMap, '128k', Number(o.FileSize) || 0, fileHash);
  addType(types, typeMap, '320k', Number(o.HQFileSize) || 0, o.HQFileHash || '');
  addType(types, typeMap, 'flac', Number(o.SQFileSize) || 0, o.SQFileHash || '');
  addType(types, typeMap, 'flac24bit', Number(o.ResFileSize) || 0, o.ResFileHash || '');
  const lx = {
    name: title, singer: artist, source: 'kg', songmid: audioId, songId: audioId, audioId,
    albumName: album, albumId: Number(o.AlbumID) || 0,
    interval: formatDuration(duration), _interval: Math.max(0, Math.floor(duration / 1000)),
    hash: fileHash, types, _types: typeMap, typeUrl: {},
  };
  out.push(makeSong(title, artist, album, '', duration, [makeVariant('kg', audioId, q128, q320, lx)]));
}

function parseSingers(singers, fallback) {
  const b = (singers || []).map(s => s && decode(firstNonEmpty(s.name, s.Name))).filter(Boolean);
  if (b.length) return b.join(' / ');
  return decode(fallback || '').replace(/、/g, ' / ');
}

// 酷狗歌单导入
async function playlist(input) {
  const text = String(input || '').trim();
  let specialId = playlistId(text);
  const shareUrl = firstKugouUrl(text);
  let discoveredName = '';
  if (!specialId && shareUrl) {
    const page = await http.get(shareUrl, { Accept: 'text/html,application/xhtml+xml,application/json,text/plain,*/*' });
    specialId = playlistId(page.finalUrl || '') || playlistId(page.body || '');
    if (!specialId) {
      const m = String(page.body || '').match(/(?:specialid|specialId|special_id|list_id)[^0-9]{0,16}(\d{1,})/i);
      if (m) specialId = m[1];
    }
    discoveredName = htmlTitle(page.body);
  }
  if (!specialId) throw new Error('无法识别酷狗歌单链接，请重新复制完整分享链接');

  const songs = [];
  const seen = new Set();
  let page = 1;
  let total = Number.MAX_SAFE_INTEGER;
  let serverName = '';
  while (songs.length < total && page <= 40) {
    const params = {
      specialid: specialId, need_sort: '1', module: 'CloudMusic', clientver: '11239',
      pagesize: '300', specalidpgc: specialId, userid: '0', page: String(page),
      type: '0', area_code: '1', appid: '1005',
    };
    const url = 'http://gatewayretry.kugou.com/v2/get_other_list_file?' + encodeQuery(params)
      + '&signature=' + signature(params);
    const r = await http.get(url, {
      'User-Agent': 'Android9-AndroidPhone-11239-18-0-playlist-wifi',
      Host: 'gatewayretry.kugou.com',
      'x-router': 'pubsongscdn.kugou.com',
      mid: MID, dfid: '-',
      clienttime: String(Math.floor(Date.now() / 1000)),
      Accept: 'application/json,text/plain,*/*',
    });
    if (r.code < 200 || r.code >= 300) throw new Error('酷狗歌单 HTTP ' + r.code);
    const root = JSON.parse(r.body);
    const data = root.data;
    if (!data) break;
    if (!serverName) serverName = firstNonEmpty(data.specialname, data.name, data.title, '');
    const info = data.info;
    if (!info || !info.length) break;
    total = Math.max(info.length, Number(data.count) || (songs.length + info.length));
    for (const o of info) {
      const song = parseImportSong(o);
      if (song && !seen.has(song.sourceId + '|' + song.title + '|' + song.artist)) {
        seen.add(song.sourceId + '|' + song.title + '|' + song.artist);
        songs.push(song);
      }
    }
    if (info.length < 300) break;
    page++;
  }
  if (!songs.length) throw new Error('酷狗歌单没有返回可导入歌曲');
  return { id: 'kg:' + specialId, name: firstNonEmpty(serverName, discoveredName, '酷狗歌单'), source: 'kg', songs };
}

function parseImportSong(o) {
  if (!o) return null;
  const fileHash = firstNonEmpty(o.hash, o.Hash, o.FileHash);
  let audioId = firstNonEmpty(o.audio_id, o.audioid, o.Audioid, o.album_audio_id);
  if (!audioId || audioId === '0') audioId = fileHash;
  if (!audioId) return null;
  const combined = decode(firstNonEmpty(o.name, o.filename, o.songname, ''));
  let title = firstNonEmpty(o.songname, o.SongName, '');
  let artist = decode(firstNonEmpty(o.singername, o.SingerName, o.author_name, ''));
  if ((!title || !artist) && combined.includes(' - ')) {
    const [a, ...rest] = combined.split(' - ');
    if (!artist) artist = a.trim();
    if (!title && rest.length) title = rest.join(' - ').trim();
  }
  if (!title) title = combined || '未知歌曲';
  if (!artist) artist = '未知歌手';
  const album = decode(firstNonEmpty(o.album_name, o.albumname, o.AlbumName, ''));
  let cover = firstNonEmpty(o.cover, o.cover_url, '');
  if (cover.includes('/{size}')) cover = cover.replace('/{size}', '');
  let raw = 0;
  for (const k of ['duration', 'timelen', 'Duration']) {
    const n = Number(o[k]);
    if (n > 0) { raw = n; break; }
  }
  const duration = raw > 100000 ? raw : raw * 1000;
  const types = [];
  const typeMap = {};
  addType(types, typeMap, '128k', Number(o.FileSize || o.filesize) || 0, fileHash);
  addType(types, typeMap, '320k', Number(o.HQFileSize || o.hqfilesize) || 0, firstNonEmpty(o.HQFileHash, o.hqhash, ''));
  addType(types, typeMap, 'flac', Number(o.SQFileSize || o.sqfilesize) || 0, firstNonEmpty(o.SQFileHash, o.sqhash, ''));
  const lx = {
    name: decode(title), singer: decode(artist).replace(/、/g, ' / '), source: 'kg',
    songmid: audioId, songId: audioId, audioId, albumName: album,
    interval: formatDuration(duration), _interval: Math.max(0, Math.floor(duration / 1000)),
    hash: fileHash, types, _types: typeMap, typeUrl: {},
  };
  return makeSong(decode(title), decode(artist).replace(/、/g, ' / '), album, cover, duration, [makeVariant('kg', audioId, true, true, lx)]);
}

function encodeQuery(params) {
  return Object.entries(params)
    .map(([k, v]) => encodeURIComponent(k) + '=' + encodeURIComponent(v))
    .join('&');
}

function signature(params) {
  const keys = Object.keys(params).sort();
  let raw = SIGN_KEY;
  for (const k of keys) raw += k + '=' + params[k];
  raw += SIGN_KEY;
  return crypto.createHash('md5').update(raw, 'utf-8').digest('hex');
}

function playlistId(raw) {
  const text = String(raw || '').trim();
  if (/^\d{3,}$/.test(text)) return text;
  let m = text.match(/(?:special\/single\/|specialid=|special_id=)(\d{3,})/i);
  if (m) return m[1];
  m = text.match(/collection_\d+_\d+_(\d{1,})_(?:\d+)/i);
  return m ? m[1] : '';
}

function firstKugouUrl(raw) {
  const text = String(raw || '').trim();
  const m = text.match(/https?:\/\/(?:[a-z0-9-]+\.)*kugou\.com\/\S+/i);
  if (!m) return (text.startsWith('http') && text.toLowerCase().includes('kugou.com')) ? text : '';
  let url = m[0];
  while (url && ',.;!?)）】》〉，。；！'.includes(url[url.length - 1])) url = url.slice(0, -1);
  return url;
}

function htmlTitle(html) {
  if (!html) return '';
  const m = String(html).match(/<title[^>]*>([\s\S]*?)<\/title>/i);
  if (!m) return '';
  return decode(m[1].replace(/<[^>]+>/g, '').replace('- 酷狗音乐', '').trim());
}

module.exports = { search, playlist };
