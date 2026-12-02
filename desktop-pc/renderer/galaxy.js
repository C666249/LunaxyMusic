// 3D 粒子星河 —— 首页做氛围背景，详情页可拖动旋转 / 滚轮缩放
// 支持两套预设：spiral（螺旋星河）/ dust（微光尘埃），以及按封面主色换主题色
'use strict';
import * as THREE from './vendor/three.module.min.js';
import { drawMiniGlass } from './mini-glass.mjs';
import { projectLyricPlane, turnCamera } from './galaxy-view.mjs';

const canvas = document.getElementById('galaxy');
const renderer = new THREE.WebGLRenderer({ canvas, antialias: false, alpha: true });
const context = renderer.getContext();
const gpuInfo = context.getExtension('WEBGL_debug_renderer_info');
const gpuName = gpuInfo ? context.getParameter(gpuInfo.UNMASKED_RENDERER_WEBGL) : '';
const softwareRenderer = /swiftshader|llvmpipe|software|basic render/i.test(gpuName);
canvas.dataset.renderer = softwareRenderer ? 'software' : 'hardware';
renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, softwareRenderer ? .8 : 1.5));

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
const GALAXY_COUNT = 46000;
const RADIUS = 520;
const ARMS = 3;
const positions = new Float32Array(GALAXY_COUNT * 3);
const mixArr = new Float32Array(GALAXY_COUNT);      // 0=核心 1=外缘
const brightArr = new Float32Array(GALAXY_COUNT);
const accentArr = new Float32Array(GALAXY_COUNT);
const phaseArr = new Float32Array(GALAXY_COUNT);   // 扩散相位
const randArr = new Float32Array(GALAXY_COUNT);    // 密度裁切用的随机数
const pushArr = new Float32Array(GALAXY_COUNT);    // 向外扩散的权重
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
  phaseArr[i] = Math.random();
  randArr[i] = Math.random();
  pushArr[i] = isCore ? rand(0.2, 0.45) : isHaze ? rand(0.55, 0.9) : rand(0.75, 1.0);
  brightArr[i] = isCore ? rand(0.95, 1.3) : isHaze ? rand(0.34, 0.62) : rand(0.6, 1.15);
  accentArr[i] = (!isCore && !isHaze && Math.random() < 0.06) ? 1 : 0;
  // 少量亮星让旋臂有层次；弥散粒子压小，只做底噪
  if (isHaze) sizes[i] = rand(1.1, 2.6);
  else sizes[i] = Math.random() < 0.05 ? rand(5.0, 8.5) : rand(1.8, 4.2);
}

