// Lunaxy Route Matrix V4（AudioProviderHub + SourceHealthStore 移植）
// 横轴 Catalog：QQ(tx)/酷我(kw)/酷狗(kg)/网易(wy)；纵轴 Provider。
// 成功只有 Exact Variant + 播放 READY 才加分；失败按类别进入 route/platform/global 冷却。
// 注：仓库不含内置音源脚本（体积/合规），首次运行从 jsdelivr 下载到 source-scripts/ 并缓存。
'use strict';
const path = require('path');
const fs = require('fs');
const { LxRuntime } = require('./lx-runtime');
const { variantSupports, providerLabel, musicInfo } = require('./models');
const http = require('./http');

const RATE_COOLDOWN = 20 * 60 * 1000;
const BLOCK_COOLDOWN = 60 * 60 * 1000;
const SOFT_NETWORK_COOLDOWN = 15 * 1000;
const INIT_COOLDOWN = 60 * 1000;
const SERVICE_COOLDOWN = 60 * 1000;
const RECENT_READY_WINDOW = 10 * 60 * 1000;
const MATRIX_BUDGET_MS = 20000;
const MATRIX_MAX_VISITED_CELLS = 18;
const MATRIX_MAX_RESOLVE_ATTEMPTS = 14;
const MATRIX_PLATFORMS = ['tx', 'kw', 'kg', 'wy'];
const LEARNING_HALF_LIFE_DAYS = 3;

function jsdelivr(folder) {
  return 'https://fastly.jsdelivr.net/gh/pdone/lx-music-source@main/' + folder + '/latest.js';
}

// ---------- 失败分类（ResolverFailure 移植） ----------
const KIND = {
  RATE_LIMITED: 'RATE_LIMITED',
  PROVIDER_INIT_FAILED: 'PROVIDER_INIT_FAILED',
  PROVIDER_UNAVAILABLE: 'PROVIDER_UNAVAILABLE',
  AUTH_OR_FORBIDDEN: 'AUTH_OR_FORBIDDEN',
  PLATFORM_UNSUPPORTED: 'PLATFORM_UNSUPPORTED',
  NETWORK: 'NETWORK',
  TRACK_UNAVAILABLE: 'TRACK_UNAVAILABLE',
  INVALID_CANDIDATE: 'INVALID_CANDIDATE',
  UNKNOWN: 'UNKNOWN',
};

const STRING_METADATA_ERROR = /^(?:typeerror:\s*)?cannot create property ['"][^'"]+['"] on string\b/i;
const HTTP_LIMIT = /(?:^|\b(?:http(?:\/\d+(?:\.\d+)?)?|status\s*(?:code)?|code)\s*[:=]?\s*|状态码\s*[:：]?\s*)429\b/i;
const LIMIT_MESSAGE = /\btoo many requests\b|\brate[- ]limit(?:s|ed|ing)?\b|请求频率受限|请求过于频繁|请求频繁/i;

function isRateLimited(message) {
  const text = String(message || '').trim();
  return !STRING_METADATA_ERROR.test(text) && (HTTP_LIMIT.test(text) || LIMIT_MESSAGE.test(text));
}

class ResolverFailure extends Error {
  constructor(kind, message, lowerQualityMayHelp) {
    super(message);
    this.kind = kind || KIND.UNKNOWN;
    this.lowerQualityMayHelp = !!lowerQualityMayHelp;
  }
  static classify(message) {
    const s = String(message || '').trim().toLowerCase();
    if (STRING_METADATA_ERROR.test(s)) return new ResolverFailure(KIND.INVALID_CANDIDATE, '音源元数据格式错误', false);
    if (s.includes('block ip') || s.includes('ip 被限制')) return new ResolverFailure(KIND.RATE_LIMITED, message, false);
    if (isRateLimited(s)) return new ResolverFailure(KIND.RATE_LIMITED, message, false);
    if (s.includes('初始化') || s.includes('音源初始化')) return new ResolverFailure(KIND.PROVIDER_INIT_FAILED, message, false);
    if (s.includes('超时') || s.includes('timeout') || s.includes('timed out') || s.includes('network') || s.includes('enotfound') || s.includes('econnrefused'))
      return new ResolverFailure(KIND.NETWORK, message, false);
    if (s.includes('401') || s.includes('403')) return new ResolverFailure(KIND.AUTH_OR_FORBIDDEN, message, false);
    if (s.includes('unsupported')) return new ResolverFailure(KIND.PLATFORM_UNSUPPORTED, message, false);
    return new ResolverFailure(KIND.UNKNOWN, message, false);
  }
}

