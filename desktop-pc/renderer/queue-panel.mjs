import { coverArt } from './cover-art.mjs';
import { revealRows, stopRowReveal } from './row-reveal.mjs';

const geometry = 'http://www.w3.org/2000/svg';

export function bindQueuePanel({ play, remove, move, next, actions }) {
  const panel = document.querySelector('#queue-panel');
  const list = document.querySelector('#queue-list');
  const drop = document.querySelector('#queue-drop');
  let lastQueue = null;
  let gesture = null;
  let suppressClickUntil = 0;

  function reveal() {
    revealRows(list, list);
  }

  function render(queue, current, pending) {
    if (queue !== lastQueue) {
      cancel();
      stopRowReveal(list);
      lastQueue = queue;
      const fragment = document.createDocumentFragment();
      queue.forEach((song, index) => {
        const item = document.createElement('li');
        item.className = 'queue-row';
        item.dataset.index = String(index);
        const seek = document.createElement('button');
        seek.className = 'queue-play';
        seek.type = 'button';
        const title = document.createElement('span');
        title.className = 'queue-title';
        title.textContent = song.title;
        const artist = document.createElement('span');
        artist.className = 'queue-artist';
        artist.textContent = song.artist;
        const text = document.createElement('span');
        text.className = 'queue-track-text';
        text.append(title, artist);
        seek.append(coverArt(song.coverUrl, 'queue-cover'), text);
        const erase = document.createElement('button');
        erase.type = 'button';
        erase.className = 'queue-erase icon-btn';
        erase.setAttribute('aria-label', '从队列移除 ' + song.title);
        const icon = document.createElementNS(geometry, 'svg');
        icon.setAttribute('class', 'ico');
        const use = document.createElementNS(geometry, 'use');
        use.setAttribute('href', '#i-close');
        icon.appendChild(use);
        erase.appendChild(icon);
        const add = makeAction('queue-next', '添加到下一首', 'i-plus');
        const more = makeAction('queue-more', '更多歌曲操作', 'i-more');
        more.setAttribute('aria-expanded', 'false');
        item.append(seek, add, more, erase);
        fragment.appendChild(item);
      });
      list.replaceChildren(fragment);
      document.querySelector('#queue-count').textContent = queue.length ? String(queue.length) : '';
      document.querySelector('#queue-empty').hidden = !!queue.length;
    }
    for (const row of list.children) {
      const selected = Number(row.dataset.index) === current;
      row.classList.toggle('current', selected);
      row.classList.toggle('pending', selected && pending);
      if (selected) row.firstElementChild.setAttribute('aria-current', 'true');
      else row.firstElementChild.removeAttribute('aria-current');
    }
  }

  function makeAction(className, label, icon) {
    const action = document.createElement('button');
    action.className = 'icon-btn queue-action ' + className;
    action.type = 'button';
    action.title = label;
    action.setAttribute('aria-label', label);
    action.innerHTML = `<svg class="ico" aria-hidden="true"><use href="#${icon}" /></svg>`;
    return action;
  }

  function cancel() {
    if (!gesture) return;
    const { timer, ghost, row, pointer, mark } = gesture;
    gesture = null;
    clearTimeout(timer);
    ghost?.remove();
    row.classList.remove('lifted');
    mark?.removeAttribute('data-insert');
    panel.classList.remove('dragging');
    drop.classList.remove('armed');
    if (list.hasPointerCapture(pointer)) list.releasePointerCapture(pointer);
  }

  function lift() {
    if (panel.inert || !gesture) { cancel(); return; }
    const { row, pointer } = gesture;
    const bounds = row.getBoundingClientRect();
    const ghost = row.cloneNode(true);
    ghost.setAttribute('aria-hidden', 'true');
    ghost.inert = true;
    ghost.className = 'queue-row queue-ghost';
    Object.assign(ghost.style, { left: bounds.left + 'px', top: bounds.top + 'px', width: bounds.width + 'px' });
    gesture.ghost = ghost;
    row.classList.add('lifted');
    panel.classList.add('dragging');
    document.body.appendChild(ghost);
    list.setPointerCapture(pointer);
  }

  function track(event) {
    if (!gesture || event.pointerId !== gesture.pointer) return;
    const dx = event.clientX - gesture.x;
    const dy = event.clientY - gesture.y;
    if (!gesture.ghost) {
      if (Math.hypot(dx, dy) > 8) cancel();
      return;
    }
    event.preventDefault();
    gesture.ghost.style.transform = `translate3d(${dx}px,${dy}px,0)`;
    const bounds = list.getBoundingClientRect();
    const overList = event.clientX >= bounds.left && event.clientX <= bounds.right &&
      event.clientY >= bounds.top && event.clientY <= bounds.bottom;
    if (overList && event.clientY < bounds.top + 23) list.scrollTop -= 8;
    if (overList && event.clientY > bounds.bottom - 23) list.scrollTop += 8;
    const target = document.elementFromPoint(event.clientX, event.clientY);
    const row = overList && target?.closest('.queue-row');
    gesture.remove = !!target && drop.contains(target);
    drop.classList.toggle('armed', gesture.remove);
    gesture.mark?.removeAttribute('data-insert');
    gesture.mark = row || null;
    gesture.to = Number(gesture.row.dataset.index);
    if (!row) return;
    const rect = row.getBoundingClientRect();
    const after = event.clientY >= rect.top + rect.height / 2;
    const insertion = Number(row.dataset.index) + (after ? 1 : 0);
    if (insertion > gesture.to) gesture.to = insertion - 1;
    else gesture.to = insertion;
    row.dataset.insert = after ? 'after' : 'before';
  }

  function removeAndFocus(index) {
    const title = lastQueue[index]?.title;
    remove(index);
    document.querySelector('#queue-status').textContent = title ? '已从队列移除 ' + title : '';
    if (panel.inert) return;
    const next = list.children[Math.min(index, list.children.length - 1)]?.firstElementChild;
    (next || panel.querySelector('[data-close-player-panel]')).focus({ preventScroll: true });
  }

  list.addEventListener('pointerdown', (event) => {
    const row = event.target.closest('.queue-row');
    if (event.button !== 0 || !row || !event.target.closest('.queue-play')) return;
    cancel();
    gesture = { row, pointer: event.pointerId, x: event.clientX, y: event.clientY, timer: setTimeout(lift, 340) };
  });
  document.addEventListener('pointermove', track);
  document.addEventListener('pointerup', (event) => {
    if (!gesture || event.pointerId !== gesture.pointer) return;
    if (!gesture.ghost) { cancel(); return; }
    track(event);
    const { row, to, remove: erase } = gesture;
    const from = Number(row.dataset.index);
    suppressClickUntil = performance.now() + 100;
    cancel();
    if (erase) removeAndFocus(from);
    else move(from, to);
  });
  document.addEventListener('pointercancel', (event) => { if (gesture?.pointer === event.pointerId) cancel(); });
  list.addEventListener('lostpointercapture', () => { if (gesture?.ghost) cancel(); });
  window.addEventListener('blur', cancel);
  list.addEventListener('click', (event) => {
    if (performance.now() < suppressClickUntil) return;
    const row = event.target.closest('.queue-row');
    if (!row) return;
    const index = Number(row.dataset.index);
    if (event.target.closest('.queue-erase')) removeAndFocus(index);
    else if (event.target.closest('.queue-next')) next(lastQueue[index], index);
    else if (event.target.closest('.queue-more')) actions(event.target.closest('.queue-more'), lastQueue[index], index);
    else if (event.target.closest('.queue-play')) play(index);
  });
  return { render, reveal, close() { cancel(); stopRowReveal(list); } };
}
