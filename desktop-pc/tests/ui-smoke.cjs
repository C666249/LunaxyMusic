const { app, BrowserWindow } = require('electron');
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const http = require('node:http');
const path = require('node:path');
const { setTimeout: delay } = require('node:timers/promises');

const root = path.resolve(__dirname, '..');
const output = path.resolve(process.argv[2] || path.join(root, 'release', 'ui-smoke'));
const renderer = path.join(root, 'renderer');
const ports = {
  '.html': 'text/html', '.js': 'text/javascript', '.mjs': 'text/javascript',
  '.css': 'text/css', '.ico': 'image/vnd.microsoft.icon',
};
async function screenshot(win, name) {
  await win.webContents.executeJavaScript('new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve())))');
  await delay(250);
  const image = await win.webContents.capturePage();
  await fs.writeFile(path.join(output, name + '.png'), image.toPNG());
}

app.setPath('userData', path.join(output, 'profile'));
app.commandLine.appendSwitch('autoplay-policy', 'no-user-gesture-required');
app.commandLine.appendSwitch('force-device-scale-factor', '1');
if (process.env.LUNAXY_TEST_SOFTWARE_GPU) {
  app.commandLine.appendSwitch('use-angle', 'swiftshader');
  app.commandLine.appendSwitch('enable-unsafe-swiftshader');
}

const cover = 'data:image/svg+xml,' + encodeURIComponent(
  '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 120"><rect width="120" height="120" rx="10" fill="#282046"/><circle cx="60" cy="63" r="40" fill="#b7afec"/><circle cx="70" cy="48" r="33" fill="#282046"/><path d="M18 93h84" stroke="#99dce1" stroke-width="3"/></svg>'
);

const songs = [
  { title: '星光慢下来', artist: 'Lunaxy', album: '夜航', durationMs: 45000, coverUrl: cover, variants: [{ source: 'wy', sourceId: 'a' }] },
  { title: '云层之下', artist: 'Lunaxy', album: '夜航', durationMs: 45000, coverUrl: cover, variants: [{ source: 'wy', sourceId: 'b' }] },
  { title: '离线样本', artist: 'Lunaxy', album: '夜航', durationMs: 45000, coverUrl: cover, variants: [{ source: 'wy', sourceId: 'c' }] },
];

