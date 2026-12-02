// 预览用 mock：只服务于本地无头浏览器截图，不进入打包产物。
(function () {
  const cover = (i) => 'data:image/svg+xml;utf8,' + encodeURIComponent(
    '<svg xmlns="http://www.w3.org/2000/svg" width="96" height="96">' +
    '<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">' +
    '<stop offset="0" stop-color="hsl(' + (i * 47 % 360) + ',68%,58%)"/>' +
    '<stop offset="1" stop-color="#0a0a14"/></linearGradient></defs>' +
    '<rect width="96" height="96" fill="url(#g)"/></svg>'
  );

  // 演示壁纸：一张有明暗层次的渐变图，方便看压暗/模糊是否真的生效
  const wpDemo = () => 'data:image/svg+xml;utf8,' + encodeURIComponent(
    '<svg xmlns="http://www.w3.org/2000/svg" width="1600" height="900">' +
    '<defs><linearGradient id="a" x1="0" y1="0" x2="1" y2="1">' +
    '<stop offset="0" stop-color="#2b1b4a"/><stop offset=".48" stop-color="#8a3f6e"/>' +
    '<stop offset="1" stop-color="#123b4a"/></linearGradient></defs>' +
    '<rect width="1600" height="900" fill="url(#a)"/>' +
    '<circle cx="1210" cy="215" r="185" fill="#ff9a5c" opacity=".55"/>' +
    '<circle cx="300" cy="720" r="300" fill="#3fa9ff" opacity=".32"/>' +
    '<circle cx="760" cy="470" r="120" fill="#ffe0a8" opacity=".28"/></svg>'
  );

  const titles = [
    ['晴天', '周杰伦', '叶惠美'],
    ['November Rain', 'Guns N\' Roses', 'Use Your Illusion I'],
    ['夜曲', '周杰伦', '十一月的萧邦'],
    ['光年之外', '邓紫棋', '光年之外'],
    ['Yellow', 'Coldplay', 'Parachutes'],
    ['海底', '一支榴莲', '海底'],
    ['稻香', '周杰伦', '魔杰座'],
    ['Fix You', 'Coldplay', 'X&Y'],
    ['兰亭序', '周杰伦', '魔杰座'],
    ['起风了', '买辣椒也用券', '起风了'],
    ['橘子海', '橘子海', '浪潮'],
    ['The Scientist', 'Coldplay', 'A Rush of Blood'],
  ];

  const songs = titles.map((t, i) => ({
    key: 'mock-' + i,
    title: t[0],
    artist: t[1],
    album: t[2],
    durationMs: 180000 + i * 17000,
    coverUrl: cover(i),
    variants: [
      { source: 'tx', sourceId: 'tx' + i, label: 'QQ' },
      { source: 'kw', sourceId: 'kw' + i, label: '酷我' },
    ],
  }));

  const lrc = [
    '[00:00.00]作词 : 周杰伦',
    '[00:02.00]作曲 : 周杰伦',
    '[00:06.00]故事的小黄花',
    '[00:10.50]从出生那年就飘着',
    '[00:15.00]童年的荡秋千',
    '[00:19.50]随记忆一直晃到现在',
    '[00:24.00]吹着前奏望着天空',
    '[00:28.50]我想起花瓣试着掉落',
    '[00:33.00]为你翘课的那一天',
    '[00:37.50]花落的那一天',
    '[00:41.00]教室的那一间',
    '[00:44.50]我怎么看不见',
    '[00:48.00]消失的下雨天',
    '[00:51.50]我好想再淋一遍',
    '[00:55.00]没想到失去的勇气我还留着',
    '[01:00.00]好想再问一遍',
    '[01:04.00]你会等待还是离开',
  ].join('\n');

  const delays = (ms) => new Promise((r) => setTimeout(r, ms));

  window.lunaxy = {
    search: async () => {
      await delays(420);
      return { songs, errors: {}, matrix: 'V4 · 4 平台 3/3 READY' };
    },
    resolve: async () => {
      await delays(760);
      return {
        ok: true,
        url: 'http://127.0.0.1:5178/__silence.wav',
        route: 'qdy/tx/320k',
        providerId: 'qdy',
        providerLabel: '全豆要 QDY',
        quality: '320k',
        trace: [
          { tag: 'matrix', msg: '预算 20s / 18 格 / 14 次尝试' },
          { tag: 'candidate', msg: 'tx · 全豆要 通过' },
          { tag: 'audio-candidate', msg: 'READY 320k' },
        ],
        songJson: songs[0],
      };
    },
    markPlayback: async () => true,
    playlists: {
      list: async () => [
        { id: 1, name: '深夜星河', count: 28, source: 'wy' },
        { id: 2, name: '通勤循环', count: 41, source: 'tx' },
        { id: 3, name: '雨天钢琴', count: 16, source: 'kw' },
      ],
      get: async () => ({ name: '深夜星河', songs }),
      import: async () => ({ ok: true, name: '深夜星河', count: 28 }),
      remove: async () => true,
      export: async () => '',
    },
    favorites: {
      list: async () => songs.slice(0, 4),
      toggle: async () => true,
      is: async () => false,
    },
    settings: { get: async () => ({ quality: '128k' }), set: async (s) => s },
    matrix: {
      status: async () => ({
        compact: 'V4 · 4 平台 3/3 READY',
        providers: [
          { label: '全豆要 QDY', capability: 'flac/320k', ok: 3, platforms: [{ label: 'QQ', ok: 2, cooling: false, learning: 0.12 }, { label: '网易', ok: 1, cooling: false, learning: 0 }, { label: '酷我', ok: 0, cooling: true, cooldownSec: 42 }, { label: '酷狗', ok: 1, cooling: false, learning: -0.04 }] },
          { label: 'Huibq', capability: '320k', ok: 2, platforms: [{ label: 'QQ', ok: 1, cooling: false, learning: 0.03 }, { label: '网易', ok: 1, cooling: false, learning: 0 }, { label: '酷我', ok: 1, cooling: false, learning: 0 }, { label: '酷狗', ok: 0, cooling: false, learning: -0.2 }] },
          { label: 'Juhe 聚合', capability: '128k', ok: 1, platforms: [{ label: 'QQ', ok: 0, cooling: true, cooldownSec: 18 }, { label: '网易', ok: 1, cooling: false, learning: 0.06 }, { label: '酷我', ok: 0, cooling: false, learning: 0 }, { label: '酷狗', ok: 0, cooling: false, learning: 0 }] },
        ],
      }),
      resetLearning: async () => true,
    },
    lyrics: async () => ({ lrc, yrc: '' }),
    wallpaper: {
      pick: async () => ({
        ok: true, dataUrl: wpDemo(), name: 'demo-wallpaper.svg',
        width: 1600, height: 900, bytes: 640 * 1024,
      }),
    },
    // 预览里用 SVG 封面自带的色相近似模拟"取封面主色"
    coverColor: async (url) => {
      const m = /hsl\((\d+),/.exec(decodeURIComponent(url || ''));
      if (!m) return null;
      const h = Number(m[1]) / 360;
      const hsl2rgb = (hh, s, l) => {
        const f = (n) => {
          const k = (n + hh * 12) % 12;
          const a = s * Math.min(l, 1 - l);
          return l - a * Math.max(-1, Math.min(k - 3, 9 - k, 1));
        };
        return [f(0), f(8), f(4)].map((v) => Math.round(v * 255));
      };
      const [r, g, b] = hsl2rgb(h, 0.68, 0.5);
      return { r, g, b };
    },
    window: { minimize() {}, maximize() {}, close() {} },
  };

  // 截图模式：禁用过渡，直接呈现最终状态，避免无头浏览器把动画拍在半途
  if (new URLSearchParams(location.search).get('nomotion') === '1') {
    const st = document.createElement('style');
    st.textContent = '*,*::before,*::after{transition-duration:0s!important;transition-delay:0s!important;animation-duration:0s!important;animation-delay:0s!important}';
    document.addEventListener('DOMContentLoaded', () => document.head.appendChild(st));
  }
  // 只拍星河：?bare=1 时隐藏详情页所有覆盖层
  if (new URLSearchParams(location.search).get('bare') === '1') {
    const st2 = document.createElement('style');
    st2.textContent = '#nowplaying > * { display: none !important; }';
    document.addEventListener('DOMContentLoaded', () => document.head.appendChild(st2));
  }
  // 外观预设注入：?preset=spiral|dust&follow=1
  {
    const q = new URLSearchParams(location.search);
    const preset = q.get('preset');
    if (preset) {
      try {
        localStorage.setItem('lunaxy.appearance.v1', JSON.stringify({
          preset: preset === 'dust' ? 'dust' : 'spiral',
          follow: q.get('follow') === '1',
        }));
      } catch {}
    }
  }

  // ---- 演示驱动：?demo=results|playing|search|detail ----
  const demo = new URLSearchParams(location.search).get('demo');

  // 调试读数：?dbg=1 时把调色板/封面主色打到页面上
  if (new URLSearchParams(location.search).get('dbg') === '1') {
    document.addEventListener('DOMContentLoaded', () => {
      setTimeout(() => {
        const d = document.createElement('pre');
        d.style.cssText = 'position:fixed;left:8px;top:120px;z-index:9999;color:#7f7;font:13px monospace;line-height:1.5;background:#000c;padding:10px;border-radius:8px';
        const pal = window.__galaxy && window.__galaxy.getPalette ? window.__galaxy.getPalette() : 'no galaxy';
        const par = window.__galaxy && window.__galaxy.getParams ? window.__galaxy.getParams() : 'no params';
        const cov = document.querySelector('#pb-cover');
        const rectOf = (sel) => {
          const e = document.querySelector(sel);
          if (!e) return 'na';
          const b = e.getBoundingClientRect();
          return 'cx=' + Math.round(b.left + b.width / 2) + ' cy=' + Math.round(b.top + b.height / 2) + ' ' + Math.round(b.width) + 'x' + Math.round(b.height);
        };
        const rects = 'prev ' + rectOf('#btn-prev') + ' | playBtn ' + rectOf('#btn-play') + ' | playSvg ' + rectOf('#btn-play .mp-ico') + ' | next ' + rectOf('#btn-next');
        const mrects = 'mini prev ' + rectOf('#mini-prev') + ' | playBtn ' + rectOf('#mini-play') + ' | playSvg ' + rectOf('#mini-play .mp-ico') + ' | next ' + rectOf('#mini-next');
        const box = document.querySelector('#np-lyrics');
        const lyrInfo = box
          ? 'lines=' + box.querySelectorAll('.np-line').length
            + ' current=' + JSON.stringify((box.querySelector('.np-line.current') || {}).textContent || '')
            + ' html=' + JSON.stringify(box.innerHTML.slice(0, 100))
          : 'no box';
        const wpInfo = (() => {
          const w = document.getElementById('wallpaper');
          const i = document.getElementById('wp-img');
          if (!w || !i) return 'no wp';
          const cs = getComputedStyle(w);
          return 'cls=' + (w.className || '-') + ' op=' + cs.opacity
            + ' nat=' + i.naturalWidth + 'x' + i.naturalHeight;
        })();
        d.textContent = 'palette ' + JSON.stringify(pal) + '\nparams ' + JSON.stringify(par) + '\ndebug ' + JSON.stringify(window.__galaxy && window.__galaxy.getDebug ? window.__galaxy.getDebug() : 'n/a') + '\n' + rects + '\n' + mrects + '\nlyrics ' + lyrInfo + '\nwp ' + wpInfo + '\nseek=' + (document.body.dataset.seek || '-') + '\nnp=' + (document.getElementById('nowplaying').classList.contains('open') ? 'open' : 'closed') + '\nappearance ' + localStorage.getItem('lunaxy.appearance.v1') + '\nstudio ' + localStorage.getItem('lunaxy.galaxy.params.v1') + '\ncover ' + (cov ? cov.getAttribute('src').slice(0, 60) : 'none');
        document.body.appendChild(d);
      }, 4600);
    });
  }

  // ?zoom=2 放大整页，便于截图检查小尺寸图标的对齐细节
  const zoomArg = new URLSearchParams(location.search).get('zoom');
  if (zoomArg) {
    document.addEventListener('DOMContentLoaded', () => {
      document.documentElement.style.zoom = zoomArg;
    });
  }

  // ?mag=2 只把底部播放条放大（不改布局，纯放大镜），用来核对图标对齐
  const magArg = new URLSearchParams(location.search).get('mag');
  if (magArg) {
    document.addEventListener('DOMContentLoaded', () => {
      const pb = document.getElementById('playerbar');
      if (pb) { pb.style.transform = 'scale(' + magArg + ')'; pb.style.transformOrigin = '50% 100%'; }
      const mini = document.querySelector('#nowplaying .mini');
      if (mini) { mini.style.transform = 'scale(' + magArg + ')'; mini.style.transformOrigin = '50% 100%'; }
    });
  }

  // ?bars=1 强制播放态（两条竖杠），用于核对暂停图标的对齐
  const barsArg = new URLSearchParams(location.search).get('bars');
  if (barsArg) {
    document.addEventListener('DOMContentLoaded', () => {
      const f = () => {
        document.querySelectorAll('#btn-play, #mini-play').forEach((b) => b.classList.add('playing'));
      };
      setTimeout(f, 300);
      setTimeout(f, 1500);
    });
  }

  // ?p_density=0.3&p_spin=2 直接把控制室参数打进去，用来验证滑块真的生效
  const pArgs = new URLSearchParams(location.search);
  const pPatch = {};
  pArgs.forEach((v, k) => { if (k.indexOf('p_') === 0) pPatch[k.slice(2)] = Number(v); });
  if (Object.keys(pPatch).length) {
    document.addEventListener('DOMContentLoaded', () => {
      setTimeout(() => {
        if (window.__galaxy && window.__galaxy.setParams) window.__galaxy.setParams(pPatch);
      }, 1400);
    });
  }

  // ?s_wpDim=0.2&s_lyricFollow=1.4 注入舞台参数（app.js 启动时读 localStorage）
  const sPatch = {};
  pArgs.forEach((v, k) => { if (k.indexOf('s_') === 0) sPatch[k.slice(2)] = Number(v); });
  if (Object.keys(sPatch).length) {
    try {
      const cur = JSON.parse(localStorage.getItem('lunaxy.stage.v1') || '{}') || {};
      localStorage.setItem('lunaxy.stage.v1', JSON.stringify({ ...cur, ...sPatch }));
    } catch {}
  }

  // ?wp=1 自动套一张演示壁纸
  if (pArgs.get('wp') === '1') {
    try {
      localStorage.setItem('lunaxy.wallpaper.v1', JSON.stringify({
        dataUrl: wpDemo(), name: 'demo-wallpaper.svg',
        width: 1600, height: 900, bytes: 640 * 1024,
      }));
    } catch {}
  }

  if (!demo) {
    const q = new URLSearchParams(location.search);
    // 只拍外观面板：?panel=1
    if (q.get('panel') === '1') {
      document.addEventListener('DOMContentLoaded', () => {
        setTimeout(() => document.querySelector('#btn-appearance').click(), 400);
      });
    }
    // 只拍控制室：?studio=1
    if (q.get('studio') === '1') {
      document.addEventListener('DOMContentLoaded', () => {
        setTimeout(() => document.querySelector('#btn-studio').click(), 400);
      });
    }
    return;
  }

  if (demo === 'search') {
    try {
      localStorage.setItem('lunaxy.searchHistory.v1', JSON.stringify(
        ['晴天 周杰伦', 'Coldplay Yellow', '夜曲', '邓紫棋 光年之外', '橘子海']
      ));
    } catch (e) {}
  }

  document.addEventListener('DOMContentLoaded', () => {
    setTimeout(() => {
      if (demo === 'search') {
        const toggle = document.querySelector('#search-toggle');
        if (toggle) toggle.click();
        return;
      }
      const input = document.querySelector('#search-input');
      const toggle = document.querySelector('#search-toggle');
      if (!input || !toggle) return;
      toggle.click();
      input.value = '晴天 周杰伦';
      input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
      if (demo === 'results') return;
      setTimeout(() => {
        const idx = Number(new URLSearchParams(location.search).get('idx') || 0);
        const rows = document.querySelectorAll('#results .song-row .song-info');
        const row = rows[idx] || rows[0];
        if (row) row.click();
      }, 800);
      if (demo === 'playing') {
        // 截图更接近真实使用：播起来后把搜索条收回去
        setTimeout(() => {
          const shell = document.querySelector('#search-shell');
          if (shell && shell.classList.contains('open')) document.querySelector('#search-toggle').click();
        }, 1200);
        return;
      }
      if (demo === 'barclick') {
        // 验证「点播放条进详情」：不手动 open，只模拟点歌名区
        setTimeout(() => {
          const shell = document.querySelector('#search-shell');
          if (shell && shell.classList.contains('open')) document.querySelector('#search-toggle').click();
        }, 1200);
        setTimeout(() => {
          const meta = document.querySelector('.pb-meta');
          if (meta) meta.click();
        }, 3000);
        return;
      }
      setTimeout(() => {
        if (window.__np) window.__np.open();
        if (window.__np) window.__np.lyrics({ title: '晴天' });
        // 预览用虚拟时间会快进计时器，three 模块可能晚于 __np 就绪，这里补切
        // 只在未进入 detail 时切：反复 setMode 会把歌词舞台的 userTurn 归零
        const forceDetail = () => {
          const g = window.__galaxy;
          if (g && g.isDetail && !g.isDetail()) g.setMode('detail');
        };
        forceDetail();
        setInterval(forceDetail, 300);
        const np = document.getElementById('nowplaying');
        if (np) np.classList.add('ui');
        // 无真实鼠标：用 ?edge=top|bottom 模拟指针停在顶部 / 底部热区
        const edge = new URLSearchParams(location.search).get('edge') || '';
        const paintEdge = () => {
          if (!np) return;
          np.classList.toggle('hot-top', edge === 'top');
          np.classList.toggle('hot-bottom', edge === 'bottom');
        };
        paintEdge();
        setInterval(paintEdge, 400);
        // ?os=1 顺手把控制室打开，验证详情页里也能调参
        if (new URLSearchParams(location.search).get('os') === '1') {
          setTimeout(() => {
            const b = document.getElementById('np-studio');
            if (b) b.click();
          }, 1600);
        }
        // ?seek=N 点第 N 句歌词，验证「点词跳转」真的改了播放进度
        const seekArg = new URLSearchParams(location.search).get('seek');
        if (seekArg != null && seekArg !== '') {
          setTimeout(() => {
            const a = document.querySelector('audio');
            if (a) {
              try { Object.defineProperty(a, 'duration', { configurable: true, get: () => 240 }); } catch {}
              // 预览没有真实音频流，currentTime 赋值会抛 InvalidStateError，这里接一个假 setter 记录写入值
              try {
                Object.defineProperty(a, 'currentTime', {
                  configurable: true,
                  get: () => window.__seekTo || 0,
                  set: (v) => { window.__seekTo = v; },
                });
              } catch {}
            }
            const lines = document.querySelectorAll('#np-lyrics .np-line');
            const el = lines[Number(seekArg)] || lines[4];
            if (el) el.click();
            document.body.dataset.seek = el
              ? 'line=' + el.dataset.t + ' written=' + (window.__seekTo != null ? Number(window.__seekTo).toFixed(2) : 'none')
              : 'none';
          }, 1400);
        }
        // ?drag=dx,dy 模拟拖动视角（验证歌词 3D 跟随），必须在 setMode 之后
        const dragArg = new URLSearchParams(location.search).get('drag');
        if (dragArg) {
          const [ddx, ddy] = dragArg.split(',').map(Number);
          setTimeout(() => {
            if (window.__galaxy) window.__galaxy.orbitBy(ddx || 0, ddy || 0);
            // 无头截图里 rAF 被虚拟时间冻结，手动推一帧舞台变换
            if (window.__stageSync) window.__stageSync();
          }, 900);
        }
      }, 2400);
    }, 260);
  });
})();
