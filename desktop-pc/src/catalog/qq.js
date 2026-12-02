// QQ 音乐 Catalog 适配器（QQMusicApi 移植：zzc 签名 → 无签名桌面版 → legacy 三级回退）
'use strict';
const http = require('../http');
const crypto = require('crypto');
const { makeSong, makeVariant } = require('../models');

let lastSearchTotal = 0;
const APP_UA = 'QQMusic 14090508(android 12)';
const PART_1 = [23, 14, 6, 36, 16, 40, 7, 19];
const PART_2 = [16, 1, 32, 12, 19, 27, 8, 5];
const SCRAMBLE = [89, 39, 179, 150, 218, 82, 58, 252, 177, 52, 186, 123, 120, 64, 242, 133, 143, 161, 121, 179];

function headers(extra = {}) {
  return {
    Referer: 'https://y.qq.com/',
    Origin: 'https://y.qq.com',
    Accept: 'application/json,text/plain,*/*',
    'Accept-Language': 'zh-CN,zh;q=0.9,en;q=0.7',
    ...extra,
  };
}

function firstPositive(...vs) { for (const v of vs) { const n = Number(v) || 0; if (n > 0) return n; } return 0; }

function zzcSign(text) {
  const hash = crypto.createHash('sha1').update(text, 'utf-8').digest('hex');
  const p1 = PART_1.map(i => hash[i]).join('');
  const p2 = PART_2.map(i => hash[i]).join('');
  const scrambled = Buffer.alloc(SCRAMBLE.length);
  for (let i = 0; i < SCRAMBLE.length; i++) {
    scrambled[i] = SCRAMBLE[i] ^ parseInt(hash.slice(i * 2, i * 2 + 2), 16);
  }
  const b64 = scrambled.toString('base64').replace(/[/\\+=]/g, '');
  return ('zzc' + p1 + b64 + p2).toLowerCase();
}

function parseJson(raw) {
  let t = String(raw || '').trim();
  if (t.startsWith('\uFEFF')) t = t.slice(1).trim();
  if (t.startsWith('{')) return JSON.parse(t);
  const m = t.match(/^[A-Za-z_$][A-Za-z0-9_$.]*\s*\((.*)\)\s*;?\s*$/s);
  if (m && m[1].trim().startsWith('{')) return JSON.parse(m[1].trim());
  const first = t.indexOf('{');
  const last = t.lastIndexOf('}');
  if (first >= 0 && last > first) return JSON.parse(t.slice(first, last + 1));
  throw new Error('返回不是 JSON');
}

async function search(keyword, limit) {
  lastSearchTotal = 0;
  const q = String(keyword || '').trim();
  if (!q) return [];
  const n = Math.max(1, Math.min(limit, 50));
  const errors = [];
  try { const r = await searchSignedMobile(q, n); if (r.length) return r; } catch (e) { errors.push('signed=' + e.message); }
  try { const r = await searchUnsignedDesktop(q, n); if (r.length) return r; } catch (e) { errors.push('desktop=' + e.message); }
  try { const r = await searchLegacy(q, n); if (r.length) return r; } catch (e) { errors.push('legacy=' + e.message); }
  if (errors.length) throw new Error('QQ 搜索失败：' + errors.join('; '));
  return [];
}

async function searchSignedMobile(keyword, limit) {
  const comm = {
    ct: '11', cv: '14090508', v: '14090508', tmeAppID: 'qqmusic',
    phonetype: 'EBG-AN10', deviceScore: '553.47', devicelevel: '50',
    newdevicelevel: '20', rom: 'HuaWei/EMOTION/EmotionUI_14.2.0', os_ver: '12',
    OpenUDID: '0', OpenUDID2: '0', QIMEI36: '0', udid: '0', chid: '0', aid: '0',
    oaid: '0', taid: '0', tid: '0', wid: '0', uid: '0', sid: '0',
    modeSwitch: '6', teenMode: '0', ui_mode: '2', nettype: '1020', v4ip: '',
  };
  const param = {
    search_type: 0,
    searchid: String(Math.floor(Math.random() * Number.MAX_SAFE_INTEGER)),
    query: keyword, page_num: 1, num_per_page: limit, highlight: 0, nqc_flag: 0,
    multi_zhida: 0, cat: 2, grp: 1, sin: 0, sem: 0,
  };
  const req = { module: 'music.search.SearchCgiService', method: 'DoSearchForQQMusicMobile', param };
  const raw = JSON.stringify({ comm, req });
  const sign = zzcSign(raw);
  const r = await http.postJson('https://u.y.qq.com/cgi-bin/musics.fcg?sign=' + sign, { 'User-Agent': APP_UA, Accept: 'application/json,text/plain,*/*' }, raw);
  if (r.code < 200 || r.code >= 300) throw new Error('HTTP ' + r.code);
  const root = parseJson(r.body);
  if (root.code !== 0) throw new Error('root code=' + root.code);
  const reqBody = root.req;
  if (!reqBody) throw new Error('缺少 req');
  if (reqBody.code !== 0) throw new Error(reqBody.code === 2001 ? 'QQ 风控要求登录' : 'req code=' + reqBody.code);
  const body = reqBody.data && reqBody.data.body;
  const items = body && body.item_song;
  const meta = body && body.meta;
  lastSearchTotal = firstPositive(meta && meta.sum, meta && meta.total, body && body.sum, body && body.total, reqBody.data.sum, items ? items.length : 0);
  return parseModernList(items);
}

