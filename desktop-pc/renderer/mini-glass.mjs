import * as THREE from './vendor/three.module.min.js';
import { glassVertexShader, glassFragmentShader } from './glass-material.mjs';
import { glassPreferences } from './glass-preferences.mjs';

const mini = document.querySelector('#mini');
const home = document.querySelector('#playerbar');
const edge = document.querySelector('.np-edge-bottom');
const detail = document.querySelector('#nowplaying');
const wallpaper = document.querySelector('#wallpaper');


let contextFailed = false;
let revealedAt = null;
let effect = null;
let activePlayer = null;
const location = new THREE.Vector2();
const viewport = new THREE.Vector4();

function createEffect() {
  const opticalUniforms = Object.fromEntries(Object.entries(glassPreferences).map(([key, value]) => [key, { value }]));
  const material = new THREE.ShaderMaterial({
    uniforms: { backdrop: { value: null }, size: { value: new THREE.Vector2() }, ...opticalUniforms },
    vertexShader: glassVertexShader, fragmentShader: glassFragmentShader,
    depthTest: false, depthWrite: false, toneMapped: false,
  });
  const scene = new THREE.Scene();
  const mesh = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), material);
  mesh.frustumCulled = false;
  scene.add(mesh);
  return { material, scene, camera: new THREE.Camera(), settings: glassPreferences };
}

export function drawMiniGlass(renderer, now) {
  const detailOpen = detail.classList.contains('open');
  const miniVisible = edge.matches(':hover, :focus-within, :has(.player-progress:active)') ||
    document.body.hasAttribute('data-open-player-panel');
  const player = contextFailed || wallpaper.classList.contains('on') ? null :
    (detailOpen ? (miniVisible ? mini : null) : home);
  if (player !== activePlayer) {
    if (activePlayer) delete activePlayer.dataset.material;
    activePlayer = player;
    revealedAt = now;
  }
  if (!player || now - revealedAt < 180 || renderer.getContext().isContextLost()) return;

  const bounds = player.getBoundingClientRect();
  const dpr = renderer.getPixelRatio();
  const x = Math.round(bounds.left * dpr);
  const y = Math.round((window.innerHeight - bounds.bottom) * dpr);
  const width = Math.round(bounds.right * dpr) - x;
  const height = Math.round((window.innerHeight - bounds.top) * dpr) - y;
  if (width < 1 || height < 1 || x < 0 || y < 0) return;

  const clear = renderer.autoClear;
  renderer.getViewport(viewport);
  try {
    effect ??= createEffect();
    const uniforms = effect.material.uniforms;
    if (effect.settings !== glassPreferences) {
      for (const [name, value] of Object.entries(glassPreferences)) uniforms[name].value = value;
      effect.settings = glassPreferences;
    }
    const texture = uniforms.backdrop.value;
    if (!texture || texture.image.width !== width || texture.image.height !== height) {
      texture?.dispose();
      const backdrop = new THREE.FramebufferTexture(width, height);
      backdrop.minFilter = backdrop.magFilter = THREE.LinearFilter;
      uniforms.backdrop.value = backdrop;
      uniforms.size.value.set(bounds.width, bounds.height);
    }
    // Keep the cropped backdrop and refraction pass on the same GPU context.
    renderer.copyFramebufferToTexture(location.set(x, y), uniforms.backdrop.value);
    renderer.autoClear = false;
    renderer.setViewport((x + .01) / dpr, (y + .01) / dpr, (width + .01) / dpr, (height + .01) / dpr);
    renderer.render(effect.scene, effect.camera);
    if (player.dataset.material !== 'liquid') player.dataset.material = 'liquid';
  } catch (error) {
    contextFailed = true;
    delete player.dataset.material;
    console.warn('Mini player glass unavailable:', error.message);
  } finally {
    renderer.autoClear = clear;
    renderer.setViewport(viewport);
  }
}
