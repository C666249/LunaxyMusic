// 3D 粒子星河 —— 首页做氛围背景，详情页可拖动旋转 / 滚轮缩放
// 支持两套预设：spiral（螺旋星河）/ dust（微光尘埃），以及按封面主色换主题色
'use strict';
import * as THREE from './vendor/three.module.min.js';

const canvas = document.getElementById('galaxy');
const renderer = new THREE.WebGLRenderer({ canvas, antialias: false, alpha: true });
renderer.setPixelRatio(Math.min(window.devicePixelRatio, 1.8));

const scene = new THREE.Scene();
scene.fog = new THREE.FogExp2(0x05060c, 0.0021);

const camera = new THREE.PerspectiveCamera(58, 1, 0.1, 5000);

function rand(a, b) { return a + Math.random() * (b - a); }

// ---------- 调色板（可被主题色覆盖，逐帧插值过渡） ----------
const PALETTE_DEFAULT = {
  in: new THREE.Color(0xffd9f6),
  mid: new THREE.Color(0x9b86ff),
  out: new THREE.Color(0x3f74ff),
  accent: new THREE.Color(0x64e0ff),
};
const palette = {
  in: PALETTE_DEFAULT.in.clone(),
  mid: PALETTE_DEFAULT.mid.clone(),
  out: PALETTE_DEFAULT.out.clone(),
  accent: PALETTE_DEFAULT.accent.clone(),
};
const paletteTarget = {
  in: PALETTE_DEFAULT.in.clone(),
  mid: PALETTE_DEFAULT.mid.clone(),
  out: PALETTE_DEFAULT.out.clone(),
  accent: PALETTE_DEFAULT.accent.clone(),
};

// ---------- 螺旋星系粒子 ----------
const GALAXY_COUNT = 32000;
const RADIUS = 470;
const ARMS = 3;
const positions = new Float32Array(GALAXY_COUNT * 3);
const mixArr = new Float32Array(GALAXY_COUNT);      // 0=核心 1=外缘
const brightArr = new Float32Array(GALAXY_COUNT);
const accentArr = new Float32Array(GALAXY_COUNT);
const sizes = new Float32Array(GALAXY_COUNT);

for (let i = 0; i < GALAXY_COUNT; i++) {
  const i3 = i * 3;
  const dice = Math.random();
  // 三类粒子：核心球团 11% / 盘面弥散 32% / 旋臂 57%
  const isCore = dice < 0.11;
  const isHaze = !isCore && dice < 0.43;
  const armIndex = i % ARMS;
  let t, angle, yAmp;

  if (isCore) {
    t = Math.pow(Math.random(), 3.0) * 0.19;
    angle = rand(0, Math.PI * 2);
    yAmp = 26 * (1 - t * 3) + 6;
  } else if (isHaze) {
    t = Math.pow(Math.random(), 1.5);
    angle = rand(0, Math.PI * 2);
    yAmp = 7 * (1 - t) + 2;
  } else {
    t = Math.pow(Math.random(), 1.25);
    const spin = t * RADIUS * 0.0135;
    const scatter = (1 - t) * 0.34 + 0.05;
    angle = (armIndex / ARMS) * Math.PI * 2 + spin + rand(-scatter, scatter);
    yAmp = 9 * (1 - t) + 2.5;
  }

  const radius = t * RADIUS;
  const jitter = isHaze ? 16 : 10;
  positions[i3] = Math.cos(angle) * radius + rand(-jitter, jitter);
  positions[i3 + 1] = rand(-1, 1) * yAmp;
  positions[i3 + 2] = Math.sin(angle) * radius + rand(-jitter, jitter);

  mixArr[i] = t;
  brightArr[i] = isCore ? rand(0.95, 1.3) : isHaze ? rand(0.34, 0.62) : rand(0.6, 1.15);
  accentArr[i] = (!isCore && !isHaze && Math.random() < 0.06) ? 1 : 0;
  // 少量亮星让旋臂有层次；弥散粒子压小，只做底噪
  if (isHaze) sizes[i] = rand(1.0, 2.2);
  else sizes[i] = Math.random() < 0.05 ? rand(4.5, 7.5) : rand(1.5, 3.6);
}

