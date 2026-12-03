const assert = require('node:assert/strict');
const test = require('node:test');

test('the lyric plane uses the galaxy center and homogeneous perspective', async () => {
  const { projectLyricPlane } = await import('../renderer/galaxy-view.mjs');
  const center = { x: .5, y: -.2, w: 5 };
  const right = { x: .08, y: .01, w: .03 };
  const down = { x: .01, y: -.08, w: -.02 };
  const m = projectLyricPlane(center, right, down, 1000, 800);
  for (const [x, y] of [[0, 0], [23, -15], [-21, 30]]) {
    const depth = center.w + x * right.w + y * down.w;
    const expectedX = (center.x + x * right.x + y * down.x) * 500 / depth;
    const expectedY = -(center.y + x * right.y + y * down.y) * 400 / depth;
    const w = m[3] * x + m[7] * y + m[15];
    assert.ok(Math.abs((m[0] * x + m[4] * y + m[12]) / w - expectedX) < 1e-9);
    assert.ok(Math.abs((m[1] * x + m[5] * y + m[13]) / w - expectedY) < 1e-9);
  }
});

test('drag updates only camera angles and clamps pitch', async () => {
  const { turnCamera } = await import('../renderer/galaxy-view.mjs');
  const orbit = { tTheta: 1, tPhi: .4, tRadius: 660, spin: .003 };
  turnCamera(orbit, 100, -50);
  assert.ok(Math.abs(orbit.tTheta - .58) < 1e-9);
  assert.ok(orbit.tPhi < .4);
  turnCamera(orbit, 0, -1000);
  assert.equal(orbit.tPhi, -.35);
  turnCamera(orbit, 0, 1000);
  assert.equal(orbit.tPhi, 1.32);
  assert.equal(orbit.tRadius, 660);
  assert.equal(orbit.spin, .003);
});

test('window mask rounds the four corners without narrowing the resize edges', () => {
  const { roundedWindowRegion } = require('../src/window-shape');
  const shape = roundedWindowRegion(1280, 800, 34);
  const includes = (x, y) => shape.some(r => x >= r.x && x < r.x + r.width && y >= r.y && y < r.y + r.height);
  for (const [x, y] of [[0, 0], [1279, 0], [0, 799], [1279, 799]]) assert.equal(includes(x, y), false);
  for (const [x, y] of [[640, 0], [0, 400], [1279, 400], [640, 799]]) assert.equal(includes(x, y), true);
  assert.deepEqual(roundedWindowRegion(1280, 800, 0), []);
});

test('custom title drag only moves after the threshold and restores a maximized window', () => {
  const { createWindowDrag } = require('../src/window-shape');
  let point = { x: 650, y: 110 };
  let maximized = false;
  const moves = [];
  const window = {
    getBounds: () => ({ x: 50, y: 90, width: 1200, height: 800 }),
    getNormalBounds: () => ({ x: 180, y: 160, width: 1000, height: 640 }),
    isMaximized: () => maximized, isFullScreen: () => false,
    unmaximize: () => { maximized = false; },
    setBounds: bounds => moves.push(bounds),
  };
  const handle = createWindowDrag(window, () => point);
  handle('start');
  point = { x: 651, y: 112 }; handle('move');
  point = { x: 685, y: 133 }; handle('move');
  handle('end');
  point = { x: 700, y: 140 }; handle('move');
  assert.deepEqual(moves, [{ x: 85, y: 113, width: 1200, height: 800 }]);
  maximized = true;
  point = { x: 650, y: 110 }; handle('start');
  point = { x: 650, y: 151 }; handle('move');
  assert.equal(maximized, false);
  assert.deepEqual(moves[1], { x: 150, y: 131, width: 1000, height: 640 });
});

test('DPI rounding never feeds back into the requested size across moves or gestures', () => {
  const { createWindowDrag } = require('../src/window-shape');
  let actual = { x: 100, y: 100, width: 1184, height: 704 };
  let point;
  const calls = [];
  const window = {
    isMaximized: () => false, isFullScreen: () => false,
    getBounds: () => ({ ...actual }),
    setBounds: bounds => {
      calls.push(bounds);
      actual = { ...bounds, width: bounds.width + 1, height: bounds.height + 2 };
    },
  };
  const drag = createWindowDrag(window, () => point);
  function move() {
    point = { x: actual.x + 40, y: actual.y + 16 };
    drag('start');
    for (let i = 0; i < 30; i++) { point = { x: point.x + 5, y: point.y + 1 }; drag('move'); }
    drag('end');
  }
  move(); move();
  assert.ok(calls.length === 60 && calls.every(b => b.width === 1184 && b.height === 704));
  actual.width = 1250;
  actual.height = 810;
  move();
  assert.ok(calls.slice(60).every(b => b.width === 1250 && b.height === 810));
});
