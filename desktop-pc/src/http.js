// 通用 HTTP 助手（Node 22 全局 fetch + 最终 URL 追踪）
'use strict';

const DEFAULT_UA = 'Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/125 Safari/537.36';

async function rawFetch(url, { method = 'GET', headers = {}, body = null, timeout = 15000 } = {}) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(new Error('timeout')), Math.max(1500, timeout));
  try {
    const resp = await fetch(url, {
      method,
      headers: { 'User-Agent': DEFAULT_UA, ...headers },
      body,
      signal: ctrl.signal,
      redirect: 'follow',
    });
    const buf = Buffer.from(await resp.arrayBuffer());
    return { code: resp.status, headers: resp.headers, bodyBytes: buf, finalUrl: resp.url || url };
  } finally { clearTimeout(timer); }
}

function decodeBody(buf, contentType) {
  const ct = String(contentType || '');
  const m = ct.match(/charset=([\w-]+)/i);
  const enc = (m ? m[1] : 'utf-8').toLowerCase();
  try { return buf.toString(enc.includes('gb') ? 'gbk' : 'utf-8'); } catch { return buf.toString('utf-8'); }
}

async function get(url, headers = {}, timeout = 15000) {
  const r = await rawFetch(url, { method: 'GET', headers, timeout });
  return { ...r, body: decodeBody(r.bodyBytes, r.headers.get('content-type')) };
}

async function postJson(url, headers = {}, json) {
  const body = typeof json === 'string' ? json : JSON.stringify(json);
  const r = await rawFetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...headers },
    body, timeout: 15000,
  });
  return { ...r, body: decodeBody(r.bodyBytes, r.headers.get('content-type')) };
}

async function postForm(url, headers = {}, form) {
  const search = new URLSearchParams(form).toString();
  const r = await rawFetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded', ...headers },
    body: search, timeout: 15000,
  });
  return { ...r, body: decodeBody(r.bodyBytes, r.headers.get('content-type')) };
}

async function postMultipart(url, headers = {}, fields) {
  const boundary = '----LunaxyForm' + Math.random().toString(36).slice(2);
  let payload = '';
  for (const [k, v] of Object.entries(fields)) {
    payload += `--${boundary}\r\nContent-Disposition: form-data; name="${k}"\r\n\r\n${v}\r\n`;
  }
  payload += `--${boundary}--\r\n`;
  const r = await rawFetch(url, {
    method: 'POST',
    headers: { 'Content-Type': `multipart/form-data; boundary=${boundary}`, ...headers },
    body: payload, timeout: 15000,
  });
  return { ...r, body: decodeBody(r.bodyBytes, r.headers.get('content-type')) };
}

// 候选音频地址探测（AudioUrlProbe 移植）：Range GET，2xx/206 且有字节即认为可播
async function probe(url, timeout = 8000) {
  try {
    const r = await rawFetch(url, {
      method: 'GET',
      headers: { Range: 'bytes=0-1', 'User-Agent': DEFAULT_UA },
      timeout,
    });
    const playable = (r.code >= 200 && r.code < 300) && r.bodyBytes.length > 0;
    return { checked: true, playable, statusCode: r.code, reason: playable ? 'ok' : `HTTP ${r.code}` };
  } catch (e) {
    const msg = String(e && e.message || e);
    return { checked: false, playable: true, statusCode: 0, reason: msg.includes('timeout') ? 'timeout' : msg };
  }
}

module.exports = { get, postJson, postForm, postMultipart, probe, rawFetch, DEFAULT_UA };
