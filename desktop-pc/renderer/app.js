// Lunaxy PC 渲染端 v1.1
// 结构：播放链路状态机（右上角步骤） + 果冻 Tab 导航 + 玻璃胶囊播放条 + 沉浸星河详情页
'use strict';

const $ = (sel) => document.querySelector(sel);
const $$ = (sel) => [...document.querySelectorAll(sel)];
const api = window.lunaxy;

const fmtTime = (s) => {
  s = Math.max(0, Math.floor(s || 0));
  return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0');
};

const state = {
  queue: [],
  index: -1,
  playing: false,
  quality: '128k',
  excluded: new Set(),
  currentResult: null,
  resolveSeq: 0,
  lyrics: null,
  mode: 'all',           // all | one | order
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

const appearPop = $('#appear-pop');
$('#btn-appearance').onclick = (e) => {
  e.stopPropagation();
  const open = appearPop.classList.toggle('open');
  $('#btn-appearance').classList.toggle('on', open);
  $('#btn-appearance').title = open ? '收起外观面板' : '背景与主题';
};
appearPop.addEventListener('click', (e) => e.stopPropagation());
document.addEventListener('click', () => {
  if (!appearPop.classList.contains('open')) return;
  appearPop.classList.remove('open');
  $('#btn-appearance').classList.remove('on');
});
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
  dist: 660, tilt: 0.42, cloud: 1,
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
  { k: 'lyricFollow', label: '歌词跟随', min: 0, max: 2, step: 0.05, set: 'stage', fmt: (v) => (v === 0 ? '关闭' : v.toFixed(2) + '×') },
  { k: 'lyricSize', label: '歌词字号', min: 0.75, max: 1.5, step: 0.02, set: 'stage', fmt: (v) => Math.round(v * 100) + '%' },
];

// ---------- 舞台参数（壁纸 + 歌词空间跟随） ----------
const STAGEKEY = 'lunaxy.stage.v1';
const WPKEY = 'lunaxy.wallpaper.v1';
const STAGE_DEFAULTS = {
  wpDim: 0.52,
  wpBlur: 0,
  wpParallax: 0.35,
  lyricFollow: 0.8,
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

const studioEl = $('#studio');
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

// 壁纸卡片固定在控制室顶部
stBody.append(buildWallpaperCard());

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
  if (galaxy().setParams) galaxy().setParams(gal);
  applyStageVars();
  for (const row of STUDIO_ROWS) {
    const input = stInputs.get(row.k);
    if (!input) continue;
    const v = row.set === 'stage' ? stg[row.k] : gal[row.k];
    input.value = v;
    paintRow(row, input, v);
  }
}

function openStudio() {
  studioEl.classList.add('open');
  studioEl.setAttribute('aria-hidden', 'false');
  $('#btn-studio').classList.add('on');
}
function closeStudio() {
  studioEl.classList.remove('open');
  studioEl.setAttribute('aria-hidden', 'true');
  $('#btn-studio').classList.remove('on');
}
$('#btn-studio').onclick = (e) => {
  e.stopPropagation();
  if (studioEl.classList.contains('open')) closeStudio(); else openStudio();
};
$('#st-close').onclick = (e) => { e.stopPropagation(); closeStudio(); };
studioEl.addEventListener('click', (e) => e.stopPropagation());
document.addEventListener('click', () => closeStudio());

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

// ---------- 播放链路步骤（右上角） ----------
const flowEl = $('#source-flow');
const flowSteps = $$('.flow-step');
const flowFill = $('#flow-fill');
let flowHideTimer = null;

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

let history = (() => {
  try { return JSON.parse(localStorage.getItem(HKEY) || '[]').slice(0, 8); } catch { return []; }
})();
let searchOpen = false;
let panelOpen = false;
let panelToken = 0;

function saveHistory() {
  try { localStorage.setItem(HKEY, JSON.stringify(history.slice(0, 8))); } catch {}
}