function friendlyReason(m) {
  const s = String(m || '').trim();
  if (STRING_METADATA_ERROR.test(s)) return '音源元数据格式错误';
  const first = s.replace(/\r/g, '\n').split('\n', 2)[0].trim();
  const lower = first.toLowerCase();
  if (lower.includes('block ip') || lower.includes('ip 被限制')) return '当前网络被该 Provider 限制，已进入保护冷却';
  if (isRateLimited(first)) return '请求频率受限，已进入保护冷却';
  if (first.includes('初始化')) return ('Provider 初始化失败' + suffix(first)).slice(0, 130);
  if (first.length > 130) return first.slice(0, 130) + '…';
  return first || '暂时不可用';
}
function suffix(s) { const i = s.indexOf('：'); return i >= 0 && i + 1 < s.length ? '：' + s.slice(i + 1) : ''; }

// ---------- 健康存储（SourceHealthStore + TrackRouteStore 简化合并持久化） ----------
class HealthStore {
  constructor(filePath) {
    this.filePath = filePath;
    this.data = { routes: {}, readyAffinity: {}, trackRoutes: {} };
    try { this.data = { ...this.data, ...JSON.parse(fs.readFileSync(filePath, 'utf-8')) }; } catch {}
    let repaired = false;
    for (const [key, route] of Object.entries(this.data.routes || {})) {
      if (key.startsWith('global:') && route?.cooldownUntil && STRING_METADATA_ERROR.test(route.cooldownReason || '')) {
        route.cooldownUntil = 0;
        route.cooldownReason = '';
        repaired = true;
      }
    }
    if (repaired) this.save();
  }
  save() {
    try { fs.mkdirSync(path.dirname(this.filePath), { recursive: true }); fs.writeFileSync(this.filePath, JSON.stringify(this.data)); } catch {}
  }
  routeKey(providerId, platform, quality) { return providerId + '/' + platform + '/' + quality; }

  _route(providerId, platform, quality) {
    const key = this.routeKey(providerId, platform, quality);
    if (!this.data.routes[key]) this.data.routes[key] = { ok: 0, fail: 0, recent: [], cooldownUntil: 0, cooldownReason: '', latency: 0 };
    return this.data.routes[key];
  }

  routeFailure(providerId, platform, quality, reason, cooldownMs) {
    const r = this._route(providerId, platform, quality);
    r.fail++;
    r.lastReason = friendlyReason(reason);
    r.recent.push({ t: Date.now(), ok: false });
    if (r.recent.length > 40) r.recent.splice(0, r.recent.length - 40);
    if (cooldownMs > 0) { r.cooldownUntil = Date.now() + cooldownMs; r.cooldownReason = friendlyReason(reason); }
    this.save();
  }

  playbackSuccess(providerId, platform, quality, latencyMs) {
    const r = this._route(providerId, platform, quality);
    r.ok++;
    r.latency = Math.max(1, latencyMs);
    r.recent.push({ t: Date.now(), ok: true });
    if (r.recent.length > 40) r.recent.splice(0, r.recent.length - 40);
    this.save();
  }

  globalFailure(providerId, reason, cooldownMs) {
    const key = 'global:' + providerId;
    if (!this.data.routes[key]) this.data.routes[key] = { ok: 0, fail: 0, recent: [], cooldownUntil: 0, cooldownReason: '' };
    const r = this.data.routes[key];
    r.cooldownUntil = Math.max(r.cooldownUntil, Date.now() + cooldownMs);
    r.cooldownReason = friendlyReason(reason);
    this.save();
  }