function mockScript() {
  return `(() => {
      localStorage.setItem('lunaxy.searchHistory.v1', JSON.stringify([null, '', ' 夜航 ', null, 42, '夜航']));
      if (${Boolean(process.env.LUNAXY_TEST_GLASS_GPU)}) {
        for (const api of [WebGLRenderingContext, WebGL2RenderingContext]) {
          const getParameter = api.prototype.getParameter;
          api.prototype.getParameter = function(parameter) {
            return parameter === 0x9246 ? 'Test hardware path' : getParameter.call(this, parameter);
          };
        }
      }
      const contexts = new WeakSet();
      const perf = window.detailPerf = { contexts: 0, readbacks: 0 };
      const getContext = HTMLCanvasElement.prototype.getContext;
      HTMLCanvasElement.prototype.getContext = function(type, ...options) {
        const context = getContext.call(this, type, ...options);
        if (type.startsWith('webgl') && context && !contexts.has(context)) {
          contexts.add(context);
          perf.contexts++;
        }
        return context;
      };
      const drawImage = CanvasRenderingContext2D.prototype.drawImage;
      CanvasRenderingContext2D.prototype.drawImage = function(source, ...coordinates) {
        if (source.id === 'galaxy') perf.readbacks++;
        return drawImage.call(this, source, ...coordinates);
      };
    })();
  const fixtureSongs = ${JSON.stringify(songs)};
  const filtered = [
    { ...fixtureSongs[0], title:'下一首样本', variants:[{source:'wy',sourceId:'d'}] },
    { ...fixtureSongs[1], title:'新搜索样本', variants:[{source:'wy',sourceId:'e'}] }
  ];
  window.libraryMutations = [];
  window.lunaxy = {
    search: async (query, limit, catalog) => {
      window.lastSearch = query;
      window.lastCatalog = catalog;
      return { songs: catalog === 'wy' ? filtered : fixtureSongs, matrix: '矩阵 V4 · 本地验证' };
    },
    resolve: async (song, quality) => {
      const id = song.variants[0].sourceId;
      if (id === 'c') { await new Promise(r => setTimeout(r, 240)); return { ok: false }; }
      return { ok:true, url:location.origin + '/test.wav?track=' + id, quality, route:'fixture', songJson:song, playbackId:id, trace:[] };
    },
    markPlayback: async () => {},
    settings: { get: async () => ({ quality:'128k' }) },
    favorites: { is: async () => false, toggle: async () => true, list: async () => [fixtureSongs[1]] },
    playlists: {
      list: async () => [{ id:'a', name:'我的歌单', count:3, source:'wy', coverUrl:${JSON.stringify(cover)}, coverUrls:fixtureSongs.map(song=>song.coverUrl) },
        { id:'b', name:'夜航歌单', count:1, source:'tx' }, { id:'c', name:'收藏选集', count:1, source:'wy' }],
      get: async () => ({ name:'我的歌单', songs:fixtureSongs }),
      append: async (id, song) => { window.libraryMutations.push(['add',id,song.title]); return { id, name:'我的歌单', added:true }; },
      create: async (name, songs) => { window.libraryMutations.push(['create',name,songs.map(song=>song.title)]); return { name, count:songs.length }; },
      merge: async (name, ids) => { window.libraryMutations.push(['merge',name,ids]); return { name, count:3 }; },
    },
    matrix: { status: async () => ({ compact:'矩阵 V4 · 本地验证' }) },
    updates: {
      info: async () => ({ version:'1.3.0', type:'portable' }),
      check: async () => ({ version:'1.4.2', type:'portable', size:94371840 }),
      download: async () => {
        window.updateProgress({ received:47185920, total:94371840 });
        await new Promise(resolve => setTimeout(resolve, 450));
        return { version:'1.4.2', type:'portable', name:'Lunaxy-PC-1.4.2-x64-portable.exe' };
      },
      open: async () => { window.requestedUpdateLaunch = true; return {}; },
      onProgress: handler => { window.updateProgress = handler; }
    },
    lyrics: async () => ({ yrc:'[0,2400](0,700,0)在星光(700,800,0)慢下(1500,900,0)来的地方\\n[2400,3300](2400,900,0)让夜色(3300,1100,0)托起(4400,1300,0)我们的歌\\n[5700,4000](5700,4000,0)等一束光穿过云层\\n[9700,5000](9700,5000,0)沿着海岸向前走' }),
    window: {}
  };`;
}

function fixtureAudio() {
  const sampleRate = 8000;
  const length = sampleRate * 45;
  const wav = Buffer.alloc(44 + length * 2);
  wav.write('RIFF', 0);
  wav.writeUInt32LE(wav.length - 8, 4);
  wav.write('WAVEfmt ', 8);
  wav.writeUInt32LE(16, 16);
  wav.writeUInt16LE(1, 20);
  wav.writeUInt16LE(1, 22);
  wav.writeUInt32LE(sampleRate, 24);
  wav.writeUInt32LE(sampleRate * 2, 28);
  wav.writeUInt16LE(2, 32);
  wav.writeUInt16LE(16, 34);
  wav.write('data', 36);
  wav.writeUInt32LE(length * 2, 40);
  return wav;
}

