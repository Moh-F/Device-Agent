// Browser test of "share this computer": node test/pc.e2e.mjs http://localhost:8799   (needs Playwright + Chromium)
// Two browsers: the computer shares a (fake) screen, a helper asks with the code, the owner allows, the helper sees it
// directly (WebRTC) and through the relay (JPEG fallback), sends a chat message, then the owner ends access and stops.
import { createRequire } from 'node:module';
const { chromium } = createRequire(import.meta.url)('playwright');
const base = process.argv[2] || 'http://localhost:8799';
const ok = (c, m) => { if (!c) throw new Error('FAILED: ' + m); console.log('ok -', m); };
const lna = '--ip-address-space-overrides=' + new URL(base).host.replace('localhost', '127.0.0.1') + '=public'; // local run: behave like the public relay
const args = [...(/localhost|127\.0\.0\.1/.test(base) ? [lna] : []), '--use-fake-ui-for-media-stream', '--use-fake-device-for-media-stream', '--auto-select-desktop-capture-source=Entire screen', '--autoplay-policy=no-user-gesture-required'];
const { WebSocketServer } = createRequire(import.meta.url)('ws');
// fake Windows helper on 127.0.0.1:8767: accepts only the relay page's origin, records what it is told
const got = [];
let refused = 0;
const fake = new WebSocketServer({ host: '127.0.0.1', port: 8767, path: '/ctl',
  verifyClient: (i) => { const okc = i.origin === new URL(base).origin; if (!okc) refused++; return okc; } });