function pushHistory(q) {
  history = [q, ...history.filter(s => s !== q)].slice(0, 8);
  saveHistory();
}

function renderHistory() {
  const list = $('#hs-list');
  list.innerHTML = '';
  if (!history.length) {
    list.innerHTML = '<div class="hs-empty">还没有搜索记录</div>';
    return;
  }
  history.forEach((q) => {
    const row = document.createElement('div');
    row.className = 'hs-row';
    row.innerHTML = `<svg class="ico hs-clock"><use href="#i-clock" /></svg>
      <span class="hs-text">${escapeHtml(q)}</span>
      <button class="hs-del" title="删除"><svg class="ico"><use href="#i-close" /></svg></button>`;
    row.onclick = (e) => {
      if (e.target.closest('.hs-del')) return;
      INPUT.value = q;
      doSearch();
    };
    row.querySelector('.hs-del').onclick = (e) => {
      e.stopPropagation();
      history = history.filter(s => s !== q);
      saveHistory();
      closePanel().then(() => openPanel());
    };
    list.appendChild(row);
  });
}

function openSearch() {
  if (searchOpen) return;
  searchOpen = true;
  SHELL.classList.add('open');
  $('#titlebar').classList.add('searching');
  setTimeout(() => INPUT.focus(), 200);
  setTimeout(() => { if (searchOpen) openPanel(); }, 265);
}

function closeSearch() {
  if (!searchOpen) return;
  closePanel();
  setTimeout(() => {
    searchOpen = false;
    SHELL.classList.remove('open');
    $('#titlebar').classList.remove('searching');
    INPUT.blur();
  }, 180);
}

function openPanel() {
  if (panelOpen) return;
  panelOpen = true;
  renderHistory();
  PANEL.classList.add('open');
  PANEL.style.height = '0px';
  const token = ++panelToken;
  const rows = $$('.hs-row');
  const step = Math.min(73, 260 / Math.max(rows.length, 1));
  const h = PANEL.scrollHeight;
  requestAnimationFrame(() => {
    if (token !== panelToken) return;
    PANEL.style.height = h + 'px';
    rows.forEach((r, i) => {
      r.style.transitionDelay = (80 + i * step) + 'ms';
      r.classList.add('in');
    });
  });
}

function closePanel() {
  if (!panelOpen) return Promise.resolve();
  panelOpen = false;
  const token = ++panelToken;
  const rows = $$('.hs-row');
  rows.forEach((r, i) => {
    r.style.transitionDelay = Math.max(0, (rows.length - 1 - i) * 37) + 'ms';
    r.classList.remove('in');
    r.classList.add('out');
  });
  return new Promise(resolve => {
    setTimeout(() => {
      if (token !== panelToken) { resolve(); return; }
      PANEL.style.height = '0px';
      PANEL.classList.remove('open');
      setTimeout(() => {
        if (token !== panelToken) { resolve(); return; }
        $$('.hs-row').forEach(r => r.classList.remove('out'));
        resolve();
      }, 120);
    }, Math.max(140, rows.length * 37 + 110));
  });
}

$('#search-toggle').onclick = () => {
  if (!searchOpen) openSearch();
  else if (INPUT.value.trim()) doSearch();
  else closeSearch();
};
$('#search-clear').onclick = () => { INPUT.value = ''; INPUT.focus(); paintClearBtn(); };
$('#hs-clear').onclick = () => { history = []; saveHistory(); closePanel().then(() => openPanel()); };
INPUT.addEventListener('input', paintClearBtn);

function paintClearBtn() {
  $('#search-clear').classList.toggle('hidden', !INPUT.value);
}

document.addEventListener('pointerdown', (e) => {
  if (!searchOpen) return;
  if (e.target.closest('#search-shell')) return;
  closeSearch();
});

$$('.hero-chip').forEach(chip => {
  chip.onclick = () => {
    INPUT.value = chip.dataset.q || chip.textContent;
    paintClearBtn();
    openSearch();
    doSearch();
  };
});

