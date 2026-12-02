'use strict';

function roundedWindowRegion(width, height, radius) {
  radius = Math.min(radius, Math.floor(width / 2), Math.floor(height / 2));
  if (radius <= 0) return [];
  const rects = [{ x: 0, y: radius, width, height: height - 2 * radius }];
  for (let row = 0; row < radius; row++) {
    const inset = Math.round(radius - Math.sqrt(radius ** 2 - (radius - row - .5) ** 2));
    const span = width - 2 * inset;
    rects.push({ x: inset, y: row, width: span, height: 1 });
    rects.push({ x: inset, y: height - row - 1, width: span, height: 1 });
  }
  return rects;
}

function applyRoundedWindow(window, radius = 34) {
  if (process.platform !== 'win32') return;
  let previous;
  const apply = () => {
    const [width, height] = window.getSize();
    const square = window.isMaximized() || window.isFullScreen();
    const key = square ? 'square' : `${width}x${height}`;
    if (key === previous) return;
    previous = key;
    window.setShape(square ? [] : roundedWindowRegion(width, height, radius));
  };
  for (const event of ['resize', 'maximize', 'unmaximize', 'restore', 'enter-full-screen', 'leave-full-screen']) {
    window.on(event, apply);
  }
  apply();
}

module.exports = { applyRoundedWindow, roundedWindowRegion };
