// Electron 主进程：窗口 + IPC（矩阵播放链 / 搜索 / 歌单 / 歌词 / 矩阵状态）
'use strict';
const { app, BrowserWindow, ipcMain, shell, nativeImage, dialog, screen } = require('electron');
const { applyRoundedWindow, createWindowDrag } = require('./src/window-shape');
const path = require('path');
const fs = require('fs');
const { findUpdate, downloadUpdate, verifiedFile, cleanupInstalledUpdates } = require('./src/updates');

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
let dragWindow;
let hub = null;
let store = null;

const urlCache = new Map();
const playbackReports = new Map();
let playbackId = 0;
let pendingUpdate = null;
let downloadedUpdate = null;
let checkJob = null;
let downloadJob = null;
const packageType = process.env.PORTABLE_EXECUTABLE_FILE ? 'portable' : 'installer';
// Preserve the redirect response so the updater can validate each GitHub destination.
const updateFetch = globalThis.fetch;

function describeUpdateError(error) {
  if (['EPERM', 'EACCES', 'EROFS', 'ENOTDIR'].includes(error.code)) return '无法访问应用的更新缓存，请检查应用数据目录的权限';
  if (error.code === 'ENOSPC') return '应用数据所在磁盘空间不足，无法下载更新';
  return error.message === 'fetch failed' || error.name === 'AbortError' || error.name === 'TimeoutError'
    ? '连接 GitHub 更新服务超时或失败，请稍后重试' : error.message;
}

function setupUpdateHandlers() {
  ipcMain.handle('updates:info', () => ({ version: app.getVersion(), type: packageType }));
  ipcMain.handle('updates:check', () => {
    if (downloadJob) return { error: '正在下载新版' };
    checkJob ??= findUpdate(updateFetch, app.getVersion(), packageType).then((update) => {
      pendingUpdate = update;
      if (!update) return { upToDate: true, version: app.getVersion() };
      return { version: update.version, type: update.type, size: update.size };
    }).catch((error) => ({ error: describeUpdateError(error) })).finally(() => { checkJob = null; });
    return checkJob;
  });
  ipcMain.handle('updates:download', (event) => {
    if (downloadJob) return downloadJob;
    if (!pendingUpdate || checkJob) return { error: '请先检查更新' };
    const update = pendingUpdate;
    downloadJob = (async () => {
      let lastReport = 0;
      const file = await downloadUpdate(updateFetch, update, app.getPath('userData'), (received) => {
        const now = Date.now();
        if (received !== update.size && now - lastReport < 120) return;
        lastReport = now;
        if (!event.sender.isDestroyed()) event.sender.send('updates:progress', { received, total: update.size });
      });
      downloadedUpdate = { update, file };
      return { name: update.name, type: update.type, version: update.version };
    })().catch((error) => ({ error: describeUpdateError(error) })).finally(() => { downloadJob = null; });
    return downloadJob;
  });
  ipcMain.handle('updates:open', async () => {
    const entry = downloadedUpdate;
    if (!entry) return { error: '请先下载新版' };
    try {
      if (!await verifiedFile(entry.file, entry.update)) return { error: '下载文件内容已改变，请重新下载' };
      const error = await shell.openPath(entry.file);
      return error ? { error: '无法打开更新文件' } : {};
    } catch (error) { return { error: describeUpdateError(error) }; }
  });
}

function appDataDir() {
  const dir = path.join(app.getPath('userData'), 'data');
  fs.mkdirSync(dir, { recursive: true });
  return dir;
}

