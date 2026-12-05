// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
//
// Internet relay for Device Agent. A device that needs help (at home or anywhere else) connects OUT to this worker
// and gets a short support code. A helper enters the code, the device shows a consent question, and only after the
// person on the device allows it do messages flow. Nothing is stored except the session's own short-lived state.
//
//   POST /v1/session                 -> { code, key, expires }     (device asks for a code)
//   WS   /v1/agent/{code}?key=...     device side (only the holder of `key`)
//   WS   /v1/help/{code}              helper side (waits for consent)
//   GET  /health                      -> { ok: true }
//
// Frames, agent <-> worker (JSON text):
//   worker -> agent  {t:"join", id, from}          a helper wants in
//   agent  -> worker {t:"allow", id} | {t:"deny", id} | {t:"kick", id}
//   worker -> agent  {t:"from", id, d}             text from an allowed helper
//   agent  -> worker {t:"to", id, d}               text to one helper (id 0 = all allowed helpers)
//   worker -> agent  {t:"left", id}
// Binary: 4-byte big-endian helper id prefix in both directions (0 from the agent = all allowed helpers).
// Worker -> helper: {t:"wait"} | {t:"ok"} | {t:"denied"} | {t:"offline"}, then the agent's raw text/binary.

import { VERSION, SESSION_TTL_MS, MAX_HELPERS, newCode, newKey, sha256, tag, untag } from './lib.js';

const json = (o, status = 200) => new Response(JSON.stringify(o), {
  status, headers: { 'content-type': 'application/json', 'access-control-allow-origin': '*', 'cache-control': 'no-store' },
});

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    const p = url.pathname;
    if (req.method === 'OPTIONS') {
      return new Response(null, { headers: { 'access-control-allow-origin': '*', 'access-control-allow-methods': 'GET,POST', 'access-control-allow-headers': 'content-type' } });
    }
    if (p === '/health' || p === '/v1/health') return json({ ok: true, service: 'device-agent-relay', version: VERSION });

    if (p === '/v1/session' && req.method === 'POST') {
      for (let i = 0; i < 5; i++) {
        const code = newCode();
        const key = newKey();
        const stub = env.SESSIONS.get(env.SESSIONS.idFromName(code));
        const r = await stub.fetch('https://do/init', { method: 'POST', body: JSON.stringify({ keyHash: await sha256(key) }) });
        if (r.status === 200) return json({ code, key, expires: Date.now() + SESSION_TTL_MS });
      }
      return json({ error: 'busy' }, 503);
    }

    const m = p.match(/^\/v1\/(agent|help)\/(\d{9})$/);
    if (m) {
      if (req.headers.get('upgrade') !== 'websocket') return json({ error: 'websocket expected' }, 426);
      const stub = env.SESSIONS.get(env.SESSIONS.idFromName(m[2]));
      const fwd = new URL(`https://do/${m[1]}`);
      if (m[1] === 'agent') fwd.searchParams.set('keyHash', await sha256(url.searchParams.get('key') || ''));
      fwd.searchParams.set('from', req.cf?.country || '');
      return stub.fetch(new Request(fwd, req));
    }
    return json({ error: 'not found' }, 404);
  },
};

/** One support session (one code). Uses the WebSocket hibernation API, so an idle session costs nothing. */
export class Session {
  constructor(state, env) { this.state = state; this.env = env; }

  async fetch(req) {
    const url = new URL(req.url);
    const s = this.state.storage;

    if (url.pathname === '/init') {
      if (await s.get('keyHash')) return new Response('taken', { status: 409 });
      const { keyHash } = await req.json();
      await s.put({ keyHash, created: Date.now(), next: 1 });
      await s.setAlarm(Date.now() + SESSION_TTL_MS);
      return new Response('ok');
    }

    const keyHash = await s.get('keyHash');
    if (!keyHash) return new Response('unknown code', { status: 404 });
    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);

