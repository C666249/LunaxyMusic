// Lunaxy PC 渲染端 v1.1
// 结构：播放链路状态机（右上角步骤） + 果冻 Tab 导航 + 玻璃胶囊播放条 + 沉浸星河详情页
import { parseLyrics, lyricIndex } from './lyrics.mjs';
import { insertNext, moveQueueItem, removeQueueItem } from './player-model.mjs';
import { bindPlayerProgress } from './player-progress.mjs';
import { bindPlayerPanels } from './player-panels.mjs';
import { bindQueuePanel } from './queue-panel.mjs';
import { bindSettingsPages } from './settings-pages.mjs';
import { bindGlassPreferences } from './glass-preferences.mjs';
import { bindUpdateSettings } from './update-settings.mjs';
import { coverArt } from './cover-art.mjs';
import { bindCoverStack } from './cover-stack.mjs';
import { bindLibraryPanel, drawnCheck } from './library-panel.mjs';
import { revealRows } from './row-reveal.mjs';

const $ = (sel) => document.querySelector(sel);
const $$ = (sel) => [...document.querySelectorAll(sel)];
const api = window.lunaxy;
const motionPreference = matchMedia('(prefers-reduced-motion: reduce)');

const fmtTime = (s) => {
  s = Math.max(0, Math.floor(s || 0));
  return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0');
};

const state = {
  queue: [],
  index: -1,
  nextOverride: null,
  playing: false,
  quality: '128k',
  currentResult: null,
  resolveSeq: 0,
  playback: null,
  lyrics: null,
  mode: 'all',           // all | one | shuffle
  detailOpen: false,
  favorites: new Set(),
};

const audio = $('#audio');
const galaxy = () => window.__galaxy || {
  setPlaying() {}, setMode() {}, orbitBy() {}, zoom() {}, setPreset() {}, setTheme() {},
  setParams() {}, getParams() { return {}; },
};

// ---------- 外观：背景星河预设 + 跟随封面配色 ----------
const AKEY = 'lunaxy.appearance.v1';
const appearance = (() => {
  try { return Object.assign({ preset: 'spiral', follow: false }, JSON.parse(localStorage.getItem(AKEY) || '{}')); }
  catch { return { preset: 'spiral', follow: false }; }
})();
let coverColor = null;     // 当前封面主色 {r,g,b}

function saveAppearance() {
  try { localStorage.setItem(AKEY, JSON.stringify(appearance)); } catch {}
}

function applyTheme() {
  // 跟随关闭才复位默认紫色系；跟随开启但封面色还没取回来时先保持现状，等取到再上色
  if (!appearance.follow) { galaxy().setTheme(null); return; }
  if (coverColor) galaxy().setTheme(coverColor);
}

function applyAppearance() {
  galaxy().setPreset(appearance.preset);
  $('#ap-follow').setAttribute('aria-checked', String(!!appearance.follow));
  $$('.ap-preset').forEach((b) => b.classList.toggle('active', b.dataset.preset === appearance.preset));
  applyTheme();
}

// 取封面主色：主进程用 nativeImage 解码，避开渲染进程的跨域画布限制
let coverToken = 0;
async function refreshCoverColor(url) {
  const my = ++coverToken;
  if (!url || !appearance.follow || !api.coverColor) { coverColor = null; applyTheme(); return; }
  let rgb = null;
  try { rgb = await api.coverColor(url); } catch { rgb = null; }
  if (my !== coverToken) return;   // 期间已经切歌，丢弃这次结果
  coverColor = rgb;
  applyTheme();
}

$$('.ap-preset').forEach((btn) => {
  btn.onclick = () => {
    appearance.preset = btn.dataset.preset;
    saveAppearance();
    applyAppearance();
  };
});
$('#ap-follow').onclick = () => {
  appearance.follow = !appearance.follow;
  saveAppearance();
  applyAppearance();
  const cur = $('#pb-cover').getAttribute('src');
  if (appearance.follow && cur) refreshCoverColor(cur);
};

// ---------- 星河控制室：每个滑块都直接改 galaxy 的 shader uniform / 相机 ----------
const SKEY = 'lunaxy.galaxy.params.v1';
const GAL_DEFAULTS = {
  spin: 1, flow: 1, rush: 1, density: 1, bright: 1, size: 1,
  dist: 660, tilt: 0.42, cloud: 1, detailStyle: 'diffuse',
};
const STUDIO_ROWS = [
  { k: 'spin', label: '自转速度', min: 0, max: 3, step: 0.05, fmt: (v) => v.toFixed(2) + '×' },
  { k: 'flow', label: '扩散速度', min: 0, max: 3, step: 0.05, fmt: (v) => v.toFixed(2) + '×' },
  { k: 'rush', label: '迎面流速', min: 0, max: 3, step: 0.05, fmt: (v) => v.toFixed(2) + '×' },
  { k: 'density', label: '粒子密度', min: 0.15, max: 1, step: 0.01, fmt: (v) => Math.round(v * 100) + '%' },
  { k: 'bright', label: '亮度', min: 0.3, max: 2, step: 0.02, fmt: (v) => v.toFixed(2) },
  { k: 'size', label: '粒子大小', min: 0.5, max: 2, step: 0.02, fmt: (v) => v.toFixed(2) },
  { k: 'dist', label: '详情视距', min: 320, max: 1100, step: 10, fmt: (v) => v.toFixed(0) },
  { k: 'tilt', label: '视线倾角', min: 0, max: 1.2, step: 0.01, fmt: (v) => v.toFixed(2) },
  { k: 'cloud', label: '星云浓度', min: 0, max: 2, step: 0.02, fmt: (v) => v.toFixed(2) },
  // 舞台类参数：不进 shader，直接改 DOM / 相机跟随
  { k: 'wpDim', label: '壁纸压暗', min: 0, max: 0.92, step: 0.02, set: 'stage', fmt: (v) => Math.round(v * 100) + '%' },
  { k: 'wpBlur', label: '壁纸模糊', min: 0, max: 26, step: 1, set: 'stage', fmt: (v) => v.toFixed(0) + 'px' },
  { k: 'wpParallax', label: '壁纸视差', min: 0, max: 1.6, step: 0.05, set: 'stage', fmt: (v) => v.toFixed(2) },
  { k: 'lyricSize', label: '歌词字号', min: 0.75, max: 1.5, step: 0.02, set: 'stage', fmt: (v) => Math.round(v * 100) + '%' },
];

// ---------- 舞台参数（壁纸 + 歌词空间跟随） ----------
const STAGEKEY = 'lunaxy.stage.v1';
const WPKEY = 'lunaxy.wallpaper.v1';
const STAGE_DEFAULTS = {
  wpDim: 0.52,
  wpBlur: 0,
  wpParallax: 0.35,
  lyricSize: 1,
};

let stageParams = { ...STAGE_DEFAULTS };
try { stageParams = { ...STAGE_DEFAULTS, ...(JSON.parse(localStorage.getItem(STAGEKEY) || '{}') || {}) }; } catch {}

let wallpaper = null;
try { wallpaper = JSON.parse(localStorage.getItem(WPKEY) || 'null'); } catch {}

const wpLayer = $('#wallpaper');
const wpImg = $('#wp-img');

function applyStageVars() {
  const p = stageParams;
  const root = document.documentElement.style;
  root.setProperty('--wp-dim', String(p.wpDim));
  root.setProperty('--wp-blur', p.wpBlur + 'px');
  root.setProperty('--lyric-scale', String(p.lyricSize));
}

function applyWallpaper() {
  if (wallpaper && wallpaper.dataUrl) {
    wpImg.src = wallpaper.dataUrl;
    wpLayer.classList.add('on');
  } else {
    wpImg.removeAttribute('src');
    wpLayer.classList.remove('on');
    wpLayer.style.transform = '';
  }
  paintWallpaperCard();
}

function paintWallpaperCard() {
  const thumb = $('#wp-thumb');
  const name = $('#wp-name');
  if (!thumb || !name) return;
  const on = !!(wallpaper && wallpaper.dataUrl);
  if (on) thumb.src = wallpaper.dataUrl;
  else thumb.removeAttribute('src');
  thumb.classList.toggle('empty', !on);
  name.textContent = on ? (wallpaper.name + ' · ' + Math.round((wallpaper.bytes || 0) / 1024) + ' KB') : '未设置，当前用星河原背景';
  $('#wp-clear').style.display = on ? '' : 'none';
}


