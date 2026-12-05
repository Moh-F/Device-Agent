// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
// Pure helpers of the relay (kept apart: a Worker's main module may only export handlers and classes).

export const VERSION = '2';
export const SESSION_TTL_MS = 24 * 60 * 60 * 1000;
export const MAX_HELPERS = 4;
export const PERSIST_TTL_MS = 30 * 24 * 60 * 60 * 1000;
export const MAX_FRAME = 1 << 20;
const CODE_DIGITS = 9;

export function newCode(rand = crypto.getRandomValues.bind(crypto)) {
  const b = rand(new Uint32Array(2));
  const n = (BigInt(b[0]) << 32n) | BigInt(b[1]);
  return (n % 10n ** BigInt(CODE_DIGITS)).toString().padStart(CODE_DIGITS, '0');
}

export function validCode(c) { return typeof c === 'string' && /^\d{9}$/.test(c); }

export function newKey() {
  const b = crypto.getRandomValues(new Uint8Array(24));
  return btoa(String.fromCharCode(...b)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export async function sha256(s) {
  const h = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(s));
  return [...new Uint8Array(h)].map(x => x.toString(16).padStart(2, '0')).join('');
}

/** Prefix a binary frame with a 4-byte helper id. */
export function tag(id, data) {
  const src = new Uint8Array(data);
  const out = new Uint8Array(src.length + 4);
  new DataView(out.buffer).setUint32(0, id);
  out.set(src, 4);
  return out;
}

/** Split a 4-byte helper id from a binary frame. */
export function untag(data) {
  const u = new Uint8Array(data);
  if (u.length < 4) return null;
  return { id: new DataView(u.buffer, u.byteOffset).getUint32(0), body: u.subarray(4) };
}


/** Random id for one tunnelled request or WebSocket (never 0, which means "all"). */
export function newChannel() { return (crypto.getRandomValues(new Uint32Array(1))[0] & 0x7fffffff) || 1; }

/** Splits /s/{code}/{sid}/rest?x into its parts (null when it is not a tunnel path). */
export function tunnelPath(pathname) {
  const m = pathname.match(/^\/s\/(\d{9})\/([A-Za-z0-9_-]{32})(\/.*)?$/);
  return m ? { code: m[1], sid: m[2], rest: m[3] || '' } : null;
}

/** Path the agent asks its own server for: the token of the page URL never travels through the relay. */
export function cleanQuery(search) {
  const u = new URLSearchParams(search);
  u.delete('token');
  const s = u.toString();
  return s ? '?' + s : '';
}
