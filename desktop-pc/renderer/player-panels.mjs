const reduced = matchMedia('(prefers-reduced-motion: reduce)');

export function bindPlayerPanels({ afterOpen, afterClose, containsSettingsPage, containsQueueMenu }) {
  let active = null;
  let motion = null;

  function place(panel, trigger) {
    const anchor = trigger.getBoundingClientRect();
    const width = panel.offsetWidth;
    const atLeft = panel.id === 'settings-panel' && trigger.id === 'btn-settings';
    const x = atLeft ? anchor.left : (anchor.left + anchor.right - width) / 2;
    panel.style.left = Math.max(12, Math.min(innerWidth - width - 12, x)) + 'px';
    panel.style.bottom = Math.max(12, innerHeight - anchor.top + 10) + 'px';
    return anchor;
  }

  function anchorFrame(panel, anchor) {
    const target = panel.getBoundingClientRect();
    const center = anchor.left + anchor.width / 2;
    const scale = Math.min(.2, anchor.width / target.width);
    return {
      transform: `translate(${center - target.left - target.width * scale / 2}px,${anchor.top - target.top}px) scale(${scale})`,
      opacity: .12,
    };
  }

  function close({ restoreFocus = false, reverse = true } = {}) {
    if (!active) return null;
    const { panel, trigger } = active;
    active = null;
    motion?.cancel();
    trigger.setAttribute('aria-expanded', 'false');
    panel.inert = true;
    panel.classList.remove('open');
    afterClose(panel);
    if (restoreFocus) trigger.focus({ preventScroll: true });
    if (!reverse || reduced.matches) {
      panel.hidden = true;
      delete document.body.dataset.openPlayerPanel;
      return trigger;
    }
    const animation = panel.animate([{ transform: 'none', opacity: 1 }, anchorFrame(panel, trigger.getBoundingClientRect())],
      { duration: 245, easing: 'cubic-bezier(.4, 0, 1, 1)', fill: 'forwards' });
    motion = animation;
    animation.finished.catch(() => {}).then(() => {
      if (active?.panel !== panel) panel.hidden = true;
      if (!active && motion === animation) delete document.body.dataset.openPlayerPanel;
      animation.cancel();
    });
    return trigger;
  }

  function open(trigger) {
    if (active?.trigger === trigger) { close({ restoreFocus: true }); return; }
    close({ reverse: false });
    motion?.cancel();
    const name = trigger.dataset.playerPanel;
    const panel = document.getElementById(name + '-panel');
    active = { panel, trigger };
    document.body.dataset.openPlayerPanel = name;
    panel.hidden = false;
    panel.inert = false;
    panel.classList.add('open');
    trigger.setAttribute('aria-expanded', 'true');
    const anchor = place(panel, trigger);
    if (!reduced.matches) {
      motion = panel.animate([anchorFrame(panel, anchor), { transform: 'none', opacity: 1 }],
        { duration: 475, easing: 'cubic-bezier(.16, 1, .3, 1)' });
    }
    afterOpen(panel);
    panel.querySelector('[data-close-player-panel]').focus({ preventScroll: true });
  }

  for (const trigger of document.querySelectorAll('[data-player-panel]')) {
    trigger.addEventListener('click', () => open(trigger));
  }
  for (const button of document.querySelectorAll('[data-close-player-panel]')) {
    button.addEventListener('click', () => close({ restoreFocus: true }));
  }
  document.addEventListener('pointerdown', (event) => {
    if (!active || active.panel.contains(event.target) || event.target.closest('[data-player-panel]')) return;
    if (active.panel.id === 'settings-panel' && containsSettingsPage(event.target)) return;
    if (active.panel.id === 'queue-panel' && containsQueueMenu(event.target)) return;
    close();
  });
  window.addEventListener('resize', () => { if (active) place(active.panel, active.trigger); });
  return { close };
}
