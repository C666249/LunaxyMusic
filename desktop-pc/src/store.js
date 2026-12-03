// 本地数据存储（歌单/收藏/设置）+ 歌单导入
'use strict';
const fs = require('fs');
const path = require('path');
const { randomUUID } = require('node:crypto');
const models = require('./models');
const { uniqueRecordings, mergeRecordings } = require('./playlist-songs');
const netease = require('./catalog/netease');
const qq = require('./catalog/qq');
const kuwo = require('./catalog/kuwo');
const kugou = require('./catalog/kugou');
const MAX_PLAYLIST_BYTES = 32 * 1024 * 1024;

class Store {
  constructor(appDir) {
    this.dir = appDir;
    this.file = path.join(appDir, 'library.json');
    this.data = { playlists: [], favorites: [], settings: { quality: '128k' } };
    try {
      const raw = JSON.parse(fs.readFileSync(this.file, 'utf-8'));
      this.data = { ...this.data, ...raw };
      // 重建 Song 对象
      this.data.playlists = (this.data.playlists || []).map(p => ({
        id: p.id, name: p.name, source: p.source || '', addedAt: p.addedAt || Date.now(),
        songs: (p.songs || []).map(models.songFromJson).filter(Boolean),
      }));
      this.data.favorites = (this.data.favorites || []).map(models.songFromJson).filter(Boolean);
    } catch {}
  }
  save() {
    try {
      fs.mkdirSync(this.dir, { recursive: true });
      fs.writeFileSync(this.file, JSON.stringify(this.data, null, 1));
    } catch {}
  }

  listPlaylists() {
    return this.data.playlists.map(p => ({
      id: p.id, name: p.name, source: p.source, count: p.songs.length, addedAt: p.addedAt,
      coverUrl: p.songs[0]?.coverUrl || '',
      coverUrls: p.songs.slice(0, 3).map(song => song.coverUrl || ''),
    }));
  }

  getPlaylist(id) {
    const p = this.data.playlists.find(x => x.id === id);
    return p ? { id: p.id, name: p.name, source: p.source, songs: p.songs.map(models.songToJson) } : null;
  }

  writePlaylists(playlists) {
    const data = { ...this.data, playlists };
    const temporary = this.file + '.' + randomUUID() + '.tmp';
    fs.mkdirSync(this.dir, { recursive: true });
    try {
      fs.writeFileSync(temporary, JSON.stringify(data, null, 1), { flag: 'wx' });
      fs.renameSync(temporary, this.file);
    } finally { try { fs.unlinkSync(temporary); } catch {} }
    this.data = data;
  }

  createPlaylist(name, input) {
    const title = typeof name === 'string' ? name.trim() : '';
    if (!title || title.length > 80) throw new Error('请输入 1 至 80 字的歌单名称');
    if (!Array.isArray(input)) throw new Error('歌单歌曲格式有误');
    const songs = uniqueRecordings(input.filter(song => song && typeof song.title === 'string')
      .map(models.songFromJson).filter(song => song.title && song.variants.length));
    const id = 'local:' + randomUUID();
    this.writePlaylists([...this.data.playlists, { id, name: title, source: 'lunaxy', addedAt: Date.now(), songs }]);
    return { id, name: title, count: songs.length };
  }

  appendPlaylistSong(id, input) {
    const playlist = this.data.playlists.find(p => p.id === id);
    if (!playlist) throw new Error('歌单不存在');
    const song = models.songFromJson(input);
    if (!song?.title || !song.variants.length) throw new Error('歌曲信息不完整');
    const songs = uniqueRecordings([...playlist.songs, song]);
    this.writePlaylists(this.data.playlists.map(p => p === playlist ? { ...p, songs } : p));
    return { id, name: playlist.name, count: songs.length, added: songs.length > playlist.songs.length };
  }

  mergePlaylists(name, ids) {
    if (!Array.isArray(ids) || ids.length !== 2 || ids[0] === ids[1]) throw new Error('请选择两个不同的歌单');
    const selected = ids.map(id => this.data.playlists.find(p => p.id === id));
    if (selected.some(p => !p)) throw new Error('所选歌单已不存在');
    return this.createPlaylist(name, mergeRecordings(selected.flatMap(p => p.songs)));
  }

  addPlaylist(pl) {
    const existing = this.data.playlists.find(x => x.id === pl.id);
    if (existing) {
      existing.name = pl.name;
      existing.songs = pl.songs;
    } else {
      this.data.playlists.push({ id: pl.id, name: pl.name, source: pl.source, addedAt: Date.now(), songs: pl.songs });
    }
    this.save();
  }

  removePlaylist(id) {
    this.data.playlists = this.data.playlists.filter(x => x.id !== id);
    this.save();
  }

