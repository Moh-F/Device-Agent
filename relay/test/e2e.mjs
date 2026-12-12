// End-to-end check against a running relay, with a fake device: node test/e2e.mjs http://localhost:8799
const base = process.argv[2] || 'http://localhost:8799';
const wsBase = base.replace(/^http/, 'ws');
const sleep = ms => new Promise(r => setTimeout(r, ms));
const mk = u => { const s = new WebSocket(u); s.binaryType = 'arraybuffer'; s.q = []; s.addEventListener('message', e => s.q.push(e.data)); return s; };
const wait = (s, pred, what) => new Promise((res, rej) => {
  const tm = setTimeout(() => { clearInterval(iv); rej(new Error('timeout: ' + what)); }, 15000);
  const iv = setInterval(() => { const i = s.q.findIndex(pred); if (i >= 0) { clearInterval(iv); clearTimeout(tm); res(s.q.splice(i, 1)[0]); } }, 10);
});
const isT = t => x => typeof x === 'string' && JSON.parse(x).t === t;
const open = s => new Promise((r, j) => { s.onopen = r; s.onerror = () => j(new Error('ws failed')); });
const ok = (c, m) => { if (!c) throw new Error('FAILED: ' + m); console.log('ok -', m); };
const tag = (ch, body) => { const u = new Uint8Array(body.length + 4); new DataView(u.buffer).setUint32(0, ch); u.set(body, 4); return u; };

const s = await (await fetch(base + '/v1/session', { method: 'POST' })).json();
ok(/^\d{9}$/.test(s.code), 'session code');
ok((await fetch(base + '/')).headers.get('content-type').includes('text/html'), 'helper page');
{ const ice = await (await fetch(base + '/v1/ice', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ code: s.code, key: s.key }) })).json();
  ok(Array.isArray(ice.iceServers) && ice.iceServers.length >= 1, 'ICE servers for the share page (TURN: ' + (ice.iceServers.some(x => [].concat(x.urls).some(u => /^turns?:/.test(u))) ? 'yes' : 'no (' + ice.turn + ')') + ')');
  ok((await fetch(base + '/v1/ice', { method: 'POST', body: JSON.stringify({ code: s.code, key: 'wrong' }) })).status === 403, 'ICE servers need the session key'); }

const bad = mk(`${wsBase}/v1/agent/${s.code}?key=wrong`);
await new Promise(r => { bad.onerror = r; bad.onclose = r; });
ok(true, 'wrong key refused');

// ---- fake device
const agent = mk(`${wsBase}/v1/agent/${s.code}?key=${s.key}`);
await open(agent);
const send = o => agent.send(typeof o === 'string' || o instanceof Uint8Array ? o : JSON.stringify(o));
const reqs = new Map();
agent.addEventListener('message', ({ data }) => {
  if (typeof data !== 'string') {
    const u = new Uint8Array(data); const ch = new DataView(data).getUint32(0);
    if (reqs.has(ch)) reqs.get(ch).len += u.length - 4;
    else send(tag(ch, u.subarray(4).map(x => x + 1))); // websocket: echo binary +1
    return;
  }
  const m = JSON.parse(data);
  if (m.t === 'join') send({ t: m.name === 'mallory' ? 'deny' : 'allow', id: m.id });
  if (m.t === 'http') reqs.set(m.ch, { ...m, len: 0 });
  if (m.t === 'reqend') {
    const r = reqs.get(m.ch); reqs.delete(m.ch);
    if (r.p.startsWith('/big')) {
      send({ t: 'head', ch: r.ch, s: 200, ct: 'application/octet-stream' });
      for (let i = 0; i < 8; i++) send(tag(r.ch, new Uint8Array(256 * 1024).fill(i)));
    } else {
      send({ t: 'head', ch: r.ch, s: 200, ct: 'application/json' });
      send(tag(r.ch, new TextEncoder().encode(JSON.stringify({ m: r.m, p: r.p, len: r.len, got: r.len }))));
    }
    send({ t: 'fin', ch: r.ch });
  }
  if (m.t === 'wsopen') send({ t: 'wtext', ch: m.ch, d: 'hello ' + m.p });
  if (m.t === 'wtext') send({ t: 'wtext', ch: m.ch, d: 'echo:' + m.d });
});

// ---- helper who is refused
const mal = mk(`${wsBase}/v1/help/${s.code}?hid=x&name=mallory`);
await wait(mal, isT('denied'), 'denied');
ok(true, 'device can refuse a helper');

// ---- helper who is allowed
const helper = mk(`${wsBase}/v1/help/${s.code}?hid=abc&name=moh`);
await wait(helper, isT('wait'), 'wait');
const sid = JSON.parse(await wait(helper, isT('ok'), 'ok')).sid;
ok(/^[A-Za-z0-9_-]{32}$/.test(sid), 'helper gets a private link after consent');
const granted = JSON.parse(await wait(agent, isT('granted'), 'granted'));
ok(granted.sid === sid && granted.name === 'moh', 'device learns who was let in');

const T = `${base}/s/${s.code}/${sid}`;
ok((await fetch(T, { redirect: 'manual' })).status === 302, 'link without slash redirects');
let r = await (await fetch(`${T}/api/info?token=secret&x=1`)).json();
ok(r.m === 'GET' && r.p === '/api/info?x=1', 'GET tunnelled, page token stripped');
r = await (await fetch(`${T}/api/install`, { method: 'POST', body: new Uint8Array(700 * 1024) })).json();
ok(r.m === 'POST' && r.len === 700 * 1024, 'large upload tunnelled (' + r.len + ' bytes)');
const big = new Uint8Array(await (await fetch(`${T}/big`)).arrayBuffer());
ok(big.length === 8 * 256 * 1024 && big[big.length - 1] === 7, 'large download streamed (' + big.length + ' bytes)');

const tw = mk(`${wsBase}/s/${s.code}/${sid}/ws?token=secret`);
await open(tw);
ok(await wait(tw, x => typeof x === 'string', 'hello') === 'hello /ws', 'live websocket opened on the device');
tw.send('{"key":"home"}');
ok(await wait(tw, x => typeof x === 'string', 'echo') === 'echo:{"key":"home"}', 'text both ways');
tw.send(new Uint8Array([1, 2, 3]));
ok([...new Uint8Array(await wait(tw, x => typeof x !== 'string', 'bin'))].join() === '2,3,4', 'binary both ways');
tw.close();
await wait(agent, isT('wclose'), 'wclose');
ok(true, 'device told when the viewer leaves');

ok((await fetch(`${base}/s/${s.code}/${'A'.repeat(32)}/`)).status === 403, 'unknown link refused');
send({ t: 'revoke', sid });
await sleep(500);
ok((await fetch(`${T}/`)).status === 403, 'revoked link refused');

agent.close();
await sleep(500);
const h2 = mk(`${wsBase}/v1/help/${s.code}?hid=z&name=late`);
await wait(h2, isT('offline'), 'offline');
ok(true, 'helper told when the device is offline');
h2.close();
console.log('ALL OK');
process.exit(0);
