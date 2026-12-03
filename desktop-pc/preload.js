// Preload：安全桥接
'use strict';
const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('lunaxy', {
  updates: {
    info: () => ipcRenderer.invoke('updates:info'),
    check: () => ipcRenderer.invoke('updates:check'),
    download: () => ipcRenderer.invoke('updates:download'),
    open: () => ipcRenderer.invoke('updates:open'),
    onProgress: (callback) => {
      ipcRenderer.on('updates:progress', (_event, progress) => callback(progress));
    },
  },
  search: (q, limit, catalog) => ipcRenderer.invoke('search', q, limit, catalog),
  resolve: (song, quality, excludedRoutes) => ipcRenderer.invoke('resolve', song, quality, excludedRoutes),
  markPlayback: (id, ok, reason, latencyMs) => ipcRenderer.invoke('markPlayback', id, ok, reason, latencyMs),
  playlists: {
    list: () => ipcRenderer.invoke('playlists:list'),
    get: (id) => ipcRenderer.invoke('playlists:get', id),
    create: (name, songs) => ipcRenderer.invoke('playlists:create', name, songs),
    append: (id, song) => ipcRenderer.invoke('playlists:append', id, song),
    merge: (name, ids) => ipcRenderer.invoke('playlists:merge', name, ids),
    import: (input) => ipcRenderer.invoke('playlists:import', input),
    importFile: () => ipcRenderer.invoke('playlists:import-file'),
    importBundle: (text) => ipcRenderer.invoke('playlists:import-bundle', text),
    remove: (id) => ipcRenderer.invoke('playlists:remove', id),
    export: (id) => ipcRenderer.invoke('playlists:export', id),
  },
  favorites: {
    list: () => ipcRenderer.invoke('favorites:list'),
    toggle: (song) => ipcRenderer.invoke('favorites:toggle', song),
    is: (song) => ipcRenderer.invoke('favorites:is', song),
  },
  settings: {
    get: () => ipcRenderer.invoke('settings:get'),
    set: (s) => ipcRenderer.invoke('settings:set', s),
  },
  matrix: {
    status: () => ipcRenderer.invoke('matrix:status'),
    resetLearning: () => ipcRenderer.invoke('matrix:resetLearning'),
  },
  lyrics: (song) => ipcRenderer.invoke('lyrics', song),
  coverColor: (url) => ipcRenderer.invoke('coverColor', url),
  wallpaper: {
    pick: () => ipcRenderer.invoke('wallpaper:pick'),
  },
  window: {
    minimize: () => ipcRenderer.invoke('window:minimize'),
    maximize: () => ipcRenderer.invoke('window:maximize'),
    drag: phase => ipcRenderer.send('window:drag', phase),
    close: () => ipcRenderer.invoke('window:close'),
  },
});