  // 导入：自动识别平台链接 / ID / .lunaxyplaylist
  async importFromInput(input) {
    const text = String(input || '').trim();
    if (!text) throw new Error('请输入歌单链接或 ID');
    // Lunaxy 歌单文件（JSON）
    if (text.startsWith('{')) return this.importBundleText(text);
    if (/\.(?:lunaxyplaylist(?:\.json)?|json)$/i.test(text) && !/^https?:\/\//i.test(text)) {
      throw new Error('请选择「导入文件」，或将原始歌单文件拖到这里');
    }
    const lower = text.toLowerCase();
    // 平台判定
    const isKuwo = lower.includes('kuwo.cn');
    const isKugou = lower.includes('kugou.com');
    const isQQ = lower.includes('y.qq.com') || lower.includes('qq.com') || /(?:disstid|playlist\/)\d+/i.test(text);
    const isWy = lower.includes('163.com') || lower.includes('music.163') || lower.includes('netease');

    const attempts = [];
    if (isKuwo) attempts.push(['kuwo', () => kuwo.playlist(text)]);
    if (isKugou) attempts.push(['kugou', () => kugou.playlist(text)]);
    if (isQQ) attempts.push(['qq', () => qq.playlist(text)]);
    if (isWy) attempts.push(['wy', () => netease.playlist(text)]);
    if (!attempts.length) {
      // 纯数字 ID：按 wy → tx → kw → kg 依次尝试
      if (/^\d+$/.test(text)) {
        attempts.push(['wy', () => netease.playlist(text)]);
        attempts.push(['tx', () => qq.playlist(text)]);
        attempts.push(['kw', () => kuwo.playlist(text)]);
        attempts.push(['kg', () => kugou.playlist(text)]);
      } else {
        throw new Error('无法识别歌单来源，请粘贴网易云/QQ/酷我/酷狗的分享链接或歌单 ID');
      }
    }
    const errors = [];
    for (const [name, fn] of attempts) {
      try {
        const pl = await fn();
        this.addPlaylist(pl);
        return { id: pl.id, name: pl.name, source: pl.source, count: pl.songs.length };
      } catch (e) { errors.push(name + ': ' + e.message); }
    }
    throw new Error('歌单导入失败：' + errors.join('; '));
  }

  async importPlaylistFile(filename) {
    const file = await fs.promises.open(filename, 'r');
    try {
      const stat = await file.stat();
      if (!stat.isFile()) throw new Error('请选择一个歌单文件');
      if (stat.size > MAX_PLAYLIST_BYTES) throw new Error('歌单文件超过 32 MB');
      return this.importBundleText(await file.readFile('utf8'));
    } finally { await file.close(); }
  }

  importBundleText(text) {
    if (typeof text !== 'string' || !text.trim()) throw new Error('歌单文件是空的');
    if (Buffer.byteLength(text) > MAX_PLAYLIST_BYTES) throw new Error('歌单文件超过 32 MB');
    let root;
    try { root = JSON.parse(text.trim()); } catch { throw new Error('歌单文件不是有效的 JSON'); }
    if (root?.format !== 'lunaxy-playlist') throw new Error('不是 Lunaxy 歌单文件');
    if (root.version !== 1) throw new Error('歌单文件版本暂不支持');
    if (!Array.isArray(root.songs)) throw new Error('歌单文件缺少歌曲列表');
    const name = String(root.name || 'Lunaxy 歌单').trim() || 'Lunaxy 歌单';
    let songs;
    try {
      songs = root.songs.filter(s => s && typeof s.title === 'string').map(models.songFromJson)
        .map(s => models.makeSong(s.title, s.artist, s.album, s.coverUrl, s.durationMs,
          s.variants.filter(v => v.source !== 'local')));
    } catch { throw new Error('歌单文件的歌曲信息格式有误'); }
    const id = 'local:' + randomUUID();
    this.writePlaylists([...this.data.playlists, { id, name, source: 'lunaxy', addedAt: Date.now(), songs }]);
    return { id, name, source: 'lunaxy', count: songs.length };
  }

  exportPlaylist(id) {
    const p = this.data.playlists.find(x => x.id === id);
    if (!p) throw new Error('歌单不存在');
    return {
      format: 'lunaxy-playlist', version: 1, name: p.name, source: p.source,
      exportedAt: Date.now(),
      songs: p.songs.map(models.songToJson),
    };
  }

  // 收藏
  listFavorites() { return this.data.favorites.map(models.songToJson); }
  toggleFavorite(songJson) {
    const song = models.songFromJson(songJson);
    const key = models.songKey(song);
    const idx = this.data.favorites.findIndex(s => models.songKey(s) === key);
    if (idx >= 0) this.data.favorites.splice(idx, 1);
    else this.data.favorites.push(song);
    this.save();
    return idx < 0;
  }
  isFavorite(songJson) {
    const song = models.songFromJson(songJson);
    const key = models.songKey(song);
    return this.data.favorites.some(s => models.songKey(s) === key);
  }

  get quality() { return this.data.settings.quality || '128k'; }
  set quality(q) { this.data.settings.quality = q === '320k' ? '320k' : '128k'; this.save(); }
}

module.exports = { Store };
