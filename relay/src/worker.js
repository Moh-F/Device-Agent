// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
//
// Internet relay for Device Agent. A device that needs help (at home or anywhere else) connects OUT to this worker
// and gets a 9-digit support code. A helper opens this worker's page, enters the code, the device asks its owner,
// and only after "allow" the helper gets a private link (/s/{code}/{sid}/) that tunnels the agent's own control
// page, API and live view. Nothing is stored except the session's short-lived state.
//
//   GET  /                            helper page (enter the code)
//   POST /v1/session                  -> { code, key, expires }     (device asks for a code)
//   WS   /v1/agent/{code}?key=..      device side (only the holder of `key`; &persist=1 keeps the code 30 days)
//   WS   /v1/help/{code}?hid=..&name=.. helper lobby (waits for consent, then gets its link)
//   ANY  /s/{code}/{sid}/...          tunnel to the agent's control page (HTTP and WebSocket)
//   GET  /pc                          share-this-computer page (browser screen sharing, the page itself is the "agent")
//   GET  /pc/helper                   -> 302 to the newest Windows helper (release pc-helper-vX.Y.Z of Moh-F/Device-Agent)
//   POST /v1/ice {code,key}           -> { iceServers }  STUN, plus Cloudflare TURN when TURN_KEY_ID/TURN_KEY_API_TOKEN are set
//
// A computer that shares its screen from the browser joins as the agent with &kind=pc. Its helpers get the viewer page at
// /s/{code}/{sid}/ and talk to the sharing page through the tunnel WebSocket /s/{code}/{sid}/view (WebRTC signalling as
// {t:"wtext"}, and JPEG frames as binary when no direct WebRTC path exists).
//   GET  /health                      -> { ok: true }
//
// Agent <-> worker frames (JSON text unless noted):
//   lobby:   w->a {t:"join", id, hid, name, from}   a->w {t:"allow", id} | {t:"deny", id}
//            w->a {t:"granted", id, sid, hid, name} a->w {t:"revoke", sid} | {t:"end"}
//            w->a {t:"left", id}
//   http:    w->a {t:"http", ch, sid, m, p, ct, len} then binary [ch][chunk].. then {t:"reqend", ch}
//            a->w {t:"head", ch, s, ct, cd} then binary [ch][chunk].. then {t:"fin", ch};  w->a {t:"cancel", ch}
//   ws:      w->a {t:"wsopen", ch, sid, p};  text both ways {t:"wtext", ch, d};  binary [ch][data];  {t:"wclose", ch}
// [ch] is a 4-byte big-endian channel id. Keep-alive: the agent sends {"t":"ping"}, answered without waking the object.

import {
  VERSION, SESSION_TTL_MS, PERSIST_TTL_MS, MAX_HELPERS, MAX_FRAME,
  newCode, newKey, sha256, tag, untag, newChannel, tunnelPath, cleanQuery,
} from './lib.js';
import { HELPER_PAGE } from './page.js';
import { PC_PAGE } from './pc.js';
import { VIEWER_PAGE } from './viewer.js';