const galaxyGeo = new THREE.BufferGeometry();
galaxyGeo.setAttribute('position', new THREE.BufferAttribute(positions, 3));
galaxyGeo.setAttribute('size', new THREE.BufferAttribute(sizes, 1));
galaxyGeo.setAttribute('aMix', new THREE.BufferAttribute(mixArr, 1));
galaxyGeo.setAttribute('aBright', new THREE.BufferAttribute(brightArr, 1));
galaxyGeo.setAttribute('aAccent', new THREE.BufferAttribute(accentArr, 1));

const galaxyMat = new THREE.ShaderMaterial({
  transparent: true,
  depthWrite: false,
  blending: THREE.AdditiveBlending,
  uniforms: {
    uTime: { value: 0 },
    uBoost: { value: 1 },
    uDetail: { value: 0 },
    uCIn: { value: new THREE.Color(0xffd9f6) },
    uCMid: { value: new THREE.Color(0x9b86ff) },
    uCOut: { value: new THREE.Color(0x3f74ff) },
    uCAccent: { value: new THREE.Color(0x64e0ff) },
  },
  vertexShader: `
    attribute float size;
    attribute float aMix;
    attribute float aBright;
    attribute float aAccent;
    varying vec3 vColor;
    varying float vFade;
    uniform float uTime;
    uniform float uBoost;
    uniform float uDetail;
    uniform vec3 uCIn;
    uniform vec3 uCMid;
    uniform vec3 uCOut;
    uniform vec3 uCAccent;
    void main() {
      vec3 col = mix(uCIn, uCMid, clamp(aMix / 0.2, 0.0, 1.0));
      col = mix(col, uCOut, clamp((aMix - 0.2) / 0.8, 0.0, 1.0));
      col = mix(col, uCAccent, aAccent * 0.85);
      vColor = col * aBright;

      vec3 p = position;
      p.y += sin(uTime * 0.35 + p.x * 0.011 + p.z * 0.013) * 5.0 * uBoost;
      vec4 mv = modelViewMatrix * vec4(p, 1.0);
      float grow = 1.0 + uDetail * 0.35;
      float sz = size * uBoost * grow * (360.0 / -mv.z);
      gl_PointSize = clamp(sz, 1.0, 26.0);
      gl_Position = projectionMatrix * mv;
      vFade = smoothstep(1400.0, 420.0, -mv.z) * 0.55 + 0.45;
    }
  `,
  fragmentShader: `
    varying vec3 vColor;
    varying float vFade;
    uniform float uDetail;
    void main() {
      float d = length(gl_PointCoord - vec2(0.5));
      float a = smoothstep(0.5, 0.05, d);
      // 首页只做氛围底，压到 45%，保证列表文字可读；详情页拉满甚至略提
      float dim = mix(0.45, 1.14, uDetail);
      gl_FragColor = vec4(vColor, a * vFade * dim);
    }
  `,
});
const galaxy = new THREE.Points(galaxyGeo, galaxyMat);
galaxy.rotation.x = 0.10;
scene.add(galaxy);

// ---------- 星系核光晕 ----------
function radialTexture(stops) {
  const s = 128;
  const cv = document.createElement('canvas');
  cv.width = cv.height = s;
  const g = cv.getContext('2d');
  const grd = g.createRadialGradient(s / 2, s / 2, 0, s / 2, s / 2, s / 2);
  stops.forEach(([p, c]) => grd.addColorStop(p, c));
  g.fillStyle = grd;
  g.fillRect(0, 0, s, s);
  const t = new THREE.CanvasTexture(cv);
  t.needsUpdate = true;
  return t;
}

