const reduced = matchMedia('(prefers-reduced-motion: reduce)');
const active = new WeakMap();

export function stopRowReveal(container) {
  active.get(container)?.();
  active.delete(container);
}

export function revealRows(container, root, seen = new Set(), bottomInset = 0) {
  stopRowReveal(container);
  if (reduced.matches || !('IntersectionObserver' in window)) return;
  const waiting = new Set();
  const animations = new Map();
  const observer = new IntersectionObserver(entries => {
    const visible = [];
    for (const entry of entries) {
      const row = entry.target;
      if (entry.isIntersecting && waiting.has(row)) visible.push(entry);
      else if (!entry.isIntersecting && animations.has(row)) {
        animations.get(row).cancel();
        animations.delete(row);
        observer.unobserve(row);
      }
    }
    visible.sort((a,b) => a.boundingClientRect.top - b.boundingClientRect.top).forEach(({target: row}, index) => {
      waiting.delete(row);
      row.classList.remove('reveal-pending');
      seen.add(row.dataset.revealKey ?? row);
      const animation = row.animate([
        { opacity: 0, transform: 'translateY(15px)' },
        { opacity: getComputedStyle(row).opacity, transform: 'none' },
      ], { delay: Math.min(index * 31, 150), duration: 330, easing: 'cubic-bezier(.16, 1, .3, 1)', fill: 'backwards' });
      animations.set(row, animation);
      animation.onfinish = () => { animations.delete(row); observer.unobserve(row); };
    });
  }, { root, rootMargin: `0px 0px -${bottomInset}px 0px`, threshold: 0.09 });
  const finish = event => {
    const row = event.target.closest('.reveal-row');
    if (waiting.delete(row)) {
      seen.add(row.dataset.revealKey ?? row);
      row.classList.remove('reveal-pending');
      observer.unobserve(row);
    }
    animations.get(row)?.finish();
  };
  container.addEventListener('focusin', finish);
  for (const row of container.children) {
    if (seen.has(row.dataset.revealKey ?? row)) continue;
    row.classList.add('reveal-row', 'reveal-pending');
    waiting.add(row);
    observer.observe(row);
  }
  active.set(container, () => {
    observer.disconnect();
    container.removeEventListener('focusin', finish);
    for (const row of waiting) row.classList.remove('reveal-pending');
    for (const animation of animations.values()) animation.cancel();
  });
}