fake.on('connection', s => s.on('message', d => { const m = JSON.parse(d); got.push(m); if (m.t === 'hello') s.send(JSON.stringify({ t: 'ready', v: 'test' })); if (m.t === 'clipget') s.send(JSON.stringify({ t: 'clip', text: 'pc clipboard text' })); }));
const waitGot = (pred, what) => new Promise((res, rej) => { const t0 = Date.now(); const iv = setInterval(() => { const m = got.find(pred); if (m) { clearInterval(iv); res(m); } else if (Date.now() - t0 > 10000) { clearInterval(iv); rej(new Error('timeout: ' + what)); } }, 20); });
const browser = await chromium.launch({ args });
try {
  const pcCtx = await browser.newContext({ locale: 'en-US' });
  // Chrome asks the owner before a public page may reach 127.0.0.1 ("local network access"); the owner says yes here
  try { await pcCtx.grantPermissions(['local-network-access'], { origin: new URL(base).origin }); } catch (e) { console.log('(no local-network-access permission in this browser)'); }
  const pc = await pcCtx.newPage();
  pc.on('pageerror', e => console.log('pc page error:', e.message));
  await pc.goto(base + '/pc');
  await pc.fill('#pcName', 'Moh Laptop');
  await pc.click('#start');
  await pc.waitForFunction(() => /\d{3} \d{3} \d{3}/.test(document.getElementById('code').textContent), null, { timeout: 15000 });
  const code = (await pc.textContent('#code')).replace(/\D/g, '');
  ok(code.length === 9, 'computer got a support code');

  const hCtx = await browser.newContext({ locale: 'en-US', acceptDownloads: true });
  try { await hCtx.grantPermissions(['clipboard-read', 'clipboard-write'], { origin: new URL(base).origin }); await pcCtx.grantPermissions(['clipboard-read', 'clipboard-write'], { origin: new URL(base).origin }); } catch (e) {}
  const h = await hCtx.newPage();
  h.on('pageerror', e => console.log('viewer page error:', e.message));
  await h.goto(base + '/?code=' + code);
  await h.fill('#name', 'Tester');
  await h.click('#go');
  await pc.waitForSelector('[data-allow]', { timeout: 15000 });
  ok((await pc.textContent('#list')).includes('Tester'), 'owner is asked before anyone may watch');
  ok(h.url().endsWith('/?code=' + code), 'helper still waits on the code page');
  await pc.click('[data-allow]');
  await h.waitForURL(/\/s\/\d{9}\/[A-Za-z0-9_-]{32}\/$/, { timeout: 15000 });
  ok(true, 'helper opened the viewer');
  await h.waitForFunction(() => document.getElementById('v').videoWidth > 0, null, { timeout: 20000 });
  ok(true, 'helper sees the screen directly (WebRTC)');
  ok(await pc.isVisible('#bar'), 'red "screen shared" bar on the computer');
  await h.waitForFunction(() => document.getElementById('pcn').textContent === 'Moh Laptop', null, { timeout: 10000 });
  ok(true, 'viewer shows the computer\'s name');
  await pc.waitForFunction(() => /Chrome/.test(document.getElementById('list').textContent), null, { timeout: 10000 });
  ok(true, 'computer shows the helper\'s name and browser');
  await h.waitForFunction(() => /\d+×\d+ · \d+ fps/.test(document.getElementById('stats').textContent), null, { timeout: 15000 });
  ok(true, 'viewer shows resolution and fps: ' + await h.textContent('#stats'));
  const enc = await pc.evaluate(() => { const p = [...peers.values()][0]; const s = p.pc.getSenders().find(x => x.track && x.track.kind === 'video'); const e = s.getParameters(); return { bps: e.encodings[0].maxBitrate, fps: e.encodings[0].maxFramerate, deg: e.degradationPreference, hint: s.track.contentHint }; });
  ok(enc.bps >= 20e6 && enc.fps === 60 && enc.hint === 'detail', 'sender set to high bitrate, 60 fps, sharp: ' + JSON.stringify(enc));
  await h.click('#q');
  await pc.waitForFunction(() => { const p = [...peers.values()][0]; const s = p.pc.getSenders().find(x => x.track && x.track.kind === 'video'); return s.track.contentHint === 'motion'; }, null, { timeout: 5000 });
  ok(true, 'helper switched to smooth (motion) quality');
  await h.click('#q');
  ok(await h.evaluate(() => dc && dc.readyState === 'open'), 'direct data channel open for input');

  // ---- files both ways (300 KB, several chunks)
  const big = Buffer.alloc(300 * 1024, 7); big.write('HEAD', 0);
  await h.setInputFiles('#fileIn', { name: 'report.pdf', mimeType: 'application/pdf', buffer: big });
  await pc.waitForSelector('#inbox a[download="report.pdf"]', { timeout: 20000 });
  const gotSize = await pc.evaluate(async () => { const a = document.querySelector('#inbox a[download="report.pdf"]'); const b = await (await fetch(a.href)).arrayBuffer(); return [b.byteLength, new TextDecoder().decode(new Uint8Array(b).slice(0, 4))]; });
  ok(gotSize[0] === big.length && gotSize[1] === 'HEAD', 'helper → computer file arrives whole, owner saves it by hand');
  await pc.setInputFiles('#fileIn', { name: 'notes.txt', mimeType: 'text/plain', buffer: Buffer.from('from the computer') });
  await h.waitForSelector('#inbox a[download="notes.txt"]', { timeout: 20000 });
  const back = await h.evaluate(async () => (await (await fetch(document.querySelector('#inbox a[download="notes.txt"]').href)).text()));
  ok(back === 'from the computer', 'computer → helper file');

  // ---- clipboard without control: shown to the owner, sent back only when the owner presses Send
  await h.evaluate(() => sendClipText('copied on the phone'));
  await pc.waitForFunction(() => /copied on the phone/.test(document.getElementById('inbox').textContent), null, { timeout: 10000 });
  ok(true, 'helper clipboard text shown on the computer (no control yet)');
  await h.click('#clipFrom');
  await pc.waitForFunction(() => /asks for your clipboard/.test(document.getElementById('inbox').textContent), null, { timeout: 10000 });
  ok(true, 'clipboard request waits for the owner');

  // ---- another screen (owner chooses), the helper keeps watching
  const before = await pc.evaluate(() => stream.getVideoTracks()[0].id);
  await h.click('#scr');
  await pc.waitForFunction(() => /another screen/.test(document.getElementById('inbox').textContent), null, { timeout: 10000 });
  await pc.locator('#inbox .item', { hasText: 'another screen' }).locator('.cp').click();
  await pc.waitForFunction(b => stream.getVideoTracks()[0].id !== b, before, { timeout: 10000 });
  const sent = await pc.evaluate(() => { const p = [...peers.values()][0]; return p.pc.getSenders().find(x => x.track && x.track.kind === 'video').track.id === stream.getVideoTracks()[0].id; });
  ok(sent, 'switched screen without reconnecting the helper');

  // ---- recording: the computer sees it, the helper gets a video file
  await h.click('#rec');
  await pc.waitForFunction(() => /recording/.test(document.getElementById('barT').textContent), null, { timeout: 10000 });
  ok(true, 'computer shows that the helper is recording');
  await new Promise(r => setTimeout(r, 2500));
  const [dl] = await Promise.all([h.waitForEvent('download', { timeout: 15000 }), h.click('#rec')]);
  const fs = createRequire(import.meta.url)('node:fs');
  const dpath = await dl.path();
  ok(/^screen-Moh_Laptop-.*\.(webm|mp4)$/.test(dl.suggestedFilename()) && fs.statSync(dpath).size > 1000, 'recording downloaded: ' + dl.suggestedFilename() + ' ' + fs.statSync(dpath).size + ' bytes');
  ok((await pc.title()).startsWith('🔴'), 'tab title marks sharing');

  // ---- mouse and keyboard through the (fake) Windows helper
  await waitGot(m => m.t === 'hello', 'share page found the helper app');
  ok(true, 'share page connected to the helper app on 127.0.0.1');
  // pointing (view only): arrow + name go to the helper app, the mouse is not moved
  await h.click('#pt');
  const vb = await h.locator('#v').boundingBox();
  await h.mouse.move(vb.x + vb.width * 0.3, vb.y + vb.height * 0.3);
  await h.mouse.move(vb.x + vb.width * 0.31, vb.y + vb.height * 0.31);
  const pt = await waitGot(m => m.t === 'ptr' && !m.hide, 'pointer');
  ok(pt.name === 'Tester' && /^#[0-9A-F]{6}$/.test(pt.color) && pt.x > 0.2 && pt.x < 0.4, 'pointing sends position, name and colour: ' + JSON.stringify(pt));
  ok(await h.isVisible('#ptr') && (await h.textContent('#ptrName')) === 'Tester', 'viewer draws the named arrow');
  await h.click('#pt');
  await pc.waitForSelector('[data-ctl]', { timeout: 10000 });
  ok(!got.some(m => m.k), 'no input before the owner allows control');
  await pc.click('[data-ctl]');
  const co = await waitGot(m => m.t === 'ctl' && m.on && m.name === 'Tester', 'helper app told who controls');
  ok(co.color === pt.color, 'same colour for the controller as for the pointer');
  ok(got.some(m => m.t === 'screen' && m.w > 0), 'helper app told the screen size');
  await h.waitForSelector('#badge', { state: 'visible', timeout: 10000 });
  ok(true, 'viewer shows "You are in control"');
  const box = await h.locator('#v').boundingBox();
  await h.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
  await h.mouse.move(box.x + box.width / 2 + 5, box.y + box.height / 2 + 5);
  const mv = await waitGot(m => m.k === 'move', 'mouse move');
  ok(mv.x > 0.3 && mv.x < 0.7 && mv.y > 0.3 && mv.y < 0.7, 'mouse position is normalized to the shared screen');
  await h.mouse.down(); await h.mouse.up();
  await waitGot(m => m.k === 'up' && m.b === 0, 'click');
  await h.keyboard.press('KeyA');
  await waitGot(m => m.k === 'kd' && m.code === 'KeyA', 'key');
  ok(true, 'click and key reach the helper app');
  await h.evaluate(() => sendClipText('paste me'));
  await waitGot(m => m.t === 'clipset' && m.text === 'paste me', 'clipboard to the helper app');
  ok(true, 'in control: helper clipboard goes straight to the computer clipboard');
  await h.click('#clipFrom');
  await h.waitForFunction(() => /pc clipboard text/.test(document.getElementById('inbox').textContent), null, { timeout: 10000 });
  ok(true, 'in control: computer clipboard comes back to the helper');
  await pc.click('[data-ctl]');
  await waitGot(m => m.t === 'ctl' && m.on === false, 'control off');
  ok(got.some(m => m.k === 'release'), 'stopping control releases held keys');
  await h.waitForSelector('#badge', { state: 'hidden', timeout: 10000 });
  const n = got.length;
  await h.mouse.move(box.x + 10, box.y + 10);
  await new Promise(r => setTimeout(r, 500));
  ok(!got.slice(n).some(m => m.k === 'move'), 'no input after control was stopped');
  // a page from another origin may not talk to the helper app
  const other = await pcCtx.newPage();
  const http = createRequire(import.meta.url)('node:http');
  const site = http.createServer((q, r) => { r.setHeader('content-type', 'text/html'); r.end('<p>other site</p>'); }).listen(8768, '127.0.0.1');
  await other.goto('http://127.0.0.1:8768/');
  await other.evaluate(() => new Promise(r => { const s = new WebSocket('ws://127.0.0.1:8767/ctl'); s.onopen = () => r(); s.onerror = () => r(); s.onclose = () => r(); }));
  site.close();
  ok(refused >= 1, 'another web site is refused by the helper app');
  await other.close();

  await h.evaluate(() => fallback());
  await h.waitForFunction(() => document.getElementById('img').naturalWidth > 0, null, { timeout: 20000 });
  ok(true, 'helper sees the screen through the relay (JPEG fallback)');

  await h.fill('#ci', 'hello from helper');
  await h.click('#cf button');
  await pc.waitForFunction(() => document.getElementById('chat').textContent.includes('hello from helper'), null, { timeout: 10000 });
  ok(true, 'chat message reached the computer');

  // the viewer cannot inject input unless the owner allowed control
  const bad = await h.evaluate(() => (typeof ctl === 'boolean' ? ctl : null));
  ok(bad === false, 'no control without the owner');

  await pc.click('[data-rev]');
  await h.waitForFunction(() => document.getElementById('msg').textContent.length > 0 && /ended your access/.test(document.getElementById('msg').textContent), null, { timeout: 10000 });
  ok(true, 'owner ended the helper\'s access');
  ok(!(await pc.isVisible('#bar')), 'red bar gone');

  const again = await (await fetch(h.url())).text();
  ok(/no longer valid/.test(again), 'old viewer link no longer works');

  await pc.click('#stop');
  await pc.waitForSelector('#start', { state: 'visible' });
  await new Promise(r => setTimeout(r, 800));
  const ws = new WebSocket(base.replace(/^http/, 'ws') + '/v1/help/' + code);
  const res = await new Promise(r => { ws.onmessage = e => r(e.data); ws.onclose = () => r('closed'); ws.onerror = () => r('closed'); setTimeout(() => r('timeout'), 8000); });
  ok(res === 'closed', 'stop all sharing ended the code');
  console.log('all good');
} finally { await browser.close(); fake.close(); }