const coreTex = radialTexture([
  [0, 'rgba(255,236,255,0.95)'],
  [0.25, 'rgba(210,180,255,0.45)'],
  [0.6, 'rgba(140,120,255,0.12)'],
  [1, 'rgba(90,80,255,0)'],
]);
const coreSprite = new THREE.Sprite(new THREE.SpriteMaterial({
  map: coreTex, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false, opacity: 0.26,
}));
coreSprite.scale.set(300, 300, 1);
scene.add(coreSprite);

// ---------- 星系盘弥散辉光 ----------
const diskTex = radialTexture([
  [0, 'rgba(170,150,255,0.30)'],
  [0.45, 'rgba(110,110,255,0.16)'],
  [0.75, 'rgba(70,90,220,0.06)'],
  [1, 'rgba(40,60,200,0)'],
]);
const diskGlow = new THREE.Sprite(new THREE.SpriteMaterial({
  map: diskTex, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false, opacity: 0.55,
}));
diskGlow.scale.set(1040, 1040, 1);
scene.add(diskGlow);

// ---------- 星云团块：只靠点云太"硬"，加一层体积雾 ----------
function makeCloudTexture() {
  const s = 256;
  const cv = document.createElement('canvas');
  cv.width = cv.height = s;
  const g = cv.getContext('2d');
  for (let k = 0; k < 16; k++) {
    const cx = s / 2 + rand(-62, 62);
    const cy = s / 2 + rand(-62, 62);
    const rad = rand(28, 92);
    const grd = g.createRadialGradient(cx, cy, 0, cx, cy, rad);
    grd.addColorStop(0, 'rgba(255,255,255,0.085)');
    grd.addColorStop(0.55, 'rgba(255,255,255,0.035)');
    grd.addColorStop(1, 'rgba(255,255,255,0)');
    g.fillStyle = grd;
    g.fillRect(0, 0, s, s);
  }
  const t = new THREE.CanvasTexture(cv);
  t.needsUpdate = true;
  return t;
}

const CLOUD_TINTS = [0.32, 0.1, 0.85, 0.55, 0.7];
const nebulaClouds = [];
for (let k = 0; k < 11; k++) {
  const t = rand(0.24, 0.93);
  const armIdx = k % ARMS;
  const rad = t * RADIUS;
  const ang = (armIdx / ARMS) * Math.PI * 2 + rad * 0.0135 + rand(-0.2, 0.2);
  const mat = new THREE.SpriteMaterial({
    map: makeCloudTexture(),
    color: new THREE.Color(CLOUD_TINTS[k % CLOUD_TINTS.length] > 0.5 ? 0xff98e8 : 0xae8eff),
    transparent: true, blending: THREE.AdditiveBlending, depthWrite: false, opacity: 0,
  });
  const sp = new THREE.Sprite(mat);
  sp.position.set(Math.cos(ang) * rad, rand(-16, 16), Math.sin(ang) * rad);
  const size = rand(300, 560) * (1 - t * 0.22);
  sp.scale.set(size, size, 1);
  sp.userData.base = rand(0.42, 0.78);
  sp.userData.tint = CLOUD_TINTS[k % CLOUD_TINTS.length];   // 0=偏核心色 1=偏外缘色
  galaxy.add(sp);   // 挂在星系对象下，跟随自转
  nebulaClouds.push(sp);
}

// ---------- 预设二：微光尘埃（稀疏星尘 + 右侧一团粉色尘云） ----------
const DUST_CENTER = new THREE.Vector3(395, -115, -130);
const dustGroup = new THREE.Group();
scene.add(dustGroup);

