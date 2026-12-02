export function coverArt(url, className, eager = false) {
  const cover = document.createElement('span');
  cover.className = 'cover-art ' + className;
  cover.setAttribute('aria-hidden', 'true');
  if (url) {
    const image = document.createElement('img');
    image.alt = '';
    image.loading = eager ? 'eager' : 'lazy';
    image.decoding = 'async';
    image.draggable = false;
    image.addEventListener('error', () => image.remove(), { once: true });
    image.src = url;
    cover.append(image);
  }
  return cover;
}