async function searchUnsignedDesktop(keyword, limit) {
  const param = {
    num_per_page: limit, page_num: 1, query: keyword, search_type: 0,
    searchid: String(Math.floor(Math.random() * Number.MAX_SAFE_INTEGER)),
  };
  const req = { method: 'DoSearchForQQMusicDesktop', module: 'music.search.SearchCgiService', param };
  const payload = { comm: { ct: 24, cv: 0 }, 'music.search.SearchCgiService': req };
  const r = await http.postJson('https://u.y.qq.com/cgi-bin/musicu.fcg', headers(), payload);
  if (r.code < 200 || r.code >= 300) throw new Error('HTTP ' + r.code);
  const root = parseJson(r.body);
  const block = root['music.search.SearchCgiService'];
  if (block && block.code === 2001) throw new Error('QQ 风控要求登录');
  const body = block && block.data && block.data.body;
  const song = body && body.song;
  const list = song && song.list;
  lastSearchTotal = firstPositive(song && song.totalnum, song && song.total, list ? list.length : 0);
  return parseModernList(list);
}

async function searchLegacy(keyword, limit) {
  const url = 'https://c.y.qq.com/soso/fcgi-bin/client_search_cp?p=1&n=' + limit
    + '&w=' + encodeURIComponent(keyword) + '&format=json&cr=1&g_tk=5381';
  const r = await http.get(url, headers());
  if (r.code < 200 || r.code >= 300) throw new Error('HTTP ' + r.code);
  const root = parseJson(r.body);
  const list = root.data && root.data.song && root.data.song.list;
  lastSearchTotal = firstPositive(root.data && root.data.song && root.data.song.totalnum, list ? list.length : 0);
  const out = [];
  for (const o of list || []) { const s = parseLegacySong(o); if (s) out.push(s); }
  return out;
}

function singerNames(singers) {
  return (singers || []).map(s => s && s.name).filter(Boolean).join(' / ') || '未知歌手';
}

function parseModernList(list) {
  const out = [];
  for (const o of list || []) {
    if (!o) continue;
    const mid = o.mid || o.songmid || '';
    if (!mid) continue;
    const title = o.title || o.songname || o.name || '未知歌曲';
    const artist = singerNames(o.singer);
    const albumName = o.album ? o.album.name : (o.albumname || '');
    const albumMid = o.album ? o.album.mid : (o.albummid || '');
    let cover = '';
    if (albumMid) cover = 'https://y.gtimg.cn/music/photo_new/T002R500x500M000' + albumMid + '.jpg';
    else if (o.singer && o.singer[0] && o.singer[0].mid) cover = 'https://y.gtimg.cn/music/photo_new/T001R500x500M000' + o.singer[0].mid + '.jpg';
    const duration = (Number(o.interval) || 0) * 1000;
    const file = o.file;
    const known = !!file;
    const q128 = !known || (file.size_128mp3 || 0) > 0 || (file.size_96aac || 0) > 0;
    const q320 = !known || (file.size_320mp3 || 0) > 0 || (file.size_flac || 0) > 0;
    out.push(makeSong(title, artist, albumName, cover, duration, [makeVariant('tx', mid, q128, q320, o)]));
  }
  return out;
}

function parseLegacySong(o) {
  if (!o) return null;
  const mid = o.songmid || o.mid || '';
  if (!mid) return null;
  const artist = singerNames(o.singer);
  const albumMid = o.albummid || (o.album && o.album.mid) || '';
  const cover = albumMid ? 'https://y.gtimg.cn/music/photo_new/T002R500x500M000' + albumMid + '.jpg' : '';
  const title = o.songname || o.title || o.name || '未知歌曲';
  const albumName = o.albumname || (o.album && o.album.name) || '';
  const file = o.file;
  const known = !!file;
  const q128 = !known || (file.size_128mp3 || 0) > 0 || (file.size_96aac || 0) > 0;
  const q320 = !known || (file.size_320mp3 || 0) > 0 || (file.size_flac || 0) > 0;
  return makeSong(title, artist, albumName, cover, (Number(o.interval) || 0) * 1000, [makeVariant('tx', mid, q128, q320, o)]);
}

// QQ 歌单导入：legacy → modern
async function playlist(input) {
  const text = String(input || '').trim();
  let id = null;
  if (/^\d{5,}$/.test(text)) id = text;
  if (!id) { const m = text.match(/(?:id|disstid)=([0-9]+)/i); if (m) id = m[1]; }
  if (!id) { const m = text.match(/\/playlist\/([0-9]+)/); if (m) id = m[1]; }
  if (!id && text.startsWith('http')) {
    const r = await http.get(text, headers());
    const u = r.finalUrl || '';
    const m = u.match(/(?:id|disstid)=([0-9]+)/i) || u.match(/\/playlist\/([0-9]+)/);
    if (m) id = m[1];
  }
  if (!id) throw new Error('没有识别到 QQ 音乐歌单 ID');
  try { return await playlistLegacy(id); } catch (oldError) {
    try { return await playlistModern(id); }
    catch (e) { throw new Error('QQ 歌单读取失败：legacy=' + oldError.message + '; modern=' + e.message); }
  }
}