const DUST_COUNT = 2600;
const dustPos = new Float32Array(DUST_COUNT * 3);
const dustCol = new Float32Array(DUST_COUNT * 3);
const cDustIn = new THREE.Color(0xffd0ee);
const cDustOut = new THREE.Color(0xff7fc4);
for (let i = 0; i < DUST_COUNT; i++) {
  const i3 = i * 3;
  const r = 200 * Math.pow(Math.random(), 0.62);
  const th = rand(0, Math.PI * 2);
  const ph = Math.acos(rand(-1, 1));
  dustPos[i3] = DUST_CENTER.x + r * Math.sin(ph) * Math.cos(th);
  dustPos[i3 + 1] = DUST_CENTER.y + r * Math.cos(ph) * 0.62;
  dustPos[i3 + 2] = DUST_CENTER.z + r * Math.sin(ph) * Math.sin(th);
  const c = cDustIn.clone().lerp(cDustOut, Math.min(1, r / 200));
  c.multiplyScalar(rand(0.5, 1.05));
  dustCol[i3] = c.r; dustCol[i3 + 1] = c.g; dustCol[i3 + 2] = c.b;
}
const dustGeo = new THREE.BufferGeometry();
dustGeo.setAttribute('position', new THREE.BufferAttribute(dustPos, 3));
dustGeo.setAttribute('color', new THREE.BufferAttribute(dustCol, 3));
const dustMat = new THREE.PointsMaterial({
  size: 2.4, vertexColors: true, transparent: true, opacity: 0.85,
  depthWrite: false, blending: THREE.AdditiveBlending, sizeAttenuation: true,
});
const dustPoints = new THREE.Points(dustGeo, dustMat);
dustGroup.add(dustPoints);

const dustCloudTex = radialTexture([
  [0, 'rgba(255,214,240,0.34)'],
  [0.4, 'rgba(255,140,210,0.16)'],
  [0.75, 'rgba(200,120,255,0.05)'],
  [1, 'rgba(150,110,255,0)'],
]);
const dustCloud = new THREE.Sprite(new THREE.SpriteMaterial({
  map: dustCloudTex, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false, opacity: 0.55,
}));
dustCloud.position.copy(DUST_CENTER);
dustCloud.scale.set(560, 560, 1);
dustGroup.add(dustCloud);

// ---------- 远景恒星 ----------
const STAR_COUNT = 2400;
const starPos = new Float32Array(STAR_COUNT * 3);
const starCol = new Float32Array(STAR_COUNT * 3);
for (let i = 0; i < STAR_COUNT; i++) {
  const i3 = i * 3;
  const r = rand(760, 1900);
  const theta = rand(0, Math.PI * 2);
  const phi = Math.acos(rand(-1, 1));
  starPos[i3] = r * Math.sin(phi) * Math.cos(theta);
  starPos[i3 + 1] = r * Math.cos(phi) * 0.6;
  starPos[i3 + 2] = r * Math.sin(phi) * Math.sin(theta);
  const c = new THREE.Color().setHSL(rand(0.55, 0.78), rand(0.2, 0.6), rand(0.7, 1));
  starCol[i3] = c.r; starCol[i3 + 1] = c.g; starCol[i3 + 2] = c.b;
}
const starGeo = new THREE.BufferGeometry();
starGeo.setAttribute('position', new THREE.BufferAttribute(starPos, 3));
starGeo.setAttribute('color', new THREE.BufferAttribute(starCol, 3));
const stars = new THREE.Points(starGeo, new THREE.PointsMaterial({
  size: 2.2, vertexColors: true, transparent: true, opacity: 0.7,
  depthWrite: false, blending: THREE.AdditiveBlending, sizeAttenuation: true,
}));
scene.add(stars);

// ---------- 相机轨道 ----------
const HOME = { radius: 360, phi: 0.40, fov: 58 };
const DETAIL = { radius: 800, phi: 0.34, fov: 54 };
const DUST_HOME = { radius: 420, phi: 0.30, fov: 58 };
const DUST_DETAIL = { radius: 780, phi: 0.26, fov: 54 };

const orbit = {
  theta: 0.6, phi: HOME.phi, radius: HOME.radius,
  tTheta: 0.6, tPhi: HOME.phi, tRadius: HOME.radius,
  mode: 'home',
  spin: 0,
};