let studioParams = {};
try { studioParams = JSON.parse(localStorage.getItem(SKEY) || '{}') || {}; } catch { studioParams = {}; }

const stBody = $('#st-body');
const stState = $('#st-state');
const stInputs = new Map();
const stVals = new Map();

function paintRow(row, input, v) {
  stVals.get(row.k).textContent = row.fmt(v);
  const p = ((v - row.min) / (row.max - row.min)) * 100;
  input.style.background =
    `linear-gradient(90deg, rgba(146,124,255,.9) 0%, rgba(104,198,255,.9) ${p}%, rgba(255,255,255,.13) ${p}%, rgba(255,255,255,.13) 100%)`;
}

const sceneChoice = document.createElement('label');
sceneChoice.className = 'st-scene';
sceneChoice.innerHTML = '<span>详情星河</span><select aria-label="详情星河"><option value="spiral">螺旋星河</option><option value="diffuse">弥漫星河</option></select>';
const sceneSelect = sceneChoice.querySelector('select');
sceneSelect.addEventListener('change', () => {
  studioParams.detailStyle = sceneSelect.value;
  applyDetailStyle();
  saveStudioSoon();
});
stBody.append(sceneChoice, buildWallpaperCard());

for (const row of STUDIO_ROWS) {
  const el = document.createElement('div');
  el.className = 'st-row';
  const head = document.createElement('div');
  head.className = 'st-label';
  const name = document.createElement('span');
  name.textContent = row.label;
  const val = document.createElement('span');
  val.className = 'st-val';
  head.append(name, val);
  const input = document.createElement('input');
  input.type = 'range';
  input.className = 'st-range';
  input.min = row.min; input.max = row.max; input.step = row.step;
  el.append(head, input);
  stBody.append(el);
  stInputs.set(row.k, input);
  stVals.set(row.k, val);

  input.addEventListener('input', () => {
    const v = Number(input.value);
    if (row.set === 'stage') {
      stageParams[row.k] = v;
      applyStageVars();
    } else {
      studioParams[row.k] = v;
      galaxy().setParams({ [row.k]: v });
    }
    paintRow(row, input, v);
    saveStudioSoon();
  });
}

function buildWallpaperCard() {
  const box = document.createElement('div');
  box.className = 'st-wp';
  box.innerHTML =
    '<div class="st-wp-head">背景壁纸</div>' +
      '<div class="st-wp-body">' +
      '<img class="st-wp-thumb empty" id="wp-thumb" alt="" draggable="false" />' +
      '<div class="st-wp-meta">' +
        '<div class="st-wp-name" id="wp-name">未设置</div>' +
        '<div class="st-wp-actions">' +
          '<button class="st-wp-btn" id="wp-pick">选择本地图片</button>' +
          '<button class="st-wp-btn ghost" id="wp-clear">清除</button>' +
        '</div>' +
      '</div>' +
    '</div>';
  return box;
}

$('#wp-pick').addEventListener('click', async (e) => {
  e.stopPropagation();
  if (!api.wallpaper || !api.wallpaper.pick) { toast('当前环境不支持选择壁纸'); return; }
  const btn = e.currentTarget;
  btn.disabled = true;
  btn.textContent = '读取中…';
  try {
    const r = await api.wallpaper.pick();
    if (!r) return;
    if (!r.ok) { toast(r.error || '壁纸加载失败'); return; }
    try {
      localStorage.setItem(WPKEY, JSON.stringify(r));
    } catch {
      toast('图片放不下，换一张小一点的');
      return;
    }
    wallpaper = r;
    applyWallpaper();
    toast('壁纸已更换');
  } finally {
    btn.disabled = false;
    btn.textContent = '选择本地图片';
  }
});

$('#wp-clear').addEventListener('click', (e) => {
  e.stopPropagation();
  wallpaper = null;
  try { localStorage.removeItem(WPKEY); } catch {}
  applyWallpaper();
  toast('已切回星河背景');
});

let studioSaveTimer = 0;
function saveStudioSoon() {
  clearTimeout(studioSaveTimer);
  stState.textContent = '调整中…';
  stState.classList.remove('flash');
  studioSaveTimer = setTimeout(() => {
    try {
      localStorage.setItem(SKEY, JSON.stringify(studioParams));
      localStorage.setItem(STAGEKEY, JSON.stringify(stageParams));
    } catch {}
    stState.textContent = '已保存';
    stState.classList.add('flash');
    setTimeout(() => stState.classList.remove('flash'), 1000);
  }, 320);
}

function syncStudio() {
  const gal = { ...GAL_DEFAULTS, ...studioParams };
  const stg = { ...STAGE_DEFAULTS, ...stageParams };
  galaxy().setParams(gal);
  applyDetailStyle();
  applyStageVars();
  for (const row of STUDIO_ROWS) {
    const input = stInputs.get(row.k);
    if (!input) continue;
    const v = row.set === 'stage' ? stg[row.k] : gal[row.k];
    input.value = v;
    paintRow(row, input, v);
  }
}

function applyDetailStyle() {
  const style = studioParams.detailStyle === 'spiral' ? 'spiral' : GAL_DEFAULTS.detailStyle;
  sceneSelect.value = style;
  $('#nowplaying').dataset.galaxyStyle = style;
  galaxy().setParams({ detailStyle: style });
}

$('#st-reset').onclick = (e) => {
  e.stopPropagation();
  studioParams = { ...GAL_DEFAULTS };
  stageParams = { ...STAGE_DEFAULTS };
  syncStudio();
  saveStudioSoon();
};

// ---------- 标题栏 ----------
$('#btn-min').onclick = () => api.window.minimize();
$('#btn-max').onclick = () => api.window.maximize();
$('#btn-close').onclick = () => api.window.close();

// Native caption regions consume the gesture when available. Receiving a pointer
// event here means the frameless window needs the main-process fallback.
for (const bar of [$('#titlebar'), $('.np-window-drag')]) {
  let pointer = null;
  bar.addEventListener('pointerdown', event => {
    if (!api.window.drag || event.button !== 0 || !event.isPrimary || event.target.closest('button')) return;
    pointer = event.pointerId;
    bar.setPointerCapture(pointer);
    api.window.drag('start');
  });
  const end = event => {
    if (event.pointerId !== pointer) return;
    pointer = null;
    api.window.drag('end');
  };
  window.addEventListener('pointermove', event => {
    if (event.pointerId !== pointer) return;
    if (event.buttons & 1) api.window.drag('move');
    else end(event);
  }, true);
  for (const type of ['pointerup', 'pointercancel']) window.addEventListener(type, end, true);
  window.addEventListener('blur', () => { pointer = null; });
  bar.addEventListener('dblclick', event => { if (!event.target.closest('button')) api.window.maximize?.(); });
}

// ---------- 播放链路步骤（右上角） ----------
const flowEl = $('#source-flow');
const flowSteps = $$('.flow-step');
const flowFill = $('#flow-fill');
let flowHideTimer = null;
let searchSeq = 0;

function setFlow(step, phase = 'run') {
  clearTimeout(flowHideTimer);
  flowEl.classList.remove('out');
  flowEl.dataset.state = phase;
  flowSteps.forEach((el, i) => {
    el.classList.remove('active', 'done');
    if (phase === 'done' || i < step) el.classList.add('done');
    if (i === step && phase !== 'done') el.classList.add('active');
  });
  flowFill.style.width = Math.min(100, (step / 3) * 100) + '%';
  if (phase === 'done') {
    flowFill.style.width = '100%';
    flowHideTimer = setTimeout(() => {
      flowEl.classList.add('out');
      flowHideTimer = setTimeout(() => { flowEl.dataset.state = 'idle'; }, 480);
    }, 1150);
  } else if (phase === 'error') {
    flowHideTimer = setTimeout(resetFlow, 2600);
  }
}

function resetFlow() {
  clearTimeout(flowHideTimer);
  flowEl.classList.remove('out');
  flowEl.dataset.state = 'idle';
  flowSteps.forEach(el => el.classList.remove('active', 'done'));
  flowFill.style.width = '0%';
}

// ---------- 侧边导航（共享高亮片 + 果冻形变） ----------
const navPill = $('#nav-pill');
const navItems = $$('.nav-item[data-page]');
let lastNavIndex = 0;

