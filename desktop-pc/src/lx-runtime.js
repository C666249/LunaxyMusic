// LX Mobile 2.0 兼容 Host（LxSourceRuntime 移植到 Node vm 沙箱）
// 继续对齐公开 preload 契约：init 过滤、request callback、Uint8Array buffer/crypto、
// AES/RSA 模式与动态代码限制。HTTP 全部经 Node 侧代理，脚本本身无法直接联网。
'use strict';
const vm = require('vm');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const http = require('./http');

const LX_CUSTOM_API_VERSION = '2.0.0';
const KNOWN_SOURCES = ['kw', 'kg', 'tx', 'wy', 'mg', 'local'];
const ALLOWED_QUALITYS = {
  kw: ['128k', '320k', 'flac', 'flac24bit'], kg: ['128k', '320k', 'flac', 'flac24bit'],
  tx: ['128k', '320k', 'flac', 'flac24bit'], wy: ['128k', '320k', 'flac', 'flac24bit'],
  mg: ['128k', '320k', 'flac', 'flac24bit'], local: [],
};

function errText(e) { return String(e && (e.stack || e.message || e) || 'unknown error'); }

function asBytes(v, enc) {
  if (v instanceof Uint8Array) return new Uint8Array(v);
  if (Array.isArray(v)) return new Uint8Array(v.map(x => Number(x) & 255));
  if (v && typeof v.length === 'number' && typeof v !== 'string') return new Uint8Array(Array.from(v));
  const s = v == null ? '' : String(v);
  enc = String(enc || 'utf8').toLowerCase();
  if (enc === 'base64') return new Uint8Array(Buffer.from(s, 'base64'));
  if (enc === 'hex') return new Uint8Array(Buffer.from(s.replace(/\s+/g, ''), 'hex'));
  return new Uint8Array(Buffer.from(s, 'utf-8'));
}

function bytesToString(bytes, format) {
  const buf = Buffer.from(bytes || []);
  format = String(format || 'utf8').toLowerCase();
  if (format === 'base64') return buf.toString('base64');
  if (format === 'hex') return buf.toString('hex');
  return buf.toString('utf-8');
}

function normalizeKey(input, size) {
  const out = new Uint8Array(size);
  if (input) out.set(input.slice(0, size));
  return out;
}

function normalizeSourceInfo(data) {
  if (!data || typeof data !== 'object' || !data.sources || typeof data.sources !== 'object')
    throw new Error('Missing required parameter init info');
  const allowedActions = {
    kw: ['musicUrl'], kg: ['musicUrl'], tx: ['musicUrl'],
    wy: ['musicUrl'], mg: ['musicUrl'], local: ['musicUrl', 'lyric', 'pic'],
  };
  const out = { sources: {} };
  for (const key of KNOWN_SOURCES) {
    const item = data.sources[key];
    if (!item || item.type !== 'music') continue;
    if (!Array.isArray(item.actions) || !Array.isArray(item.qualitys)) throw new Error('invalid source info: ' + key);
    out.sources[key] = {
      type: 'music',
      actions: allowedActions[key].filter(a => item.actions.includes(a)),
      qualitys: ALLOWED_QUALITYS[key].filter(q => item.qualitys.includes(q)),
    };
  }
  return out;
}

class LxRuntime {
  constructor(provider, scriptDir) {
    this.provider = provider; // {id,label,scriptPath?,remoteUrl?}
    this.scriptDir = scriptDir;
    this.sourceInfo = null;
    this.initError = null;
    this.readyPromise = null;
    this._resolveReady = null;
    this._handler = null;
  }

  async init() {
    if (this.readyPromise) return this.readyPromise;
    this.readyPromise = new Promise((resolve) => { this._resolveReady = resolve; });
    this._initAsync().catch(e => {
      this.initError = errText(e);
      this._resolveReady();
    });
    return this.readyPromise;
  }

  async _loadScript() {
    // 内置快照优先（预 pinned），缺失时回退远程下载并 pin 到本机
    if (this.provider.scriptPath && fs.existsSync(this.provider.scriptPath)) {
      return fs.readFileSync(this.provider.scriptPath, 'utf-8');
    }
    const pinned = path.join(this.scriptDir, this.provider.id + '.js');
    if (fs.existsSync(pinned)) {
      try {
        const cached = fs.readFileSync(pinned, 'utf-8');
        if (cached.trim().length > 40) return cached;
      } catch {}
    }
    if (!this.provider.remoteUrl) throw new Error(this.provider.label + ' 没有可用的音源脚本');
    const r = await http.get(this.provider.remoteUrl, {}, 20000);
    if (r.code < 200 || r.code >= 300) throw new Error(this.provider.label + ' 脚本下载 HTTP ' + r.code);
    const body = r.body;
    if (!body || body.trim().length < 40) throw new Error(this.provider.label + ' 脚本内容为空');
    try { fs.mkdirSync(this.scriptDir, { recursive: true }); fs.writeFileSync(pinned, body); } catch {}
    return body;
  }