  platformFailure(providerId, platform, reason, cooldownMs) {
    const key = 'platform:' + providerId + '/' + platform;
    if (!this.data.routes[key]) this.data.routes[key] = { ok: 0, fail: 0, recent: [], cooldownUntil: 0, cooldownReason: '' };
    const r = this.data.routes[key];
    r.cooldownUntil = Math.max(r.cooldownUntil, Date.now() + cooldownMs);
    r.cooldownReason = friendlyReason(reason);
    this.save();
  }

  cooling(providerId, platform, quality) {
    const g = this.data.routes['global:' + providerId];
    if (g && g.cooldownUntil > Date.now()) return true;
    const p = this.data.routes['platform:' + providerId + '/' + platform];
    if (p && p.cooldownUntil > Date.now()) return true;
    const r = this.data.routes[this.routeKey(providerId, platform, quality)];
    return !!(r && r.cooldownUntil > Date.now());
  }

  cooldownRemaining(providerId, platform, quality) {
    let max = 0;
    for (const key of ['global:' + providerId, 'platform:' + providerId + '/' + platform, this.routeKey(providerId, platform, quality)]) {
      const r = this.data.routes[key];
      if (r && r.cooldownUntil > Date.now()) max = Math.max(max, r.cooldownUntil - Date.now());
    }
    return max;
  }

  latency(providerId, platform, quality) {
    const r = this.data.routes[this.routeKey(providerId, platform, quality)];
    return r ? r.latency : 0;
  }

  // Learning V4：近期证据衰减
  learningScore(providerId, platform, quality) {
    const r = this.data.routes[this.routeKey(providerId, platform, quality)];
    if (!r || !r.recent.length) return 0;
    const now = Date.now();
    const halfLife = LEARNING_HALF_LIFE_DAYS * 86400 * 1000;
    let score = 0;
    for (const ev of r.recent) {
      const age = now - ev.t;
      const decay = Math.pow(0.5, age / halfLife);
      score += (ev.ok ? 1 : -1.4) * decay;
    }
    return Math.max(-2, Math.min(2, score / 6));
  }

  platformOk(providerId, platform) {
    let sum = 0;
    for (const [k, r] of Object.entries(this.data.routes)) {
      if (k.startsWith(providerId + '/') && k.split('/')[1] === platform) sum += r.ok;
    }
    return sum;
  }

  totalOk(providerId) {
    let sum = 0;
    for (const [k, r] of Object.entries(this.data.routes)) if (k.startsWith(providerId + '/')) sum += r.ok;
    return sum;
  }

  totalFail(providerId) {
    let sum = 0;
    for (const [k, r] of Object.entries(this.data.routes)) if (k.startsWith(providerId + '/')) sum += r.fail;
    return sum;
  }

  lastReason(providerId) {
    let latest = null;
    for (const [k, r] of Object.entries(this.data.routes)) {
      if (k.startsWith(providerId + '/') && r.lastReason) {
        if (!latest || (r.recent.length && r.recent[r.recent.length - 1].t > latest.t)) {
          latest = { t: r.recent.length ? r.recent[r.recent.length - 1].t : 0, reason: r.lastReason };
        }
      }
    }
    return latest ? latest.reason : '';
  }

  // 歌曲级路线亲和（TrackRouteStore 简化：READY 偏好 + 近期失败规避）
  markReady(songKey, platform, quality, providerId) {
    this.data.trackRoutes[songKey + '|' + quality] = { providerId, platform, quality, t: Date.now() };
    this.save();
  }
  markFreshFailure(songKey, platform, quality, providerId) {
    this.data.trackRoutes[songKey + '|' + quality + '|fail'] = { providerId, platform, quality, t: Date.now() };
    this.save();
  }
  preferredRoute(songKey, quality) {
    return this.data.trackRoutes[songKey + '|' + quality] || null;
  }
  globalAffinityBonus(songKey, quality, platform, providerId) {
    const pref = this.preferredRoute(songKey, quality);
    if (pref && pref.providerId === providerId && pref.platform === platform) return 600;
    return 0;
  }
  platformAffinityBonus(songKey, platform, quality, providerId) {
    const fail = this.data.trackRoutes[songKey + '|' + quality + '|fail'];
    if (fail && fail.providerId === providerId && fail.platform === platform && Date.now() - fail.t < 5 * 60 * 1000) return -900;
    return 0;
  }
}

