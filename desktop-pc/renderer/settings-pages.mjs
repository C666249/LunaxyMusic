export function bindSettingsPages(primary, panel, reduced, directTrigger) {
  const cards = [...primary.querySelectorAll('[data-settings-page]')];
  const pages = [...panel.querySelectorAll('[data-settings-content]')];
  const back = panel.querySelector('#settings-page-close');
  let current = null;
  let pinned = false;
  let hoverTimer = null;
  let closeTimer = null;
  let animation = null;

  function position(card) {
    const anchor = card.getBoundingClientRect();
    const width = panel.offsetWidth;
    const height = panel.offsetHeight;
    if (card === directTrigger) {
      panel.style.left = Math.max(12, anchor.right - width) + 'px';
      panel.style.top = anchor.bottom + 8 + 'px';
      return { anchor, right: false };
    }
    const rightEdge = primary.offsetLeft + primary.offsetWidth;
    const right = rightEdge + width + 9 <= innerWidth - 12;
    const left = right ? rightEdge + 9 : primary.offsetLeft - width - 9;
    panel.style.left = Math.max(12, Math.min(innerWidth - width - 12, left)) + 'px';
    panel.style.top = Math.max(12, Math.min(primary.offsetTop + card.offsetTop - 8, innerHeight - height - 12)) + 'px';
    return { anchor, right };
  }

  function close(restoreFocus = false) {
    clearTimeout(hoverTimer);
    clearTimeout(closeTimer);
    if (!current) return false;
    const previous = current;
    current = null;
    pinned = false;
    animation?.cancel();
    panel.inert = true;
    panel.hidden = true;
    panel.classList.remove('detail-studio');
    previous.setAttribute('aria-expanded', 'false');
    if (restoreFocus) previous.focus({ preventScroll: true });
    return true;
  }

  function show(card, pin) {
    clearTimeout(closeTimer);
    if (current === card) {
      pinned ||= pin;
      if (pin) back.focus({ preventScroll: true });
      return;
    }
    current?.setAttribute('aria-expanded', 'false');
    current = card;
    pinned = pin;
    animation?.cancel();
    card.setAttribute('aria-expanded', 'true');
    panel.querySelector('#settings-page-heading').textContent = card.querySelector('span').textContent;
    for (const page of pages) page.hidden = page.dataset.settingsContent !== card.dataset.settingsPage;
    panel.querySelector('.settings-body').scrollTop = 0;
    panel.classList.toggle('detail-studio', card === directTrigger);
    panel.hidden = false;
    panel.inert = false;
    const { anchor, right } = position(card);
    if (!reduced.matches) {
      const target = panel.getBoundingClientRect();
      const originX = card === directTrigger ? target.width * .66
        : (right ? anchor.right : anchor.left - target.width * .34) - target.left;
      const originY = anchor.top + 3 - target.top;
      animation = panel.animate([
        { transform: `translate(${originX}px,${originY}px) scale(.34,.62)`, opacity: .18 },
        { transform: 'none', opacity: 1 },
      ], { duration: 345, easing: 'cubic-bezier(.16, 1, .3, 1)' });
    }
    if (pin) back.focus({ preventScroll: true });
  }
  directTrigger.addEventListener('click', () => {
    if (current === directTrigger) close(true);
    else show(directTrigger, true);
  });
  document.addEventListener('pointerdown', (event) => {
    if (current === directTrigger && !panel.contains(event.target) && !directTrigger.contains(event.target)) close();
  });

  function hidePreviewSoon() {
    clearTimeout(closeTimer);
    if (!pinned) closeTimer = setTimeout(() => {
      if (!pinned && !panel.matches(':hover, :focus-within') && !current?.matches(':hover')) close();
    }, 230);
  }

  for (const card of cards) {
    card.addEventListener('pointerenter', (event) => {
      if (event.pointerType !== 'mouse' || pinned) return;
      clearTimeout(closeTimer);
      clearTimeout(hoverTimer);
      hoverTimer = setTimeout(() => { if (!primary.inert && !pinned) show(card, false); }, 125);
    });
    card.addEventListener('pointerleave', () => { clearTimeout(hoverTimer); hidePreviewSoon(); });
    card.addEventListener('click', () => {
      clearTimeout(hoverTimer);
      if (current === card && pinned) { close(); return; }
      show(card, true);
    });
  }
  panel.addEventListener('pointerenter', () => { clearTimeout(hoverTimer); clearTimeout(closeTimer); });
  panel.addEventListener('pointerleave', hidePreviewSoon);
  panel.addEventListener('pointerdown', () => { pinned = true; clearTimeout(closeTimer); });
  back.addEventListener('click', () => close(true));
  window.addEventListener('resize', () => { if (current) requestAnimationFrame(() => { if (current) position(current); }); });
  return { close, contains: target => !panel.hidden && panel.contains(target) };
}
