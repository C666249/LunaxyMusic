export function queueTrackKey(song) {
  return JSON.stringify([song.title, song.artist, song.album, song.durationMs]);
}

export function insertNext(queue, index, song, occurrence, keepOrder = false) {
  const variants = new Set((song.variants || []).map(v => `${v.source}:${v.sourceId}`));
  const same = item => variants.size && item.variants?.length
    ? item.variants.some(v => variants.has(`${v.source}:${v.sourceId}`))
    : queueTrackKey(item) === queueTrackKey(song);
  const found = occurrence ?? (queue[index] && same(queue[index]) ? index : queue.findIndex(same));
  if (found >= 0 && (keepOrder || found === index || found === index + 1)) return { queue, index, next: found };
  const result = queue.slice();
  if (found >= 0) {
    song = result.splice(found, 1)[0];
    if (found < index) index--;
  }
  const next = index + 1;
  result.splice(next, 0, song);
  return { queue: result, index, next };
}

export function moveQueueItem(queue, index, from, to) {
  if (from === to || !queue[from] || !queue[to]) return { queue, index };
  const reordered = queue.slice();
  reordered.splice(to, 0, reordered.splice(from, 1)[0]);
  if (index === from) index = to;
  else if (from < index && index <= to) index--;
  else if (to <= index && index < from) index++;
  return { queue: reordered, index };
}

export function removeQueueItem(queue, index, removed) {
  if (!queue[removed]) return { queue, index, removedCurrent: false };
  const remaining = queue.filter((_, i) => i !== removed);
  const removedCurrent = index === removed;
  if (removedCurrent) index = remaining.length ? removed % remaining.length : -1;
  else if (removed < index) index--;
  return { queue: remaining, index, removedCurrent };
}

export function edgePath(width, height, radius, mode) {
  const inset = 1.5;
  const r = Math.max(inset, Math.min(radius, width / 2, height / 2));
  const right = width - inset;
  const bottom = height - inset;
  const arc = 'A ' + (r - inset) + ' ' + (r - inset) + ' 0 0 ';
  if (mode !== 'ring') {
    return `M ${inset} ${height - r} ${arc}0 ${r} ${bottom} H ${width - r} ${arc}0 ${right} ${height - r}`;
  }
  return `M ${width / 2} ${bottom} H ${r} ${arc}1 ${inset} ${height - r} V ${r} ` +
    `${arc}1 ${r} ${inset} H ${width - r} ${arc}1 ${right} ${r} V ${height - r} ` +
    `${arc}1 ${width - r} ${bottom} H ${width / 2} Z`;
}

export function closestProgress(points, x, y, previous = 0) {
  let nearest = Infinity;
  let result = 0;
  const segments = points.length - 1;
  for (let i = 0; i < segments; i++) {
    const [ax, ay] = points[i];
    const [bx, by] = points[i + 1];
    const dx = bx - ax;
    const dy = by - ay;
    const length = dx * dx + dy * dy;
    const t = length ? Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / length)) : 0;
    const distance = (x - ax - t * dx) ** 2 + (y - ay - t * dy) ** 2;
    const ratio = (i + t) / segments;
    if (distance < nearest - .001 ||
        (Math.abs(distance - nearest) <= .001 && Math.abs(ratio - previous) < Math.abs(result - previous))) {
      nearest = distance;
      result = ratio;
    }
  }
  return result;
}