// ---------- Provider（LxAudioProvider 移植） ----------
class LxProvider {
  constructor(spec, runtime, aggregate) {
    this.spec = spec;
    this.runtime = runtime;
    this.aggregate = aggregate;
    this.backendGroup = 'lx:' + spec.id;
  }
  id() { return this.spec.id; }
  label() { return this.spec.label; }
  basePriority(platform) {
    let base = this.spec.basePriority;
    if (platform === 'wy' && this.spec.id === 'qdy') base += 22;
    if (platform === 'tx') {
      if (this.spec.id === 'qdy') base -= 16;
      if (this.spec.id === 'huibq') base -= 2;
    }
    return base;
  }
  async supportsPlatform(platform) { return this.runtime.supportsPlatform(platform); }
  async supports(platform, quality) { return this.runtime.supportsRoute(platform, quality); }
  capabilityHint() { return this.runtime.capabilitySummary(); }
  async resolve(v, song, quality) {
    const start = Date.now();
    const result = await this.runtime.musicUrl(v, song, quality);
    return {
      url: result.url, quality: result.quality,
      providerId: this.spec.id, providerLabel: this.spec.label,
      latencyMs: Math.max(1, Date.now() - start),
      matchConfidence: 1.0,
      variant: v,
    };
  }
  recycle() { this.runtime.destroy(); this.runtime = new LxRuntime(this.spec, this.spec.scriptDir); }
  destroy() { this.runtime.destroy(); }
}

// ---------- AudioProviderHub ----------
class AudioProviderHub {
  constructor(appDir) {
    this.scriptDir = path.join(appDir, 'source-scripts');
    this.health = new HealthStore(path.join(appDir, 'health.json'));
    // 音源脚本优先用本地内置（assets/source，如存在），否则首次运行从 jsdelivr 下载缓存
    const bundled = (id) => {
      const p = path.join(__dirname, '..', 'assets', 'source', id + '.js');
      return fs.existsSync(p) ? p : null;
    };
    const specs = [
      { id: 'qdy', label: '全豆要 QDY', remoteUrl: jsdelivr('qdy'), scriptPath: bundled('qdy'), basePriority: 108 },
      { id: 'huibq', label: 'Huibq', remoteUrl: jsdelivr('huibq'), scriptPath: bundled('huibq-latest'), basePriority: 102 },
      { id: 'juhe', label: 'Juhe 聚合', remoteUrl: jsdelivr('juhe'), scriptPath: bundled('juhe'), basePriority: 116 },
      { id: 'lx', label: 'LX Source', remoteUrl: jsdelivr('lx'), basePriority: 112 },
      { id: 'flower', label: 'Flower 野花', remoteUrl: jsdelivr('flower'), scriptPath: bundled('flower'), basePriority: 106 },
      { id: 'grass', label: 'Grass', remoteUrl: jsdelivr('grass'), scriptPath: bundled('grass'), basePriority: 100 },
      { id: 'sixyin', label: 'SixYin 六音', remoteUrl: jsdelivr('sixyin'), scriptPath: bundled('sixyin'), basePriority: 96 },
      { id: 'ikun', label: 'ikun', remoteUrl: jsdelivr('ikun'), scriptPath: bundled('ikun'), basePriority: 92 },
    ];
    this.providers = specs.map(spec => {
      const runtime = new LxRuntime({ id: spec.id, label: spec.label, scriptPath: spec.scriptPath, remoteUrl: spec.remoteUrl }, this.scriptDir);
      const p = new LxProvider({ ...spec, scriptDir: this.scriptDir }, runtime, spec.id !== 'huibq' && spec.id !== 'flower');
      // 全量后台预热：并行下载脚本并初始化，播放时不再等待冷启动
      runtime.init().catch(() => {});
      return p;
    });
    this.recentReady = new Map();
  }