async function doSearch() {
  const q = INPUT.value.trim();
  if (!q) return;
  pushHistory();
  closePanel();
  $('#search-status').textContent = '';
  $('#results').innerHTML = '';
  $('#skeleton').classList.remove('hidden');
  setFlow(0);
  try {
    const r = await api.search(q, 30);
    $('#skeleton').classList.add('hidden');
    if (r.errors && Object.keys(r.errors).length)
      $('#search-status').textContent = '部分目录异常：' + Object.entries(r.errors).map(([k, v]) => k + ' ' + v).join(' · ');
    renderSongs(r.songs, $('#results'), { queueTag: 'search:' + q });
    $('#tb-matrix').textContent = r.matrix;
    setFlow(1, 'run');
    setTimeout(() => { if (flowEl.dataset.state === 'run') resetFlow(); }, 2400);
  } catch (e) {
    $('#skeleton').classList.add('hidden');
    $('#search-status').textContent = '搜索失败：' + e.message;
    setFlow(0, 'error');
    setTimeout(resetFlow, 2600);
  }
}
INPUT.addEventListener('keydown', (e) => {
  if (e.key === 'Enter') doSearch();
  if (e.key === 'Escape') { e.stopPropagation(); closeSearch(); }
});

// ---------- 歌曲列表 ----------
function sourceTag(song) {
  const set = new Set(song.variants.map(v => v.source));
  return [...set].map(s => ({ tx: 'QQ', wy: '网易', kw: '酷我', kg: '酷狗' }[s] || s.toUpperCase())).join('·');
}

function renderSongs(songs, container, opts = {}) {
  container.innerHTML = '';
  songs.forEach((song, i) => {
    const row = document.createElement('div');
    row.className = 'song-row';
    row.style.animationDelay = Math.min(i * 26, 700) + 'ms';
    const cover = song.coverUrl || '';
    row.innerHTML = `
      <div class="song-index">${String(i + 1).padStart(2, '0')}</div>
      ${cover ? `<img class="song-cover" src="${cover}" loading="lazy" onerror="this.style.visibility='hidden'">` : '<div class="song-cover"></div>'}
      <div class="song-info">
        <div class="song-title">${escapeHtml(song.title)}</div>
        <div class="song-artist">${escapeHtml(song.artist)}${song.album ? ' · ' + escapeHtml(song.album) : ''}</div>
      </div>
      <div class="song-tags">
        <span class="tag src">${sourceTag(song)}</span>
        <span class="tag fav" title="收藏">♡</span>
      </div>
      <div class="song-dur">${song.durationMs ? fmtTime(song.durationMs / 1000) : ''}</div>`;
    const play = () => playFrom(songs, i, opts);
    row.querySelector('.song-info').onclick = play;
    const cov = row.querySelector('.song-cover');
    if (cov) cov.onclick = play;
    row.querySelector('.song-index').onclick = play;
    const fav = row.querySelector('.tag.fav');
    fav.onclick = async (e) => {
      e.stopPropagation();
      const on = await api.favorites.toggle(song);
      fav.textContent = on ? '♥' : '♡';
      fav.classList.toggle('on', on);
      syncFavButton(song, on);
    };
    api.favorites.is(song).then(on => { fav.textContent = on ? '♥' : '♡'; fav.classList.toggle('on', on); });
    container.appendChild(row);
  });
}