function placeNavPill(animate = false) {
  const active = document.querySelector('.nav-item.active');
  if (!active) return;
  const wrap = $('#nav-wrap');
  navPill.style.height = active.offsetHeight + 'px';
  navPill.style.transform = 'translateY(' + active.offsetTop + 'px)';
  if (animate) {
    navPill.classList.remove('gel');
    void navPill.offsetWidth;
    navPill.classList.add('gel');
  }
  void wrap;
}

function switchPage(name, animate = true) {
  const next = navItems.findIndex(b => b.dataset.page === name);
  const dir = next >= lastNavIndex ? 1 : -1;
  lastNavIndex = next;

  navItems.forEach(b => b.classList.toggle('active', b.dataset.page === name));
  placeNavPill(animate);

  $$('.page').forEach(p => p.classList.remove('active', 'pane-in'));
  const page = $('#page-' + name);
  if (!page) return;
  page.style.setProperty('--pane-y', (dir > 0 ? 12 : -12) + 'px');
  page.classList.add('active');
  page.classList.remove('pane-in');
  void page.offsetWidth;
  page.classList.add('pane-in');

  if (name === 'matrix') refreshMatrix();
  if (name === 'favorites') renderFavorites();
  if (name === 'playlists') renderPlaylists();
}

navItems.forEach(btn => { btn.onclick = () => switchPage(btn.dataset.page); });

// ---------- 音质 ----------
(async () => {
  try {
    const s = await api.settings.get();
    state.quality = s.quality || '128k';
  } catch {}
  paintQuality();
})();

function paintQuality() {
  const chip = $('#chip-quality');
  chip.textContent = state.quality === '320k' ? 'SQ' : 'HQ';
  chip.classList.toggle('mq', state.quality === '320k');
  chip.title = '当前音质 ' + state.quality + '，点击切换';
}

$('#chip-quality').onclick = async () => {
  const next = state.quality === '128k' ? '320k' : '128k';
  state.quality = next;
  paintQuality();
  try { await api.settings.set({ quality: next }); } catch {}
};

// ---------- 搜索：放大镜 → 向左生长 → 历史逐条级联 ----------
const SHELL = $('#search-shell');
const PANEL = $('#search-panel');
const INPUT = $('#search-input');
const HKEY = 'lunaxy.searchHistory.v1';
let searchCatalog = 'all';

let history = readHistory();
let panelOpen = false;
let panelToken = 0;

function readHistory() {
  let saved;
  try { saved = JSON.parse(localStorage.getItem(HKEY) || '[]'); } catch { return []; }
  const queries = Array.isArray(saved)
    ? saved.filter(item => typeof item === 'string').map(item => item.trim()).filter(Boolean)
    : [];
  const cleaned = [...new Set(queries)].slice(0, 5);
  if (JSON.stringify(saved) !== JSON.stringify(cleaned)) {
    try { localStorage.setItem(HKEY, JSON.stringify(cleaned)); } catch {}
  }
  return cleaned;
}

function saveHistory() {
  try { localStorage.setItem(HKEY, JSON.stringify(history.slice(0, 5))); } catch {}
}

function pushHistory(q) {
  history = [q, ...history.filter(s => s !== q)].slice(0, 5);
  saveHistory();
}

function renderHistory() {
  const list = $('#hs-list');
  $('#hs-clear').hidden = !history.length;
  list.innerHTML = '';
  if (!history.length) {
    list.innerHTML = '<div class="hs-empty">还没有搜索记录</div>';
    return;
  }
  history.forEach((q) => {
    const row = document.createElement('div');
    row.className = 'hs-row';
    row.innerHTML = `<button class="hs-query" type="button">
      <svg class="ico hs-clock" aria-hidden="true"><use href="#i-clock" /></svg>
      <span class="hs-text">${escapeHtml(q)}</span></button>
      <button class="hs-del" type="button" aria-label="删除此搜索记录"><svg class="ico"><use href="#i-close" /></svg></button>`;
    row.querySelector('.hs-query').onclick = () => {
      INPUT.value = q;
      paintClearBtn();
      INPUT.focus({ preventScroll: true });
      doSearch();
    };
    row.querySelector('.hs-del').onclick = (e) => {
      e.stopPropagation();
      history = history.filter(s => s !== q);
      saveHistory();
      refreshHistoryPanel();
    };
    list.appendChild(row);
  });
}

function closeSearch() {
  closePanel();
  if (SHELL.contains(document.activeElement)) document.activeElement.blur();
}

function refreshHistoryPanel() {
  renderHistory();
  const rows = $$('.hs-row');
  rows.forEach((row, i) => {
    row.style.transitionDelay = i * 28 + 'ms';
    row.classList.remove('in');
  });
  PANEL.style.height = ($('.hs-head').offsetHeight + $('#hs-list').offsetHeight + 18) + 'px';
  requestAnimationFrame(() => {
    if (panelOpen) rows.forEach(row => row.classList.add('in'));
  });
}

function openPanel() {
  if (panelOpen) return;
  panelOpen = true;
  ++panelToken;
  PANEL.inert = false;
  INPUT.setAttribute('aria-expanded', 'true');
  PANEL.classList.add('open');
  refreshHistoryPanel();
}

function closePanel() {
  if (!panelOpen) return;
  panelOpen = false;
  PANEL.inert = true;
  INPUT.setAttribute('aria-expanded', 'false');
  const token = ++panelToken;
  const rows = $$('.hs-row');
  rows.forEach((r, i) => {
    r.style.transitionDelay = Math.max(0, (rows.length - 1 - i) * 37) + 'ms';
    r.classList.remove('in');
    r.classList.add('out');
  });
  setTimeout(() => {
    if (token !== panelToken) return;
    PANEL.style.height = '0px';
    PANEL.classList.remove('open');
  }, motionPreference.matches ? 0 : Math.min(180, rows.length * 22 + 40));
}

SHELL.onsubmit = (e) => {
  e.preventDefault();
  if (INPUT.value.trim()) doSearch();
  else { INPUT.focus(); openPanel(); }
};
$('#search-clear').onclick = () => { INPUT.value = ''; INPUT.focus(); paintClearBtn(); openPanel(); };
$('#hs-clear').onclick = () => { history = []; saveHistory(); INPUT.focus(); refreshHistoryPanel(); };
INPUT.addEventListener('focus', openPanel);
INPUT.addEventListener('pointerdown', openPanel);
INPUT.addEventListener('input', paintClearBtn);

function paintClearBtn() {
  $('#search-clear').classList.toggle('hidden', !INPUT.value);
}

for (const type of ['pointerdown', 'focusin']) {
  document.addEventListener(type, (e) => { if (!SHELL.contains(e.target)) closePanel(); });
}

$$('.hero-chip').forEach(chip => {
  const stroke = document.createElement('span');
  stroke.className = 'filter-stroke';
  stroke.innerHTML = drawnCheck;
  chip.append(stroke);
  chip.onclick = () => {
    if (searchCatalog === chip.dataset.source) return;
    searchCatalog = chip.dataset.source;
    $$('.hero-chip').forEach(item => item.setAttribute('aria-pressed', String(item === chip)));
    if (INPUT.value.trim()) doSearch(false);
  };
});

async function doSearch(recordHistory = true) {
  const q = INPUT.value.trim();
  if (!q) return;
  const seq = ++searchSeq;
  if (recordHistory) pushHistory(q);
  closePanel();
  $('#search-status').textContent = '';
  $('#results').innerHTML = '';
  $('#skeleton').classList.remove('hidden');
  try {
    const r = await api.search(q, 30, searchCatalog);
    if (seq !== searchSeq) return;
    $('#skeleton').classList.add('hidden');
    if (r.errors && Object.keys(r.errors).length)
      $('#search-status').textContent = '部分目录异常：' + Object.entries(r.errors).map(([k, v]) => k + ' ' + v).join(' · ');
    if (!r.songs.length && !$('#search-status').textContent) $('#search-status').textContent = '没有找到匹配的歌曲';
    renderSongs(r.songs, $('#results'));
    $('#tb-matrix').textContent = r.matrix;
  } catch (e) {
    if (seq !== searchSeq) return;
    $('#skeleton').classList.add('hidden');
    $('#search-status').textContent = '搜索失败：' + e.message;
  }
}
SHELL.addEventListener('keydown', (e) => {
  if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); closeSearch(); }
});