  rankedCells(song, quality) {
    const now = Date.now();
    const key = require('./models').songKey(song);
    const cells = [];
    for (const v of song.variants) {
      if (!v.source || !v.sourceId) continue;
      for (const p of this.providers) {
        let score = p.basePriority(v.source);
        score += this.health.globalAffinityBonus(key, quality, v.source, p.id());
        score += this.health.platformAffinityBonus(key, v.source, quality, p.id());
        const ready = this.recentReady.get(p.id() + '|' + v.source);
        if (ready && now - ready <= RECENT_READY_WINDOW) score += 3000;
        score += Math.round(this.health.learningScore(p.id(), v.source, quality) * 900);
        const latency = this.health.latency(p.id(), v.source, quality);
        if (latency > 0) score -= Math.min(700, Math.floor(latency / 20));
        cells.push({ provider: p, variant: v, score });
      }
    }
    cells.sort((a, b) => b.score - a.score);
    return cells;
  }

  async resolveMatrix(song, quality, excludedRoutes = new Set(), trace = null, lowerQualityFallback = true) {
    if (!song) throw new ResolverFailure(KIND.TRACK_UNAVAILABLE, 'Canonical Track 为空', false);
    if (!song.variants.length) throw new ResolverFailure(KIND.TRACK_UNAVAILABLE, '歌曲没有可用平台 ID', false);
    const log = trace || { lines: [], add: function (tag, msg, route) { this.lines.push({ tag, msg, route, t: Date.now() }); } };
    const cells = this.rankedCells(song, quality);
    const crossQualitySkips = new Set();
    const deadBackends = new Set();
    let last = null;
    let lowerQualityMayHelp = false;
    let attempted = 0, visited = 0;
    const startedAt = Date.now();
    const variantLabels = song.variants.map(v => v.source).join('/');

    log.add('matrix', `quality=${quality} · variants=${variantLabels} · cells=${cells.length}`);
    for (const cell of cells) {
      if (visited++ >= MATRIX_MAX_VISITED_CELLS || attempted >= MATRIX_MAX_RESOLVE_ATTEMPTS || Date.now() - startedAt >= MATRIX_BUDGET_MS) {
        log.add('matrix-budget', `停止继续轰炸 · visited=${visited} · attempted=${attempted} · elapsed=${Date.now() - startedAt}ms`);
        break;
      }
      const p = cell.provider;
      const v = cell.variant;
      const pp = p.id() + '|' + v.source;
      const route = this.health.routeKey(p.id(), v.source, quality);

      if (deadBackends.has(p.backendGroup)) { log.add('matrix-skip', `${p.label()} · backend ${p.backendGroup} 本轮已熔断`); continue; }
      if (crossQualitySkips.has(pp)) { log.add('matrix-skip', `${p.label()} × ${providerLabel(v.source)} · 上一档已证明与码率无关`); continue; }
      if (excludedRoutes.has(route)) { log.add('route-skip', `${p.label()} × ${providerLabel(v.source)} / ${quality} · 本轮已失败`); continue; }
      if (!variantSupports(v, quality)) { if (quality !== '128k') lowerQualityMayHelp = true; continue; }
      if (this.health.cooling(p.id(), v.source, quality)) {
        const seconds = Math.max(1, Math.round(this.health.cooldownRemaining(p.id(), v.source, quality) / 1000));
        log.add('matrix-skip', `${p.label()} × ${providerLabel(v.source)} · 冷却 ${seconds}s`);
        continue;
      }

      const tries = p.aggregate ? 2 : 1;
      let broke = false;
      for (let tryIndex = 0; tryIndex < tries; tryIndex++) {
        const remaining = MATRIX_BUDGET_MS - (Date.now() - startedAt);
        if (remaining <= 800) {
          log.add('matrix-budget', `剩余预算不足，提前收敛 · visited=${visited} · attempted=${attempted}`);
          broke = true; break;
        }
        // 能力查询最多 6 秒，音频求解最多 18 秒，且都不越过总预算
        const withDeadline = (promise, cap) => Promise.race([
          promise,
          new Promise((_, rej) => setTimeout(() => rej(new ResolverFailure(KIND.NETWORK, '等待超时（预算内收敛）', false)), Math.max(800, Math.min(remaining, cap)))),
        ]);
        try {
          if (!(await withDeadline(p.supportsPlatform(v.source), 6000))) {
            log.add('matrix-skip', `${p.label()} × ${providerLabel(v.source)} · 平台不支持`);
            crossQualitySkips.add(pp);
            break;
          }
          if (!(await withDeadline(p.supports(v.source, quality), 6000))) {
            log.add('matrix-skip', `${p.label()} × ${providerLabel(v.source)} · 不支持 ${quality}`);
            if (quality !== '128k') lowerQualityMayHelp = true;
            break;
          }
          attempted++;
          log.add('route', `${p.label()} × ${providerLabel(v.source)} → ${quality} · score=${cell.score}${tryIndex > 0 ? ' · Runtime重建' : ''}`, route);
          const candidate = await withDeadline(p.resolve(v, song, quality), 18000);
          if (!candidate || !candidate.url) throw new ResolverFailure(KIND.INVALID_CANDIDATE, p.label() + ' 返回无效音频候选', false);
          if (candidate.matchConfidence < 0.98) throw new ResolverFailure(KIND.INVALID_CANDIDATE, 'Exact Track Gate 拒绝低置信候选', false);

          if (p.aggregate) {
            const probe = await http.probe(candidate.url);
            if (probe.checked && !probe.playable) {
              let failure = new ResolverFailure(KIND.NETWORK, 'HTTP ' + probe.statusCode + ' · ' + probe.reason, false);
              if (probe.statusCode === 429) failure = new ResolverFailure(KIND.RATE_LIMITED, failure.message, false);
              else if (probe.statusCode >= 500 && probe.statusCode <= 599 || probe.statusCode === 401 || probe.statusCode === 403)
                failure = new ResolverFailure(KIND.TRACK_UNAVAILABLE, failure.message, false);
              log.add('candidate-reject', `${p.label()} × ${providerLabel(v.source)} / ${failure.message}`);
              this.health.routeFailure(p.id(), v.source, quality, failure.message, 0);
              if (probe.statusCode === 429) this._applyFailureScope(p, v.source, quality, failure);
              if (!failure.lowerQualityMayHelp) crossQualitySkips.add(pp);
              last = failure;
              if (tryIndex === 0 && (probe.statusCode === 404 || probe.statusCode === 410)) { p.recycle(); continue; }
              break;
            }
            if (probe.checked) log.add('candidate-probe', `${p.label()} × ${providerLabel(v.source)} / HTTP ${probe.statusCode} · 通过`);
          }
          this.health.playbackSuccessPending = { p: p.id(), platform: v.source, quality, latency: candidate.latencyMs };
          log.add('audio-candidate', `${p.label()} × ${providerLabel(v.source)} / confidence 100% / ${candidate.latencyMs}ms · 等待播放器 READY`);
          candidate.route = route;
          candidate.trace = log.lines;
          return candidate;
        } catch (e) {
          const failure = e instanceof ResolverFailure ? e : ResolverFailure.classify(e.message || String(e));
          last = failure;
          lowerQualityMayHelp = lowerQualityMayHelp || failure.lowerQualityMayHelp;
          const friendly = friendlyReason(failure.message);
          this.health.routeFailure(p.id(), v.source, quality, friendly, 0);
          this._applyFailureScope(p, v.source, quality, failure);
          if (failure.kind === KIND.PROVIDER_INIT_FAILED || failure.kind === KIND.PROVIDER_UNAVAILABLE || failure.kind === KIND.RATE_LIMITED)
            deadBackends.add(p.backendGroup);
          if (!failure.lowerQualityMayHelp) crossQualitySkips.add(pp);
          log.add('resolver-fail', `${p.label()} × ${providerLabel(v.source)} / ${friendly}`);
          break;
        }
      }
      void broke;
    }

    const message = attempted === 0 ? `当前矩阵没有 Provider × Catalog 声明支持 ${quality}` : '当前矩阵暂时没有可靠音频候选';
    const err = new ResolverFailure(last ? last.kind : KIND.TRACK_UNAVAILABLE, message, lowerQualityMayHelp);
    err.trace = log.lines;
    throw err;
  }