const json = (o, status = 200) => new Response(JSON.stringify(o), {
  status, headers: { 'content-type': 'application/json', 'access-control-allow-origin': '*', 'cache-control': 'no-store' },
});
const SECURITY_HEADERS = { 'x-content-type-options': 'nosniff', 'referrer-policy': 'no-referrer', 'cache-control': 'no-store' };

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    const p = url.pathname;
    if (req.method === 'OPTIONS') {
      return new Response(null, { headers: { 'access-control-allow-origin': '*', 'access-control-allow-methods': 'GET,POST', 'access-control-allow-headers': 'content-type' } });
    }
    if (p === '/health' || p === '/v1/health') return json({ ok: true, service: 'device-agent-relay', version: VERSION });
    if (p === '/' && req.method === 'GET') {
      return new Response(HELPER_PAGE, { headers: { 'content-type': 'text/html; charset=utf-8', ...SECURITY_HEADERS } });
    }

    if (p === '/pc' && req.method === 'GET') {
      return new Response(PC_PAGE, { headers: { 'content-type': 'text/html; charset=utf-8', ...SECURITY_HEADERS } });
    }
    if (p === '/pc/helper' && req.method === 'GET') return Response.redirect(await helperDownload(), 302);
    if (p === '/v1/ice' && req.method === 'POST') {
      let b = {};
      try { b = await req.json(); } catch {}
      if (!/^\d{9}$/.test(String(b.code || ''))) return json({ error: 'bad code' }, 400);
      const r = await stub(env, b.code).fetch('https://do/ice', { method: 'POST', body: JSON.stringify({ keyHash: await sha256(String(b.key || '')) }) });
      if (r.status !== 200) return json({ error: 'forbidden' }, 403);
      const iceList = await iceServers(env);
      return json({ iceServers: iceList, turn: turnState });
    }

    if (p === '/v1/session' && req.method === 'POST') {
      for (let i = 0; i < 5; i++) {
        const code = newCode();
        const key = newKey();
        const r = await stub(env, code).fetch('https://do/init', { method: 'POST', body: JSON.stringify({ keyHash: await sha256(key) }) });
        if (r.status === 200) return json({ code, key, expires: Date.now() + SESSION_TTL_MS });
      }
      return json({ error: 'busy' }, 503);
    }

    const m = p.match(/^\/v1\/(agent|help)\/(\d{9})$/);
    if (m) {
      if (req.headers.get('upgrade') !== 'websocket') return json({ error: 'websocket expected' }, 426);
      const fwd = new URL(`https://do/${m[1]}`);
      if (m[1] === 'agent') {
        fwd.searchParams.set('keyHash', await sha256(url.searchParams.get('key') || ''));
        fwd.searchParams.set('persist', url.searchParams.get('persist') === '1' ? '1' : '0');
        fwd.searchParams.set('kind', url.searchParams.get('kind') === 'pc' ? 'pc' : '');
      } else {
        fwd.searchParams.set('hid', (url.searchParams.get('hid') || '').slice(0, 64));
        fwd.searchParams.set('name', (url.searchParams.get('name') || '').slice(0, 40));
        // permanent-access password: passed to the sharing computer once (it checks a PBKDF2 hash), never stored here
        if (url.searchParams.get('pw')) fwd.searchParams.set('pw', url.searchParams.get('pw').slice(0, 64));
      }
      fwd.searchParams.set('from', req.cf?.country || '');
      return stub(env, m[2]).fetch(new Request(fwd, req));
    }

    const t = tunnelPath(p);
    if (t) {
      if (!t.rest) return Response.redirect(`${url.origin}${p}/`, 302);
      const fwd = new URL('https://do/tunnel');
      fwd.searchParams.set('sid', t.sid);
      fwd.searchParams.set('p', t.rest + cleanQuery(url.search));
      return stub(env, t.code).fetch(new Request(fwd, req));
    }
    return json({ error: 'not found' }, 404);
  },
};

const RELEASES = 'https://github.com/Moh-F/Device-Agent/releases';
/** Newest pc-helper-v* release asset (cached for an hour, GitHub allows few anonymous calls per address). */
async function helperDownload() {
  const cache = caches.default, key = new Request('https://cache.local/pc-helper');
  const hit = await cache.match(key);
  if (hit) return await hit.text();
  let url = RELEASES;
  try {
    const r = await fetch('https://api.github.com/repos/Moh-F/Device-Agent/releases?per_page=30', { headers: { 'user-agent': 'device-agent-relay', accept: 'application/vnd.github+json' } });
    if (r.ok) {
      const rel = (await r.json()).find(x => /^pc-helper-v/.test(x.tag_name) && !x.draft);
      const a = rel && rel.assets.find(x => x.name.endsWith('.exe'));
      if (a) url = a.browser_download_url; else if (rel) url = rel.html_url;
    }
  } catch {}
  await cache.put(key, new Response(url, { headers: { 'cache-control': `max-age=${url === RELEASES ? 300 : 3600}` } }));
  return url;
}

/** STUN always; TURN (Cloudflare Realtime) only when the owner created a TURN key and stored it as two secrets. */
// TURN status for the e2e log: 'off' (no secrets), 'ok', or why it failed (never the key itself).
let turnState = 'off';
async function iceServers(env) {
  const list = [{ urls: ['stun:stun.cloudflare.com:3478', 'stun:stun.l.google.com:19302'] }];
  turnState = 'off';
  if (env.TURN_KEY_ID && env.TURN_KEY_API_TOKEN) {
    try {
      const r = await fetch(`https://rtc.live.cloudflare.com/v1/turn/keys/${env.TURN_KEY_ID}/credentials/generate-ice-servers`, {
        method: 'POST', headers: { authorization: `Bearer ${env.TURN_KEY_API_TOKEN}`, 'content-type': 'application/json' },
        body: JSON.stringify({ ttl: 6 * 3600 }),
      });
      if (r.ok) {
        const j = await r.json();
        const t = [].concat(j.iceServers || []).filter(x => x && x.username);
        list.push(...t);
        turnState = t.length ? 'ok' : 'empty answer';
      } else turnState = 'HTTP ' + r.status;
    } catch (e) { turnState = 'error ' + String(e && e.message || e).slice(0, 80); }
  }
  return list;
}

