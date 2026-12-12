// Permanent access (no one at the computer): node test/pc-unattended.e2e.mjs http://127.0.0.1:8799
// A fake PC Helper gives the share page the password hash; the page starts by itself, refuses a wrong password,
// lets the right one in with control, and hands received files to the helper app.
import { createRequire } from 'node:module';
import crypto from 'node:crypto';
const require = createRequire(import.meta.url);
const { chromium } = require('playwright');
const { WebSocketServer } = require('ws');
const base = process.argv[2] || 'http://127.0.0.1:8799';
const ok = (c, m) => { if (!c) throw new Error('FAILED: ' + m); console.log('ok -', m); };
const salt = crypto.randomBytes(16).toString('hex'), iter = 100000;
const hash = crypto.pbkdf2Sync('correct horse', Buffer.from(salt, 'hex'), iter, 32, 'sha256').toString('hex');
const got = [];
const fake = new WebSocketServer({ host: '127.0.0.1', port: 8767, path: '/ctl', verifyClient: i => i.origin === new URL(base).origin });
fake.on('connection', s => s.on('message', d => { const m = JSON.parse(d); got.push(m);
  if (m.t === 'hello') s.send(JSON.stringify({ t: 'ready', v: 'test', unattended: m.unattended ? { salt, hash, iter, control: true } : null })); }));
const waitGot = (pred, what) => new Promise((res, rej) => { const t0 = Date.now(); const iv = setInterval(() => { const m = got.find(pred); if (m) { clearInterval(iv); res(m); } else if (Date.now() - t0 > 15000) { clearInterval(iv); rej(new Error('timeout: ' + what)); } }, 20); });
const local = /localhost|127\.0\.0\.1/.test(base);
// the same switches PC Helper gives its hidden browser (fake-ui = no screen picker), plus a fake screen for the test
const pcBrowser = await chromium.launch({ args: ['--use-fake-ui-for-media-stream', '--use-fake-device-for-media-stream', '--auto-select-desktop-capture-source=Entire screen',
  '--autoplay-policy=no-user-gesture-required', '--disable-features=LocalNetworkAccessChecks,LocalNetworkAccessChecksWebSockets,LocalNetworkAccessPermissionPrompt',
  ...(local ? ['--ip-address-space-overrides=' + new URL(base).host + '=public'] : [])] });
const helperBrowser = await chromium.launch();
try {
  const s = await (await fetch(base + '/v1/session', { method: 'POST' })).json();
  const pc = await (await pcBrowser.newContext({ locale: 'en-US' })).newPage();
  pc.on('pageerror', e => console.log('pc page error:', e.message));
  await pc.goto(base + '/pc#u=' + s.code + '.' + s.key);
  await waitGot(m => m.t === 'hello' && m.unattended && m.code === s.code, 'page asked the helper app for its settings');
  await pc.waitForFunction(() => typeof stream !== 'undefined' && stream && ws && ws.readyState === 1, null, { timeout: 20000 });
  ok(true, 'share page started capturing and connected without anyone pressing a button');

  const hctx = await helperBrowser.newContext({ locale: 'en-US' });
  const h = await hctx.newPage();
  await h.goto(base + '/?code=' + s.code);
  await h.fill('#name', 'Moh away'); await h.fill('#pw', 'wrong one'); await h.click('#go');
  await h.waitForFunction(() => /Wrong password/.test(document.getElementById('st').textContent), null, { timeout: 15000 });
  ok(true, 'wrong password refused');
  await h.fill('#pw', 'correct horse'); await h.click('#go');
  await h.waitForURL(/\/s\/\d{9}\/[A-Za-z0-9_-]{32}\/$/, { timeout: 15000 });
  await h.waitForFunction(() => document.getElementById('v').videoWidth > 0, null, { timeout: 20000 });
  ok(true, 'right password: helper sees the screen');
  await waitGot(m => m.t === 'ctl' && m.on && m.name === 'Moh away', 'control given automatically');
  await h.waitForSelector('#badge', { state: 'visible', timeout: 10000 });
  ok(true, 'control is on without anyone at the computer');
  await h.setInputFiles('#fileIn', { name: 'remote.txt', mimeType: 'text/plain', buffer: Buffer.from('saved by the helper app') });
  await waitGot(m => m.t === 'filedone', 'file handed to the helper app');
  const start = got.find(m => m.t === 'filestart'), chunks = got.filter(m => m.t === 'filechunk' && m.id === start.id);
  ok(start.name === 'remote.txt' && Buffer.concat(chunks.map(c => Buffer.from(c.d, 'base64'))).toString() === 'saved by the helper app', 'received file goes to the helper app (Downloads)');
  // the hidden browser restarts (helper app relaunches it): the same code still works
  await pc.reload();
  await pc.waitForFunction(() => typeof stream !== 'undefined' && stream && ws && ws.readyState === 1, null, { timeout: 20000 });
  const h2 = await hctx.newPage();
  await h2.goto(base + '/?code=' + s.code); await h2.fill('#pw', 'correct horse'); await h2.click('#go');
  await h2.waitForURL(/\/s\//, { timeout: 15000 });
  ok(true, 'permanent code survives a restart of the hidden browser');
  console.log('all good');
} finally { await pcBrowser.close(); await helperBrowser.close(); fake.close(); }