async function playlistLegacy(id) {
  const url = 'https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg'
    + '?type=1&json=1&utf8=1&onlysong=0&new_format=1&disstid=' + encodeURIComponent(id)
    + '&loginUin=0&hostUin=0&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0';
  const r = await http.get(url, headers());
  if (r.code < 200 || r.code >= 300) throw new Error('HTTP ' + r.code);
  const root = parseJson(r.body);
  if (root.code !== 0 || root.subcode !== 0) throw new Error('code=' + root.code);
  const p = (root.cdlist || [])[0];
  if (!p) throw new Error('缺少歌单数据');
  const songs = [];
  for (const o of p.songlist || []) { const s = parseLegacySong(o); if (s) songs.push(s); }
  return { id: 'tx:' + id, name: p.dissname || 'QQ 音乐歌单', source: 'tx', songs };
}

async function playlistModern(id) {
  const payload = {
    comm: { cv: 4747474, ct: 24, format: 'json', inCharset: 'utf-8', outCharset: 'utf-8', platform: 'yqq.json', needNewCode: 1, uin: 0 },
    req_1: {
      module: 'music.srfDissInfo.aiDissInfo', method: 'uniform_get_Dissinfo',
      param: { disstid: Number(id), userinfo: 1, tag: 1, orderlist: 1, song_begin: 0, song_num: 100000, onlysonglist: 0, enc_host_uin: '' },
    },
  };
  const r = await http.postJson('https://u.y.qq.com/cgi-bin/musicu.fcg',
    headers({ Referer: 'https://y.qq.com/n/yqq/playsquare/' + id + '.html' }), payload);
  if (r.code < 200 || r.code >= 300) throw new Error('HTTP ' + r.code);
  const root = parseJson(r.body);
  const block = root.req_1;
  if (root.code !== 0 || !block || block.code !== 0) throw new Error('接口返回失败');
  const data = block.data;
  const songs = parseModernList(data && data.songlist);
  const title = (data && data.dirinfo && data.dirinfo.title) || 'QQ 音乐歌单';
  return { id: 'tx:' + id, name: title, source: 'tx', songs };
}

// ---------- 歌词（与播放链无关，独立旁路） ----------
function decodeMaybe(text) {
  const s = String(text || '');
  if (!s) return '';
  if (/^[A-Za-z0-9+/=\r\n]+$/.test(s) && s.length > 40) {
    try { return Buffer.from(s, 'base64').toString('utf8'); } catch { return s; }
  }
  return s;
}

function parseLyricJson(raw) {
  const t = String(raw || '').trim();
  if (t.startsWith('{')) return JSON.parse(t);
  const m = t.match(/^[^(]*\(([\s\S]*)\)\s*;?\s*$/);
  return JSON.parse(m ? m[1] : t);
}

async function lyricLegacy(mid) {
  const url = 'https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=' + encodeURIComponent(mid)
    + '&format=json&nobase64=1&g_tk=5381&loginUin=0&hostUin=0&platform=yqq&needNewCode=0';
  const r = await http.get(url, headers({ Referer: 'https://y.qq.com/portal/player.html' }));
  if (r.code < 200 || r.code >= 300) throw new Error('HTTP ' + r.code);
  const root = parseLyricJson(r.body);
  const lrc = decodeMaybe(root.lyric);
  if (!lrc) throw new Error('无歌词内容');
  return { lrc, trans: decodeMaybe(root.trans) };
}

async function lyricModern(mid) {
  const payload = {
    comm: { ct: 24, cv: 0, format: 'json' },
    req: {
      module: 'music.musichallSong.PlayLyricInfo', method: 'GetPlayLyricInfo',
      param: { songMID: mid, songID: 0, format: 6 },
    },
  };
  const r = await http.postJson('https://u.y.qq.com/cgi-bin/musicu.fcg', headers({ Referer: 'https://y.qq.com/portal/player.html' }), payload);
  if (r.code < 200 || r.code >= 300) throw new Error('HTTP ' + r.code);
  const root = parseJson(r.body);
  const d = root.req && root.req.data;
  if (!d) throw new Error('缺少歌词数据');
  const lrc = decodeMaybe(d.lyric);
  if (!lrc) throw new Error('无歌词内容');
  return { lrc, trans: decodeMaybe(d.trans) };
}

async function lyricData(mid) {
  if (!mid) return { lrc: '', trans: '' };
  try { return await lyricLegacy(mid); } catch {}
  try { return await lyricModern(mid); } catch {}
  return { lrc: '', trans: '' };
}

module.exports = { search, playlist, lyricData };
