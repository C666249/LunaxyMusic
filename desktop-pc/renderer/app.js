// Lunaxy PC 渲染端逻辑（FMV 运动语言 + 矩阵播放链驱动）
'use strict';

const $ = (sel) => document.querySelector(sel);
const $$ = (sel) => [...document.querySelectorAll(sel)];
const api = window.lunaxy;

const fmtTime = (s) => {
  s = Math.max(0, Math.floor(s || 0));
  return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0');
};

// ---------- 全局状态 ----------
const state = {
  queue: [],          // Song JSON 数组
  index: -1,
  playing: false,
  quality: '128k',
  excluded: new Set(), // 当前歌曲本轮已失败路线
  currentResult: null,
  resolveSeq: 0,
  lyrics: null,
};

const audio = $('#audio');

// ---------- 标题栏 ----------
$('#btn-min').onclick = () => api.window.minimize();
$('#btn-max').onclick = () => api.window.maximize();
$('#btn-close').onclick = () => api.window.close();

// ---------- 导航 ----------
$$('.nav-item[data-page]').forEach(btn => {
  btn.onclick = () => {
    $$('.nav-item[data-page]').forEach(b => b.classList.remove('active'));
    btn.classList.add('active');
    $$('.page').forEach(p => p.classList.remove('active'));
    $('#page-' + btn.dataset.page).classList.add('active');
    if (btn.dataset.page === 'matrix') refreshMatrix();
    if (btn.dataset.page === 'favorites') renderFavorites();
    if (btn.dataset.page === 'playlists') renderPlaylists();
  };
});

// ---------- 音质切换 ----------
(async () => {
  const s = await api.settings.get();
  state.quality = s.quality;
  $('#quality-label').textContent = s.quality;
})();
$('#quality-toggle').onclick = async () => {
  const next = state.quality === '128k' ? '320k' : '128k';
  state.quality = next;
  await api.settings.set({ quality: next });
  $('#quality-label').textContent = next;
};

// ---------- 源流动节点（V92 SourceFlow 移植） ----------
const sfNodes = $$('.sf-node');
function flowPulse(step) {
  sfNodes.forEach((n, i) => {
    n.classList.remove('pulse', 'active', 'done');
    if (i < step) n.classList.add('done');
    else if (i === step) n.classList.add('pulse', 'active');
  });
  if (step >= 4) sfNodes.forEach(n => { n.classList.add('done'); n.classList.remove('active', 'pulse'); });
}

// ---------- 搜索 ----------
async function doSearch() {
  const q = $('#search-input').value.trim();
  if (!q) return;
  $('#search-status').textContent = '';
  $('#results').innerHTML = '';
  $('#skeleton').classList.remove('hidden');
  try {
    const r = await api.search(q, 30);
    $('#skeleton').classList.add('hidden');
    if (r.errors && Object.keys(r.errors).length)
      $('#search-status').textContent = '部分目录异常：' + Object.entries(r.errors).map(([k, v]) => k + ' ' + v).join(' · ');
    renderSongs(r.songs, $('#results'), { queueTag: 'search:' + q });
    $('#tb-matrix').textContent = r.matrix;
  } catch (e) {
    $('#skeleton').classList.add('hidden');
    $('#search-status').textContent = '搜索失败：' + e.message;
  }
}
$('#search-btn').onclick = doSearch;
$('#search-input').addEventListener('keydown', e => { if (e.key === 'Enter') doSearch(); });

