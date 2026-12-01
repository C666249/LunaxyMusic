// NeteaseCrypto 移植（weapi / eapi）
'use strict';
const crypto = require('crypto');

const KEY1 = '0CoJUm6Qyw8W8jud';
const IV = '0102030405060708';
const PUBKEY = '010001';
const MODULUS = '00e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7';
const CHARS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789';

function randomKey() {
  let s = '';
  for (let i = 0; i < 16; i++) s += CHARS[Math.floor(Math.random() * CHARS.length)];
  return s;
}

function modPow(baseHex, expHex, modHex) {
  let result = 1n;
  let base = BigInt('0x' + baseHex);
  let exp = BigInt('0x' + expHex);
  const mod = BigInt('0x' + modHex);
  while (exp > 0n) {
    if (exp & 1n) result = (result * base) % mod;
    base = (base * base) % mod;
    exp >>= 1n;
  }
  return result.toString(16);
}

function aesCbc(text, key) {
  const cipher = crypto.createCipheriv('aes-128-cbc', Buffer.from(key, 'utf-8'), Buffer.from(IV, 'utf-8'));
  const out = Buffer.concat([cipher.update(Buffer.from(text, 'utf-8')), cipher.final()]);
  return out.toString('base64');
}

function weapi(text) {
  const secret = randomKey();
  const first = aesCbc(text, KEY1);
  const second = aesCbc(first, secret);
  const reversed = Buffer.from(secret.split('').reverse().join(''), 'utf-8');
  const hex = reversed.toString('hex');
  const rsa = modPow(hex, PUBKEY, MODULUS).padStart(256, '0');
  return [second, rsa];
}

function eapi(url, text) {
  const message = 'nobody' + url + 'use' + text + 'md5forencrypt';
  const digest = crypto.createHash('md5').update(message, 'utf-8').digest('hex');
  const data = url + '-36cd479b6b5-' + text + '-36cd479b6b5-' + digest;
  const cipher = crypto.createCipheriv('aes-128-ecb', Buffer.from('e82ckenh8dichen8', 'utf-8'), null);
  const out = Buffer.concat([cipher.update(Buffer.from(data, 'utf-8')), cipher.final()]);
  return out.toString('hex').toUpperCase();
}

module.exports = { weapi, eapi };