  async _initAsync() {
    const source = await this._loadScript();
    const meta = (key) => {
      const m = source.match(new RegExp('@' + key + '\\s+([^\\r\\n*]+)'));
      return m ? m[1].trim() : '';
    };
    const scriptInfo = Object.freeze({
      name: meta('name') || this.provider.label,
      description: meta('description'),
      version: meta('version'),
      author: meta('author'),
      homepage: meta('homepage'),
      rawScript: source,
    });

    const pendingHttp = new Map();
    let httpSeq = 0;
    const self = this;

    const lxRequest = (url, options, callback) => {
      if (typeof options === 'function') { callback = options; options = {}; }
      options = options || {};
      if (typeof callback !== 'function') throw new Error('lx.request callback required');
      (async () => {
        try {
          const method = String(options.method || 'GET').toUpperCase();
          const timeout = Math.max(1500, Math.min(60000, options.timeout || 25000));
          const headers = {};
          for (const [k, v] of Object.entries(options.headers || {})) {
            if (k && v != null && String(v) !== '') headers[k] = String(v);
          }
          let resp;
          if (method === 'GET') {
            resp = await http.get(String(url), headers, Math.min(timeout, 18000));
          } else if (method === 'POST' && options.formData && typeof options.formData === 'object') {
            resp = await http.postMultipart(String(url), headers, options.formData);
          } else if (method === 'POST' && options.form && typeof options.form === 'object') {
            resp = await http.postForm(String(url), headers, options.form);
          } else if (method === 'POST') {
            let bodyText = '';
            const b = options.body;
            if (b != null) bodyText = (typeof b === 'object' && !(b instanceof Uint8Array)) ? JSON.stringify(b) : String(b);
            resp = await http.postJson(String(url), headers, bodyText);
          } else {
            throw new Error('lx.request 暂不支持 method=' + method);
          }
          const respHeaders = {};
          resp.headers.forEach((v, k) => { respHeaders[k] = v; });
          let decoded = resp.body;
          try { JSON.parse(decoded); } catch {
            const t = String(decoded || '').trim();
            if (t.startsWith('{') || t.startsWith('[')) { try { decoded = JSON.parse(t); } catch {} }
          }
          callback(null, { statusCode: resp.code, statusMessage: '', headers: respHeaders, body: decoded });
        } catch (e) {
          callback(new Error(errText(e)), null);
        }
      })();
    };

    const lx = {
      version: LX_CUSTOM_API_VERSION,
      env: 'mobile',
      currentScriptInfo: scriptInfo,
      EVENT_NAMES: Object.freeze({ request: 'request', inited: 'inited', updateAlert: 'updateAlert' }),
      on(name, handler) {
        return new Promise((resolve, reject) => {
          try {
            name = String(name);
            if (name !== 'request') throw new Error('invalid event: ' + name);
            if (typeof handler !== 'function') throw new Error('event handler must be function');
            self._handler = handler;
            resolve();
          } catch (e) { reject(e); }
        });
      },
      send(name, data) {
        return new Promise((resolve, reject) => {
          try {
            name = String(name);
            if (name !== 'inited' && name !== 'updateAlert') throw new Error('invalid event: ' + name);
            if (name === 'inited') {
              try { data = normalizeSourceInfo(data); }
              catch (initErr) { self.initError = errText(initErr); self._resolveReady(); resolve(); return; }
              self.sourceInfo = data;
              self._resolveReady();
            }
            resolve();
          } catch (e) { reject(e); }
        });
      },
      request: lxRequest,
      utils: Object.freeze({
        buffer: Object.freeze({
          from(v, enc) { return asBytes(v, enc); },
          bufToString(v, format) {
            format = String(format || 'utf8').toLowerCase();
            if (format === 'binary') return v;
            if (typeof v === 'string' && (format === 'utf8' || format === 'utf-8')) return v;
            return bytesToString(asBytes(v, 'utf8'), format);
          },
        }),
        crypto: Object.freeze({
          md5(v) { return crypto.createHash('md5').update(String(v == null ? '' : v), 'utf-8').digest('hex'); },
          randomBytes(size) { return new Uint8Array(crypto.randomBytes(Math.max(1, Math.min(4096, Number(size) || 16)))); },
          aesEncrypt(buffer, mode, key, iv) {
            const data = Buffer.from(asBytes(buffer));
            const k = Buffer.from(normalizeKey(asBytes(key), 16));
            const lower = String(mode || '').toLowerCase();
            if (lower.includes('ecb')) {
              const cipher = crypto.createCipheriv('aes-128-ecb', k, null);
              cipher.setAutoPadding(false);
              return new Uint8Array(Buffer.concat([cipher.update(data), cipher.final()]));
            }
            const i = Buffer.from(normalizeKey(asBytes(iv), 16));
            const cipher = crypto.createCipheriv('aes-128-cbc', k, i);
            return new Uint8Array(Buffer.concat([cipher.update(data), cipher.final()]));
          },
          rsaEncrypt(buffer, key) {
            let pem = String(key == null ? '' : key).trim();
            if (!pem.startsWith('-----BEGIN')) {
              const clean = pem.replace(/\s+/g, '');
              pem = '-----BEGIN PUBLIC KEY-----\n' + clean.replace(/(.{64})/g, '$1\n') + '\n-----END PUBLIC KEY-----';
            }
            const pub = crypto.createPublicKey(pem);
            const out = crypto.publicEncrypt({ key: pub, padding: crypto.constants.RSA_NO_PADDING }, Buffer.from(asBytes(buffer)));
            return new Uint8Array(out);
          },
        }),
      }),
    };
    Object.freeze(lx);

    const context = vm.createContext({
      lx,
      console: { log() {}, error() {}, warn() {} },
      setTimeout, clearTimeout, setInterval, clearInterval,
      TextEncoder, TextDecoder, Uint8Array, Int8Array, Uint16Array, Int16Array,
      Uint32Array, Int32Array, Float32Array, Float64Array, ArrayBuffer, DataView,
      JSON, Math, Date, Promise, Error, TypeError, RangeError, RegExp, String, Number,
      Boolean, Array, Object, Symbol, Map, Set, WeakMap, WeakSet, BigInt, URL, URLSearchParams,
    });
    // LX mobile 在 QuickJS 中禁用动态代码执行，保持同样的限制面
    vm.runInContext("globalThis.eval = function(){ throw new Error('eval is not available'); };", context);
    vm.runInContext(source + '\n', context, { timeout: 20000, filename: this.provider.id + '.js' });
  }