// ---------- 歌曲列表渲染（disclosure cascade） ----------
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
      <div class="song-index">${i + 1}</div>
      ${cover ? `<img class="song-cover" src="${cover}" loading="lazy" onerror="this.style.visibility='hidden'">` : '<div class="song-cover"></div>'}
      <div class="song-info">
        <div class="song-title">${escapeHtml(song.title)}</div>
        <div class="song-artist">${escapeHtml(song.artist)}${song.album ? ' · ' + escapeHtml(song.album) : ''}</div>
      </div>
      <div class="song-tags">
        <span class="tag src">${sourceTag(song)}</span>
        <span class="tag fav">♡</span>
      </div>
      <div class="song-dur">${song.durationMs ? fmtTime(song.durationMs / 1000) : ''}</div>`;
    row.querySelector('.song-info').onclick = () => playFrom(songs, i, opts);
    row.querySelector('.song-cover') && (row.querySelector('.song-cover').onclick = () => playFrom(songs, i, opts));
    row.querySelector('.song-index').onclick = () => playFrom(songs, i, opts);
    const fav = row.querySelector('.tag.fav');
    fav.onclick = async (e) => {
      e.stopPropagation();
      const on = await api.favorites.toggle(song);
      fav.textContent = on ? '♥' : '♡';
      fav.classList.toggle('on', on);
    };
    api.favorites.is(song).then(on => { fav.textContent = on ? '♥' : '♡'; fav.classList.toggle('on', on); });
    container.appendChild(row);
  });
}

function escapeHtml(s) {
  return String(s || '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

// ---------- 播放链驱动 ----------
let songRetryCount = 0;

async function playFrom(songs, index, opts = {}) {
  state.queue = songs;
  state.index = index;
  const song = songs[index];
  state.excluded = new Set();
  songRetryCount = 0;
  await playCurrent(song, opts);
}

async function playCurrent(song, opts = {}) {
  const seq = ++state.resolveSeq;
  flowPulse(0);
  $('#pb-title').textContent = song.title;
  $('#pb-artist').textContent = song.artist;
  $('#pb-cover').src = song.coverUrl || '';
  $('#fs-cover').src = song.coverUrl || '';
  $('#fs-title').textContent = song.title;
  $('#fs-artist').textContent = song.artist;
  $('#pb-route').textContent = '矩阵求解中…';
  $('#play-icon').textContent = '▸';

  flowPulse(1);
  let result = null, lastError = '';
  for (let round = 0; round < 3; round++) {
    flowPulse(2);
    const r = await api.resolve(song, state.quality, [...state.excluded]);
    if (seq !== state.resolveSeq) return; // 已切歌
    if (r.ok) { result = r; break; }
    lastError = r.error;
    // 把本轮已经试过的路线加入排除集，下一轮换路线求解
    (r.trace || []).filter(l => l.route).forEach(l => state.excluded.add(l.route));
    if (round === 0 && state.quality === '320k') {
      // 低音质兑底（lowerQualityMayHelp 语义）
      state.quality = '128k';
      $('#quality-label').textContent = state.quality;
      continue;
    }
    break;
  }

  if (!result) {
    flowPulse(2);
    $('#pb-route').textContent = '✕ ' + lastError;
    $('#play-icon').textContent = '▶';
    setTimeout(nextSong, 1500);
    return;
  }

  state.currentResult = result;
  flowPulse(3);
  $('#pb-route').textContent = `${result.providerLabel} · ${result.route.replace('/', ' × ').replace(/\/\d+k/, ' ' + state.quality)}`;
  renderTrace(result.trace);

  audio.src = result.url;
  try {
    await audio.play();
    state.playing = true;
    setPlayUI(true);
    flowPulse(4);
    api.markPlayback(result.songJson, result.quality, true, '', audio.currentTime ? 1 : 1);
    loadLyrics(result.songJson);
  } catch (e) {
    handlePlaybackError(e);
  }
}

function handlePlaybackError(e) {
  if (state.currentResult) {
    api.markPlayback(state.currentResult.songJson, state.currentResult.quality, false, String(e.message || e), 0);
    // READY URL 是临时快速路径（上游常为一次性链接）：对同一首歌重新求解矩阵，
    // 把已失效路线加入排除集，最多重试 3 轮（对应安卓版"失效后重新求解 Matrix"语义）
    state.excluded.add(state.currentResult.route);
    songRetryCount++;
    if (songRetryCount <= 3) {
      $('#pb-route').textContent = '路线失效，矩阵重新求解… 第 ' + songRetryCount + ' 轮';
      playCurrent(state.queue[state.index]);
      return;
    }
  }
  songRetryCount = 0;
  nextSong(true);
}

function setPlayUI(playing) {
  $('#play-icon').textContent = playing ? '❚❚' : '▶';
  $('.pb-cover').classList.toggle('spin', playing);
  $('#fs-vinyl').classList.toggle('spin', playing);
  window.__galaxy && window.__galaxy.setPlaying(playing);
}

function nextSong(auto = false) {
  if (!state.queue.length) return;
  const next = (state.index + 1) % state.queue.length;
  playFrom(state.queue, next);
}
function prevSong() {
  if (!state.queue.length) return;
  const prev = (state.index - 1 + state.queue.length) % state.queue.length;
  playFrom(state.queue, prev);
}
$('#btn-next').onclick = () => nextSong();
$('#btn-prev').onclick = () => prevSong();
$('#btn-play').onclick = () => {
  if (!audio.src) {
    if (state.queue.length && state.index >= 0) playCurrent(state.queue[state.index]);
    return;
  }
  if (audio.paused) { audio.play(); state.playing = true; } else { audio.pause(); state.playing = false; }
  setPlayUI(state.playing);
};
audio.addEventListener('playing', () => { songRetryCount = 0; state.playing = true; setPlayUI(true); });
audio.addEventListener('ended', () => { api.markPlayback(state.currentResult?.songJson, state.currentResult?.quality, true, '', 1); nextSong(); });
audio.addEventListener('error', (e) => {
  const err = audio.error;
  const msg = err ? 'audio error code=' + err.code : 'unknown audio error';
  if (audio.src) handlePlaybackError(new Error(msg));
});
audio.addEventListener('timeupdate', () => {
  const dur = audio.duration || 0;
  $('#pb-time').textContent = fmtTime(audio.currentTime);
  $('#pb-dur').textContent = fmtTime(dur);
  $('#pb-fill').style.width = (dur ? (audio.currentTime / dur) * 100 : 0) + '%';
  syncLyrics(audio.currentTime);
});
$('#pb-track').onclick = (e) => {
  if (!audio.duration) return;
  const rect = e.currentTarget.getBoundingClientRect();
  audio.currentTime = ((e.clientX - rect.left) / rect.width) * audio.duration;
};

// 双击底部播放条打开全屏
$('#playerbar').addEventListener('dblclick', (e) => {
  if (e.target.closest('.ctl') || e.target.closest('#pb-track')) return;
  $('#fullscreen').classList.remove('hidden');
  requestAnimationFrame(() => $('#fullscreen').classList.add('show'));
});
$('#fullscreen').addEventListener('click', (e) => {
  if (e.target === $('#fullscreen') || e.target.closest('.fs-left')) {
    $('#fullscreen').classList.remove('show');
    setTimeout(() => $('#fullscreen').classList.add('hidden'), 380);
  }
});
$('#fs-fav').onclick = async () => {
  if (state.index < 0) return;
  const on = await api.favorites.toggle(state.queue[state.index]);
  $('#fs-fav').textContent = on ? '♥' : '♡';
  $('#fs-fav').classList.toggle('on', on);
};

// ---------- 歌词（LRC 解析 + 卡拉OK扫光） ----------
async function loadLyrics(songJson) {
  state.lyrics = null;
  $('#lyrics').innerHTML = '';
  try {
    const r = await api.lyrics(songJson);
    if (!r.lrc) return;
    const lines = parseLrc(r.lrc);
    state.lyrics = { lines, index: -1 };
    const box = $('#lyrics');
    lines.forEach((l, i) => {
      const div = document.createElement('div');
      div.className = 'lyric-line';
      div.textContent = l.text || '·';
      box.appendChild(div);
    });
  } catch {}
}

function parseLrc(text) {
  const out = [];
  for (const line of String(text).split(/\r?\n/)) {
    const times = [...line.matchAll(/\[(\d+):(\d+)(?:[.:](\d+))?\]/g)];
    const content = line.replace(/\[[^\]]*\]/g, '').trim();
    for (const m of times) {
      const t = parseInt(m[1]) * 60 + parseInt(m[2]) + (m[3] ? parseInt(m[3]) / (m[3].length >= 3 ? 1000 : 100) : 0);
      if (content) out.push({ time: t, text: content });
    }
  }
  return out.sort((a, b) => a.time - b.time);
}

function syncLyrics(cur) {
  const L = state.lyrics;
  if (!L || !L.lines.length) return;
  let idx = -1;
  for (let i = 0; i < L.lines.length; i++) if (L.lines[i].time <= cur + 0.2) idx = i;
  if (idx === L.index) return;
  L.index = idx;
  const box = $('#lyrics');
  const nodes = box.children;
  for (let i = 0; i < nodes.length; i++) {
    nodes[i].classList.toggle('current', i === idx);
    nodes[i].classList.toggle('near', Math.abs(i - idx) === 1);
  }
  if (idx >= 0 && nodes[idx]) {
    const target = nodes[idx].offsetTop - box.clientHeight * 0.42 + nodes[idx].offsetHeight / 2;
    box.style.transform = 'translateY(' + (-Math.max(0, target + box.clientHeight * 0.42)) + 'px)';
  }
}

// ---------- 矩阵 trace 渲染（FMV disclosure cascade） ----------
function renderTrace(lines) {
  $('#last-trace-title').textContent = '最近一次矩阵求解轨迹';
  const box = $('#last-trace');
  box.innerHTML = '';
  (lines || []).slice(-24).forEach((l, i) => {
    const div = document.createElement('div');
    const cls = l.tag.includes('fail') || l.tag.includes('reject') ? 't-fail' : (l.tag.includes('candidate') && l.msg.includes('通过') || l.tag === 'audio-candidate' ? 't-ok' : '');
    div.className = 'trace-line ' + cls;
    div.style.animationDelay = Math.min(i * 24, 600) + 'ms';
    div.innerHTML = `<span class="t-tag">[${l.tag}]</span>${escapeHtml(l.msg)}`;
    box.appendChild(div);
  });
}

// ---------- 收藏页 ----------
async function renderFavorites() {
  const songs = await api.favorites.list();
  renderSongs(songs, $('#favorites'));
  if (!songs.length) $('#favorites').innerHTML = '<div class="status-line">还没有收藏。播放时点 ♫ 标签即可收藏。</div>';
}

// ---------- 歌单页 ----------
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

// 初始化矩阵徽章
api.matrix.status().then(s => { $('#tb-matrix').textContent = s.compact; });

// 调试自动化：搜索并播放第一首（LUNAXY_DEBUG=1 时由主进程触发）
window.__autoTest = async () => {
  $('#search-input').value = '晴天 周杰伦';
  await doSearch();
  await new Promise(r => setTimeout(r, 1200));
  const first = $('#results .song-row .song-info');
  if (first) first.click();
  return 'autoplay-started';
};
