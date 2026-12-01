// 3D 粒子星河背景（参考 Mineradio 沉浸式粒子视觉）
'use strict';
import * as THREE from './vendor/three.module.min.js';

const canvas = document.getElementById('galaxy');
const renderer = new THREE.WebGLRenderer({ canvas, antialias: false, alpha: true });
renderer.setPixelRatio(Math.min(window.devicePixelRatio, 1.8));

const scene = new THREE.Scene();
scene.fog = new THREE.FogExp2(0x07070f, 0.0022);
const camera = new THREE.PerspectiveCamera(58, 1, 0.1, 4000);
camera.position.set(0, 90, 320);

// ---------- 螺旋星系粒子 ----------
const GALAXY_COUNT = 11000;
const RADIUS = 460;
const ARMS = 4;
const positions = new Float32Array(GALAXY_COUNT * 3);
const colors = new Float32Array(GALAXY_COUNT * 3);
const sizes = new Float32Array(GALAXY_COUNT);
const cIn = new THREE.Color(0xffc7f2);      // 核心 粉白
const cMid = new THREE.Color(0x8f7bff);     // 中环 紫
const cOut = new THREE.Color(0x3a6bff);     // 外缘 蓝
const cAccent = new THREE.Color(0x58d8ff);  // 尘埃 青

function rand(a, b) { return a + Math.random() * (b - a); }

for (let i = 0; i < GALAXY_COUNT; i++) {
  const i3 = i * 3;
  const armIndex = i % ARMS;
  const t = Math.pow(Math.random(), 1.6);
  const radius = t * RADIUS;
  const spin = radius * 0.024;
  const armAngle = (armIndex / ARMS) * Math.PI * 2;
  const scatter = (1 - t) * 0.9 + 0.18;
  const angle = armAngle + spin + rand(-scatter, scatter);

  const x = Math.cos(angle) * radius + rand(-18, 18);
  const z = Math.sin(angle) * radius + rand(-18, 18);
  const ySpread = 16 * (1 - t) + 5;
  const y = rand(-ySpread, ySpread);

  positions[i3] = x;
  positions[i3 + 1] = y;
  positions[i3 + 2] = z;

  const c = new THREE.Color();
  if (Math.random() < 0.08) c.copy(cAccent).lerp(cMid, Math.random());
  else if (t < 0.25) c.copy(cIn).lerp(cMid, t / 0.25);
  else c.copy(cMid).lerp(cOut, (t - 0.25) / 0.75);
  c.multiplyScalar(rand(0.55, 1.15));
  colors[i3] = c.r; colors[i3 + 1] = c.g; colors[i3 + 2] = c.b;
  sizes[i] = rand(1.4, 4.2);
}

const galaxyGeo = new THREE.BufferGeometry();
galaxyGeo.setAttribute('position', new THREE.BufferAttribute(positions, 3));
galaxyGeo.setAttribute('color', new THREE.BufferAttribute(colors, 3));
galaxyGeo.setAttribute('size', new THREE.BufferAttribute(sizes, 1));

const galaxyMat = new THREE.ShaderMaterial({
  transparent: true,
  depthWrite: false,
  blending: THREE.AdditiveBlending,
  vertexColors: true,
  uniforms: { uTime: { value: 0 }, uBoost: { value: 1 } },
  vertexShader: `
    attribute float size;
    varying vec3 vColor;
    varying float vFade;
    uniform float uTime;
    uniform float uBoost;
    void main() {
      vColor = color;
      vec3 p = position;
      // 轻微呼吸起伏
      p.y += sin(uTime * 0.35 + p.x * 0.011 + p.z * 0.013) * 5.0 * uBoost;
      vec4 mv = modelViewMatrix * vec4(p, 1.0);
      gl_PointSize = size * uBoost * (240.0 / -mv.z);
      gl_Position = projectionMatrix * mv;
      vFade = smoothstep(900.0, 320.0, -mv.z);
    }
  `,
  fragmentShader: `
    varying vec3 vColor;
    varying float vFade;
    void main() {
      float d = length(gl_PointCoord - vec2(0.5));
      float a = smoothstep(0.5, 0.05, d);
      gl_FragColor = vec4(vColor, a * vFade * 0.85);
    }
  `,
});
const galaxy = new THREE.Points(galaxyGeo, galaxyMat);
galaxy.rotation.x = 0.42;
scene.add(galaxy);

// ---------- 远景恒星 ----------
const STAR_COUNT = 2200;
const starPos = new Float32Array(STAR_COUNT * 3);
const starCol = new Float32Array(STAR_COUNT * 3);
for (let i = 0; i < STAR_COUNT; i++) {
  const i3 = i * 3;
  const r = rand(700, 1800);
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
const starMat = new THREE.PointsMaterial({
  size: 2.2, vertexColors: true, transparent: true, opacity: 0.75,
  depthWrite: false, blending: THREE.AdditiveBlending, sizeAttenuation: true,
});
const stars = new THREE.Points(starGeo, starMat);
scene.add(stars);

// ---------- 交互 ----------
const mouse = { x: 0, y: 0, tx: 0, ty: 0 };
window.addEventListener('mousemove', (e) => {
  mouse.tx = (e.clientX / window.innerWidth - 0.5) * 2;
  mouse.ty = (e.clientY / window.innerHeight - 0.5) * 2;
});

let playing = false;
function setPlaying(v) { playing = !!v; }
window.__galaxy = { setPlaying };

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
function animate() {
  requestAnimationFrame(animate);
  const dt = Math.min(clock.getDelta(), 0.05);
  const t = clock.elapsedTime;

  boost += ((playing ? 1.5 : 1) - boost) * 0.03;
  galaxyMat.uniforms.uTime.value = t;
  galaxyMat.uniforms.uBoost.value = boost;

  galaxy.rotation.y += dt * (playing ? 0.045 : 0.02);
  stars.rotation.y -= dt * 0.006;

  mouse.x += (mouse.tx - mouse.x) * 0.04;
  mouse.y += (mouse.ty - mouse.y) * 0.04;
  camera.position.x = mouse.x * 46;
  camera.position.y = 90 - mouse.y * 26;
  camera.lookAt(0, 0, 0);

  renderer.render(scene, camera);
}
animate();