const galaxyGeo = new THREE.BufferGeometry();
galaxyGeo.setAttribute('position', new THREE.BufferAttribute(positions, 3));
galaxyGeo.setAttribute('size', new THREE.BufferAttribute(sizes, 1));
galaxyGeo.setAttribute('aMix', new THREE.BufferAttribute(mixArr, 1));
galaxyGeo.setAttribute('aBright', new THREE.BufferAttribute(brightArr, 1));
galaxyGeo.setAttribute('aAccent', new THREE.BufferAttribute(accentArr, 1));
galaxyGeo.setAttribute('aPhase', new THREE.BufferAttribute(phaseArr, 1));
galaxyGeo.setAttribute('aRand', new THREE.BufferAttribute(randArr, 1));
galaxyGeo.setAttribute('aPush', new THREE.BufferAttribute(pushArr, 1));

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
    uFlow: { value: 1 },
    uBright: { value: 1 },
    uSize: { value: 1 },
    uDensity: { value: 1 },
  },
  vertexShader: `
    attribute float size;
    attribute float aMix;
    attribute float aBright;
    attribute float aAccent;
    attribute float aPhase;
    attribute float aRand;
    attribute float aPush;
    varying vec3 vColor;
    varying float vFade;
    uniform float uTime;
    uniform float uBoost;
    uniform float uDetail;
    uniform float uFlow;
    uniform float uBright;
    uniform float uSize;
    uniform float uDensity;
    uniform vec3 uCIn;
    uniform vec3 uCMid;
    uniform vec3 uCOut;
    uniform vec3 uCAccent;
    void main() {
      // 密度：低于阈值的粒子直接不画（不用 discard，避免某些驱动整批点消失）
      float keep = step(aRand, uDensity);

      vec3 col = mix(uCIn, uCMid, clamp(aMix / 0.2, 0.0, 1.0));
      col = mix(col, uCOut, clamp((aMix - 0.2) / 0.8, 0.0, 1.0));
      col = mix(col, uCAccent, aAccent * 0.85);
      vColor = col * aBright * uBright * keep;

      vec3 p = position;
      // 缓慢扩散：全盘同一相位地"呼吸"放大，旋臂不会被各自位移抹散
      // （逐粒子相位做径向漂移会把旋臂糊成一团，这个坑已经踩过）
      float br = 1.0 + uFlow * 0.085 * (0.5 + 0.5 * sin(uTime * 0.15));
      p.xz *= br;
      p.y *= mix(1.0, br, 0.5);
      p.y += sin(uTime * 0.35 + p.x * 0.011 + p.z * 0.013) * 5.0 * uBoost;
      vec4 mv = modelViewMatrix * vec4(p, 1.0);
      float grow = 1.0 + uDetail * 0.35;
      float sz = size * uSize * uBoost * grow * (360.0 / -mv.z);
      gl_PointSize = clamp(sz, 1.0, 30.0);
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
      // 首页只做氛围底（0.42），保证列表文字不被星核冲掉；详情页拉满
      float dim = mix(0.42, 1.28, uDetail);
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

const starTexture = radialTexture([
  [0, 'rgba(255,255,255,1)'],
  [.35, 'rgba(255,255,255,.8)'],
  [.7, 'rgba(255,255,255,.22)'],
  [1, 'rgba(255,255,255,0)'],
]);

const coreTex = radialTexture([
  [0, 'rgba(255,236,255,0.95)'],
  [0.25, 'rgba(210,180,255,0.45)'],
  [0.6, 'rgba(140,120,255,0.12)'],
  [1, 'rgba(90,80,255,0)'],
]);
const coreSprite = new THREE.Sprite(new THREE.SpriteMaterial({
  map: coreTex, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false, opacity: 0.26,
  fog: false,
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
  fog: false,
}));
diskGlow.scale.set(1120, 1120, 1);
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
    fog: false,
  });
  const sp = new THREE.Sprite(mat);
  sp.position.set(Math.cos(ang) * rad, rand(-16, 16), Math.sin(ang) * rad);
  const size = rand(300, 560) * (1 - t * 0.22);
  sp.scale.set(size, size, 1);
  sp.userData.base = rand(0.16, 0.32);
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
  map: starTexture,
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
  fog: false,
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
  map: starTexture,
  size: 2.2, vertexColors: true, transparent: true, opacity: 0.7,
  depthWrite: false, blending: THREE.AdditiveBlending, sizeAttenuation: true,
  fog: false,
}));
scene.add(stars);

// ---------- 远景星尘晕：把粒子铺到整个视野，避免只有画面下半部有东西 ----------
const HALO_COUNT = 6200;
const haloPos = new Float32Array(HALO_COUNT * 3);
const haloCol = new Float32Array(HALO_COUNT * 3);
for (let i = 0; i < HALO_COUNT; i++) {
  const i3 = i * 3;
  // 球壳 + 轻微压扁，靠近相机的部分更稀，避免糊住歌词
  const r = 430 + Math.pow(Math.random(), 0.55) * 1500;
  const theta = rand(0, Math.PI * 2);
  const phi = Math.acos(rand(-1, 1));
  haloPos[i3] = r * Math.sin(phi) * Math.cos(theta);
  haloPos[i3 + 1] = r * Math.cos(phi) * 0.8;
  haloPos[i3 + 2] = r * Math.sin(phi) * Math.sin(theta);
  const b = rand(0.16, 0.66) * (r < 700 ? 0.55 : 1);
  haloCol[i3] = b; haloCol[i3 + 1] = b; haloCol[i3 + 2] = b;
}
const haloGeo = new THREE.BufferGeometry();
haloGeo.setAttribute('position', new THREE.BufferAttribute(haloPos, 3));
haloGeo.setAttribute('color', new THREE.BufferAttribute(haloCol, 3));
const haloMat = new THREE.PointsMaterial({
  map: starTexture,
  size: 1.9, vertexColors: true, transparent: true, opacity: 0.4,
  depthWrite: false, blending: THREE.AdditiveBlending, sizeAttenuation: true,
  fog: false,
});
const halo = new THREE.Points(haloGeo, haloMat);
scene.add(halo);

// Scattered stars and staggered wave sheets in the same space as the lyric plane.
const diffuseCount = softwareRenderer ? 15000 : 36000;
const diffusePositions = new Float32Array(diffuseCount * 3);
const diffuseBands = new Float32Array(diffuseCount);
const diffuseLights = new Float32Array(diffuseCount);
for (let i = 0; i < diffuseCount; i++) {
  const offset = i * 3;
  const z = rand(-1920, 1250);
  const loose = i % 5 === 0;
  diffuseBands[i] = loose ? -1 : Math.floor(rand(0, 9));
  diffusePositions[offset] = rand(-1750, 1750);
  diffusePositions[offset + 1] = loose ? rand(-1050, 1050) : (Math.random() - Math.random()) * 100;
  diffusePositions[offset + 2] = z;
  diffuseLights[i] = rand(.24, 1);
}
const diffuseGeo = new THREE.BufferGeometry();
diffuseGeo.setAttribute('position', new THREE.BufferAttribute(diffusePositions, 3));
diffuseGeo.setAttribute('aBand', new THREE.BufferAttribute(diffuseBands, 1));
diffuseGeo.setAttribute('aLight', new THREE.BufferAttribute(diffuseLights, 1));
const diffuseMat = new THREE.ShaderMaterial({
  transparent: true, depthWrite: false, blending: THREE.AdditiveBlending,
  uniforms: {
    uMotion: { value: 0 }, uSize: { value: 1 }, uBright: { value: 1 }, uTint: { value: new THREE.Color() },
  },
  vertexShader: `
    uniform float uMotion, uSize;
    attribute float aBand, aLight;
    varying float vLight;
    void main() {
      vec3 p = position;
      float band = aBand - 4.0;
      if (aBand >= 0.0) {
        float direction = mod(aBand, 2.0) * 2.0 - 1.0;
        float phase = p.z * 0.0062 + direction * uMotion * 0.24 + band * 0.66;
        phase += 0.36 * sin(p.x * 0.003 + band * 0.45);
        p.y += band * 133.0 + 148.0 * cos(phase) + 22.0 * cos(phase * 2.0);
        p.z += 30.0 * sin(phase + 1.3);
      }
      vec4 mv = modelViewMatrix * vec4(p, 1.0);
      float distance = -mv.z;
      gl_Position = projectionMatrix * mv;
      gl_PointSize = clamp(1.0 + 620.0 / max(70.0, distance), 1.05, 3.45) * uSize;
      vLight = aLight * smoothstep(32.0, 230.0, distance) * (1.0 - 0.64 * smoothstep(820.0, 3200.0, distance));
      if (aBand < 0.0) vLight *= 0.67;
    }
  `,
  fragmentShader: `
    uniform float uBright;
    uniform vec3 uTint;
    varying float vLight;
    void main() {
      float fade = 1.0 - smoothstep(0.06, 0.5, length(gl_PointCoord - vec2(0.5)));
      gl_FragColor = vec4(uTint, vLight * fade * uBright);
    }
  `,
});
const diffuseStars = new THREE.Points(diffuseGeo, diffuseMat);
diffuseStars.visible = false;
diffuseStars.frustumCulled = false;
scene.add(diffuseStars);

// ---------- 迎面星尘：从远处沿视线扑向相机，"慢慢扩散然后甩到脸上" ----------
scene.add(camera);   // 让挂在相机下的粒子一起渲染
const RUSH_COUNT = 2200;
const RUSH_FAR = 2600;
const RUSH_NEAR = 90;
const rushPos = new Float32Array(RUSH_COUNT * 3);
const rushCol = new Float32Array(RUSH_COUNT * 3);
const rushSpd = new Float32Array(RUSH_COUNT);
for (let i = 0; i < RUSH_COUNT; i++) {
  const i3 = i * 3;
  const z = -rand(RUSH_NEAR + 200, RUSH_FAR);
  const spread = -z * 0.62;
  rushPos[i3] = rand(-1, 1) * spread;
  rushPos[i3 + 1] = rand(-1, 1) * spread * 0.58;
  rushPos[i3 + 2] = z;
  rushSpd[i] = rand(0.7, 1.6);
}
const rushGeo = new THREE.BufferGeometry();
rushGeo.setAttribute('position', new THREE.BufferAttribute(rushPos, 3));
rushGeo.setAttribute('color', new THREE.BufferAttribute(rushCol, 3));
const rushMat = new THREE.PointsMaterial({
  map: starTexture,
  size: 2.6, vertexColors: true, transparent: true, opacity: 0.5,
  depthWrite: false, blending: THREE.AdditiveBlending, sizeAttenuation: true,
  fog: false,
});
const rush = new THREE.Points(rushGeo, rushMat);
rush.frustumCulled = false;
camera.add(rush);

function updateRush(dt, speed) {
  const base = 78 * speed;
  if (base <= 0.01) { rushMat.opacity = 0; return; }
  const col = TMP_C.copy(palette.in).lerp(palette.mid, 0.55).lerp(palette.out, 0.18);
  for (let i = 0; i < RUSH_COUNT; i++) {
    const i3 = i * 3;
    let z = rushPos[i3 + 2] + base * rushSpd[i] * dt;
    if (z > -RUSH_NEAR) {
      z -= RUSH_FAR;
      const spread = -z * 0.62;
      rushPos[i3] = rand(-1, 1) * spread;
      rushPos[i3 + 1] = rand(-1, 1) * spread * 0.58;
    }
    rushPos[i3 + 2] = z;
    const d = -z;
    const fadeFar = Math.min(1, Math.max(0, (RUSH_FAR - d) / 760));
    const fadeNear = Math.min(1, Math.max(0, (d - RUSH_NEAR) / 260));
    const a = fadeFar * fadeFar * fadeNear;
    rushCol[i3] = col.r * a;
    rushCol[i3 + 1] = col.g * a;
    rushCol[i3 + 2] = col.b * a;
  }
  rushGeo.attributes.position.needsUpdate = true;
  rushGeo.attributes.color.needsUpdate = true;
  rushMat.opacity = 0.28 + detailMix * 0.35;
}

// ---------- 相机轨道 ----------
const HOME = { radius: 400, phi: 0.40, fov: 58 };
const DETAIL = { radius: 660, phi: 0.42, fov: 56 };
const DUST_HOME = { radius: 420, phi: 0.30, fov: 58 };

const orbit = {
  theta: 0.6, phi: HOME.phi, radius: HOME.radius,
  tTheta: 0.6, tPhi: HOME.phi, tRadius: HOME.radius,
  mode: 'home',
};

let preset = 'spiral';

// 控制室参数（全部实时生效，见 setParams）
const PARAM_DEFAULTS = {
  spin: 1,       // 自转速度倍率
  flow: 1,       // 向外扩散速度倍率
  rush: 1,       // 迎面星尘速度倍率
  density: 1,    // 粒子密度 0.15~1
  bright: 1,     // 亮度倍率
  size: 1,       // 粒子大小倍率
  dist: 660,     // 详情页相机距离
  tilt: 0.42,    // 详情页视线倾角
  cloud: 1,      // 星云浓度倍率
  detailStyle: 'diffuse',
};
const params = { ...PARAM_DEFAULTS };

const mouse = { x: 0, y: 0, tx: 0, ty: 0 };
window.addEventListener('mousemove', (e) => {
  if (orbit.mode === 'detail') return;
  mouse.tx = (e.clientX / window.innerWidth - 0.5) * 2;
  mouse.ty = (e.clientY / window.innerHeight - 0.5) * 2;
});

let playing = false;
function setPlaying(v) { playing = !!v; }

const DETAIL_VIEW = { radius: DETAIL.radius, phi: DETAIL.phi, fov: DETAIL.fov };
const reducedMotion = matchMedia('(prefers-reduced-motion: reduce)');
function view() {
  if (orbit.mode === 'detail') {
    DETAIL_VIEW.radius = params.dist;
    DETAIL_VIEW.phi = params.tilt;
    return DETAIL_VIEW;
  }
  return preset === 'dust' ? DUST_HOME : HOME;
}

function applyUniforms(settings) {
  galaxyMat.uniforms.uFlow.value = settings.flow;
  galaxyMat.uniforms.uBright.value = settings.bright;
  galaxyMat.uniforms.uSize.value = settings.size;
  galaxyMat.uniforms.uDensity.value = settings.density;
}

function setParams(patch) {
  Object.assign(params, patch);
  if (orbit.mode === 'detail') {
    applyUniforms(params);
    if ('dist' in patch) orbit.tRadius = params.dist;
    if ('tilt' in patch) orbit.tPhi = params.tilt;
  }
  return params;
}

function getParams() { return { ...params }; }

let homeTheta = orbit.theta;
let homeRotation = galaxy.rotation.y;

function setMode(mode) {
  if (mode === orbit.mode) return;
  orbit.mode = mode;
  const v = view();
  orbit.tRadius = v.radius;
  orbit.tPhi = v.phi;
  if (mode === 'detail') {
    applyUniforms(params);
    homeTheta = orbit.theta;
    homeRotation = galaxy.rotation.y;
    orbit.tTheta = orbit.theta;
    detailTheta = orbit.theta;
    detailPhi = v.phi;
    diffuseStars.rotation.y = detailTheta;
    lyricNormal.set(Math.cos(detailPhi) * Math.sin(detailTheta), Math.sin(detailPhi), Math.cos(detailPhi) * Math.cos(detailTheta));
    lyricRight.set(Math.cos(detailTheta), 0, -Math.sin(detailTheta));
    lyricDown.crossVectors(lyricRight, lyricNormal);
  } else {
    applyUniforms(PARAM_DEFAULTS);
    orbit.theta = orbit.tTheta = homeTheta;
    galaxy.rotation.y = homeRotation;
  }
}

function setPreset(name) {
  preset = name === 'dust' ? 'dust' : 'spiral';
  if (orbit.mode === 'home') {
    const v = view();
    orbit.tRadius = v.radius;
    orbit.tPhi = v.phi;
  }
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

let detailTheta = 0;
let detailPhi = 0;
const lyricNormal = new THREE.Vector3();
const lyricRight = new THREE.Vector3();
const lyricDown = new THREE.Vector3();
const viewProjection = new THREE.Matrix4();
const clipCenter = new THREE.Vector4();
const clipRight = new THREE.Vector4();
const clipDown = new THREE.Vector4();
let lyricTransform = '';

function positionLyricPlane() {
  const w = window.innerWidth, h = window.innerHeight;
  const unit = (2 * DETAIL.radius * Math.tan(THREE.MathUtils.degToRad(DETAIL.fov / 2))) / h;
  // The plane has readable text on both sides when orbiting behind the center.
  const side = lyricNormal.dot(camera.position) < 0 ? -1 : 1;
  camera.updateMatrixWorld();
  viewProjection.multiplyMatrices(camera.projectionMatrix, camera.matrixWorldInverse);
  clipCenter.set(0, 0, 0, 1).applyMatrix4(viewProjection);
  clipRight.set(lyricRight.x * unit * side, 0, lyricRight.z * unit * side, 0).applyMatrix4(viewProjection);
  clipDown.set(lyricDown.x * unit, lyricDown.y * unit, lyricDown.z * unit, 0).applyMatrix4(viewProjection);
  lyricTransform = `matrix3d(${projectLyricPlane(clipCenter, clipRight, clipDown, w, h).map(v => v.toFixed(8)).join(',')})`;
}

function orbitBy(dx, dy) {
  turnCamera(orbit, dx, dy);
}

function zoom(deltaY) {
  const k = Math.exp(deltaY * 0.0011);
  orbit.tRadius = Math.max(180, Math.min(1100, orbit.tRadius * k));
}

window.__galaxy = {
  setPlaying, setMode, orbitBy, zoom, setPreset, setTheme, setParams, getParams,
  isDetail: () => orbit.mode === 'detail',
  getLyricTransform: () => lyricTransform,
  getOrbit: () => ({
    turn: orbit.theta - detailTheta,
    pitch: orbit.phi - detailPhi,
  }),
  getPreset: () => preset,
  getDebug: () => ({
    detailMix: +detailMix.toFixed(3),
    uDetail: galaxyMat.uniforms.uDetail.value,
    uBright: galaxyMat.uniforms.uBright.value,
    uDensity: galaxyMat.uniforms.uDensity.value,
    visible: galaxy.visible,
    diffuse: diffuseStars.visible,
    cameraTarget: [orbit.tTheta, orbit.tPhi, orbit.tRadius],
    spinRate: currentSpinRate,
  }),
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
let currentSpinRate = 0;
const WHITE = new THREE.Color(0xffffff);
const TMP_C = new THREE.Color();
const TMP_V = new THREE.Vector3();
const TMP_V2 = new THREE.Vector3();
const TMP_V3 = new THREE.Vector3();
let lastFrame = -Infinity;

function animate(now = performance.now()) {
  requestAnimationFrame(animate);
  if (softwareRenderer && now - lastFrame < 30) return;
  lastFrame = now;
  const dt = Math.min(clock.getDelta(), 0.05);
  if (document.hidden) return;

  const isDetail = orbit.mode === 'detail';
  const settings = isDetail ? params : PARAM_DEFAULTS;
  const diffuse = isDetail && params.detailStyle === 'diffuse';
  const spiral = !diffuse && (isDetail || preset === 'spiral');
  galaxy.visible = coreSprite.visible = diskGlow.visible = spiral;
  dustGroup.visible = !isDetail && preset === 'dust';
  diffuseStars.visible = diffuse;
  const move = !reducedMotion.matches;
  const ease = move ? (1 - Math.exp(-dt * 7)) : 1;
  const targetMix = isDetail ? 1 : 0;
  detailMix += (targetMix - detailMix) * ease;
  const nextFov = view().fov;
  if (Math.abs(camera.fov - nextFov) > 0.02) {
    camera.fov += (nextFov - camera.fov) * ease;
    camera.updateProjectionMatrix();
  }

  boost += ((playing ? 1.23 : 1) - boost) * 0.03;
  if (move) galaxyMat.uniforms.uTime.value += dt;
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

  // Detail rotation is independent of playback and camera interaction.
  const spinK = move ? settings.spin : 0;
  const detailSpin = diffuse ? .012 : .003;
  currentSpinRate = (isDetail ? detailSpin : (playing ? .05 : .022)) * spinK;
  galaxy.rotation.y += dt * currentSpinRate;
  if (diffuse) {
    diffuseStars.rotation.y += dt * currentSpinRate;
    diffuseGeo.setDrawRange(0, Math.round(diffuseCount * params.density));
    const uniforms = diffuseMat.uniforms;
    if (move) uniforms.uMotion.value += dt * params.flow;
    uniforms.uSize.value = params.size * renderer.getPixelRatio();
    uniforms.uBright.value = .78 * params.bright;
    uniforms.uTint.value.copy(palette.mid).lerp(WHITE, .80);
  }
  galaxy.rotation.x = 0.10 + detailMix * 0.04;
  dustGroup.rotation.y += dt * 0.014 * spinK;
  stars.rotation.y -= dt * 0.006 * spinK;
  halo.rotation.y -= dt * 0.0035 * spinK;

  // 相机：首页自动缓慢环绕 + 鼠标视差；详情页交给用户
  if (!isDetail) {
    // 微光尘埃预设保持构图稳定，避免尘云飘到列表文字上
    orbit.tTheta += dt * (move && preset !== 'dust' ? 0.02 : 0);
    orbit.tPhi = view().phi + (move ? mouse.y * 0.06 : 0);
  }

  mouse.x += (mouse.tx - mouse.x) * 0.04;
  mouse.y += (mouse.ty - mouse.y) * 0.04;

  orbit.theta += (orbit.tTheta - orbit.theta) * 0.075;
  orbit.phi += (orbit.tPhi - orbit.phi) * 0.06;
  orbit.radius += (orbit.tRadius - orbit.radius) * 0.06;

  const parallax = isDetail || !move ? 0 : 1;
  const theta = orbit.theta + mouse.x * 0.09 * parallax;
  const phi = orbit.phi + mouse.y * 0.05 * parallax;
  const r = orbit.radius;

  camera.position.set(
    r * Math.cos(phi) * Math.sin(theta),
    r * Math.sin(phi),
    r * Math.cos(phi) * Math.cos(theta)
  );

  // The detail camera looks at the shared center. Retain the home composition.
  const lookOff = isDetail ? 0 : 130;
  TMP_V.copy(camera.position).multiplyScalar(-1).normalize();
  TMP_V2.set(0, 1, 0);
  TMP_V3.crossVectors(TMP_V, TMP_V2).normalize().multiplyScalar(-lookOff);
  camera.lookAt(TMP_V3);
  if (isDetail) positionLyricPlane();

  coreSprite.material.opacity = 0.07 + detailMix * 0.05 + (playing ? 0.02 : 0);
  coreSprite.scale.setScalar(300 + detailMix * 76);
  coreSprite.material.color.copy(palette.mid).lerp(WHITE, 0.55);
  diskGlow.material.opacity = 0.10 + detailMix * 0.11;

  // 远景星尘随主题色偏染，详情页提亮，铺满画面
  haloMat.color.copy(palette.mid).lerp(WHITE, 0.62);
  haloMat.opacity = 0.14 + detailMix * 0.24;

  const cloudK = (diffuse ? .19 : 0.5 + detailMix * 0.5) * (playing ? 1.12 : 1) * settings.cloud;
  for (let i = 0; i < nebulaClouds.length; i++) {
    const sp = nebulaClouds[i];
    sp.material.opacity = sp.userData.base * cloudK;
    TMP_C.copy(palette.in).lerp(palette.mid, sp.userData.tint * 0.6).lerp(palette.out, sp.userData.tint * 0.35);
    sp.material.color.copy(TMP_C);
  }

  // 微光尘埃跟随主题色
  dustMat.color.copy(palette.mid).lerp(WHITE, 0.45);
  dustCloud.material.color.copy(palette.mid).lerp(WHITE, 0.25);
  dustCloud.material.opacity = 0.26 + detailMix * 0.12;

  if (move) updateRush(dt, settings.rush);
  else rushMat.opacity = 0;

  renderer.render(scene, camera);
  if (!softwareRenderer) drawMiniGlass(renderer, now);
}
animate();
window.dispatchEvent(new Event('galaxy-ready'));