const stub = (env, code) => env.SESSIONS.get(env.SESSIONS.idFromName(code));

const page = (status, ar, en) => new Response(
  `<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Device Agent</title>` +
  `<body style="font:16px system-ui;background:#0b1020;color:#e6f1ff;display:grid;place-items:center;min-height:90vh;text-align:center">` +
  `<div><p dir="rtl">${ar}</p><p>${en}</p><p><a style="color:#22d3ee" href="/">↩</a></p></div>`,
  { status, headers: { 'content-type': 'text/html; charset=utf-8', ...SECURITY_HEADERS } });

/** One support session (one code). Uses the WebSocket hibernation API, so an idle session costs nothing. */
export class Session {
  constructor(state, env) {
    this.state = state;
    this.env = env;
    this.http = new Map(); // ch -> { writer, head } for tunnelled HTTP requests in flight (memory only)
    state.setWebSocketAutoResponse(new WebSocketRequestResponsePair('{"t":"ping"}', '{"t":"pong"}'));
  }

  async fetch(req) {
    const url = new URL(req.url);
    const s = this.state.storage;

    if (url.pathname === '/init') {
      if (await s.get('keyHash')) return new Response('taken', { status: 409 });
      const { keyHash } = await req.json();
      await s.put({ keyHash, created: Date.now(), sids: {} });
      await s.setAlarm(Date.now() + SESSION_TTL_MS);
      return new Response('ok');
    }

    const keyHash = await s.get('keyHash');
    if (!keyHash) {
      return url.pathname === '/tunnel'
        ? page(404, 'انتهت جلسة المساعدة هذه.', 'This help session has ended.')
        : new Response('unknown code', { status: 404 });
    }
    if (url.pathname === '/ice') {
      const b = await req.json().catch(() => ({}));
      return new Response(b.keyHash === keyHash ? 'ok' : 'no', { status: b.keyHash === keyHash ? 200 : 403 });
    }
    if (url.pathname === '/agent') return this.agentJoin(url, req, keyHash);
    if (url.pathname === '/help') return this.helperJoin(url);
    if (url.pathname === '/tunnel') return this.tunnel(url, req);
    return new Response('not found', { status: 404 });
  }

  // ------------------------------------------------------------------------------------------------ device side

  async agentJoin(url, req, keyHash) {
    if (url.searchParams.get('keyHash') !== keyHash) return new Response('forbidden', { status: 403 });
    const [client, server] = Object.values(new WebSocketPair());
    for (const old of this.state.getWebSockets('agent')) { try { old.close(4000, 'replaced'); } catch {} }
    this.closeTunnels(); // requests of the old connection can never be answered
    this.state.acceptWebSocket(server, ['agent']);
    server.serializeAttachment({ n: Date.now() });
    if (url.searchParams.get('kind') === 'pc') await this.state.storage.put('kind', 'pc');
    if (url.searchParams.get('persist') === '1') {
      await this.state.storage.put('persist', true);
      await this.state.storage.setAlarm(Date.now() + PERSIST_TTL_MS);
    }
    for (const h of this.helpers()) {
      const a = h.deserializeAttachment();
      server.send(JSON.stringify({ t: 'join', id: a.id, hid: a.hid, name: a.name, from: a.from }));
    }
    return new Response(null, { status: 101, webSocket: client });
  }

  /** The newest open device connection (an old one may still be closing). */
  agent() {
    let best = null, n = -1;
    for (const ws of this.state.getWebSockets('agent')) {
      if (ws.readyState !== 1) continue;
      const a = ws.deserializeAttachment() || {};
      if ((a.n || 0) > n) { n = a.n || 0; best = ws; }
    }
    return best;
  }
  helpers() { return this.state.getWebSockets('help'); }
  toAgent(o) { const a = this.agent(); if (a) { try { a.send(typeof o === 'string' || o instanceof Uint8Array ? o : JSON.stringify(o)); return true; } catch {} } return false; }

