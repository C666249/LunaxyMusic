import { coverArt } from './cover-art.mjs';

export function bindCoverStack(root, play, reducedMotion) {
  const track = root.querySelector('.cover-stack-track');
  const cards = new Map();
  let queue = [];
  let current = -1;
  let active = false;
  let position = 0;
  let target = 0;
  let frame = 0;
  let lastTime = 0;
  let settle = 0;

  const clamp = value => Math.max(0, Math.min(queue.length - 1, value));

  function paint() {
    const center = Math.round(position);
    const first = Math.max(0, center - 3);
    const end = Math.min(queue.length, center + 4);
    root.dataset.index = center;
    for (const [index, card] of cards) {
      if (index < first || index >= end) { card.remove(); cards.delete(index); }
    }
    for (let index = first; index < end; index++) {
      let card = cards.get(index);
      if (!card) {
        const song = queue[index];
        card = document.createElement('button');
        card.type = 'button';
        card.tabIndex = -1;
        card.className = 'cover-stack-card';
        card.dataset.index = index;
        card.setAttribute('aria-label', `播放 ${song.title} · ${song.artist}`);
        const caption = document.createElement('span');
        caption.className = 'cover-stack-caption';
        caption.textContent = song.title;
        card.append(coverArt(song.coverUrl, 'cover-stack-art', true), caption);
        cards.set(index, card);
        track.append(card);
      }
      card.classList.toggle('centered', index === center);
      if (index === current) card.setAttribute('aria-current', 'true');
      else card.removeAttribute('aria-current');
      const delta = index - position;
      const depth = Math.abs(delta);
      card.style.setProperty('--offset-x', `${Math.min(60, depth * 25)}%`);
      card.style.setProperty('--offset-y', `${Math.sign(delta) * (111 * (1 - Math.exp(-depth * .66)) + depth * 14)}%`);
      card.style.setProperty('--scale', Math.max(.54, 1 - depth * .15));
      card.style.setProperty('--tilt', `${Math.max(-9, Math.min(9, delta * 4))}deg`);
      card.style.zIndex = String(80 - Math.round(depth * 12));
      card.style.opacity = String(Math.max(0, 1 - depth * .24));
    }
  }

  function tick(now) {
    frame = 0;
    const elapsed = lastTime ? Math.min(50, now - lastTime) : 16;
    lastTime = now;
    const difference = target - position;
    position += difference * (reducedMotion.matches || Math.abs(difference) < .003 ? 1 : 1 - Math.exp(-elapsed / 75));
    paint();
    if (position !== target) frame = requestAnimationFrame(tick);
    else lastTime = 0;
  }

  function goTo(next) {
    target = clamp(next);
    if (Math.abs(target - position) > 8) position = target;
    if (!root.hidden && !frame) frame = requestAnimationFrame(tick);
  }

  function reset() {
    cancelAnimationFrame(frame);
    clearTimeout(settle);
    frame = lastTime = 0;
    position = target = clamp(current);
  }

  function setActive(value) {
    active = value;
    root.hidden = !active || !queue.length;
    reset();
    if (!root.hidden) paint();
    else { cards.clear(); track.replaceChildren(); }
  }

  function render(songs, index) {
    const previous = current;
    current = index;
    if (songs !== queue) {
      queue = songs;
      cards.clear();
      track.replaceChildren();
      setActive(active);
    } else if (current !== previous && !root.hidden) goTo(current);
  }

  root.addEventListener('wheel', event => {
    if (Math.abs(event.deltaX) > Math.abs(event.deltaY) || !event.deltaY) return;
    event.preventDefault();
    const step = event.deltaMode ? event.deltaY / 3 : event.deltaY / 115;
    goTo(target + Math.max(-4, Math.min(4, step)));
    clearTimeout(settle);
    settle = setTimeout(() => goTo(Math.round(target)), 130);
  }, { passive: false });

  root.addEventListener('keydown', event => {
    const destinations = { ArrowUp: Math.round(target) - 1, ArrowDown: Math.round(target) + 1, Home: 0, End: queue.length - 1 };
    if (Object.hasOwn(destinations, event.key)) { event.preventDefault(); goTo(destinations[event.key]); }
    else if (event.target === root && ['Enter', ' '].includes(event.key)) {
      event.preventDefault();
      play(Math.round(target));
    }
  });
  track.addEventListener('click', event => {
    const card = event.target.closest('.cover-stack-card');
    if (card) play(Number(card.dataset.index));
  });

  return { render, setActive };
}