async function resolveForSong(songJson, quality, excludedRoutes) {
  const { songFromJson, songToJson, recordingKey } = require('./src/models');
  const song = songFromJson(songJson);
  if (!song) throw new Error('缺少可识别的歌曲来源');
  const cacheKey = JSON.stringify([recordingKey(song), quality]);
  const cached = urlCache.get(cacheKey);
  if (cached && Date.now() - cached.t < 10 * 60 * 1000 &&
      playbackReports.has(cached.result.playbackId) && !excludedRoutes.includes(cached.result.route)) {
    return { ...cached.result, cached: true };
  }
  const trace = { lines: [] };
  trace.add = function (tag, msg, route) { this.lines.push({ tag, msg, route, t: Date.now() }); };
  // 低并发跨目录身份补充
  let enriched = song;
  try { enriched = await require('./src/search').enrichIfNeeded(song, trace); } catch {}
  const candidate = await hub.resolveMatrix(enriched, quality, new Set(excludedRoutes || []), trace);
  const result = {
    playbackId: ++playbackId,
    url: candidate.url,
    route: candidate.route,
    providerId: candidate.providerId,
    providerLabel: candidate.providerLabel,
    trace: trace.lines,
    songJson: songToJson(enriched),
    quality,
  };
  urlCache.set(cacheKey, { result, t: Date.now() });
  playbackReports.set(result.playbackId, { candidate, song: enriched, cacheKey });
  if (urlCache.size > 60) urlCache.delete(urlCache.keys().next().value);
  if (playbackReports.size > 120) playbackReports.delete(playbackReports.keys().next().value);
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
  applyRoundedWindow(win);
  dragWindow = createWindowDrag(win, () => screen.getCursorScreenPoint());
  win.on('blur', () => dragWindow?.('end'));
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
  setupUpdateHandlers();
  if (process.platform === 'win32' && app.isPackaged && packageType === 'installer') {
    cleanupInstalledUpdates(app.getPath('userData'), app.getVersion())
      .catch(error => console.warn('[update-cache]', error.message));
  }
  const dir = appDataDir();
  hub = new (require('./src/matrix').AudioProviderHub)(dir);
  store = new (require('./src/store').Store)(dir);

  ipcMain.handle('search', async (_e, query, limit, catalog) => {
    const catalogs = ['wy', 'tx', 'kg', 'kw'].includes(catalog) ? [catalog] : undefined;
    const r = await require('./src/search').searchAll(query, limit || 30, catalogs);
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
  ipcMain.handle('markPlayback', (_e, id, ok, reason, latencyMs) => {
    const report = playbackReports.get(id);
    if (!report) return;
    if (ok) {
      hub.markPlaybackSuccess(report.candidate, report.song, latencyMs || 1);
      return;
    }
    if (urlCache.get(report.cacheKey)?.result.playbackId === id) urlCache.delete(report.cacheKey);
    hub.markPlaybackFailure(report.candidate, report.song, reason || 'playback failed');
  });

  ipcMain.handle('playlists:list', () => store.listPlaylists());
  ipcMain.handle('playlists:get', (_e, id) => store.getPlaylist(id));
  ipcMain.handle('playlists:create', (_e, name, songs) => store.createPlaylist(name, songs));
  ipcMain.handle('playlists:append', (_e, id, song) => store.appendPlaylistSong(id, song));
  ipcMain.handle('playlists:merge', (_e, name, ids) => store.mergePlaylists(name, ids));
  ipcMain.handle('playlists:import', async (_e, input) => { try { return { ok: true, ...(await store.importFromInput(input)) }; } catch (e) { return { ok: false, error: e.message }; } });
  ipcMain.handle('playlists:import-file', async () => {
    try {
      const selection = await dialog.showOpenDialog(win, {
        title: '导入 Lunaxy 歌单文件', properties: ['openFile'],
        filters: [{ name: 'Lunaxy 歌单', extensions: ['lunaxyplaylist', 'json'] }],
      });
      if (selection.canceled || !selection.filePaths[0]) return { canceled: true };
      return { ok: true, ...(await store.importPlaylistFile(selection.filePaths[0])) };
    } catch (error) { return { ok: false, error: error.message }; }
  });
  ipcMain.handle('playlists:import-bundle', (_e, text) => {
    try { return { ok: true, ...store.importBundleText(text) }; }
    catch (error) { return { ok: false, error: error.message }; }
  });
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
      return { lrc: r.lrc || '', yrc: r.yrc || '', source: r.source || '' };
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
  ipcMain.on('window:drag', (event, phase) => {
    if (win && !win.isDestroyed() && event.sender === win.webContents) dragWindow?.(phase);
  });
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