  async fromAgent(msg) {
    if (typeof msg !== 'string') {
      const f = untag(msg);
      if (!f) return;
      const h = this.http.get(f.id);
      if (h) { h.writer.write(f.body.slice()).catch(() => this.cancel(f.id)); return; }
      const ws = this.state.getWebSockets(`c${f.id}`)[0];
      if (ws) { try { ws.send(f.body); } catch {} }
      return;
    }
    let m;
    try { m = JSON.parse(msg); } catch { return; }
    switch (m.t) {
      case 'allow': {
        const h = this.helpers().find(x => x.deserializeAttachment().id === m.id);
        if (!h) break;
        const a = h.deserializeAttachment();
        const sid = newKey(); // 32 url-safe characters: the helper's private link
        const sids = (await this.state.storage.get('sids')) || {};
        sids[sid] = { hid: a.hid, name: a.name, at: Date.now() };
        await this.state.storage.put('sids', sids);
        try { h.send(JSON.stringify({ t: 'ok', sid })); h.close(1000, 'allowed'); } catch {}
        this.toAgent({ t: 'granted', id: a.id, sid, hid: a.hid, name: a.name });
        break;
      }
      case 'deny': {
        const h = this.helpers().find(x => x.deserializeAttachment().id === m.id);
        if (h) { try { h.send(JSON.stringify(m.why === 'pw' ? { t: 'denied', why: 'pw' } : { t: 'denied' })); h.close(4003, 'denied'); } catch {} }
        break;
      }
      case 'revoke': {
        const sids = (await this.state.storage.get('sids')) || {};
        delete sids[m.sid];
        await this.state.storage.put('sids', sids);
        for (const ws of this.state.getWebSockets('tun')) {
          if (ws.deserializeAttachment().sid === m.sid) { try { ws.close(4003, 'revoked'); } catch {} }
        }
        break;
      }
      case 'end':
        for (const ws of this.state.getWebSockets()) { if (!this.state.getTags(ws).includes('agent')) { try { ws.close(4001, 'ended'); } catch {} } }
        this.closeTunnels();
        await this.state.storage.deleteAll();
        await this.state.storage.deleteAlarm();
        break;
      case 'head': {
        const h = this.http.get(m.ch);
        if (h) h.head(m);
        break;
      }
      case 'fin': this.finish(m.ch); break;
      case 'wtext': {
        const ws = this.state.getWebSockets(`c${m.ch}`)[0];
        if (ws) { try { ws.send(String(m.d)); } catch {} }
        break;
      }
      case 'wclose': {
        const ws = this.state.getWebSockets(`c${m.ch}`)[0];
        if (ws) { try { ws.close(1000, 'closed'); } catch {} }
        break;
      }
    }
  }

  // ------------------------------------------------------------------------------------------------ helper lobby

  helperJoin(url) {
    if (this.helpers().length >= MAX_HELPERS) return new Response('full', { status: 429 });
    const [client, server] = Object.values(new WebSocketPair());
    const id = newChannel();
    const a = { id, hid: url.searchParams.get('hid') || '', name: url.searchParams.get('name') || '', from: url.searchParams.get('from') || '' };
    const pw = url.searchParams.get('pw') || '';
    this.state.acceptWebSocket(server, ['help']);
    server.serializeAttachment(a); // the password is not kept in the attachment
    server.send(JSON.stringify({ t: 'wait' }));
    if (!this.toAgent(pw ? { t: 'join', ...a, pw } : { t: 'join', ...a })) server.send(JSON.stringify({ t: 'offline' }));
    return new Response(null, { status: 101, webSocket: client });
  }

  // ------------------------------------------------------------------------------------------------ tunnel