  async _awaitReady() {
    let timer;
    // 超时覆盖「脚本下载 + 执行 + inited」全过程，而不是只等 readyPromise
    const timeout = new Promise((_, reject) => { timer = setTimeout(() => reject(new Error(this.provider.label + ' 音源初始化超时')), 9000); });
    try {
      await Promise.race([this.init().then(() => this.readyPromise), timeout]);
      if (this.initError) throw new Error(this.provider.label + ' 初始化失败：' + this.initError);
    } finally { clearTimeout(timer); }
  }

  _supports(platform, quality) {
    const info = this.sourceInfo;
    if (!info || !info.sources) return true;
    const item = info.sources[platform];
    if (!item) return false;
    if (quality === undefined) return true; // 仅查平台（supportsPlatform）
    const qs = item.qualitys || item.qualities;
    if (!qs || !qs.length) return true;
    return qs.some(q => String(q).toLowerCase() === String(quality).toLowerCase());
  }

  async supportsPlatform(platform) {
    await this._awaitReady();
    return this._supports(platform);
  }

  async supportsRoute(platform, quality) {
    await this._awaitReady();
    return this._supports(platform, quality);
  }

  capabilitySummary() {
    if (this.initError) return '初始化失败';
    const info = this.sourceInfo;
    if (!info || !info.sources) return '脚本未声明能力';
    const b = [];
    for (const p of ['tx', 'wy', 'kw', 'kg', 'mg']) {
      const item = info.sources[p];
      if (!item) continue;
      b.push(p + '[' + (item.qualitys || []).join('/') + ']');
    }
    return b.length ? b.join(' · ') : '未声明可用音乐平台';
  }

  async musicUrl(variant, song, quality) {
    await this._awaitReady();
    if (!variant || !variant.sourceId) throw new Error('歌曲缺少平台 ID');
    if (!this._supports(variant.source, quality)) throw new Error('UNSUPPORTED ' + variant.source + '/' + quality);
    const handler = this._handler;
    if (!handler) throw new Error(this.provider.label + ' source request handler missing');
    const info = { type: quality, musicInfo: require('./models').musicInfo(variant, song) };
    const work = Promise.resolve(handler({ source: variant.source, action: 'musicUrl', info }));
    let timer;
    const timeout = new Promise((_, reject) => { timer = setTimeout(() => reject(new Error(this.provider.label + ' 获取播放地址超时')), 34000); });
    try {
      const result = await Promise.race([work, timeout]);
      if (typeof result !== 'string' || result.length > 2048 || !/^https?:\/\//i.test(result))
        throw new Error(this.provider.label + ' 返回了无效播放地址');
      return { url: result, quality, source: variant.source };
    } finally { clearTimeout(timer); }
  }

  destroy() { /* vm context 交由 GC 回收 */ }
}

module.exports = { LxRuntime, LX_CUSTOM_API_VERSION };
