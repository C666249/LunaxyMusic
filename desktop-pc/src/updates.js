'use strict';

const { createHash, randomUUID } = require('node:crypto');
const fs = require('node:fs');
const fsp = require('node:fs/promises');
const path = require('node:path');
const { Readable, Transform } = require('node:stream');
const { pipeline } = require('node:stream/promises');
const { setTimeout: delay } = require('node:timers/promises');

const repository = 'C666249/LunaxyMusic';
const releasesUrl = 'https://api.github.com/repos/' + repository + '/releases';
const webReleases = 'https://github.com/' + repository + '/releases';
const trustedHosts = new Set([
  'api.github.com', 'github.com', 'release-assets.githubusercontent.com',
  'objects.githubusercontent.com', 'github-releases.githubusercontent.com',
]);
const versionPattern = '(0|[1-9]\\d{0,7})\\.(0|[1-9]\\d{0,7})\\.(0|[1-9]\\d{0,7})';
const pcTag = new RegExp('^pc-v(' + versionPattern + ')$');
const installerName = new RegExp('^Lunaxy-PC-Setup-(' + versionPattern + ')-x64\\.exe$');
const sha256 = /^[a-f0-9]{64}$/i;
const maxPackageBytes = 512 * 1024 * 1024;

function compareVersions(a, b) {
  const left = a.split('.').map(Number);
  const right = b.split('.').map(Number);
  return left[0] - right[0] || left[1] - right[1] || left[2] - right[2];
}

function assetUrl(tag, name) {
  return webReleases + '/download/' + encodeURIComponent(tag) + '/' + encodeURIComponent(name);
}

async function readableGitHubResponse(fetch, url, timeout, { accept = 'application/octet-stream', method = 'GET' } = {}) {
  const signal = AbortSignal.timeout(timeout);
  let current = new URL(url);
  for (let i = 0; i < 6; i++) {
    if (current.protocol !== 'https:' || current.port || current.username || current.password || !trustedHosts.has(current.hostname)) {
      throw new Error('更新服务返回了无法信任的下载地址');
    }
    const response = await fetch(current.href, {
      signal, method, redirect: 'manual', headers: {
        'User-Agent': 'Lunaxy-PC-Update',
        Accept: accept,
        'Accept-Language': 'en',
      },
    });
    if ([301, 302, 303, 307, 308].includes(response.status)) {
      const next = response.headers.get('location');
      await response.body?.cancel();
      if (!next) throw new Error('更新服务缺少下载地址');
      current = new URL(next, current);
      continue;
    }
    if (!response.ok || (!response.body && method !== 'HEAD')) {
      await response.body?.cancel();
      const error = new Error('GitHub 更新服务暂不可用（HTTP ' + response.status + '）');
      error.status = response.status;
      if (current.hostname === 'api.github.com' &&
          (response.status === 429 || (response.status === 403 && response.headers.get('x-ratelimit-remaining') === '0'))) {
        error.code = 'GITHUB_RATE_LIMIT';
      }
      throw error;
    }
    return response;
  }
  throw new Error('更新下载跳转过多');
}

async function readText(response, limit) {
  const chunks = [];
  let bytes = 0;
  for await (const chunk of Readable.fromWeb(response.body)) {
    bytes += chunk.length;
    if (bytes > limit) throw new Error('更新清单超出大小限制');
    chunks.push(chunk);
  }
  return Buffer.concat(chunks).toString('utf8');
}

function expectedAsset(version, type) {
  return type === 'portable'
    ? 'Lunaxy-PC-' + version + '-x64-portable.exe' : 'Lunaxy-PC-Setup-' + version + '-x64.exe';
}

function validSize(size) {
  return Number.isSafeInteger(size) && size > 0 && size <= maxPackageBytes;
}

async function manifestDigest(fetch, tag, name) {
  const file = await readableGitHubResponse(fetch, assetUrl(tag, 'SHA256SUMS.txt'), 15000);
  const text = await readText(file, 64 * 1024);
  const row = text.split(/\r?\n/).map(line => line.trim().match(/^([a-f0-9]{64})[ \t]+\*?(.+)$/i))
    .find(match => match?.[2] === name);
  return row?.[1].toLowerCase();
}

async function findApiUpdate(fetch, current, type) {
  let newest = null;
  // The repository also publishes Android releases. Scan the PC tags instead of using /latest.
  for (let page = 1; ; page++) {
    const response = await readableGitHubResponse(fetch, releasesUrl + '?per_page=100&page=' + page, 15000,
      { accept: 'application/vnd.github+json' });
    const releases = JSON.parse(await readText(response, 8 * 1024 * 1024));
    if (!Array.isArray(releases)) throw new Error('GitHub 更新清单格式不正确');
    for (const release of releases) {
      if (!release || release.draft || release.prerelease || !Array.isArray(release.assets)) continue;
      const version = pcTag.exec(release.tag_name)?.[1];
      if (!version || compareVersions(version, newest?.version || current) <= 0) continue;
      const name = expectedAsset(version, type);
      const asset = release.assets.find(item => item?.name === name && item.state === 'uploaded' &&
        validSize(item.size));
      if (!asset) continue;
      newest = {
        version, name, type, size: asset.size, tag: release.tag_name,
        url: assetUrl(release.tag_name, name), digest: /^sha256:([a-f0-9]{64})$/i.exec(asset.digest)?.[1]?.toLowerCase(),
        hasManifest: release.assets.some(item => item?.name === 'SHA256SUMS.txt' && item.state === 'uploaded'),
      };
    }
    if (!/;\s*rel="next"/.test(response.headers.get('link') || '')) break;
    if (page >= 25) throw new Error('GitHub 发布记录过多，无法完成检查');
  }
  if (!newest || newest.digest) return newest;
  if (newest.hasManifest) newest.digest = await manifestDigest(fetch, newest.tag, newest.name);
  if (!sha256.test(newest.digest || '')) throw new Error('新版缺少对应的 SHA-256 校验值');
  return newest;
}