  async tunnel(url, req) {
    const sid = url.searchParams.get('sid');
    const sids = (await this.state.storage.get('sids')) || {};
    if (!sids[sid]) return page(403, 'هذا الرابط لم يعد صالحاً. اطلب الوصول من جديد بالرمز.', 'This link is no longer valid. Ask for access again with the code.');
    if (!this.agent()) return page(503, 'الجهاز غير متصل الآن. حاول بعد قليل.', 'The device is not connected right now. Try again shortly.');
    const p = url.searchParams.get('p') || '/';
    const ch = newChannel();
    if (await this.state.storage.get('kind') === 'pc' && req.headers.get('upgrade') !== 'websocket') {
      // a shared computer has no control page: the worker serves the viewer, the sharing page answers on the WebSocket
      if (p.split('?')[0] !== '/') return page(404, 'غير موجود.', 'Not found.');
      return new Response(VIEWER_PAGE, { headers: { 'content-type': 'text/html; charset=utf-8', ...SECURITY_HEADERS } });
    }

    if (req.headers.get('upgrade') === 'websocket') {
      const [client, server] = Object.values(new WebSocketPair());
      this.state.acceptWebSocket(server, ['tun', `c${ch}`]);
      server.serializeAttachment({ ch, sid });
      this.toAgent({ t: 'wsopen', ch, sid, p });
      return new Response(null, { status: 101, webSocket: client });
    }

    const { readable, writable } = new TransformStream();
    const writer = writable.getWriter();
    const head = new Promise((resolve) => {
      this.http.set(ch, { writer, head: resolve });
      setTimeout(() => resolve(null), 30_000);
    });
    const len = Number(req.headers.get('content-length') || 0);
    this.toAgent({ t: 'http', ch, sid, m: req.method, p, ct: req.headers.get('content-type') || '', len });
    if (req.body) {
      const r = req.body.getReader();
      for (;;) {
        const { done, value } = await r.read();
        if (done) break;
        for (let i = 0; i < value.length; i += 256 * 1024) this.toAgent(tag(ch, value.subarray(i, i + 256 * 1024)));
      }
    }
    this.toAgent({ t: 'reqend', ch });
    const h = await head;
    if (!h) { this.cancel(ch); return page(504, 'الجهاز لم يرد في الوقت المحدد.', 'The device did not answer in time.'); }
    const headers = { 'content-type': h.ct || 'application/octet-stream', ...SECURITY_HEADERS };
    if (h.cd) headers['content-disposition'] = h.cd;
    return new Response(readable, { status: h.s || 502, headers });
  }

  finish(ch) {
    const h = this.http.get(ch);
    if (!h) return;
    this.http.delete(ch);
    h.writer.close().catch(() => {});
  }

  cancel(ch) {
    const h = this.http.get(ch);
    if (!h) return;
    this.http.delete(ch);
    h.writer.abort().catch(() => {});
    this.toAgent({ t: 'cancel', ch });
  }

  closeTunnels() {
    for (const [ch, h] of this.http) { h.head(null); h.writer.abort().catch(() => {}); this.http.delete(ch); }
    for (const ws of this.state.getWebSockets('tun')) { try { ws.close(1012, 'device reconnecting'); } catch {} }
  }

  // ------------------------------------------------------------------------------------------------ events

  async webSocketMessage(ws, msg) {
    const tags = this.state.getTags(ws);
    if (tags.includes('agent')) return this.fromAgent(msg);
    if (tags.includes('tun')) {
      const { ch } = ws.deserializeAttachment();
      if (typeof msg === 'string') this.toAgent({ t: 'wtext', ch, d: msg });
      else if (msg.byteLength <= MAX_FRAME) this.toAgent(tag(ch, msg));
    }
    // lobby helpers have nothing to say before they are allowed
  }

  async webSocketClose(ws) { this.gone(ws); }
  async webSocketError(ws) { this.gone(ws); }

  gone(ws) {
    const tags = this.state.getTags(ws);
    if (tags.includes('agent')) {
      const cur = this.agent();
      if (cur && cur !== ws) return; // replaced by a newer connection
      this.closeTunnels();
      for (const h of this.helpers()) { try { h.send(JSON.stringify({ t: 'offline' })); } catch {} }
      return;
    }
    const a = ws.deserializeAttachment() || {};
    if (tags.includes('tun')) this.toAgent({ t: 'wclose', ch: a.ch });
    else if (tags.includes('help')) this.toAgent({ t: 'left', id: a.id });
  }

  async alarm() {
    if (await this.state.storage.get('persist') && this.agent()) {
      await this.state.storage.setAlarm(Date.now() + PERSIST_TTL_MS); // still in use: keep the code
      return;
    }
    for (const ws of this.state.getWebSockets()) { try { ws.close(4001, 'expired'); } catch {} }
    await this.state.storage.deleteAll();
  }
}