    if (url.pathname === '/agent') {
      if (url.searchParams.get('keyHash') !== keyHash) return new Response('forbidden', { status: 403 });
      for (const old of this.state.getWebSockets('agent')) { try { old.close(4000, 'replaced'); } catch {} }
      this.state.acceptWebSocket(server, ['agent']);
      // Tell the device who is already waiting.
      for (const h of this.helpers()) {
        const a = h.deserializeAttachment();
        if (!a.ok) server.send(JSON.stringify({ t: 'join', id: a.id, from: a.from }));
      }
      return new Response(null, { status: 101, webSocket: client });
    }

    if (url.pathname === '/help') {
      if (this.helpers().length >= MAX_HELPERS) return new Response('full', { status: 429 });
      const id = (await s.get('next')) || 1;
      await s.put('next', id + 1);
      this.state.acceptWebSocket(server, ['help', `h${id}`]);
      const from = url.searchParams.get('from') || '';
      server.serializeAttachment({ id, ok: false, from });
      server.send(JSON.stringify({ t: 'wait' }));
      const agent = this.agent();
      if (agent) agent.send(JSON.stringify({ t: 'join', id, from }));
      else server.send(JSON.stringify({ t: 'offline' }));
      return new Response(null, { status: 101, webSocket: client });
    }
    return new Response('not found', { status: 404 });
  }

  agent() { return this.state.getWebSockets('agent')[0] || null; }
  helpers() { return this.state.getWebSockets('help'); }
  helper(id) { return this.state.getWebSockets(`h${id}`)[0] || null; }
  allowed() { return this.helpers().filter(h => h.deserializeAttachment().ok); }

  async webSocketMessage(ws, msg) {
    const isAgent = this.state.getTags(ws).includes('agent');
    if (isAgent) return this.fromAgent(msg);
    const a = ws.deserializeAttachment();
    if (!a.ok) return; // nothing passes before the device allowed it
    const agent = this.agent();
    if (!agent) return;
    if (typeof msg === 'string') agent.send(JSON.stringify({ t: 'from', id: a.id, d: msg }));
    else agent.send(tag(a.id, msg));
  }

  fromAgent(msg) {
    if (typeof msg !== 'string') {
      const f = untag(msg);
      if (!f) return;
      const targets = f.id === 0 ? this.allowed() : [this.helper(f.id)].filter(h => h && h.deserializeAttachment().ok);
      for (const h of targets) { try { h.send(f.body); } catch {} }
      return;
    }
    let m;
    try { m = JSON.parse(msg); } catch { return; }
    const h = m.id ? this.helper(m.id) : null;
    switch (m.t) {
      case 'allow':
        if (h) { h.serializeAttachment({ ...h.deserializeAttachment(), ok: true }); h.send(JSON.stringify({ t: 'ok' })); }
        break;
      case 'deny':
      case 'kick':
        if (h) { try { h.send(JSON.stringify({ t: 'denied' })); h.close(4003, 'denied'); } catch {} }
        break;
      case 'to': {
        const targets = m.id === 0 ? this.allowed() : [h].filter(x => x && x.deserializeAttachment().ok);
        for (const x of targets) { try { x.send(typeof m.d === 'string' ? m.d : JSON.stringify(m.d)); } catch {} }
        break;
      }
      case 'end':
        for (const x of this.helpers()) { try { x.close(4001, 'ended'); } catch {} }
        this.state.storage.deleteAll();
        break;
    }
  }

  async webSocketClose(ws) { this.gone(ws); }
  async webSocketError(ws) { this.gone(ws); }

  gone(ws) {
    if (this.state.getTags(ws).includes('agent')) {
      for (const h of this.helpers()) { try { h.send(JSON.stringify({ t: 'offline' })); } catch {} }
      return;
    }
    const a = ws.deserializeAttachment();
    const agent = this.agent();
    if (agent && a) { try { agent.send(JSON.stringify({ t: 'left', id: a.id })); } catch {} }
  }

  async alarm() {
    for (const ws of this.state.getWebSockets()) { try { ws.close(4001, 'expired'); } catch {} }
    await this.state.storage.deleteAll();
  }
}