async function findFeedUpdate(fetch, current, type) {
  const feed = await readableGitHubResponse(fetch, webReleases + '.atom', 15000, { accept: 'application/atom+xml' });
  const text = await readText(feed, 2 * 1024 * 1024);
  const prefix = webReleases + '/tag/';
  const pcTags = [...new Set([...text.matchAll(/<link\b[^>]*\bhref="([^"]+)"[^>]*>/g)].map(([, url]) =>
    url.startsWith(prefix) ? url.slice(prefix.length) : '',
  ).filter(tag => pcTag.test(tag)))];
  if (!pcTags.length) throw new Error('GitHub 正在限流，备用发布清单中没有 PC 记录，请稍后重试');
  const tags = pcTags.filter(tag => compareVersions(tag.slice(4), current) > 0);
  tags.sort((a, b) => compareVersions(b.slice(4), a.slice(4)));
  for (const tag of tags) {
    const version = tag.slice(4);
    const name = expectedAsset(version, type);
    const url = assetUrl(tag, name);
    try {
      const release = await readableGitHubResponse(fetch, prefix + tag, 15000, { accept: 'text/html' });
      const page = await readText(release, 4 * 1024 * 1024);
      if (/>\s*Pre-release\s*</i.test(page)) continue;
      const digest = await manifestDigest(fetch, tag, name);
      if (!digest) continue;
      const asset = await readableGitHubResponse(fetch, url, 15000, { method: 'HEAD' });
      const size = Number(asset.headers.get('content-length'));
      if (validSize(size)) return { version, tag, name, type, url, size, digest };
    } catch (error) { if (error.status !== 404) throw error; }
  }
  return null;
}

async function findUpdate(fetch, current, type) {
  try { return await findApiUpdate(fetch, current, type); }
  catch (error) {
    if (error.code !== 'GITHUB_RATE_LIMIT') throw error;
    return findFeedUpdate(fetch, current, type);
  }
}

async function verifiedFile(file, update) {
  try {
    const stat = await fsp.lstat(file);
    if (!stat.isFile() || stat.size !== update.size) return false;
    const hash = createHash('sha256');
    for await (const chunk of fs.createReadStream(file)) hash.update(chunk);
    return hash.digest('hex') === update.digest;
  } catch (error) {
    if (error.code === 'ENOENT') return false;
    throw error;
  }
}

async function removeCachedInstaller(file, retryDelays) {
  for (let attempt = 0; ; attempt++) {
    try { await fsp.unlink(file); return; }
    catch (error) {
      if (error.code === 'ENOENT') return;
      if (attempt >= retryDelays.length || !['EPERM', 'EBUSY', 'EACCES'].includes(error.code)) throw error;
      // The installer can still hold its executable open while starting the new app.
      await delay(retryDelays[attempt]);
    }
  }
}

async function cleanupInstalledUpdates(profile, version, { retryDelays = [1000, 2000, 4000, 8000, 15000] } = {}) {
  if (!pcTag.test('pc-v' + version)) return;
  const directory = path.join(profile, 'updates');
  let entries;
  try {
    if (!(await fsp.lstat(directory)).isDirectory()) return;
    entries = await fsp.readdir(directory, { withFileTypes: true });
  } catch (error) {
    if (error.code === 'ENOENT') return;
    throw error;
  }

  const removals = [];
  for (const entry of entries) {
    if (!entry.isFile()) continue;
    const cachedVersion = installerName.exec(entry.name)?.[1];
    if (cachedVersion && compareVersions(cachedVersion, version) <= 0) {
      removals.push(removeCachedInstaller(path.join(directory, entry.name), retryDelays));
    }
  }
  await Promise.all(removals);
}

async function downloadUpdate(fetch, update, profile, onProgress = () => {}) {
  const directory = path.join(profile, 'updates');
  await fsp.mkdir(directory, { recursive: true });
  const destination = path.join(directory, update.name);
  if (await verifiedFile(destination, update)) {
    onProgress(update.size);
    return destination;
  }
  const temporary = path.join(directory, '.lunaxy-' + randomUUID() + '.part');
  const hash = createHash('sha256');
  let count = 0;
  try {
    const response = await readableGitHubResponse(fetch, update.url, 15 * 60 * 1000);
    await pipeline(Readable.fromWeb(response.body), new Transform({
      transform(chunk, _encoding, callback) {
        count += chunk.length;
        if (count > update.size) { callback(new Error('下载大小与发布清单不符')); return; }
        hash.update(chunk);
        onProgress(count);
        callback(null, chunk);
      },
    }), fs.createWriteStream(temporary, { flags: 'wx' }));
    if (count !== update.size || hash.digest('hex') !== update.digest) {
      throw new Error('下载校验失败，请重新下载');
    }
    // Create the final executable only after verification. Preserve any existing file.
    try {
      await fsp.copyFile(temporary, destination, fs.constants.COPYFILE_EXCL);
    } catch (error) {
      if (error.code !== 'EEXIST') throw error;
      if (!await verifiedFile(destination, update)) throw new Error('下载目录已有不同内容的同名文件');
    }
    return destination;
  } finally {
    await fsp.unlink(temporary).catch(() => {});
  }
}

module.exports = { findUpdate, downloadUpdate, verifiedFile, readableGitHubResponse, cleanupInstalledUpdates };