async function run() {
  await fs.mkdir(output, { recursive: true });
  const html = (await fs.readFile(path.join(renderer, 'index.html'), 'utf8'))
    .replace('<script type="module" src="galaxy.js"></script>', '<script src="/mock.js"></script><script type="module" src="galaxy.js"></script>');
  const wav = fixtureAudio();
  const server = http.createServer(async (req, res) => {
    const { pathname } = new URL(req.url, 'http://127.0.0.1');
    try {
      if (pathname === '/') return res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' }).end(html);
      if (pathname === '/mock.js') return res.writeHead(200, { 'Content-Type': 'text/javascript; charset=utf-8' }).end(mockScript());
      if (pathname === '/test.wav') {
        const headers = { 'Content-Type': 'audio/wav', 'Accept-Ranges': 'bytes' };
        const range = req.headers.range?.match(/^bytes=(\d+)-(\d*)$/);
        if (range) {
          const start = Number(range[1]);
          const end = Math.min(wav.length - 1, range[2] ? Number(range[2]) : wav.length - 1);
          if (start > end) {
            return res.writeHead(416, { ...headers, 'Content-Range': 'bytes */' + wav.length }).end();
          }
          return res.writeHead(206, {
            ...headers, 'Content-Length': end - start + 1,
            'Content-Range': `bytes ${start}-${end}/${wav.length}`,
          }).end(wav.subarray(start, end + 1));
        }
        return res.writeHead(200, { ...headers, 'Content-Length': wav.length }).end(wav);
      }
      const file = path.resolve(renderer, '.' + pathname);
      if (!file.startsWith(renderer + path.sep)) return res.writeHead(404).end();
      const bytes = await fs.readFile(file);
      return res.writeHead(200, { 'Content-Type': (ports[path.extname(file)] || 'application/octet-stream') + '; charset=utf-8' }).end(bytes);
    } catch { res.writeHead(404).end(); }
  });
  await new Promise((resolve, reject) => server.listen(0, '127.0.0.1', resolve).once('error', reject));

  const win = new BrowserWindow({ width: 1280, height: 800, frame: false, show: false, webPreferences: { backgroundThrottling: false } });
  const errors = [];
  win.webContents.on('console-message', (_event, level, message) => { if (level >= 2) errors.push(message); });
  const js = (code) => win.webContents.executeJavaScript(code);
  const until = async (code) => {
    for (let i = 0; i < 100; i++) {
      if (await js(code)) return;
      await delay(50);
    }
    throw new Error('Timed out waiting for ' + code + '\n' + errors.join('\n'));
  };
  const input = win.webContents.debugger;
  input.attach('1.3');
  const move = (x, y) => input.sendCommand('Input.dispatchMouseEvent', { type: 'mouseMoved', x, y });
  const point = (selector) => js(`(() => { const r = document.querySelector(${JSON.stringify(selector)}).getBoundingClientRect(); return [Math.round(r.x + r.width/2), Math.round(r.y + r.height/2)]; })()`);
  const click = async (x, y) => {
    await move(x, y);
    for (const type of ['mousePressed', 'mouseReleased']) {
      await input.sendCommand('Input.dispatchMouseEvent', { type, x, y, button: 'left', clickCount: 1 });
    }
  };
  const settledPanel = (id) => until(`(() => {
    const p = document.getElementById(${JSON.stringify(id)});
    return !p.hidden && !p.inert && p.getAnimations().every(a => a.playState === 'finished');
  })()`);
  const dragQueueRow = async (from, target) => {
    const [x, y] = await point(from);
    await move(x, y);
    await input.sendCommand('Input.dispatchMouseEvent', { type: 'mousePressed', x, y, button: 'left', buttons: 1, clickCount: 1 });
    await until('!!document.querySelector(".queue-ghost")');
    const [toX, toY] = await target();
    await input.sendCommand('Input.dispatchMouseEvent', { type: 'mouseMoved', x: toX, y: toY, buttons: 1 });
    await input.sendCommand('Input.dispatchMouseEvent', { type: 'mouseReleased', x: toX, y: toY, button: 'left', clickCount: 1 });
    await until('!document.querySelector(".queue-ghost")');
    await delay(140);
  };

  try {
    await win.loadURL('http://127.0.0.1:' + server.address().port + '/');
    await until('!!window.__galaxy && !!window.__np');
    await until('document.querySelector("img.tb-logo")?.naturalWidth > 0');
    await click(...await point('[data-page=playlists]'));
    await until('document.querySelectorAll(".pl-card").length === 3 && document.querySelector(".pl-cover img")?.naturalWidth > 0');
    const cards = await js('[...document.querySelectorAll(".pl-card")].map(el => ({ x: el.offsetLeft, y: el.offsetTop, width: el.offsetWidth }))');
    assert.equal(cards[0].y, cards[1].y);
    assert.ok(cards[1].x > cards[0].x && cards[2].y > cards[1].y && cards[0].width > 300);
    await screenshot(win, 'playlist-cards');
    await click(...await point('.pl-open'));
    await until('!document.querySelector("#playlist-detail").classList.contains("hidden") && document.querySelectorAll("#playlist-songs .song-row").length === 3');
    await until('document.querySelector(".track-transition") !== null');
    await until('!document.querySelector(".track-transition")');
    await click(...await point('#playlist-songs .song-info'));
    await until('document.querySelector("audio").currentSrc.endsWith("track=a")');
    await click(...await point('[data-page=search]'));
    assert.equal(await js('document.querySelector(".hero-header").contains(document.querySelector("#search-input"))'), true);
    const [titleY, searchY] = await js('[".hero h1","#search-input"].map(s=>{ const r=document.querySelector(s).getBoundingClientRect();return r.top+r.height/2;})');
    assert.ok(Math.abs(titleY - searchY) < 15);
    await click(...await point('#search-input'));
    await until('getComputedStyle(document.querySelector("#search-panel")).opacity === "1"');
    assert.deepEqual(await js('[...document.querySelectorAll(".hs-text")].map(row => row.textContent)'), ['夜航']);
    assert.equal(await js('localStorage.getItem("lunaxy.searchHistory.v1")'), '["夜航"]');
    await click(...await point('.hs-query'));
    await until('window.lastSearch === "夜航"');
    await until('document.querySelectorAll("#results .song-row").length === 3');
    await click(...await point('#results .song-row:nth-child(1) .song-dur'));
    await until('document.querySelector("audio").currentTime > 0.05 && document.querySelector("#results .song-row:nth-child(1)").classList.contains("playing")');
    await click(...await point('#results .song-row:nth-child(2) .song-dur'));
    await until('document.querySelector("audio").currentSrc.endsWith("track=b") && document.querySelector("audio").duration === 45 && document.querySelector("#results .song-row:nth-child(2)").classList.contains("playing")');
    await screenshot(win, 'discover');
    await click(...await point('#results .song-row:nth-child(3) .song-dur'));
    await until('document.querySelector("#playerbar").dataset.playback === "error" && document.querySelector("audio").paused && !document.querySelector("audio").hasAttribute("src")');
    await click(...await point('#results .song-row:nth-child(2) .song-dur'));
    await until('document.querySelector("#results .song-row:nth-child(2)").classList.contains("playing")');

    const renderMode = await js('document.querySelector("#galaxy").dataset.renderer');
    if (process.env.LUNAXY_TEST_SOFTWARE_GPU && !process.env.LUNAXY_TEST_GLASS_GPU) assert.equal(renderMode, 'software');
    if (renderMode === 'hardware') await until('document.querySelector("#playerbar").dataset.material === "liquid"');
    assert.ok((await js('document.querySelector("#pb-track .player-progress-fill").getAttribute("d")')).includes('A'));
    assert.equal(await js('document.querySelector("#pb-track .player-progress-fill").getAttribute("d").endsWith("Z")'), false);

    await click(...await point('#btn-queue'));
    await settledPanel('queue-panel');
    assert.ok(await js('document.querySelector("#queue-panel").getBoundingClientRect().bottom < document.querySelector("#btn-queue").getBoundingClientRect().top'));
    const queueTitles = () => js('[...document.querySelectorAll("#queue-list .queue-title")].map(e => e.textContent)');
    assert.deepEqual(await queueTitles(), ['星光慢下来', '云层之下', '离线样本']);
    await dragQueueRow('.queue-row:nth-child(3) .queue-play', async () => {
      const [x, y] = await point('.queue-row:first-child .queue-play');
      return [x, y - 13];
    });
    assert.deepEqual(await queueTitles(), ['离线样本', '星光慢下来', '云层之下']);
    assert.ok(await js('document.querySelector("audio").currentSrc.endsWith("track=b")'));
    await dragQueueRow('.queue-row:first-child .queue-play', () => point('#queue-drop'));
    assert.deepEqual(await queueTitles(), ['星光慢下来', '云层之下']);
    await click(...await point('.queue-row:first-child .queue-play'));
    await until('document.querySelector("audio").currentSrc.endsWith("track=a") && !document.querySelector("audio").paused');
    await screenshot(win, 'queue');
    await click(...await point('#queue-panel [data-close-player-panel]'));
    await until('document.querySelector("#queue-panel").hidden');

    await click(...await point('#btn-settings'));
    await settledPanel('settings-panel');
    assert.ok(await js('document.querySelector("#settings-panel").getBoundingClientRect().bottom < document.querySelector("#btn-settings").getBoundingClientRect().top'));
    assert.notEqual(await js('getComputedStyle(document.querySelector("#btn-settings .ico")).transform'), 'none');
    await move(...await point('[data-settings-page=progress]'));
    await until('document.querySelector("#settings-page-heading").textContent === "播放进度"');
    await settledPanel('settings-subpanel');
    const modePoint = await point('.progress-choices label:nth-child(2)');
    await move(...modePoint);
    const hitMode = await js(`document.elementFromPoint(${modePoint.join(',')})?.closest('label')?.textContent`);
    assert.equal(hitMode, '绕框一圈', JSON.stringify(await js(`({
      top:document.elementFromPoint(${modePoint.join(',')})?.outerHTML.slice(0,140),
      page:document.querySelector('#settings-page-heading').textContent,
      active:!document.querySelector('#settings-subpanel').hidden
    })`)));
    await click(...modePoint);
    assert.equal(await js('localStorage.getItem("lunaxy.progressMode.v1")'), 'ring');
    assert.equal(await js('[...document.querySelectorAll(".player-progress-fill")].every(p => p.getAttribute("d").endsWith("Z"))'), true);
    await screenshot(win, 'settings');
    await click(...await point('#settings-page-close'));
    await move(...await point('[data-settings-page=glass]'));
    await settledPanel('settings-subpanel');
    assert.equal(await js('document.querySelector("[data-glass-setting=highlight]").valueAsNumber'), .14);
    assert.equal(await js('document.querySelector("[data-glass-setting=rimWidth]").valueAsNumber'), 6);
    const [sliderX, sliderY] = await point('[data-glass-setting=dispersionGain]');
    await click(sliderX + 35, sliderY);
    await until('JSON.parse(localStorage.getItem("lunaxy.glass.v1") || "{}").dispersionGain > 1');
    assert.equal(await js('document.querySelector("#settings-panel").hidden'), false);
    await click(...await point('#glass-reset'));
    assert.equal(await js('JSON.parse(localStorage.getItem("lunaxy.glass.v1")).dispersionGain'), 1);
    await screenshot(win, 'glass-settings');
    await click(...await point('#settings-page-close'));
    await click(...await point('[data-settings-page=updates]'));
    await settledPanel('settings-subpanel');
    await click(...await point('#updates-check'));
    await until('!document.querySelector("#updates-download").hidden && document.querySelector("#updates-status").textContent.includes("1.4.2")');
    await click(...await point('#updates-download'));
    await until('!document.querySelector("#updates-open").hidden && document.querySelector("#updates-status").textContent.includes("通过校验")');
    await click(...await point('#updates-open'));
    await until('window.requestedUpdateLaunch === true');
    await click(...await point('#settings-panel [data-close-player-panel]'));
    await until('document.querySelector("#settings-panel").hidden');
    const ringPoint = await js(`(() => {
      const path = document.querySelector('#pb-track .player-progress-hit');
      const p = path.getPointAtLength(path.getTotalLength() / 4);
      const r = path.ownerSVGElement.getBoundingClientRect();
      return [Math.round(r.left + p.x), Math.round(r.top + p.y)];
    })()`);
    await click(...ringPoint);
    await until('Math.abs(document.querySelector("audio").currentTime - 11.25) < 1.2');

    const contextsBeforeDetail = await js('window.detailPerf.contexts');
    await click(...await point('#btn-open-np'));
    await until('document.querySelector("#nowplaying").classList.contains("open") && !!document.querySelector(".np-word")');
    await until('window.__galaxy.getDebug().diffuse');
    // The pointer must stay at its actual click position inside the bottom reveal band.
    await delay(400);
    const entry = await js('window.detailPerf');
    console.log('Detail entry WebGL contexts:', entry.contexts, 'synchronous galaxy copies:', entry.readbacks);
    assert.equal(entry.contexts, contextsBeforeDetail, 'Opening the detail view allocated another WebGL context');
    assert.equal(entry.readbacks, 0, 'Opening the detail view copied the live WebGL canvas through Canvas2D');
    await move(640, 360);
    await until('!document.querySelector(".track-transition") && getComputedStyle(document.querySelector("#np-back")).opacity === "0"');
    await move(55, 30);
    const back = await point('#np-back');
    assert.equal(await js(`document.elementFromPoint(${back.join(',')}).closest('button').id`), 'np-back');
    await move(640, 340);
    await until('getComputedStyle(document.querySelector("#np-studio")).opacity === "0"');
    const studio = await point('#np-studio');
    assert.ok(studio[0] > 1000 && studio[1] < 75);
    await move(...studio);
    await until('getComputedStyle(document.querySelector("#np-studio")).opacity === "1"');
    await click(...studio);
    await settledPanel('settings-subpanel');
    assert.equal(await js('document.querySelector("#settings-subpanel").classList.contains("detail-studio")'), true);
    assert.equal(await js('document.querySelector(".st-scene select").value'), 'diffuse');
    await js(`(() => {
      const select = document.querySelector('.st-scene select');
      select.value = 'diffuse';
      select.dispatchEvent(new Event('change', { bubbles: true }));
    })()`);
    await until('window.__galaxy.getDebug().diffuse && JSON.parse(localStorage.getItem("lunaxy.galaxy.params.v1") || "{}").detailStyle === "diffuse"');
    await click(...await point('#settings-page-close'));
    await move(620, 350);
    await until('getComputedStyle(document.querySelector("#np-studio")).opacity === "0"');
    await until('!!document.querySelector(".np-lyrics-wrap").style.transform');
    await screenshot(win, 'diffuse-starfield');
    const initialOrbit = await js('window.__galaxy.getDebug()');
    const initialTransform = await js('document.querySelector(".np-lyrics-wrap").style.transform');
    await input.sendCommand('Input.dispatchMouseEvent', { type: 'mousePressed', x: 620, y: 350, button: 'left', buttons: 1, clickCount: 1 });
    await input.sendCommand('Input.dispatchMouseEvent', { type: 'mouseMoved', x: 810, y: 407, buttons: 1 });
    await input.sendCommand('Input.dispatchMouseEvent', { type: 'mouseReleased', x: 810, y: 407, button: 'left', clickCount: 1 });
    await until(`document.querySelector('.np-lyrics-wrap').style.transform !== ${JSON.stringify(initialTransform)}`);
    const rotated = await js(`(() => {
      const matrix = new DOMMatrix(document.querySelector('.np-lyrics-wrap').style.transform);
      return { ...window.__galaxy.getDebug(), center: [matrix.m41, matrix.m42], perspective: matrix.m14 };
    })()`);
    assert.equal(rotated.spinRate, initialOrbit.spinRate);
    assert.ok(Math.abs(rotated.cameraTarget[0] - initialOrbit.cameraTarget[0]) > .5);
    assert.ok(rotated.cameraTarget[1] > initialOrbit.cameraTarget[1]);
    assert.ok(Math.abs(rotated.center[0]) < .01 && Math.abs(rotated.center[1]) < .01);
    assert.notEqual(rotated.perspective, 0);
    await screenshot(win, 'diffuse-starfield-orbit');
    await input.sendCommand('Input.dispatchMouseEvent', { type: 'mouseWheel', x: 640, y: 390, deltaX: 0, deltaY: -220 });
    await until(`window.__galaxy.getDebug().cameraTarget[2] < ${rotated.cameraTarget[2]}`);
    assert.equal(await js('window.__galaxy.getDebug().spinRate'), initialOrbit.spinRate);
    const zoomed = await js('window.__galaxy.getDebug().cameraTarget[2]');
    await until('getComputedStyle(document.querySelector(".cover-stack-track")).opacity === "0"');
    await move(1272, 383);
    await until('getComputedStyle(document.querySelector(".cover-stack-track")).opacity === "1"');
    await input.sendCommand('Input.dispatchMouseEvent', { type: 'mouseWheel', x: 1272, y: 383, deltaX: 0, deltaY: 135 });
    await until('document.querySelector("#cover-stack").dataset.index === "1"');
    assert.equal(await js('window.__galaxy.getDebug().cameraTarget[2]'), zoomed);
    await until('document.querySelector(".cover-stack-card.centered img")?.naturalWidth > 0');
    await screenshot(win, 'queue-cover-stack');
    await click(...await point('.cover-stack-card.centered'));
    await until('document.querySelector("audio").currentSrc.endsWith("track=b") && document.querySelector(".cover-stack-card.centered").getAttribute("aria-current") === "true"');
    await move(640, 380);
    await until('getComputedStyle(document.querySelector(".cover-stack-track")).opacity === "0"');
    await move(...await point('#mini-queue'));
    await click(...await point('#mini-queue'));
    await settledPanel('queue-panel');
    assert.ok(await js('document.querySelector("#queue-panel").offsetWidth >= 500'));
    await until('document.querySelector(".queue-cover img")?.naturalWidth > 0');
    assert.deepEqual(await queueTitles(), ['星光慢下来', '云层之下']);
    await click(...await point('.queue-row:nth-child(2) .queue-play'));
    await until('document.querySelector("audio").currentSrc.endsWith("track=b") && !document.querySelector("audio").paused');
    await click(...await point('#queue-panel [data-close-player-panel]'));
    await until('document.querySelector("#queue-panel").hidden');

    await move(...await point('#mini-settings'));
    await click(...await point('#mini-settings'));
    await settledPanel('settings-panel');
    assert.equal(await js('document.querySelector("input[value=ring]").checked'), true);
    await click(...await point('#btn-studio'));
    await settledPanel('settings-subpanel');
    assert.equal(await js('document.querySelector("[data-settings-content=studio]").hidden'), false);
    await click(...await point('#settings-page-close'));
    await click(...await point('#settings-panel [data-close-player-panel]'));
    await until('document.querySelector("#settings-panel").hidden');

    await move(...await point('#mini-play'));
    if (renderMode === 'software') {
      await until('getComputedStyle(document.querySelector(".np-bottombar")).opacity === "1"');
      assert.equal(await js('document.querySelector("#mini").dataset.material'), undefined);
    } else {
      await until('document.querySelector("#mini").dataset.material === "liquid"');
    }
    await js('(async () => { const audio = document.querySelector("audio"); audio.currentTime = 8; await audio.play(); })()');
    const miniPlay = await point('#mini-play');
    await until(`document.elementFromPoint(${miniPlay.join(',')})?.closest('button')?.id === 'mini-play'`);
    await click(...miniPlay);
    await until('document.querySelector("audio").paused');
    await js('document.querySelector("audio").currentTime = 3.25');
    await until('document.querySelector(".np-line.current")?.textContent.includes("让夜色") && getComputedStyle(document.querySelector(".np-bottombar")).opacity === "1"');
    assert.equal(await js('document.querySelector("#pb-track .player-progress-fill").style.strokeDasharray === document.querySelector("#mini-track .player-progress-fill").style.strokeDasharray'), true);
    await until('getComputedStyle(document.querySelector("#np-back")).opacity === "0"');
    await screenshot(win, 'now-playing');
    await click(...await point('#mini-play'));
    await until('!document.querySelector("audio").paused');
    await move(...back);
    await js('window.__galaxy.setParams({bright:.6})');
    assert.equal(await js('window.__galaxy.getDebug().uBright'), .6);
    await click(...back);
    await until('!document.querySelector("#nowplaying").classList.contains("open") && !document.querySelector("#app").inert');
    await until('!window.__galaxy.getDebug().diffuse && window.__galaxy.getDebug().uBright === 1');
    await click(...await point('.hero-chip[data-source=wy]'));
    await until('window.lastCatalog === "wy" && document.querySelector("#results .song-title")?.textContent === "下一首样本"');
    assert.equal(await js('document.querySelector(".hero-chip[data-source=wy]").getAttribute("aria-pressed")'), 'true');
    await click(...await point('#results .song-row:nth-child(1) .song-next'));
    assert.deepEqual(await queueTitles(), ['星光慢下来','云层之下','下一首样本']);
    assert.ok(await js('document.querySelector("audio").currentSrc.endsWith("track=b")'));
    await click(...await point('#results .song-row:nth-child(2) .song-title'));
    await until('document.querySelector("audio").currentSrc.endsWith("track=e")');
    assert.deepEqual(await queueTitles(), ['星光慢下来','云层之下','新搜索样本','下一首样本']);
    await click(...await point('#results .song-row:nth-child(1) .song-more'));
    await until('!document.querySelector("#song-action-menu").hidden');
    await delay(320);
    await click(...await point('#song-action-menu [data-action=playlist]'));
    await until('document.querySelector("#library-dialog").open && document.querySelectorAll(".library-choice").length === 3');
    await delay(380);
    await click(...await point('.library-choice'));
    await click(...await point('#library-save'));
    await until('!document.querySelector("#library-dialog").open');
    assert.deepEqual(await js('window.libraryMutations[0]'), ['add','a','下一首样本']);
    await click(...await point('[data-page=playlists]'));
    await click(...await point('#library-fab'));
    await until('document.querySelector("#library-dialog").open && document.querySelectorAll(".library-choice").length === 3');
    await delay(380);
    const setName = text => js(`(() => {const input = document.querySelector('.library-name input'); input.value = ${JSON.stringify(text)}; input.dispatchEvent(new Event('input'));})()`);
    await setName('自建测试');
    await click(...await point('.library-choice'));
    await until('document.querySelector(".library-inline")?.textContent.includes("返回")');
    await click(...await point('.library-choice'));
    await click(...await point('#library-tab-favorites'));
    await until('document.querySelector(".library-choice strong")?.textContent === "云层之下"');
    await click(...await point('.library-choice'));
    await click(...await point('#library-tab-search'));
    await js('document.querySelector(".library-search input").value = "样本"');
    await click(...await point('.library-search button'));
    await until('document.querySelectorAll(".library-choice").length === 3');
    await click(...await point('.library-choice:nth-child(3)'));
    await until('document.querySelector(".library-status").textContent === "已选 3 首"');
    await screenshot(win, 'playlist-builder');
    await click(...await point('#library-save'));
    await until('!document.querySelector("#library-dialog").open');
    assert.deepEqual(await js('window.libraryMutations[1]'), ['create','自建测试',['星光慢下来','云层之下','离线样本']]);
    await click(...await point('#library-fab'));
    await delay(380);
    await click(...await point('.library-modes [data-mode=merge]'));
    await until('document.querySelectorAll(".library-choice").length === 3');
    await setName('合并测试');
    await click(...await point('.library-choice:nth-child(1)'));
    await click(...await point('.library-choice:nth-child(2)'));
    await click(...await point('#library-save'));
    await until('!document.querySelector("#library-dialog").open');
    assert.deepEqual(await js('window.libraryMutations[2]'), ['merge','合并测试',['a','b']]);
    assert.deepEqual(errors.filter(error => /Uncaught|Mini player glass unavailable|WebGLProgram|INVALID_OPERATION/i.test(error)), []);
    console.log('Electron smoke passed: playback, queue, hover previews, glass settings, in-app updates and synchronized progress (' + renderMode + ').');
  } finally {
    win.destroy();
    server.close();
  }
}

const watchdog = setTimeout(() => {
  console.error('Electron UI smoke test exceeded its overall deadline');
  app.exit(1);
}, 195000);
app.whenReady().then(run).then(() => app.exit(0), (error) => { console.error(error); app.exit(1); })
  .finally(() => clearTimeout(watchdog));
