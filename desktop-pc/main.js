// Electron 主进程：窗口 + IPC（矩阵播放链 / 搜索 / 歌单 / 歌词 / 矩阵状态）
'use strict';
const { app, BrowserWindow, ipcMain, shell, nativeImage, dialog } = require('electron');
const path = require('path');
const fs = require('fs');

// 封面主色缓存：同一张封面只解一次
const coverColorCache = new Map();

app.commandLine.appendSwitch('disable-http-cache');
app.commandLine.appendSwitch('autoplay-policy', 'no-user-gesture-required');

// 音源脚本里的未捕获 Promise 拒绝（如初始化失败 throw）不能杀死应用——
// 这与安卓 WebView 行为对齐：单个 Provider 失败只由矩阵冷却，进程继续。
process.on('unhandledRejection', (err) => {
  console.error('[provider-unhandled]', err && err.message ? err.message : err);
});
process.on('uncaughtException', (err) => {
  console.error('[uncaught]', err && err.message ? err.message : err);
});

let win = null;
let hub = null;
let store = null;

const urlCache = new Map(); // songKey|quality -> {url, candidate, songJson, t}

function appDataDir() {
  const dir = path.join(app.getPath('userData'), 'data');
  fs.mkdirSync(dir, { recursive: true });
  return dir;
}

async function resolveForSong(songJson, quality, excludedRoutes, extraTrace) {
  const song = require('./src/models').songFromJson(songJson);
  const key = require('./src/models').songKey(song);
  const cacheKey = key + '|' + quality;
  const cached = urlCache.get(cacheKey);
  if (cached && Date.now() - cached.t < 10 * 60 * 1000 && !(excludedRoutes && excludedRoutes.includes(cached.candidate.route))) {
    return { url: cached.candidate.url, route: cached.candidate.route, providerId: cached.candidate.providerId, providerLabel: cached.candidate.providerLabel, trace: cached.trace, cached: true };
  }
  const trace = { lines: [] };
  trace.add = function (tag, msg, route) { this.lines.push({ tag, msg, route, t: Date.now() }); };
  // 低并发跨目录身份补充
  let enriched = song;
  try { enriched = await require('./src/search').enrichIfNeeded(song, trace); } catch {}
  const candidate = await hub.resolveMatrix(enriched, quality, new Set(excludedRoutes || []), trace);
  const songJsonOut = require('./src/models').songToJson(enriched);
  const result = {
    url: candidate.url,
    route: candidate.route,
    providerId: candidate.providerId,
    providerLabel: candidate.providerLabel,
    trace: trace.lines,
    songJson: songJsonOut,
    quality,
  };
  urlCache.set(cacheKey, { url: candidate.url, candidate, songJson: songJsonOut, t: Date.now(), trace: trace.lines, enriched });
  if (urlCache.size > 60) urlCache.delete(urlCache.keys().next().value);
  return result;
}

function createWindow() {
  win = new BrowserWindow({
    width: 1280,
    height: 800,
    minWidth: 980,
    minHeight: 640,
    backgroundColor: '#07070f',
    frame: false,
    titleBarStyle: 'hidden',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      webSecurity: true,
    },
  });
  win.loadFile(path.join(__dirname, 'renderer', 'index.html'));
  win.setMenuBarVisibility(false);
  if (process.env.LUNAXY_DEBUG) {
    win.webContents.on('console-message', (_e, level, message) => console.log('[renderer:' + level + ']', message));
    win.webContents.once('did-finish-load', () => {
      setTimeout(async () => {
        try {
          await win.webContents.executeJavaScript('window.__autoTest ? window.__autoTest() : "no-hook"');
          console.log('[debug] autotest triggered');
        } catch (e) { console.log('[debug] autotest fail', e.message); }
        setTimeout(async () => {
          try {
            const st = await win.webContents.executeJavaScript(`JSON.stringify((() => ({
              results: document.querySelectorAll('#results .song-row').length,
              pbTitle: document.getElementById('pb-title').textContent,
              pbArtist: document.getElementById('pb-artist').textContent,
              route: document.getElementById('pb-route').textContent,
              flow: [...document.querySelectorAll('.sf-node')].map(n => n.className.replace('sf-node', '').trim() || '-').join(','),
              paused: document.getElementById('audio').paused,
              currentTime: Math.round(document.getElementById('audio').currentTime * 10) / 10,
              duration: Math.round((document.getElementById('audio').duration || 0) * 10) / 10,
              src: (document.getElementById('audio').src || '').slice(0, 60),
              matrixBadge: document.getElementById('tb-matrix').textContent,
            }))())`);
            console.log('[debug:state]', st);
          } catch (e) { console.log('[debug] state fail', e.message); }
          setTimeout(() => process.exit(0), 800);
        }, 45000);
      }, 2000);
    });
  }
}