  _applyFailureScope(p, platform, quality, failure) {
    const reason = friendlyReason(failure.message);
    switch (failure.kind) {
      case KIND.RATE_LIMITED: this.health.globalFailure(p.id(), reason, RATE_COOLDOWN); break;
      case KIND.PROVIDER_INIT_FAILED: this.health.globalFailure(p.id(), reason, INIT_COOLDOWN); break;
      case KIND.PROVIDER_UNAVAILABLE: this.health.globalFailure(p.id(), reason, SERVICE_COOLDOWN); break;
      case KIND.AUTH_OR_FORBIDDEN: this.health.platformFailure(p.id(), platform, reason, 5 * 60 * 1000); break;
      case KIND.PLATFORM_UNSUPPORTED: this.health.platformFailure(p.id(), platform, reason, 10 * 60 * 1000); break;
      case KIND.NETWORK: this.health.routeFailure(p.id(), platform, quality, reason, SOFT_NETWORK_COOLDOWN); break;
      default: break;
    }
  }

  markPlaybackSuccess(candidate, song, totalLatencyMs) {
    if (!candidate || !candidate.variant || !song || !candidate.providerId) return;
    this.health.playbackSuccess(candidate.providerId, candidate.variant.source, candidate.quality, Math.max(1, totalLatencyMs));
    this.health.markReady(require('./models').songKey(song), candidate.variant.source, candidate.quality, candidate.providerId);
    this.recentReady.set(candidate.providerId + '|' + candidate.variant.source, Date.now());
  }