let preset = 'spiral';

const mouse = { x: 0, y: 0, tx: 0, ty: 0 };
window.addEventListener('mousemove', (e) => {
  if (orbit.mode === 'detail') return;
  mouse.tx = (e.clientX / window.innerWidth - 0.5) * 2;
  mouse.ty = (e.clientY / window.innerHeight - 0.5) * 2;
});

let playing = false;
function setPlaying(v) { playing = !!v; }

function view() {
  if (preset === 'dust') return orbit.mode === 'detail' ? DUST_DETAIL : DUST_HOME;
  return orbit.mode === 'detail' ? DETAIL : HOME;
}

function setMode(mode) {
  orbit.mode = mode;
  const v = view();
  orbit.tRadius = v.radius;
  orbit.tPhi = v.phi;
  camera.fov = v.fov;
  camera.updateProjectionMatrix();
}

function setPreset(name) {
  preset = name === 'dust' ? 'dust' : 'spiral';
  const spiral = preset === 'spiral';
  galaxy.visible = spiral;
  coreSprite.visible = spiral;
  diskGlow.visible = spiral;
  dustGroup.visible = !spiral;
  const v = view();
  orbit.tRadius = v.radius;
  orbit.tPhi = v.phi;
  camera.fov = v.fov;
  camera.updateProjectionMatrix();
  return preset;
}

// 由封面主色推导调色板；传 null 恢复默认紫色系
function setTheme(rgb) {
  if (!rgb) {
    paletteTarget.in.copy(PALETTE_DEFAULT.in);
    paletteTarget.mid.copy(PALETTE_DEFAULT.mid);
    paletteTarget.out.copy(PALETTE_DEFAULT.out);
    paletteTarget.accent.copy(PALETTE_DEFAULT.accent);
    return;
  }
  const base = new THREE.Color(`rgb(${rgb.r}, ${rgb.g}, ${rgb.b})`);
  const hsl = { h: 0, s: 0, l: 0 };
  base.getHSL(hsl);
  const h = hsl.h;
  const s = Math.min(1, hsl.s * 1.1 + 0.18);
  paletteTarget.in.setHSL(h, Math.min(1, s * 0.55), 0.87);
  paletteTarget.mid.setHSL(h, s, 0.63);
  paletteTarget.out.setHSL((h + 0.045) % 1, Math.min(1, s * 0.95), 0.45);
  paletteTarget.accent.setHSL((h + 0.11) % 1, 0.9, 0.7);
}

function orbitBy(dx, dy) {
  orbit.tTheta -= dx * 0.0042;
  orbit.tPhi = Math.max(-0.35, Math.min(1.32, orbit.tPhi - dy * 0.0032));
  orbit.spin += dx * 0.00008;
}

function zoom(deltaY) {
  const k = Math.exp(deltaY * 0.0011);
  orbit.tRadius = Math.max(180, Math.min(980, orbit.tRadius * k));
}

window.__galaxy = {
  setPlaying, setMode, orbitBy, zoom, setPreset, setTheme,
  isDetail: () => orbit.mode === 'detail',
  getPreset: () => preset,
  getPalette: () => ({
    in: '#' + palette.in.getHexString(),
    mid: '#' + palette.mid.getHexString(),
    out: '#' + palette.out.getHexString(),
    target: '#' + paletteTarget.mid.getHexString(),
  }),
};

function resize() {
  const w = window.innerWidth, h = window.innerHeight;
  renderer.setSize(w, h, false);
  camera.aspect = w / h;
  camera.updateProjectionMatrix();
}
window.addEventListener('resize', resize);
resize();

const clock = new THREE.Clock();
let boost = 1;
let detailMix = 0;
const WHITE = new THREE.Color(0xffffff);
const TMP_C = new THREE.Color();

