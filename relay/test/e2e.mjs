// End-to-end check against a running relay: node test/e2e.mjs http://localhost:8799
const base = process.argv[2] || 'http://localhost:8799';
const ws = base.replace(/^http/, 'ws');
const mk = u => { const s = new WebSocket(u); s.binaryType = 'arraybuffer'; s.q = []; s.addEventListener('message', e => s.q.push(e.data)); return s; };
const wait = (s, t) => new Promise((res, rej) => { const q = s.q; const tm = setTimeout(() => rej(new Error('timeout ' + t)), 5000); const iv = setInterval(() => { const i = q.findIndex(x => typeof x === 'string' ? x.includes(t) : t === 'bin'); if (i >= 0) { clearInterval(iv); clearTimeout(tm); res(q.splice(i, 1)[0]); } }, 20); });
const open = s => new Promise((r, j) => { s.onopen = r; s.onerror = j; });
const s = await (await fetch(base + '/v1/session', { method: 'POST' })).json();
const bad = mk(`${ws}/v1/agent/${s.code}?key=wrong`);
await new Promise(r => { bad.onerror = r; bad.onclose = r; });
console.log('wrong key refused');
const agent = mk(`${ws}/v1/agent/${s.code}?key=${s.key}`); await open(agent);
const helper = mk(`${ws}/v1/help/${s.code}`);
const hw = wait(helper, 'wait'); await open(helper); await hw;
const j = JSON.parse(await wait(agent, 'join')); console.log('agent sees join', j.id);
helper.send('before-consent');
await new Promise(r => setTimeout(r, 1500)); // let it reach the relay before the device answers (two separate connections)
const ok = wait(helper, '"ok"'); agent.send(JSON.stringify({ t: 'allow', id: j.id })); await ok; console.log('helper allowed');
helper.send('hello');
const f = JSON.parse(await wait(agent, '"from"')); if (f.d !== 'hello') throw new Error('got ' + f.d); console.log('helper -> agent ok (pre-consent dropped)');
agent.send(JSON.stringify({ t: 'to', id: 0, d: 'pong' })); await wait(helper, 'pong'); console.log('agent -> helper ok');
const b = new Uint8Array([0, 0, 0, 0, 7, 7]); agent.send(b); const got = new Uint8Array(await wait(helper, 'bin')); if (got.join() !== '7,7') throw new Error('bin ' + got.join()); console.log('binary ok');
agent.close(); console.log((await wait(helper, 'offline')) && 'helper told offline');
helper.close(); console.log('ALL OK'); process.exit(0);