app.whenReady().then(() => {
  const dir = appDataDir();
  hub = new (require('./src/matrix').AudioProviderHub)(dir);
  store = new (require('./src/store').Store)(dir);

  ipcMain.handle('search', async (_e, query, limit) => {
    const r = await require('./src/search').searchAll(query, limit || 30);
    return { songs: r.songs.map(require('./src/models').songToJson), errors: r.errors, matrix: hub.compactStatus() };
  });

  ipcMain.handle('resolve', async (_e, songJson, quality, excludedRoutes) => {
    try {
      const r = await resolveForSong(songJson, quality || store.quality, excludedRoutes || []);
      return { ok: true, ...r };
    } catch (e) {
      return { ok: false, error: e.message, trace: e.trace || [] };
    }
  });
  ipcMain.handle('markPlayback', (_e, songJson, quality, ok, reason, latencyMs) => {
    try {
      const song = require('./src/models').songFromJson(songJson);
      const cached = urlCache.get(require('./src/models').songKey(song) + '|' + quality);
      if (!cached) return;
      const candidate = {
        url: cached.url, quality,
        providerId: cached.candidate.providerId, providerLabel: cached.candidate.providerLabel,
        variant: song.variants.find(v => v.source === cached.candidate.variant.source) || song.variants[0],
        route: cached.candidate.route,
      };
      if (ok) hub.markPlaybackSuccess(candidate, cached.enriched || song, latencyMs || 1);
      else hub.markPlaybackFailure(candidate, cached.enriched || song, reason || 'playback failed');
    } catch {}
  });

  ipcMain.handle('playlists:list', () => store.listPlaylists());
  ipcMain.handle('playlists:get', (_e, id) => store.getPlaylist(id));
  ipcMain.handle('playlists:import', async (_e, input) => { try { return { ok: true, ...(await store.importFromInput(input)) }; } catch (e) { return { ok: false, error: e.message }; } });
  ipcMain.handle('playlists:remove', (_e, id) => { store.removePlaylist(id); return true; });
  ipcMain.handle('playlists:export', (_e, id) => store.exportPlaylist(id));

  ipcMain.handle('favorites:list', () => store.listFavorites());
  ipcMain.handle('favorites:toggle', (_e, song) => store.toggleFavorite(song));
  ipcMain.handle('favorites:is', (_e, song) => store.isFavorite(song));

  ipcMain.handle('settings:get', () => ({ quality: store.quality }));
  ipcMain.handle('settings:set', (_e, s) => { if (s.quality) store.quality = s.quality; return { quality: store.quality }; });

  ipcMain.handle('matrix:status', () => ({ compact: hub.compactStatus(), providers: hub.statusData() }));
  ipcMain.handle('matrix:resetLearning', () => { hub.health.data.routes = {}; hub.health.save(); return true; });

  ipcMain.handle('lyrics', async (_e, songJson) => {
    try {
      const song = require('./src/models').songFromJson(songJson);
      if (!song) return { lrc: '', yrc: '' };
      const r = await require('./src/catalog/lyrics').resolveSongLyrics(song);
      return { lrc: r.lrc || '', yrc: r.trans || '', source: r.source || '' };
    } catch {
      return { lrc: '', yrc: '' };
    }
  });

  // 自定义壁纸：选图 → 缩放到 2560 宽内 → 逐级降质到 ~1.5MB，回 data URL
  // （渲染进程 CSP 只放行 https/http/data，data URL 最省事且不落盘）
  ipcMain.handle('wallpaper:pick', async () => {
    const r = await dialog.showOpenDialog(win, {
      title: '选择壁纸图片',
      properties: ['openFile'],
      filters: [{ name: '图片', extensions: ['jpg', 'jpeg', 'png', 'webp', 'bmp', 'avif'] }],
    });
    if (!r || r.canceled || !r.filePaths || !r.filePaths[0]) return null;
    const file = r.filePaths[0];
    try {
      const img = nativeImage.createFromPath(file);
      if (img.isEmpty()) return { ok: false, error: '这张图读不出来，换一张试试' };
      const size = img.getSize();
      const scaled = size.width > 2560 ? img.resize({ width: 2560 }) : img;
      let quality = 88;
      let buf = scaled.toJPEG(quality);
      while (buf.length > 1000 * 1024 && quality > 58) {
        quality -= 6;
        buf = scaled.toJPEG(quality);
      }
      const small = scaled.getSize();
      return {
        ok: true,
        dataUrl: 'data:image/jpeg;base64,' + buf.toString('base64'),
        name: path.basename(file),
        width: small.width,
        height: small.height,
        bytes: buf.length,
      };
    } catch (e) {
      return { ok: false, error: e.message };
    }
  });

  ipcMain.handle('window:minimize', () => win.minimize());
  ipcMain.handle('window:maximize', () => (win.isMaximized() ? win.unmaximize() : win.maximize()));
  ipcMain.handle('window:close', () => win.close());
  ipcMain.handle('shell:openExternal', (_e, url) => shell.openExternal(url));

  // 封面主色：主进程下载 + nativeImage 解码，绕开渲染进程的跨域画布限制
  ipcMain.handle('coverColor', async (_e, url) => {
    try {
      if (!url || !/^https?:/i.test(url)) return null;
      const cached = coverColorCache.get(url);
      if (cached !== undefined) return cached;
      const res = await fetch(url, { headers: { 'User-Agent': 'Mozilla/5.0' }, signal: AbortSignal.timeout(8000) });
      if (!res.ok) { coverColorCache.set(url, null); return null; }
      const buf = Buffer.from(await res.arrayBuffer());
      const img = nativeImage.createFromBuffer(buf);
      if (img.isEmpty()) { coverColorCache.set(url, null); return null; }
      const small = img.resize({ width: 24, height: 24 });
      const { width, height } = small.getSize();
      const bmp = small.toBitmap();   // BGRA
      const buckets = new Map();
      for (let i = 0; i < width * height; i++) {
        const b = bmp[i * 4], g = bmp[i * 4 + 1], r = bmp[i * 4 + 2];
        const max = Math.max(r, g, b), min = Math.min(r, g, b);
        const l = (max + min) / 2 / 255;
        const s = max === min ? 0 : (max - min) / (255 - Math.abs(2 * l * 255 - 255));
        if (l < 0.1 || l > 0.95 || s < 0.1) continue;   // 跳过近黑/近白/灰
        let h = 0;
        const d = max - min;
        if (d) {
          if (max === r) h = ((g - b) / d) % 6;
          else if (max === g) h = (b - r) / d + 2;
          else h = (r - g) / d + 4;
          h = (h * 60 + 360) % 360;
        }
        const key = Math.floor(h / 30);
        const cur = buckets.get(key) || { w: 0, r: 0, g: 0, b: 0 };
        const weight = 0.25 + s;
        cur.w += weight; cur.r += r * weight; cur.g += g * weight; cur.b += b * weight;
        buckets.set(key, cur);
      }
      let best = null;
      for (const v of buckets.values()) if (!best || v.w > best.w) best = v;
      const out = best
        ? { r: Math.round(best.r / best.w), g: Math.round(best.g / best.w), b: Math.round(best.b / best.w) }
        : null;
      if (coverColorCache.size > 120) coverColorCache.clear();
      coverColorCache.set(url, out);
      return out;
    } catch { return null; }
  });

  createWindow();
  app.on('activate', () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });
});

app.on('window-all-closed', () => { if (process.platform !== 'darwin') app.quit(); });