function escapeHtml(s) {
  return String(s || '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

function highlightPlaying() {
  const song = state.queue[state.index];
  $$('.song-row').forEach(row => row.classList.remove('playing'));
  if (!song) return;
  $$('.song-row').forEach(row => {
    const t = row.querySelector('.song-title');
    const a = row.querySelector('.song-artist');
    if (t && a && t.textContent === song.title && a.textContent.startsWith(song.artist)) row.classList.add('playing');
  });
}

// ---------- 播放链 ----------
let songRetryCount = 0;

async function playFrom(songs, index, opts = {}) {
  state.queue = songs;
  state.index = index;
  state.excluded = new Set();
  songRetryCount = 0;
  await playCurrent(songs[index], opts);
}

async function playCurrent(song, opts = {}) {
  const seq = ++state.resolveSeq;
  paintTrack(song);
  setFlow(1);
  highlightPlaying();

  let result = null, lastError = '';
  for (let round = 0; round < 3; round++) {
    setFlow(2);
    const r = await api.resolve(song, state.quality, [...state.excluded]);
    if (seq !== state.resolveSeq) return;
    if (r.ok) { result = r; break; }
    lastError = r.error;
    (r.trace || []).filter(l => l.route).forEach(l => state.excluded.add(l.route));
    if (round === 0 && state.quality === '320k') {
      state.quality = '128k';
      paintQuality();
      continue;
    }
    break;
  }

  if (!result) {
    setFlow(2, 'error');
    setTimeout(resetFlow, 2600);
    setTimeout(nextSong, 1500);
    return;
  }

  state.currentResult = result;
  setFlow(3);
  renderTrace(result.trace);

  audio.src = result.url;
  try {
    await audio.play();
    state.playing = true;
    setPlayUI(true);
    setFlow(4, 'done');
    api.markPlayback(result.songJson, result.quality, true, '', 1);
    loadLyrics(result.songJson);
    paintFavForCurrent();
  } catch (e) {
    handlePlaybackError(e);
  }
}

function handlePlaybackError(e) {
  if (state.currentResult) {
    api.markPlayback(state.currentResult.songJson, state.currentResult.quality, false, String(e.message || e), 0);
    state.excluded.add(state.currentResult.route);
    songRetryCount++;
    if (songRetryCount <= 3) {
      setFlow(2);
      playCurrent(state.queue[state.index]);
      return;
    }
  }
  songRetryCount = 0;
  nextSong(true);
}

function setPlayUI(playing) {
  // 主播放键与迷你条共用同一套 CSS path 形变，不需要换图标
  const big = $('#btn-play');
  if (big) {
    big.classList.toggle('playing', playing);
    big.setAttribute('aria-label', playing ? '暂停' : '播放');
  }
  $('#mini-play').classList.toggle('playing', playing);
  $('#mini-play').setAttribute('aria-label', playing ? '暂停' : '播放');
  galaxy().setPlaying(playing);
}

function nextSong() {
  if (!state.queue.length) return;
  if (state.mode === 'one' && state.currentResult) { audio.currentTime = 0; audio.play(); return; }
  playFrom(state.queue, (state.index + 1) % state.queue.length);
}
function prevSong() {
  if (!state.queue.length) return;
  playFrom(state.queue, (state.index - 1 + state.queue.length) % state.queue.length);
}

$('#btn-next').onclick = nextSong;
$('#btn-prev').onclick = prevSong;

function togglePlay() {
  if (!audio.src) {
    if (state.queue.length && state.index >= 0) playCurrent(state.queue[state.index]);
    return;
  }
  if (audio.paused) { audio.play(); state.playing = true; } else { audio.pause(); state.playing = false; }
  setPlayUI(state.playing);
}
$('#btn-play').onclick = togglePlay;
$('#mini-play').onclick = togglePlay;
$('#mini-prev').onclick = prevSong;
$('#mini-next').onclick = nextSong;

audio.addEventListener('playing', () => { songRetryCount = 0; state.playing = true; setPlayUI(true); });
audio.addEventListener('pause', () => { state.playing = false; setPlayUI(false); });
audio.addEventListener('ended', () => {
  api.markPlayback(state.currentResult?.songJson, state.currentResult?.quality, true, '', 1);
  if (state.mode === 'one') { audio.currentTime = 0; audio.play(); return; }
  nextSong();
});
audio.addEventListener('error', () => {
  if (!audio.src) return;
  const err = audio.error;
  handlePlaybackError(new Error(err ? 'audio error code=' + err.code : 'unknown audio error'));
});
audio.addEventListener('timeupdate', () => {
  const dur = audio.duration || 0;
  const pct = dur ? (audio.currentTime / dur) * 100 : 0;
  $('#pb-time').textContent = fmtTime(audio.currentTime);
  $('#pb-dur').textContent = fmtTime(dur);
  $('#pb-fill').style.width = pct + '%';
  $('#pb-knob').style.left = pct + '%';
  $('#mini-time').textContent = fmtTime(audio.currentTime);
  $('#mini-dur').textContent = fmtTime(dur);
  $('#mini-fill').style.width = pct + '%';
  syncLyrics(audio.currentTime);
});

function seekFrom(el, e) {
  if (!audio.duration) return;
  const rect = el.getBoundingClientRect();
  audio.currentTime = ((e.clientX - rect.left) / rect.width) * audio.duration;
}
$('#pb-track').addEventListener('pointerdown', (e) => seekFrom(e.currentTarget, e));
$('#mini-track').addEventListener('pointerdown', (e) => seekFrom(e.currentTarget, e));

// 音量
$('#vol-range').addEventListener('input', (e) => { audio.volume = Number(e.target.value) / 100; });

// 播放模式
const MODES = [
  { key: 'all', icon: '#i-repeat', label: '列表循环' },
  { key: 'one', icon: '#i-repeat1', label: '单曲循环' },
  { key: 'order', icon: '#i-shuffle', label: '随机播放' },
];
$('#btn-mode').onclick = () => {
  const i = MODES.findIndex(m => m.key === state.mode);
  const next = MODES[(i + 1) % MODES.length];
  state.mode = next.key;
  $('#mode-icon').setAttribute('href', next.icon);
  $('#btn-mode').title = next.label;
  $('#btn-mode').classList.toggle('on', next.key === 'one');
};

// ---------- 播放信息绘制 ----------
function paintTrack(song) {
  const cover = song.coverUrl || '';
  $('#pb-title').textContent = song.title;
  $('#pb-artist').textContent = song.artist + (song.album ? ' · ' + song.album : '');
  $('#pb-cover').src = cover;
  $('#mini-cover').src = cover;
  $('#mini-title').textContent = song.title;
  $('#mini-artist').textContent = song.artist;
  $('#np-title').textContent = song.title;
  $('#np-artist').textContent = song.artist + (song.album ? ' · ' + song.album : '');
  $('#np-lyrics').innerHTML = '<div class="np-empty">歌词加载中…</div>';
  paintFavForCurrent();
  refreshCoverColor(cover);
}

async function paintFavForCurrent() {
  const song = state.queue[state.index];
  if (!song) return;
  try {
    const on = await api.favorites.is(song);
    $('#btn-fav').classList.toggle('on', !!on);
  } catch {}
}
function syncFavButton(song, on) {
  if (state.queue[state.index] && state.queue[state.index].title === song.title) {
    $('#btn-fav').classList.toggle('on', !!on);
  }
}
$('#btn-fav').onclick = async () => {
  const song = state.queue[state.index];
  if (!song) return;
  const on = await api.favorites.toggle(song);
  $('#btn-fav').classList.toggle('on', !!on);
  paintFavForCurrent();
};
$('#btn-add').onclick = () => {
  const song = state.queue[state.index];
  if (!song) return;
  toast('已加入队列：' + song.title);
};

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
let uiIdleTimer = null;

let npSyncTimer = 0;
function syncDetailModeToGalaxy() {
  // three 模块可能还没加载完（首屏立刻点开详情）：等它出现后再补切一次
  if (window.__galaxy) { window.__galaxy.setMode('detail'); return; }
  clearInterval(npSyncTimer);
  npSyncTimer = setInterval(() => {
    if (!window.__galaxy) return;
    clearInterval(npSyncTimer);
    if (state.detailOpen) window.__galaxy.setMode('detail');
  }, 120);
  setTimeout(() => clearInterval(npSyncTimer), 8000);
}

function openDetail() {
  if (state.detailOpen) return;
  state.detailOpen = true;
  npEl.classList.add('open');
  npEl.setAttribute('aria-hidden', 'false');
  $('#app').classList.add('dimmed');
  galaxy().setMode('detail');
  syncDetailModeToGalaxy();
  wakeUi();
  startStage();
  if (state.lyrics) syncLyrics(audio.currentTime, true);
  else if (state.currentResult) loadLyrics(state.currentResult.songJson);
}

function closeDetail() {
  if (!state.detailOpen) return;
  state.detailOpen = false;
  npEl.classList.remove('open', 'ui', 'hot-top', 'hot-bottom');
  npEl.setAttribute('aria-hidden', 'true');
  $('#app').classList.remove('dimmed');
  stopStage();
  galaxy().setMode('home');
}

// 边缘热区：指针浮到顶部 / 底部才让玻璃控件渐显，离开即散
const EDGE_TOP = 92;
const EDGE_BOTTOM = 176;

function updateEdgeBand(y) {
  if (!state.detailOpen) return;
  const h = npEl.clientHeight || window.innerHeight;
  npEl.classList.toggle('hot-top', y >= 0 && y <= EDGE_TOP);
  npEl.classList.toggle('hot-bottom', y >= 0 && y >= h - EDGE_BOTTOM);
}

function wakeUi() {
  if (!state.detailOpen) return;
  npEl.classList.add('ui');
  clearTimeout(uiIdleTimer);
  uiIdleTimer = setTimeout(() => {
    if (!state.detailOpen) return;
    npEl.classList.remove('ui');
    const onEdge = npEl.classList.contains('hot-top') || npEl.classList.contains('hot-bottom');
    if (!isPointerOverControls && !onEdge) npEl.classList.remove('hot-top', 'hot-bottom');
  }, 2600);
}

let isPointerOverControls = false;
npEl.addEventListener('pointermove', (e) => {
  isPointerOverControls = !!e.target.closest('.mini, .glass-btn, .np-topbar');
  updateEdgeBand(e.clientY);
  wakeUi();
});
npEl.addEventListener('pointerleave', () => {
  clearTimeout(uiIdleTimer);
  isPointerOverControls = false;
  npEl.classList.remove('ui', 'hot-top', 'hot-bottom');
});

$('#np-back').onclick = closeDetail;
// 详情页也能开控制室：调歌词跟随 / 壁纸视差不用退回首页
$('#np-studio').onclick = (e) => { e.stopPropagation(); openStudio(); };

// ---------- 歌词舞台：随视角转动 + 点击跳转 ----------
const lyrWrap = document.querySelector('.np-lyrics-wrap');
const DEG = 180 / Math.PI;
let stageRaf = 0;
let lastStageKey = '';

function syncStageTransform() {
  const p = stageParams;
  const g = window.__galaxy;
  const o = (g && g.getOrbit) ? g.getOrbit() : { turn: 0, pitch: 0, radius: 0, baseRadius: 0 };
  const k = p.lyricFollow;
  const yaw = Math.max(-32, Math.min(32, o.turn * DEG * 0.95 * k));
  const pit = Math.max(-20, Math.min(20, -o.pitch * DEG * 0.72 * k));
  const dz = Math.max(-200, Math.min(200, (o.baseRadius - o.radius) * 0.55 * k));
  const key = yaw.toFixed(2) + '|' + pit.toFixed(2) + '|' + dz.toFixed(1);
  if (key !== lastStageKey) {
    lastStageKey = key;
    lyrWrap.style.transform =
      'rotateY(' + yaw.toFixed(2) + 'deg) rotateX(' + pit.toFixed(2) + 'deg) translateZ(' + dz.toFixed(1) + 'px)';
  }
  if (wallpaper && wallpaper.dataUrl && p.wpParallax > 0) {
    const px = -o.turn * 82 * p.wpParallax;
    const py = o.pitch * 64 * p.wpParallax;
    wpLayer.style.transform = 'translate3d(' + px.toFixed(1) + 'px, ' + py.toFixed(1) + 'px, 0)';
  }
}

function tickStage() {
  if (!state.detailOpen) { stageRaf = 0; return; }
  syncStageTransform();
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
  if (!dur) { toast('还没开始播放，先点一首歌'); return; }
  try {
    audio.currentTime = Math.max(0, Math.min(t + 0.02, dur - 0.2));
  } catch {
    toast('这个音源暂时不能跳转');
    return;
  }
  if (audio.paused) audio.play().catch(() => {});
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
$('#btn-lyrics').onclick = openDetail;

// 底部播放条整体即详情页入口（按钮 / 进度条 / 音量区仍走各自交互）
$('#playerbar').addEventListener('click', (e) => {
  if (e.target.closest('button, input, .pb-progress, .vol-wrap, .pb-chips')) return;
  openDetail();
});

document.addEventListener('keydown', (e) => {
  if (e.key !== 'Escape') return;
  // 控制室优先关闭，再退详情页
  if (studioEl.classList.contains('open')) { closeStudio(); return; }
  if (state.detailOpen) closeDetail();
});

// 详情页拖动旋转 / 滚轮缩放
let drag = null;
let dragDist = 0;   // 本次按下累计位移，用来区分「拖视角」和「点歌词」
npEl.addEventListener('pointerdown', (e) => {
  if (e.target.closest('.mini, .glass-btn, .np-topbar, .np-bottombar')) return;
  drag = { x: e.clientX, y: e.clientY, id: e.pointerId };
  dragDist = 0;
  npEl.setPointerCapture(e.pointerId);
  npEl.classList.add('dragging');
});
npEl.addEventListener('pointermove', (e) => {
  if (!drag) return;
  const dx = e.clientX - drag.x;
  const dy = e.clientY - drag.y;
  drag.x = e.clientX; drag.y = e.clientY;
  dragDist += Math.abs(dx) + Math.abs(dy);
  galaxy().orbitBy(dx, dy);
});
function endDrag(e) {
  if (!drag) return;
  drag = null;
  npEl.classList.remove('dragging');
  try { npEl.releasePointerCapture(e.pointerId); } catch {}
  // 下一帧后清零，保证同一轮 click 仍能读到位移
  setTimeout(() => { dragDist = 0; }, 0);
}
npEl.addEventListener('pointerup', endDrag);
npEl.addEventListener('pointercancel', endDrag);
npEl.addEventListener('wheel', (e) => {
  if (!state.detailOpen) return;
  e.preventDefault();
  galaxy().zoom(e.deltaY);
}, { passive: false });

// 双击详情页回到列表
npEl.addEventListener('dblclick', (e) => {
  if (e.target.closest('.mini, .glass-btn, .np-line')) return;
  closeDetail();
});

// ---------- 歌词 ----------
async function loadLyrics(songJson) {
  state.lyrics = null;
  $('#np-lyrics').innerHTML = '<div class="np-empty">歌词加载中…</div>';
  try {
    const r = await api.lyrics(songJson);
    if (!r || !r.lrc) { $('#np-lyrics').innerHTML = '<div class="np-empty">暂无歌词</div>'; return; }
    const lines = parseLrc(r.lrc);
    if (!lines.length) { $('#np-lyrics').innerHTML = '<div class="np-empty">暂无歌词</div>'; return; }
    state.lyrics = { lines, index: -1 };
    const box = $('#np-lyrics');
    box.innerHTML = '';
    lines.forEach((l) => {
      const div = document.createElement('div');
      div.className = 'np-line';
      div.dataset.t = String(l.time);
      div.textContent = l.text || '·';
      box.appendChild(div);
    });
  } catch {
    $('#np-lyrics').innerHTML = '<div class="np-empty">歌词加载失败</div>';
  }
}

function parseLrc(text) {
  const out = [];
  for (const line of String(text || '').replace(/\r/g, '').split('\n')) {
    const times = [...line.matchAll(/\[(\d+):(\d+)(?:[.:](\d+))?\]/g)];
    if (!times.length) continue;
    // 去掉时间轴、QQ 逐字标记 <mm:ss.xx>，并压缩空白
    const content = line
      .replace(/\[[^\]]*\]/g, '')
      .replace(/<\d+:\d+(?:[.:]\d+)?>/g, '')
      .replace(/\s+/g, ' ')
      .trim();
    if (!content) continue;
    for (const m of times) {
      const frac = m[3] ? parseInt(m[3], 10) / (m[3].length >= 3 ? 1000 : 100) : 0;
      const t = parseInt(m[1], 10) * 60 + parseInt(m[2], 10) + frac;
      if (t < 0.4 && / - /.test(content)) continue;   // 抬头行：[00:00.00]歌名 - 歌手
      out.push({ time: t, text: content });
    }
  }
  return out.sort((a, b) => a.time - b.time);
}

function syncLyrics(cur, force = false) {
  const L = state.lyrics;
  if (!L || !L.lines.length) return;
  let idx = -1;
  for (let i = 0; i < L.lines.length; i++) if (L.lines[i].time <= cur + 0.25) idx = i;
  if (idx === L.index && !force) return;
  L.index = idx;
  const box = $('#np-lyrics');
  const nodes = box.children;
  for (let i = 0; i < nodes.length; i++) {
    nodes[i].classList.toggle('current', i === idx);
    nodes[i].classList.toggle('near', Math.abs(i - idx) === 1);
    nodes[i].classList.toggle('past', i < idx - 1);
  }
  if (idx >= 0 && nodes[idx]) {
    const line = nodes[idx];
    const target = line.offsetTop + line.offsetHeight / 2 - box.parentElement.clientHeight * 0.46;
    box.style.transform = 'translateY(' + (-Math.max(0, target)) + 'px)';
  }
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
async function renderPlaylists() {
  const list = await api.playlists.list();
  const grid = $('#playlist-list');
  $('#playlist-detail').classList.add('hidden');
  grid.classList.remove('hidden');
  grid.innerHTML = '';
  if (!list.length) grid.innerHTML = '<div class="status-line">还没有歌单。粘贴四平台歌单分享链接导入，或导入 .lunaxyplaylist 文件。</div>';
  list.forEach((p, i) => {
    const card = document.createElement('div');
    card.className = 'pl-card';
    card.style.animationDelay = Math.min(i * 40, 600) + 'ms';
    card.innerHTML = `
      <div class="pl-name">${escapeHtml(p.name)}</div>
      <div class="pl-meta"><span>${p.count} 首 · ${{ wy: '网易', tx: 'QQ', kw: '酷我', kg: '酷狗', lunaxy: 'Lunaxy' }[p.source] || p.source}</span>
      <span class="pl-del" title="删除">✕</span></div>`;
    card.onclick = async () => {
      const detail = await api.playlists.get(p.id);
      if (!detail) return;
      grid.classList.add('hidden');
      $('#playlist-detail').classList.remove('hidden');
      $('#playlist-name').textContent = detail.name + ' · ' + detail.songs.length + ' 首';
      renderSongs(detail.songs, $('#playlist-songs'));
    };
    card.querySelector('.pl-del').onclick = async (e) => {
      e.stopPropagation();
      await api.playlists.remove(p.id);
      renderPlaylists();
    };
    grid.appendChild(card);
  });
}

$('#import-btn').onclick = async () => {
  const input = $('#import-input').value.trim();
  if (!input) return;
  $('#import-status').textContent = '导入中…';
  const r = await api.playlists.import(input);
  if (r.ok) {
    $('#import-status').textContent = `✓ 已导入「${r.name}」${r.count} 首`;
    $('#import-input').value = '';
    renderPlaylists();
  } else {
    $('#import-status').textContent = '✕ ' + r.error;
  }
};
$('#playlist-back').onclick = () => renderPlaylists();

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
window.addEventListener('load', () => { applyAppearance(); applyStageVars(); applyWallpaper(); syncStudio(); });
window.addEventListener('resize', () => placeNavPill(false));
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
