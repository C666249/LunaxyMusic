// 酷我 Catalog 适配器（KuwoMusicApi 移植）
'use strict';
const http = require('../http');
const { makeSong, makeVariant } = require('../models');

let lastSearchTotal = 0;

function headers(extra = {}) {
  return {
    Referer: 'http://www.kuwo.cn/',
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

const MINFO_RE = /level:(\w+),bitrate:(\d+),format:(\w+),size:([\w.]+)/;

async function search(keyword, limit) {
  const q = String(keyword || '').trim();
  if (!q) return [];
  const n = Math.max(1, Math.min(limit, 50));
  const url = 'http://search.kuwo.cn/r.s?client=kt&all=' + encodeURIComponent(q)
    + '&pn=0&rn=' + n
    + '&uid=794762570&ver=kwplayer_ar_9.2.2.1&vipver=1&show_copyright_off=1'
    + '&newver=1&ft=music&cluster=0&strategy=2012&encoding=utf8&rformat=json&vermerge=1&mobi=1&issubtitle=1';
  const r = await http.get(url, headers());
  if (r.code < 200 || r.code >= 300) throw new Error('酷我 HTTP ' + r.code);
  const root = JSON.parse(r.body);
  return parseList(root.abslist);
}

function parseList(list) {
  const out = [];
  for (const o of list || []) {
    if (!o) continue;
    let rid = firstNonEmpty(o.MUSICRID, o.musicrid);
    if (rid.startsWith('MUSIC_')) rid = rid.slice(6);
    if (!rid) continue;
    const title = decode(firstNonEmpty(o.SONGNAME, o.NAME, '未知歌曲'));
    const artist = decode(firstNonEmpty(o.ARTIST, '未知歌手')).replace(/&/g, ' / ');
    const album = decode(o.ALBUM || '');
    const duration = (Number(o.DURATION) || 0) * 1000;
    const minfo = o.N_MINFO || '';
    let q128 = false, q320 = false;
    const types = [];
    const typeMap = {};
    if (minfo) {
      for (const part of minfo.split(';')) {
        const m = part.match(MINFO_RE);
        if (!m) continue;
        const bitrate = m[2];
        let type = '';
        if (bitrate === '128') { type = '128k'; q128 = true; }
        else if (bitrate === '320') { type = '320k'; q128 = true; q320 = true; }
        else if (bitrate === '2000') { type = 'flac'; q128 = true; q320 = true; }
        else if (bitrate === '4000') { type = 'flac24bit'; q128 = true; q320 = true; }
        if (type) {
          types.push({ type, size: m[4] });
          typeMap[type] = { size: m[4] };
        }
      }
    } else { q128 = true; q320 = true; }
    const lx = {
      name: title, singer: artist, source: 'kw', songmid: rid,
      albumId: decode(o.ALBUMID || ''), albumName: album,
      interval: formatDuration(duration), types, _types: typeMap, typeUrl: {},
    };
    out.push(makeSong(title, artist, album, '', duration, [makeVariant('kw', rid, q128, q320, lx)]));
  }
  return out;
}

// 酷我歌单导入（KuwoPlaylistImportApi 移植）
async function playlist(input) {
  const text = String(input || '').trim();
  let id = playlistId(text);
  const shareUrl = firstKuwoUrl(text);
  if (!id && shareUrl) {
    const page = await http.get(shareUrl, { Accept: 'text/html,application/xhtml+xml,application/json,text/plain,*/*' });
    id = playlistId(page.finalUrl || '');
    if (!id) {
      const m = String(page.body || '').match(/(?:playlistId|playlist_id|pid)["'\s:=]+(\d{3,})/i);
      if (m) id = m[1];
    }
  }
  if (!id) throw new Error('无法识别酷我歌单链接，请重新复制完整分享链接');
  const songs = [];
  const seen = new Set();
  let name = '酷我歌单';
  let page = 1;
  let total = Number.MAX_SAFE_INTEGER;
  while (songs.length < total && page <= 60) {
    const url = 'https://m.kuwo.cn/newh5app/wapi/api/www/playlist/playListInfo?pid='
      + encodeURIComponent(id) + '&pn=' + page + '&rn=100';
    const r = await http.get(url, {
      'User-Agent': 'Mozilla/5.0 (iPhone; CPU iPhone OS 16_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148 Safari/604.1',
      Referer: 'https://m.kuwo.cn/newh5app/playlist_detail/' + id,
      Accept: 'application/json,text/plain,*/*',
    });
    if (r.code < 200 || r.code >= 300) throw new Error('酷我歌单 HTTP ' + r.code);
    const root = JSON.parse(r.body);
    const data = root.data;
    if (!data) break;
    if (page === 1) name = firstNonEmpty(data.name, data.playlistName, name);
    const list = data.musicList;
    if (!list || !list.length) break;
    total = Math.max(list.length, Number(data.total) || (songs.length + list.length));
    for (const o of list) {
      const song = parseImportSong(o);
      if (song && !seen.has(song.sourceId + '|' + song.title + '|' + song.artist)) {
        seen.add(song.sourceId + '|' + song.title + '|' + song.artist);
        songs.push(song);
      }
    }
    if (list.length < 100) break;
    page++;
  }
  if (!songs.length) throw new Error('酷我歌单没有返回可导入歌曲');
  return { id: 'kw:' + id, name, source: 'kw', songs };
}

function parseImportSong(o) {
  if (!o) return null;
  let rid = firstNonEmpty(o.musicrid, o.MUSICRID, o.rid, o.id);
  if (rid.startsWith('MUSIC_')) rid = rid.slice(6);
  if (!rid) return null;
  const title = decode(firstNonEmpty(o.name, o.songName, o.SONGNAME, '未知歌曲'));
  const artist = decode(firstNonEmpty(o.artist, o.ARTIST, '未知歌手')).replace(/&/g, ' / ');
  const album = decode(firstNonEmpty(o.album, o.albumName, o.ALBUM, ''));
  const raw = Number(firstNonEmpty(o.duration, o.DURATION, '0')) || 0;
  const duration = raw > 100000 ? raw : raw * 1000;
  const cover = firstNonEmpty(o.pic, o.albumpic, o.hts_MVPIC, '');
  const lx = { name: title, singer: artist, source: 'kw', songmid: rid, albumName: album, interval: formatDuration(duration), typeUrl: {} };
  return makeSong(title, artist, album, cover, duration, [makeVariant('kw', rid, true, true, lx)]);
}

function playlistId(raw) {
  const text = String(raw || '').trim();
  if (/^\d{3,}$/.test(text)) return text;
  const m = text.match(/(?:playlist_detail\/|playlist\/|pid=)(\d{3,})/i);
  return m ? m[1] : '';
}

function firstKuwoUrl(raw) {
  const text = String(raw || '').trim();
  const m = text.match(/https?:\/\/(?:[a-z0-9-]+\.)*kuwo\.cn\/\S+/i);
  if (!m) return (text.startsWith('http') && text.toLowerCase().includes('kuwo.cn')) ? text : '';
  let url = m[0];
  while (url && ',.;!?)）】》〉，。；！'.includes(url[url.length - 1])) url = url.slice(0, -1);
  return url;
}

module.exports = { search, playlist };