function animate() {
  requestAnimationFrame(animate);
  const dt = Math.min(clock.getDelta(), 0.05);
  const t = clock.elapsedTime;

  const isDetail = orbit.mode === 'detail';
  detailMix += ((isDetail ? 1 : 0) - detailMix) * 0.045;

  boost += ((playing ? 1.5 : 1) - boost) * 0.03;
  galaxyMat.uniforms.uTime.value = t;
  galaxyMat.uniforms.uBoost.value = boost;
  galaxyMat.uniforms.uDetail.value = detailMix;

  // 调色板平滑过渡
  const k = Math.min(1, dt * 2.2);
  palette.in.lerp(paletteTarget.in, k);
  palette.mid.lerp(paletteTarget.mid, k);
  palette.out.lerp(paletteTarget.out, k);
  palette.accent.lerp(paletteTarget.accent, k);
  galaxyMat.uniforms.uCIn.value.copy(palette.in);
  galaxyMat.uniforms.uCMid.value.copy(palette.mid);
  galaxyMat.uniforms.uCOut.value.copy(palette.out);
  galaxyMat.uniforms.uCAccent.value.copy(palette.accent);

  // 自转：播放时更快；详情页随拖动附加自转
  galaxy.rotation.y += dt * (playing ? 0.05 : 0.022) + orbit.spin * dt * 40;
  galaxy.rotation.x = 0.10 + detailMix * 0.04;
  dustGroup.rotation.y += dt * 0.014;
  stars.rotation.y -= dt * 0.006;

  // 相机：首页自动缓慢环绕 + 鼠标视差；详情页交给用户
  if (isDetail) {
    orbit.tTheta += dt * 0.045;
  } else {
    // 微光尘埃预设保持构图稳定，避免尘云飘到列表文字上
    orbit.tTheta += dt * (preset === 'dust' ? 0 : 0.02);
    orbit.tPhi = view().phi + mouse.y * 0.06;
  }

  mouse.x += (mouse.tx - mouse.x) * 0.04;
  mouse.y += (mouse.ty - mouse.y) * 0.04;

  orbit.theta += (orbit.tTheta - orbit.theta) * 0.075;
  orbit.phi += (orbit.tPhi - orbit.phi) * 0.06;
  orbit.radius += (orbit.tRadius - orbit.radius) * 0.06;

  const parallax = isDetail ? 0 : 1;
  const theta = orbit.theta + mouse.x * 0.09 * parallax;
  const phi = orbit.phi + mouse.y * 0.05 * parallax;
  const r = orbit.radius;

  camera.position.set(
    r * Math.cos(phi) * Math.sin(theta),
    r * Math.sin(phi),
    r * Math.cos(phi) * Math.cos(theta)
  );
  camera.lookAt(0, 0, 0);

  coreSprite.material.opacity = 0.11 + detailMix * 0.17 + (playing ? 0.03 : 0);
  coreSprite.scale.setScalar(270 + detailMix * 100);
  coreSprite.material.color.copy(palette.mid).lerp(WHITE, 0.55);
  diskGlow.material.opacity = 0.16 + detailMix * 0.34;

  const cloudK = (0.5 + detailMix * 0.5) * (playing ? 1.12 : 1);
  for (let i = 0; i < nebulaClouds.length; i++) {
    const sp = nebulaClouds[i];
    sp.material.opacity = sp.userData.base * cloudK;
    TMP_C.copy(palette.in).lerp(palette.mid, sp.userData.tint * 0.6).lerp(palette.out, sp.userData.tint * 0.35);
    sp.material.color.copy(TMP_C);
  }

  // 微光尘埃跟随主题色
  dustMat.color.copy(palette.mid).lerp(WHITE, 0.45);
  dustCloud.material.color.copy(palette.mid).lerp(WHITE, 0.25);
  dustCloud.material.opacity = 0.4 + detailMix * 0.2;

  renderer.render(scene, camera);
}
animate();