  markPlaybackFailure(candidate, song, reason) {
    if (!candidate || !candidate.variant || !song || !candidate.providerId) return;
    const lower = String(reason || '').toLowerCase();
    this.health.routeFailure(candidate.providerId, candidate.variant.source, candidate.quality, reason, 0);
    this.health.markFreshFailure(require('./models').songKey(song), candidate.variant.source, candidate.quality, candidate.providerId);
    if (isRateLimited(lower))
      this.health.globalFailure(candidate.providerId, reason, RATE_COOLDOWN);
    else if (lower.includes('block ip') || lower.includes('ip 被限制') || lower.includes('当前网络被该音源限制'))
      this.health.globalFailure(candidate.providerId, reason, BLOCK_COOLDOWN);
  }

  compactStatus() {
    let readyRoutes = 0, healthyPlatforms = 0;
    for (const platform of MATRIX_PLATFORMS) {
      let sum = 0;
      for (const p of this.providers) sum += this.health.platformOk(p.id(), platform);
      if (sum > 0) healthyPlatforms++;
      readyRoutes += sum;
    }
    if (!readyRoutes) return '矩阵 V4 · 4 个平台等待首次 READY';
    return `矩阵 V4 · ${healthyPlatforms}/4 平台有 READY · ${readyRoutes} 次实播`;
  }

  statusData() {
    return this.providers.map(p => ({
      id: p.id(), label: p.label(), backend: p.backendGroup, aggregate: !!p.aggregate,
      capability: p.capabilityHint(),
      platforms: MATRIX_PLATFORMS.map(pl => ({
        platform: pl, label: providerLabel(pl),
        ok: this.health.platformOk(p.id(), pl),
        learning: Math.round(this.health.learningScore(p.id(), pl, '128k') * 100) / 100,
        cooling: this.health.cooling(p.id(), pl, '128k'),
        cooldownSec: Math.round(this.health.cooldownRemaining(p.id(), pl, '128k') / 1000),
      })),
      ok: this.health.totalOk(p.id()), fail: this.health.totalFail(p.id()),
      lastReason: this.health.lastReason(p.id()),
    }));
  }
}

module.exports = { AudioProviderHub, HealthStore, ResolverFailure, KIND, MATRIX_PLATFORMS };