// ---------- 歌曲列表 ----------
function sourceTag(song) {
  const set = new Set(song.variants.map(v => v.source));
  return [...set].map(s => ({ tx: 'QQ', wy: '网易', kw: '酷我', kg: '酷狗' }[s] || s.toUpperCase())).join('·');
}

function renderSongs(songs, container) {
  container.innerHTML = '';
  const fromSearch = container.id === 'results';
  const select = index => fromSearch ? addNext(songs[index], undefined, true) : playFrom(songs, index);
  const keys = new Map();
  songs.forEach((song, i) => {
    const row = document.createElement('div');
    row.className = 'song-row';
    row.dataset.song = songIdentity(song);
    const occurrence = keys.get(row.dataset.song) || 0;
    keys.set(row.dataset.song, occurrence + 1);
    row.dataset.revealKey = `${row.dataset.song}:${occurrence}`;
    const cover = song.coverUrl || '';
    row.innerHTML = `
      <div class="song-index">${String(i + 1).padStart(2, '0')}</div>
      ${cover ? `<img class="song-cover" src="${escapeHtml(cover)}" loading="lazy" alt="">` : '<div class="song-cover"></div>'}
      <div class="song-info">
        <div class="song-title">${escapeHtml(song.title)}</div>
        <div class="song-artist">${escapeHtml(song.artist)}${song.album ? ' · ' + escapeHtml(song.album) : ''}</div>
      </div>
      <div class="song-tags">
        <span class="tag src">${sourceTag(song)}</span>
        <button type="button" class="tag fav" aria-label="收藏" aria-pressed="false"><svg class="ico"><use href="#i-heart" /></svg></button>
        <button type="button" class="icon-btn song-next" title="添加到下一首" aria-label="添加到下一首"><svg class="ico" aria-hidden="true"><use href="#i-plus" /></svg></button>
        <button type="button" class="icon-btn song-more" title="更多歌曲操作" aria-label="更多歌曲操作" aria-expanded="false"><svg class="ico" aria-hidden="true"><use href="#i-more" /></svg></button>
      </div>
      <div class="song-dur">${song.durationMs ? fmtTime(song.durationMs / 1000) : ''}</div>`;
    row.tabIndex = 0;
    row.setAttribute('aria-label', '播放 ' + song.title + ' · ' + song.artist);
    row.onclick = (e) => { if (!e.target.closest('button')) select(i); };
    row.onkeydown = (e) => {
      if (e.target !== row || !['Enter', ' '].includes(e.key)) return;
      e.preventDefault();
      select(i);
    };
    row.querySelector('.song-next').onclick = event => { addNext(song); animateAction(event.currentTarget); };
    row.querySelector('.song-more').onclick = event => showSongMenu(event.currentTarget, song);
    const fav = row.querySelector('.tag.fav');
    const showFavorite = (on) => {
      fav.setAttribute('aria-pressed', String(!!on));
      fav.classList.toggle('on', on);
    };
    let favoriteRevision = 0;
    fav.onclick = async (e) => {
      e.stopPropagation();
      const rev = ++favoriteRevision;
      try {
        const on = await api.favorites.toggle(song);
        if (rev !== favoriteRevision) return;
        showFavorite(on);
        syncFavButton(song, on);
      } catch { toast('收藏更新失败'); }
    };
    api.favorites.is(song).then(on => { if (!favoriteRevision) showFavorite(on); }).catch(() => {});
    container.appendChild(row);
  });
  revealRows(container, $('#content'), container.id === 'playlist-songs' ? playlistSeen : undefined, 74);
  highlightPlaying();
}

