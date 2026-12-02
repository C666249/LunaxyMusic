function parseYrc(text) {
  const lines = [];
  for (const row of text.split(/\r?\n/)) {
    const match = row.match(/^\[(\d+),(\d+)\](.*)$/);
    if (!match) continue;
    const words = [...match[3].matchAll(/\((\d+),(\d+),\d+\)(.*?)(?=\(\d+,\d+,\d+\)|$)/g)]
      .map(([, time, duration, text]) => ({ time: Number(time) / 1000, duration: Number(duration) / 1000, text }));
    const textContent = words.map(word => word.text).join('');
    if (textContent.trim()) lines.push({ time: Number(match[1]) / 1000, text: textContent, words });
  }
  return lines.sort((a, b) => a.time - b.time);
}

export function parseLyrics(lrc = '', yrc = '') {
  const timed = parseYrc(String(yrc || ''));
  if (timed.length) return timed;
  const source = String(lrc || '');
  const offset = Number(source.match(/\[offset:\s*([+-]?\d+)\]/i)?.[1] || 0) / 1000;
  const lines = [];
  for (const row of source.split(/\r?\n/)) {
    const text = row.replace(/^\s*(?:\[[^\]]*\]\s*)+/, '')
      .replace(/<\d+:\d+(?:[.:]\d+)?>/g, '').trim();
    if (!text) continue;
    for (const [, minutes, seconds, fraction = '0'] of row.matchAll(/\[(\d+):(\d+)(?:[.:](\d+))?\]/g)) {
      const time = Math.max(0, Number(minutes) * 60 + Number(seconds) + Number('0.' + fraction) + offset);
      if (time < 0.4 && / - /.test(text)) continue;
      lines.push({ time, text });
    }
  }
  return lines.sort((a, b) => a.time - b.time);
}

export function lyricIndex(lines, time) {
  let start = 0;
  let end = lines.length;
  while (start < end) {
    const middle = Math.floor((start + end) / 2);
    if (lines[middle].time <= time) start = middle + 1;
    else end = middle;
  }
  return start - 1;
}
