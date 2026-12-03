'use strict';
const { isExact, normalize, versionSignature } = require('./exact-match');
const { withVariant, variantKey } = require('./models');

function uniqueRecordings(songs) {
  const entries = [];
  const variants = new Map();
  const titles = new Map();
  for (const song of songs) {
    const key = normalize(song.title);
    const candidates = titles.get(key) || [];
    let index = song.variants.map(v => variants.get(variantKey(v))).find(i => i !== undefined);
    index ??= candidates.find(i => isExact(entries[i], song));
    if (index === undefined) {
      index = entries.length;
      entries.push(song);
      candidates.push(index);
      titles.set(key, candidates);
    } else {
      const current = entries[index];
      entries[index] = !current.coverUrl && song.coverUrl ? withVariant(song, current) : withVariant(current, song);
    }
    for (const v of song.variants) variants.set(variantKey(v), index);
  }
  return entries;
}

function mergeRecordings(songs) {
  const tracks = uniqueRecordings(songs);
  const originals = new Map();
  for (const song of tracks) {
    if (versionSignature(song.title)) continue;
    const key = normalize(song.title);
    originals.set(key, originals.has(key) ? null : song);
  }
  const output = new Set();
  for (const song of tracks) {
    // A named version can match a unique studio title. Homonyms across artists stay separate.
    const title = song.title.normalize('NFKC');
    const qualifier = /(?:\s*[(\[]([^\])]+)[\])]\s*|\s+[-–—]\s+(.+))$/u.exec(title);
    const alternative = qualifier && versionSignature(qualifier[1] || qualifier[2]);
    const original = alternative && originals.get(normalize(title.slice(0, qualifier.index)));
    output.add(original || song);
  }
  return [...output];
}

module.exports = { uniqueRecordings, mergeRecordings };