function escapeHtml(s) {
  return String(s || '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

function songIdentity(song) {
  if (!song) return '';
  const variants = (song.variants || []).map(v => v.source + ':' + v.sourceId).sort();
  if (variants.length) return JSON.stringify(variants);
  if (song.sourceId) return JSON.stringify([song.source + ':' + song.sourceId]);
  return JSON.stringify([song.title, song.artist, song.album, song.durationMs]);
}

function highlightPlaying() {
  const id = songIdentity(state.playback?.song);
  for (const row of $$('.song-row')) {
    const current = row.dataset.song === id;
    row.classList.toggle('playing', current && !!state.currentResult);
    row.classList.toggle('pending', current && !!state.playback?.pending);
  }
  queuePanel.render(state.queue, state.index, state.playback?.pending === true);
  coverStack.render(state.queue, state.index);
}

function playQueueIndex(index) {
  if (state.index !== index || !state.currentResult) playFrom(state.queue, index);
}

const coverStack = bindCoverStack($('#cover-stack'), playQueueIndex, motionPreference);
const queuePanel = bindQueuePanel({
  play: playQueueIndex,
  next: addNext,
  actions: showSongMenu,
  remove: removeFromQueue,
  move(from, to) {
    const result = moveQueueItem(state.queue, state.index, from, to);
    state.queue = result.queue;
    state.index = result.index;
    highlightPlaying();
  },
});
const settingsPages = bindSettingsPages($('#settings-panel'), $('#settings-subpanel'), motionPreference, $('#np-studio'));
const playerPanels = bindPlayerPanels({
  containsSettingsPage: settingsPages.contains,
  containsQueueMenu: target => $('#song-action-menu').contains(target),
  afterOpen(panel) {
    if (panel.id === 'queue-panel') queuePanel.reveal();
  },
  afterClose(panel) {
    if (panel.id === 'queue-panel') queuePanel.close();
    else settingsPages.close();
  },
});

function removeFromQueue(index) {
  const result = removeQueueItem(state.queue, state.index, index);
  if (result.queue === state.queue) return;
  state.queue = result.queue;
  state.index = result.index;
  if (result.removedCurrent) {
    const next = state.queue[state.index];
    if (next) { playCurrent(next); return; }
    state.resolveSeq++;
    state.playback = null;
    state.currentResult = null;
    resetAudio();
    resetFlow();
    resetLyrics('暂无歌词');
    paintTrack({ title: '未在播放', artist: '', coverUrl: '' });
    setPlaybackStatus('');
    $('#btn-fav').classList.remove('on');
  }
  highlightPlaying();
}

// ---------- 播放链 ----------
function playFrom(songs, index) {
  if (!songs[index]) return;
  state.queue = songs;
  state.index = index;
  return playCurrent(songs[index]);
}

function addNext(song, occurrence, playNow = false) {
  if (!song) return;
  if (state.queue[occurrence] !== song) occurrence = undefined;
  const result = insertNext(state.queue, state.index, song, occurrence, playNow);
  state.queue = result.queue;
  state.index = result.index;
  if (result.next === result.index && (state.currentResult || state.playback?.pending)) {
    if (!playNow) toast('这首歌已在播放');
    return;
  }
  if (playNow) return playFrom(result.queue, result.next);
  state.nextOverride = result.queue[result.next];
  highlightPlaying();
  toast('已添加到下一首 · ' + song.title);
}

function animateAction(button) {
  if (!motionPreference.matches) button.querySelector('.ico').animate([
    { transform: 'scale(.7) rotate(-30deg)' }, { transform: 'scale(1.16) rotate(90deg)', offset: .68 }, { transform: 'rotate(90deg)' },
  ], { duration: 420, easing: 'cubic-bezier(.2, .85, .3, 1)' });
}

function playCurrent(song) {
  state.nextOverride = null;
  const request = {
    seq: ++state.resolveSeq, song, quality: state.quality, excluded: new Set(),
    pending: true, retries: 0, resumeAt: 0,
  };
  state.playback = request;
  state.currentResult = null;
  resetAudio();
  resetLyrics();
  paintTrack(song);
  setPlaybackStatus('正在查找音源…', 'loading');
  setFlow(1);
  highlightPlaying();
  return attemptPlayback(request);
}

function resetAudio() {
  audio.pause();
  audio.removeAttribute('src');
  audio.load();
  state.playing = false;
  setPlayUI(false);
  renderProgress(0, 0);
}

async function attemptPlayback(request) {
  const { seq, song, excluded } = request;
  while (seq === state.resolveSeq) {
    setFlow(2);
    let result;
    try { result = await api.resolve(song, request.quality, [...excluded]); }
    catch { result = null; }
    if (seq !== state.resolveSeq) return;
    if (!result?.ok || !result.url) {
      if (request.quality !== '320k') break;
      request.quality = '128k';
      continue;
    }

    setFlow(3);
    renderTrace(result.trace);
    setPlaybackStatus('正在连接音源…', 'loading');
    const startedAt = Date.now();
    audio.src = result.url;
    let timeout;
    try {
      await Promise.race([
        audio.play(),
        new Promise((_, reject) => {
          timeout = setTimeout(() => reject(new Error('连接音源超时')), 12000);
        }),
      ]);
    } catch (error) {
      if (seq !== state.resolveSeq) return;
      void api.markPlayback(result.playbackId, false, String(error.message || error), 0)?.catch(() => {});
      excluded.add(result.route);
      resetAudio();
      if (++request.retries <= 3) continue;
      break;
    } finally {
      clearTimeout(timeout);
    }

    if (seq !== state.resolveSeq) return;
    if (request.resumeAt && Number.isFinite(audio.duration) && audio.duration > 0) {
      try { audio.currentTime = Math.min(request.resumeAt, Math.max(0, audio.duration - 0.2)); } catch {}
    }
    request.resumeAt = 0;
    request.pending = false;
    state.currentResult = result;
    state.playing = !audio.paused;
    setPlayUI(state.playing);
    setPlaybackStatus('');
    highlightPlaying();
    setFlow(4, 'done');
    void api.markPlayback(result.playbackId, true, '', Date.now() - startedAt)?.catch(() => {});
    loadLyrics(result.songJson);
    return;
  }
  if (seq !== state.resolveSeq) return;
  request.pending = false;
  resetLyrics('暂无歌词');
  setPlaybackStatus('暂时找不到可播放的音源，可点播放重试', 'error');
  setFlow(2, 'error');
  highlightPlaying();
}

function handlePlaybackError(error) {
  const result = state.currentResult;
  const request = state.playback;
  if (!result || !request || request.pending) return;
  state.currentResult = null;
  void api.markPlayback(result.playbackId, false, String(error.message || error), 0)?.catch(() => {});
  request.excluded.add(result.route);
  request.resumeAt = audio.currentTime;
  resetAudio();
  if (++request.retries <= 3) {
    request.pending = true;
    setPlaybackStatus('连接中断，正在切换音源…', 'loading');
    highlightPlaying();
    return attemptPlayback(request);
  }
  setPlaybackStatus('播放中断，可点播放重试', 'error');
  setFlow(3, 'error');
  highlightPlaying();
}

function setPlayUI(playing) {
  for (const id of ['#btn-play', '#mini-play']) {
    $(id).classList.toggle('playing', playing);
    $(id).setAttribute('aria-label', playing ? '暂停' : '播放');
  }
  galaxy().setPlaying(playing);
}

function nextSong() {
  const override = state.queue.indexOf(state.nextOverride);
  if (override >= 0 && override !== state.index) return playFrom(state.queue, override);
  return moveInQueue(1);
}

function prevSong() {
  return moveInQueue(-1);
}

function moveInQueue(direction) {
  const { queue, index, mode } = state;
  if (!queue.length) return;
  const step = mode === 'shuffle' && queue.length > 1
    ? 1 + Math.floor(Math.random() * (queue.length - 1)) : direction;
  return playFrom(queue, (index + step + queue.length) % queue.length);
}

$('#btn-next').onclick = nextSong;
$('#btn-prev').onclick = prevSong;

async function togglePlay() {
  if (state.playback?.pending) return;
  if (!state.currentResult) {
    if (state.queue[state.index]) await playCurrent(state.queue[state.index]);
    else if (state.queue.length) await nextSong();
  } else if (audio.paused || audio.ended) {
    const seq = state.resolveSeq;
    try { await audio.play(); }
    catch (error) { if (seq === state.resolveSeq) handlePlaybackError(error); }
  } else {
    audio.pause();
  }
}
$('#btn-play').onclick = togglePlay;
$('#mini-play').onclick = togglePlay;
$('#mini-prev').onclick = prevSong;
$('#mini-next').onclick = nextSong;

audio.addEventListener('playing', () => {
  if (state.currentResult && !audio.paused) { state.playing = true; setPlayUI(true); }
});
audio.addEventListener('pause', () => {
  if (audio.paused) { state.playing = false; setPlayUI(false); }
});
audio.addEventListener('ended', () => {
  if (!state.currentResult || !audio.ended) return;
  if (state.mode === 'one' && !state.queue.includes(state.nextOverride)) {
    const seq = state.resolveSeq;
    audio.currentTime = 0;
    audio.play().catch(error => { if (seq === state.resolveSeq) handlePlaybackError(error); });
  } else {
    nextSong();
  }
});
audio.addEventListener('error', () => {
  if (audio.error) handlePlaybackError(new Error('audio error code=' + audio.error.code));
});
audio.addEventListener('timeupdate', () => {
  if (!state.currentResult) return;
  renderProgress(audio.currentTime, Number.isFinite(audio.duration) ? audio.duration : 0);
  syncLyrics(audio.currentTime);
});

const playerProgress = bindPlayerProgress([$('#pb-track'), $('#mini-track')], (time) => {
  if (state.currentResult && Number.isFinite(audio.duration) && audio.duration > 0) audio.currentTime = time;
}, fmtTime);

function renderProgress(currentTime, duration) {
  for (const [now, total] of [['#pb-time', '#pb-dur'], ['#mini-time', '#mini-dur']]) {
    $(now).textContent = fmtTime(currentTime);
    $(total).textContent = fmtTime(duration);
  }
  playerProgress.update(currentTime, duration);
}

// 音量
$('#vol-range').addEventListener('input', (e) => { audio.volume = Number(e.target.value) / 100; });

// 播放模式
const MODES = [
  { key: 'all', icon: '#i-repeat', label: '列表循环' },
  { key: 'one', icon: '#i-repeat1', label: '单曲循环' },
  { key: 'shuffle', icon: '#i-shuffle', label: '随机播放' },
];
$('#btn-mode').onclick = () => {
  const i = MODES.findIndex(m => m.key === state.mode);
  const next = MODES[(i + 1) % MODES.length];
  state.mode = next.key;
  $('#mode-icon').setAttribute('href', next.icon);
  $('#btn-mode').title = next.label;
  $('#btn-mode').setAttribute('aria-label', next.label);
  $('#btn-mode').classList.toggle('on', next.key !== 'all');
};

// ---------- 播放信息绘制 ----------
function paintTrack(song) {
  sharedTransition?.();
  const cover = song.coverUrl || '';
  $('#pb-title').textContent = song.title;
  $('#pb-artist').textContent = song.artist + (song.album ? ' · ' + song.album : '');
  $('#pb-cover').src = cover;
  $('#mini-cover').src = cover;
  $('#mini-title').textContent = song.title;
  $('#mini-artist').textContent = song.artist;
  $('#np-title').textContent = song.title;
  $('#np-artist').textContent = song.artist + (song.album ? ' · ' + song.album : '');
  $('#np-cover').src = cover;
  $('#nowplaying').classList.toggle('has-cover', !!cover);
  paintFavForCurrent();
  refreshCoverColor(cover);
}

function setPlaybackStatus(message, status = '') {
  const song = state.playback?.song;
  const artist = song ? song.artist + (song.album ? ' · ' + song.album : '') : '';
  $('#playerbar').dataset.playback = status;
  $('#mini').dataset.playback = status;
  $('#pb-artist').textContent = message || artist;
  $('#mini-artist').textContent = message || artist;
  $('#pb-status').textContent = message;
}

let favoriteRequest = 0;
async function paintFavForCurrent() {
  const song = state.queue[state.index];
  if (!song) return;
  const seq = ++favoriteRequest;
  try {
    const on = await api.favorites.is(song);
    if (seq === favoriteRequest) syncFavButton(song, on);
  } catch {}
}
function syncFavButton(song, on) {
  if (songIdentity(state.queue[state.index]) === songIdentity(song)) {
    $('#btn-fav').classList.toggle('on', !!on);
  }
}
$('#btn-fav').onclick = async () => {
  const song = state.queue[state.index];
  if (!song) return;
  const seq = ++favoriteRequest;
  try {
    const on = await api.favorites.toggle(song);
    if (seq === favoriteRequest) syncFavButton(song, on);
  } catch { toast('收藏更新失败'); }
};
$('#btn-add').onclick = () => {
  const song = state.queue[state.index];
  if (!song) return;
  library.open('add', song);
};

const songMenu = $('#song-action-menu');
let songMenuAnchor = null;
for (const button of [$('#btn-song-more'), $('#mini-more')]) button.onclick = () => {
  const song = state.queue[state.index];
  if (song) showSongMenu(button, song, state.index);
};
function closeSongMenu(restore = false) {
  if (songMenu.hidden) return false;
  songMenu.hidden = true;
  songMenuAnchor?.setAttribute('aria-expanded', 'false');
  if (restore && songMenuAnchor?.getClientRects().length) songMenuAnchor.focus({ preventScroll: true });
  songMenuAnchor = null;
  return true;
}

function showSongMenu(anchor, song, index) {
  if (anchor === songMenuAnchor) { closeSongMenu(true); return; }
  closeSongMenu();
  songMenuAnchor = anchor;
  anchor.setAttribute('aria-expanded', 'true');
  songMenu.hidden = false;
  const r = anchor.getBoundingClientRect();
  songMenu.style.left = Math.max(12, Math.min(innerWidth - songMenu.offsetWidth - 12, r.right - songMenu.offsetWidth)) + 'px';
  songMenu.style.top = (r.bottom + songMenu.offsetHeight + 9 < innerHeight ? r.bottom + 7 : r.top - songMenu.offsetHeight - 7) + 'px';
  songMenu.querySelector('[data-action=next]').onclick = () => { closeSongMenu(true); addNext(song, index); };
  songMenu.querySelector('[data-action=playlist]').onclick = () => { closeSongMenu(true); library.open('add', song); };
  songMenu.firstElementChild.focus({ preventScroll: true });
}

document.addEventListener('pointerdown', event => {
  if (!songMenu.contains(event.target) && !songMenuAnchor?.contains(event.target)) closeSongMenu();
});
document.addEventListener('scroll', () => closeSongMenu(), true);
window.addEventListener('resize', () => closeSongMenu());

// ---------- 轻提示 ----------
let toastEl = null;
function toast(msg) {
  if (!toastEl) {
    toastEl = document.createElement('div');
    toastEl.className = 'toast';
    document.body.appendChild(toastEl);
  }
  toastEl.textContent = msg;
  toastEl.classList.add('show');
  clearTimeout(toastEl._t);
  toastEl._t = setTimeout(() => toastEl.classList.remove('show'), 1800);
}

// ---------- 播放详情页 ----------
const npEl = $('#nowplaying');
const mainView = $('#app');
const trackVisuals = {
  main: ['#pb-cover', '#pb-title'],
  detail: ['#np-cover', '#np-title'],
};
let sharedTransition = null;
let detailTrigger = null;

function captureTrackVisuals(view) {
  return trackVisuals[view].map(selector => {
    const element = $(selector);
    const bounds = element.getBoundingClientRect();
    return { element, bounds };
  });
}

function animateTrackVisuals(from, nextView) {
  if (state.playback?.song) animateSharedVisuals(from, captureTrackVisuals(nextView));
}

function animateSharedVisuals(from, targets) {
  if (motionPreference.matches) return;
  const animations = [];
  const hidden = [];
  const ghosts = [];
  for (const [index, target] of targets.entries()) {
    const source = from[index];
    if (!source.bounds.width || !target.bounds.width || !target.bounds.height) continue;
    const image = target.element.tagName === 'IMG';
    if (image && !source.element.complete) continue;
    const ghost = target.element.cloneNode(true);
    ghost.removeAttribute('id');
    ghost.classList.add('track-transition');
    ghost.setAttribute('aria-hidden', 'true');
    const style = getComputedStyle(target.element);
    const bounds = target.bounds;
    Object.assign(ghost.style, {
      left: bounds.left + 'px', top: bounds.top + 'px',
      width: bounds.width + 'px', height: bounds.height + 'px',
      font: style.font, letterSpacing: style.letterSpacing,
      color: style.color, borderRadius: style.borderRadius,
    });
    document.body.appendChild(ghost);
    ghosts.push(ghost);
    for (const { element } of [source, target]) {
      element.classList.add('shared-hidden');
      hidden.push(element);
    }
    const dx = source.bounds.left - bounds.left;
    const dy = source.bounds.top - bounds.top;
    const scale = source.bounds.height / bounds.height;
    animations.push(ghost.animate([
      { transform: 'translate(' + dx + 'px,' + dy + 'px) scale(' + scale + ')' },
      { transform: 'none' },
    ], { duration: 340, easing: 'cubic-bezier(.22, 1, .36, 1)' }));
  }
  if (!animations.length) return;
  const cleanup = () => {
    if (sharedTransition !== cleanup) return;
    sharedTransition = null;
    for (const animation of animations) animation.cancel();
    for (const ghost of ghosts) ghost.remove();
    for (const element of hidden) element.classList.remove('shared-hidden');
  };
  sharedTransition = cleanup;
  Promise.allSettled(animations.map(animation => animation.finished)).then(cleanup);
}

function openDetail(event) {
  if (state.detailOpen) return;
  sharedTransition?.();
  const from = captureTrackVisuals('main');
  detailTrigger = event?.currentTarget instanceof HTMLButtonElement ? event.currentTarget : $('#btn-open-np');
  closeSearch();
  playerPanels.close({ reverse: false });
  state.detailOpen = true;
  coverStack.setActive(true);
  npEl.inert = false;
  npEl.classList.add('open');
  npEl.setAttribute('aria-hidden', 'false');
  mainView.classList.add('dimmed');
  mainView.inert = true;
  npEl.focus({ preventScroll: true });
  galaxy().setMode('detail');
  animateTrackVisuals(from, 'detail');
  startStage();
  syncLyrics(audio.currentTime, true);
}

function closeDetail() {
  if (!state.detailOpen) return;
  sharedTransition?.();
  const from = captureTrackVisuals('detail');
  playerPanels.close({ reverse: false });
  closeSongMenu();
  settingsPages.close();
  state.detailOpen = false;
  coverStack.setActive(false);
  npEl.classList.remove('open', 'dragging');
  npEl.setAttribute('aria-hidden', 'true');
  npEl.inert = true;
  mainView.inert = false;
  mainView.classList.remove('dimmed');
  stopStage();
  galaxy().setMode('home');
  animateTrackVisuals(from, 'main');
  detailTrigger?.focus({ preventScroll: true });
}

window.addEventListener('galaxy-ready', () => {
  applyAppearance();
  syncStudio();
  galaxy().setMode(state.detailOpen ? 'detail' : 'home');
  galaxy().setPlaying(state.playing);
});

$('#np-back').onclick = closeDetail;
const lyrWrap = document.querySelector('.np-lyrics-wrap');
let stageRaf = 0;
let lastStageKey = '';

function syncStageTransform() {
  const p = stageParams;
  const g = window.__galaxy;
  const transform = g?.getLyricTransform() || '';
  if (transform !== lastStageKey) {
    lastStageKey = transform;
    lyrWrap.style.transform = transform;
  }
  if (g && wallpaper?.dataUrl && p.wpParallax > 0) {
    const o = g.getOrbit();
    const px = -Math.sin(o.turn) * 82 * p.wpParallax;
    const py = Math.sin(o.pitch) * 64 * p.wpParallax;
    wpLayer.style.transform = 'translate3d(' + px.toFixed(1) + 'px, ' + py.toFixed(1) + 'px, 0)';
  }
}

function tickStage() {
  if (!state.detailOpen) { stageRaf = 0; return; }
  syncStageTransform();
  if (state.playing) syncLyrics(audio.currentTime);
  stageRaf = requestAnimationFrame(tickStage);
}

function startStage() {
  if (!stageRaf) stageRaf = requestAnimationFrame(tickStage);
}

function stopStage() {
  if (stageRaf) cancelAnimationFrame(stageRaf);
  stageRaf = 0;
  lastStageKey = '';
  lyrWrap.style.transform = '';
  wpLayer.style.transform = '';
}

// 调试/截图用：虚拟时间会冻结 rAF，手动同步一次舞台变换
window.__stageSync = () => { lastStageKey = ''; syncStageTransform(); };

function seekToLyric(t) {
  const dur = Number.isFinite(audio.duration) ? audio.duration : 0;
  if (!dur || !state.currentResult) { toast('还没开始播放，先点一首歌'); return; }
  try {
    audio.currentTime = Math.max(0, Math.min(t + 0.02, dur - 0.2));
  } catch {
    toast('这个音源暂时不能跳转');
    return;
  }
  syncLyrics(audio.currentTime, true);
}

$('#np-lyrics').addEventListener('click', (e) => {
  // 刚拖过视角就不算点击，避免转完镜头误跳进度
  if (dragDist > 6) return;
  const el = e.target.closest('.np-line');
  if (!el || el.dataset.t == null) return;
  seekToLyric(Number(el.dataset.t));
});

$('#btn-expand').onclick = openDetail;
$('#btn-open-np').onclick = openDetail;

// 底部播放条整体即详情页入口（按钮 / 进度条 / 音量区仍走各自交互）
$('#playerbar').addEventListener('click', (e) => {
  if (e.target.closest('button, input, .player-progress, .vol-wrap, .pb-chips')) return;
  openDetail();
});

document.addEventListener('keydown', (e) => {
  if (e.key !== 'Escape') return;
  if ($('#library-dialog').open || closeSongMenu(true)) return;
  if (settingsPages.close(true)) return;
  if (playerPanels.close({ restoreFocus: true })) return;
  if (state.detailOpen) closeDetail();
});

// 详情页拖动旋转 / 滚轮缩放
let drag = null;
let dragDist = 0;   // 本次按下累计位移，用来区分「拖视角」和「点歌词」
npEl.addEventListener('pointerdown', (e) => {
  if (e.button !== 0 || !e.target.closest('.np-stage') || e.target.closest('button')) return;
  drag = { x: e.clientX, y: e.clientY, id: e.pointerId };
  dragDist = 0;
});
npEl.addEventListener('pointermove', (e) => {
  if (!drag || drag.id !== e.pointerId || !(e.buttons & 1)) return;
  const dx = e.clientX - drag.x;
  const dy = e.clientY - drag.y;
  if (dragDist <= 6 && Math.hypot(dx, dy) <= 6) return;
  if (!npEl.hasPointerCapture(e.pointerId)) {
    npEl.setPointerCapture(e.pointerId);
    npEl.classList.add('dragging');
  }
  drag.x = e.clientX; drag.y = e.clientY;
  dragDist += Math.abs(dx) + Math.abs(dy);
  galaxy().orbitBy(dx, dy);
});
function endDrag(e) {
  if (!drag || drag.id !== e.pointerId) return;
  drag = null;
  npEl.classList.remove('dragging');
  if (npEl.hasPointerCapture(e.pointerId)) npEl.releasePointerCapture(e.pointerId);
  // 下一帧后清零，保证同一轮 click 仍能读到位移
  setTimeout(() => { dragDist = 0; }, 0);
}
npEl.addEventListener('pointerup', endDrag);
npEl.addEventListener('pointercancel', endDrag);
npEl.addEventListener('lostpointercapture', endDrag);
npEl.addEventListener('wheel', (e) => {
  if (!state.detailOpen || !e.target.closest('.np-stage')) return;
  e.preventDefault();
  galaxy().zoom(e.deltaY);
}, { passive: false });

// 双击详情页回到列表
npEl.addEventListener('dblclick', (e) => {
  if (!e.target.closest('.np-stage') || e.target.closest('.np-line') || dragDist > 6) return;
  closeDetail();
});

// ---------- 歌词 ----------
let lyricsRequest = 0;

function resetLyrics(message = '歌词加载中…') {
  lyricsRequest++;
  state.lyrics = null;
  const empty = document.createElement('div');
  empty.className = 'np-empty';
  empty.textContent = message;
  $('#np-lyrics').replaceChildren(empty);
}

async function loadLyrics(songJson) {
  resetLyrics();
  const request = lyricsRequest;
  try {
    const result = await api.lyrics(songJson);
    if (request !== lyricsRequest) return;
    const lines = parseLyrics(result?.lrc, result?.yrc);
    if (!lines.length) { resetLyrics('暂无歌词'); return; }

    const fragment = document.createDocumentFragment();
    for (const line of lines) {
      const element = document.createElement('button');
      element.type = 'button';
      element.className = 'np-line';
      element.dataset.t = String(line.time);
      element.tabIndex = -1;
      if (line.words?.length) {
        element.classList.add('timed');
        line.nodes = line.words.map(word => {
          const span = document.createElement('span');
          span.className = 'np-word';
          span.textContent = word.text;
          element.appendChild(span);
          return span;
        });
      } else {
        element.textContent = line.text;
      }
      fragment.appendChild(element);
    }
    $('#np-lyrics').replaceChildren(fragment);
    state.lyrics = { lines, index: -1, time: -1 };
    syncLyrics(audio.currentTime, true);
  } catch {
    if (request === lyricsRequest) resetLyrics('歌词加载失败');
  }
}

function syncLyrics(time, force = false) {
  const lyrics = state.lyrics;
  if (!lyrics || (!force && time === lyrics.time)) return;
  lyrics.time = time;
  const index = lyricIndex(lyrics.lines, time);
  if (force || index !== lyrics.index) {
    const elements = $('#np-lyrics').children;
    const anchor = Math.max(0, index);
    for (let i = 0; i < elements.length; i++) {
      const offset = i - anchor;
      const active = i === index;
      const inView = Math.abs(offset) <= 2;
      const element = elements[i];
      element.style.setProperty('--lyric-position', String(Math.max(-3, Math.min(3, offset))));
      element.classList.toggle('current', active);
      element.classList.toggle('visible', inView);
      element.classList.toggle('distant', Math.abs(offset) === 2);
      element.tabIndex = inView ? 0 : -1;
      if (active) element.setAttribute('aria-current', 'true');
      else element.removeAttribute('aria-current');
      if (i < index) {
        for (const word of lyrics.lines[i].nodes || []) word.style.setProperty('--word-fill', '100%');
      } else if (i > index) {
        for (const word of lyrics.lines[i].nodes || []) word.style.removeProperty('--word-fill');
      }
    }
    lyrics.index = index;
  }
  const line = lyrics.lines[index];
  if (!line?.nodes || !state.detailOpen) return;
  line.words.forEach((word, i) => {
    const fill = Math.min(1, Math.max(0, (time - word.time) / Math.max(0.001, word.duration)));
    line.nodes[i].style.setProperty('--word-fill', Math.round(fill * 100) + '%');
  });
}

// ---------- 矩阵 trace ----------
function renderTrace(lines) {
  $('#last-trace-title').textContent = '最近一次矩阵求解轨迹';
  const box = $('#last-trace');
  box.innerHTML = '';
  (lines || []).slice(-24).forEach((l, i) => {
    const div = document.createElement('div');
    const cls = l.tag.includes('fail') || l.tag.includes('reject') ? 't-fail' : (l.tag === 'audio-candidate' ? 't-ok' : '');
    div.className = 'trace-line ' + cls;
    div.style.animationDelay = Math.min(i * 24, 600) + 'ms';
    div.innerHTML = `<span class="t-tag">[${l.tag}]</span>${escapeHtml(l.msg)}`;
    box.appendChild(div);
  });
}

// ---------- 收藏 ----------
async function renderFavorites() {
  const songs = await api.favorites.list();
  if (!songs.length) { $('#favorites').innerHTML = '<div class="status-line">还没有收藏。在列表里点 ♡ 即可收藏。</div>'; return; }
  renderSongs(songs, $('#favorites'));
}

// ---------- 歌单 ----------
let playlistRequest = 0;
let activePlaylist = null;
let playlistSeen = new Set();
const library = bindLibraryPanel($('#library-dialog'), api, songIdentity, (result, operation) => {
  toast(operation === 'add' ? (result.added ? `已添加到「${result.name}」` : `「${result.name}」已有这首歌`) : `已创建「${result.name}」· ${result.count} 首`);
  if (!$('#page-playlists').classList.contains('active')) return;
  if (activePlaylist && operation === 'add' && !$('#playlist-detail').classList.contains('hidden')) {
    if (result.id === activePlaylist) openPlaylist(activePlaylist);
  } else renderPlaylists();
});
$('#library-fab').onclick = () => library.open('create');

function coverGeometry(element) {
  return [{ element, bounds: element.getBoundingClientRect() }];
}

async function openPlaylist(id, fromCover) {
  const token = ++playlistRequest;
  try {
    const detail = await api.playlists.get(id);
    if (!detail || token !== playlistRequest || !$('#page-playlists').classList.contains('active')) return;
    sharedTransition?.();
    const from = fromCover && coverGeometry(fromCover);
    if (activePlaylist !== id) playlistSeen = new Set();
    activePlaylist = id;
    $('#playlist-list').classList.add('hidden');
    $('#playlist-detail').classList.remove('hidden');
    $('#playlist-name').textContent = detail.name + ' · ' + detail.songs.length + ' 首';
    const cover = coverArt(detail.songs[0]?.coverUrl, 'playlist-hero-cover', true);
    $('#playlist-detail-cover').replaceChildren(cover);
    $('#content').scrollTop = 0;
    renderSongs(detail.songs, $('#playlist-songs'));
    if (from) animateSharedVisuals(from, coverGeometry(cover));
    $('#playlist-back').focus({ preventScroll: true });
  } catch { toast('无法打开歌单'); }
}

async function renderPlaylists() {
  const token = ++playlistRequest;
  const list = await api.playlists.list();
  if (token !== playlistRequest) return;
  const grid = $('#playlist-list');
  activePlaylist = null;
  $('#playlist-detail').classList.add('hidden');
  grid.classList.remove('hidden');
  grid.innerHTML = '';
  if (!list.length) grid.innerHTML = '<div class="status-line">还没有歌单。可粘贴分享链接，或选择、拖入 Lunaxy 歌单文件。</div>';
  list.forEach((p, i) => {
    const card = document.createElement('article');
    card.className = 'pl-card';
    card.dataset.playlistId = p.id;
    card.style.animationDelay = Math.min(i * 40, 600) + 'ms';
    const open = document.createElement('button');
    open.type = 'button';
    open.className = 'pl-open';
    const text = document.createElement('span');
    text.className = 'pl-text';
    const name = document.createElement('span');
    name.className = 'pl-name';
    name.textContent = p.name;
    const meta = document.createElement('span');
    meta.className = 'pl-meta';
    const source = { wy: '网易', tx: 'QQ', kw: '酷我', kg: '酷狗', lunaxy: 'Lunaxy' }[p.source] || p.source;
    meta.textContent = `${p.count} 首` + (source ? ` · ${source}` : '');
    text.append(name, meta);
    const art = document.createElement('span');
    art.className = 'pl-stack';
    const covers = p.coverUrls?.length ? p.coverUrls : [p.coverUrl];
    const front = coverArt(covers[0], 'pl-cover pl-cover-front');
    for (const index of [2, 1]) {
      if (covers[index]) art.append(coverArt(covers[index], 'pl-cover pl-cover-back pl-cover-back-' + index));
    }
    art.append(front);
    open.append(text, art);
    if (p.coverUrl) card.append(coverArt(p.coverUrl, 'pl-wall'));
    open.onclick = () => openPlaylist(p.id, front);
    const remove = document.createElement('button');
    remove.type = 'button';
    remove.className = 'pl-del icon-btn';
    remove.setAttribute('aria-label', '删除歌单 ' + p.name);
    remove.title = '删除歌单';
    remove.innerHTML = '<svg class="ico" aria-hidden="true"><use href="#i-close" /></svg>';
    remove.onclick = async () => {
      await api.playlists.remove(p.id);
      renderPlaylists();
    };
    card.append(open, remove);
    grid.appendChild(card);
  });
}

const importPage = $('#page-playlists');
const importBox = $('.import-box');
const importInput = $('#import-input');
const importStatus = $('#import-status');
const importLink = $('#import-btn');
const importFile = $('#import-file');
let importing = false;

async function runPlaylistImport(operation, clearInput = false) {
  if (importing) return;
  importing = importLink.disabled = importFile.disabled = true;
  importStatus.textContent = '导入中…';
  try {
    const result = await operation();
    if (result.canceled) { importStatus.textContent = ''; return; }
    if (!result.ok) throw new Error(result.error);
    importStatus.textContent = `✓ 已导入「${result.name}」${result.count} 首`;
    if (clearInput) importInput.value = '';
    if (importPage.classList.contains('active')) await renderPlaylists();
  } catch (error) { importStatus.textContent = '✕ ' + error.message; }
  finally { importing = importLink.disabled = importFile.disabled = false; }
}

importLink.onclick = () => {
  const input = importInput.value.trim();
  if (input) runPlaylistImport(() => api.playlists.import(input), true);
};
importInput.addEventListener('keydown', event => { if (event.key === 'Enter') importLink.click(); });
importFile.onclick = () => runPlaylistImport(() => api.playlists.importFile());

document.addEventListener('dragover', event => {
  if (!event.dataTransfer.types.includes('Files')) return;
  event.preventDefault();
  const canImport = !importing && importPage.classList.contains('active');
  event.dataTransfer.dropEffect = canImport ? 'copy' : 'none';
  importBox.classList.toggle('drop-ready', canImport);
});
document.addEventListener('dragleave', event => {
  if (!event.relatedTarget) importBox.classList.remove('drop-ready');
});
document.addEventListener('drop', event => {
  const files = event.dataTransfer.files;
  if (!files.length) return;
  event.preventDefault();
  importBox.classList.remove('drop-ready');
  if (!importPage.classList.contains('active')) return;
  runPlaylistImport(async () => {
    if (files.length !== 1) throw new Error('请一次拖入一个歌单文件');
    if (files[0].size > 32 * 1024 * 1024) throw new Error('歌单文件不能超过 32 MB');
    return api.playlists.importBundle(await files[0].text());
  });
});
$('#playlist-back').onclick = () => {
  ++playlistRequest;
  sharedTransition?.();
  const source = $('#playlist-detail-cover').firstElementChild;
  const from = source && coverGeometry(source);
  const card = $$('.pl-card').find(item => item.dataset.playlistId === activePlaylist);
  const target = card?.querySelector('.pl-cover-front');
  $('#playlist-detail').classList.add('hidden');
  $('#playlist-list').classList.remove('hidden');
  if (from && target) animateSharedVisuals(from, coverGeometry(target));
  card?.querySelector('.pl-open').focus({ preventScroll: true });
};

// ---------- 矩阵页 ----------
async function refreshMatrix() {
  const s = await api.matrix.status();
  $('#matrix-compact').textContent = s.compact;
  const grid = $('#matrix-grid');
  grid.innerHTML = '';
  s.providers.forEach((p, i) => {
    const div = document.createElement('div');
    div.className = 'matrix-provider';
    div.style.animationDelay = Math.min(i * 40, 600) + 'ms';
    const cells = p.platforms.map(pl => {
      const cls = pl.cooling ? 'cooling' : (pl.ok > 0 ? 'ready' : '');
      let txt = `${pl.label} ${pl.ok > 0 ? 'READY ' + pl.ok : '未验证'}`;
      if (pl.cooling) txt = `${pl.label} 冷却 ${pl.cooldownSec}s`;
      else if (Math.abs(pl.learning) >= 0.05) txt += ` · ${pl.learning > 0 ? '+' : ''}${pl.learning}`;
      return `<span class="mp-cell ${cls}">${txt}</span>`;
    }).join('');
    div.innerHTML = `
      <div class="mp-head">
        <span class="mp-dot ${p.ok > 0 ? 'ok' : ''}"></span>
        <span class="mp-name">${p.label}</span>
        <span class="mp-cap">${p.capability || ''}${p.lastReason ? ' · ' + escapeHtml(p.lastReason) : ''}</span>
      </div>
      <div class="mp-rows">${cells}</div>`;
    grid.appendChild(div);
  });
}
$('#matrix-reset').onclick = async () => {
  await api.matrix.resetLearning();
  refreshMatrix();
};

// ---------- 初始化 ----------
placeNavPill(false);
applyAppearance();
applyStageVars();
applyWallpaper();
syncStudio();
resetLyrics('暂无歌词');
highlightPlaying();
bindGlassPreferences($('#glass-settings'), $('#glass-reset'));
bindUpdateSettings(api.updates);
window.addEventListener('resize', () => { placeNavPill(false); sharedTransition?.(); });
api.matrix.status().then(s => { $('#tb-matrix').textContent = s.compact; }).catch(() => {});

// 图片加载完后再校正一次（字体/布局变化会影响 offsetTop）
if (document.fonts && document.fonts.ready) document.fonts.ready.then(() => placeNavPill(false));

// 调试自动化（LUNAXY_DEBUG=1 时主进程触发）
window.__autoTest = async () => {
  $('#search-input').value = '晴天 周杰伦';
  await doSearch();
  await new Promise(r => setTimeout(r, 1200));
  const first = $('#results .song-row .song-info');
  if (first) first.click();
  return 'autoplay-started';
};

window.__np = { open: openDetail, close: closeDetail, lyrics: loadLyrics };
