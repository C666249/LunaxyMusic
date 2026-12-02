import { closestProgress, edgePath } from './player-model.mjs';

const storageKey = 'lunaxy.progressMode.v1';

export function bindPlayerProgress(elements, seek, formatTime) {
  let mode = 'bottom';
  try { if (localStorage.getItem(storageKey) === 'ring') mode = 'ring'; } catch {}
  let duration = 0;
  let time = 0;
  const tracks = elements.map(element => {
    const svg = element.querySelector('svg');
    return { element, svg, fill: svg.querySelector('.player-progress-fill'), hit: svg.querySelector('.player-progress-hit') };
  });
  const options = [...document.querySelectorAll('input[name="progress-mode"]')];

  function resize(track) {
    const { svg, fill, hit } = track;
    const width = svg.clientWidth;
    const height = svg.clientHeight;
    if (!width || !height) return;
    const radius = parseFloat(getComputedStyle(track.element.parentElement).borderTopLeftRadius);
    const shape = edgePath(width, height, radius, mode);
    svg.setAttribute('viewBox', `0 0 ${width} ${height}`);
    fill.setAttribute('d', shape);
    hit.setAttribute('d', shape);
    track.points = null;
  }

  function chooseMode(next, save = false) {
    mode = next;
    for (const option of options) option.checked = option.value === mode;
    for (const track of tracks) resize(track);
    if (save) { try { localStorage.setItem(storageKey, mode); } catch {} }
  }

  function update(nextTime, nextDuration) {
    duration = Number.isFinite(nextDuration) ? Math.max(0, nextDuration) : 0;
    time = Math.min(duration, Math.max(0, nextTime || 0));
    const ratio = duration ? time / duration : 0;
    for (const { element, fill } of tracks) {
      fill.style.strokeDasharray = `${ratio} 1`;
      fill.style.opacity = ratio ? '1' : '0';
      element.setAttribute('aria-disabled', String(!duration));
      element.setAttribute('aria-valuemax', String(Math.ceil(duration)));
      element.setAttribute('aria-valuenow', String(Math.floor(time)));
      element.setAttribute('aria-valuetext', formatTime(time) + ' / ' + formatTime(duration));
    }
  }

  for (const track of tracks) {
    const { element, svg, hit } = track;
    let pointer = null;
    let last = 0;
    function seekAt(event) {
      const bounds = svg.getBoundingClientRect();
      if (!track.points) {
        const length = hit.getTotalLength();
        const steps = Math.max(24, Math.ceil(length / 5));
        track.points = Array.from({ length: steps + 1 }, (_, i) => {
          const point = hit.getPointAtLength(length * i / steps);
          return [point.x, point.y];
        });
      }
      last = closestProgress(track.points, event.clientX - bounds.left, event.clientY - bounds.top, last);
      seek(last * duration);
    }
    element.addEventListener('pointerdown', (event) => {
      if (event.button !== 0 || !duration || event.target !== hit) return;
      event.stopPropagation();
      pointer = event.pointerId;
      last = 0;
      element.setPointerCapture(pointer);
      seekAt(event);
    });
    element.addEventListener('pointermove', (event) => {
      if (event.pointerId === pointer && duration && (event.buttons & 1)) seekAt(event);
    });
    element.addEventListener('lostpointercapture', () => { pointer = null; });
    element.addEventListener('keydown', (event) => {
      const target = { ArrowLeft: time - 5, ArrowDown: time - 5, ArrowRight: time + 5, ArrowUp: time + 5, Home: 0, End: duration }[event.key];
      if (!duration || typeof target !== 'number') return;
      event.preventDefault();
      seek(Math.max(0, Math.min(duration, target)));
    });
    new ResizeObserver(() => resize(track)).observe(svg);
  }
  for (const option of options) option.addEventListener('change', () => chooseMode(option.value, true));
  chooseMode(mode);
  update(0, 0);
  return { update };
}
