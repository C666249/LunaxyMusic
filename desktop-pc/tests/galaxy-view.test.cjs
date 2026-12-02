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
