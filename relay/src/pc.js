// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
// "Share this computer": a browser page that shares the screen (getDisplayMedia) with a helper through the relay.
// The page itself plays the agent: it gets a 9-digit code, asks its owner before anyone may watch, and sends the picture
// peer to peer (WebRTC). When no direct path exists, it falls back to JPEG frames through the relay WebSocket.
// Optional: the Windows helper (127.0.0.1) lets an allowed helper use the mouse and keyboard, see `ctl` below.

export const PC_PAGE = `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Device Agent · Share screen</title>
<style>
:root{--bg:#0b1020;--card:#121a33;--fg:#e6f1ff;--mut:#8aa0c8;--acc:#22d3ee;--bad:#f87171;--ok:#34d399;--warn:#fbbf24}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--fg);font:16px/1.5 system-ui,-apple-system,"Segoe UI",Tahoma,sans-serif;min-height:100vh;padding:16px}
main{max-width:560px;margin:24px auto;background:var(--card);border-radius:18px;padding:26px 22px;box-shadow:0 10px 40px #0007}
h1{margin:0 0 4px;font-size:22px}p{color:var(--mut);margin:0 0 14px}
button{padding:12px 16px;border:0;border-radius:12px;background:var(--acc);color:#04202a;font-weight:700;font-size:16px;cursor:pointer}
button.sec{background:#24305a;color:var(--fg)}button.bad{background:var(--bad);color:#2a0606}button:disabled{opacity:.5;cursor:default}
button:focus-visible,input:focus-visible{outline:3px solid var(--warn);outline-offset:2px}
.big{width:100%;font-size:18px;padding:15px}
#codeBox{display:none;text-align:center;margin:10px 0 6px}
#code{font-size:40px;letter-spacing:6px;direction:ltr;font-variant-numeric:tabular-nums;font-weight:800}
.row{display:flex;gap:8px;flex-wrap:wrap;justify-content:center;margin:8px 0}
#bar{display:none;position:sticky;top:0;z-index:5;background:#7f1d1d;color:#fff;border-radius:12px;padding:10px 14px;margin:-6px auto 12px;max-width:560px;font-weight:700}
#bar .dot{display:inline-block;width:10px;height:10px;border-radius:50%;background:#f87171;margin-inline-end:8px;animation:b 1s infinite}
@keyframes b{50%{opacity:.2}}
.item{background:#0b1328;border:1px solid #2a3866;border-radius:12px;padding:12px;margin:10px 0}
.item b{color:var(--fg)}.item .row{justify-content:flex-start}
.ask{border-color:var(--warn)}
#chat{max-height:180px;overflow:auto;font-size:14px}#chat div{padding:4px 0;border-bottom:1px solid #1d2850}
#st{min-height:24px;text-align:center;margin-top:10px}.err{color:var(--bad)}.okc{color:var(--ok)}
small{color:var(--mut)}a{color:var(--acc)}
#ctlBox{display:none}
</style></head><body>
<div id="bar"><span class="dot"></span><span id="barT"></span></div>
<main>
<h1 data-t="title"></h1><p data-t="intro"></p>
<label style="display:block;margin:0 0 12px"><small data-t="pcName"></small><input id="pcName" maxlength="32" style="width:100%;padding:10px 12px;border-radius:10px;border:1px solid #2a3866;background:#0b1328;color:var(--fg);font-size:16px;margin-top:4px"></label>
<button id="start" class="big" data-t="start"></button>
<div id="codeBox"><small data-t="yourCode"></small><div id="code"></div>
<div class="row"><button id="copy" class="sec" data-t="copyLink"></button><button id="stop" class="bad" data-t="stop"></button></div>
<small data-t="tell"></small></div>
<div id="list"></div>
<div id="ctlBox" class="item"><b data-t="ctlTitle"></b><div id="ctlSt"></div></div>
<div id="chatBox" class="item" style="display:none"><b data-t="msgs"></b><div id="chat"></div></div>
<div id="st" aria-live="polite"></div>
<p style="margin-top:18px"><small data-t="privacy"></small></p>
</main><script>
const L=(navigator.language||'en').slice(0,2),lang=['ar','de'].includes(L)?L:'en';
if(lang==='ar'){document.documentElement.dir='rtl';document.documentElement.lang='ar'}else document.documentElement.lang=lang;
const I={title:['مشاركة شاشة هذا الكمبيوتر','Share this computer\\'s screen','Bildschirm dieses Computers teilen'],
intro:['يرى المساعد شاشتك فقط بعد موافقتك. يمكنك الإيقاف في أي لحظة.','A helper sees your screen only after you allow it. You can stop at any moment.','Ein Helfer sieht deinen Bildschirm erst nach deiner Zustimmung. Du kannst jederzeit beenden.'],
pcName:['اسم هذا الكمبيوتر (يراه المساعد)','This computer\\'s name (the helper sees it)','Name dieses Computers (sieht der Helfer)'],
pointing:['يؤشّر','is pointing','zeigt'],
start:['بدء المشاركة','Start sharing','Freigabe starten'],yourCode:['رمز الدعم','Support code','Support-Code'],
copyLink:['نسخ الرابط','Copy link','Link kopieren'],copied:['تم النسخ','Copied','Kopiert'],stop:['⛔ إيقاف كل المشاركة','⛔ Stop all sharing','⛔ Alle Freigaben beenden'],
tell:['أعطِ هذا الرمز للمساعد. يدخله في الصفحة الرئيسية لخادم الوصل.','Give this code to your helper. They enter it on the relay home page.','Gib diesen Code deinem Helfer. Er gibt ihn auf der Startseite des Relays ein.'],
wants:['يطلب رؤية شاشتك','wants to see your screen','möchte deinen Bildschirm sehen'],allow:['السماح','Allow','Erlauben'],deny:['رفض','Decline','Ablehnen'],
watching:['يشاهد الآن','is watching','schaut zu'],allowed:['مسموح له (لم يفتح بعد)','allowed (not watching yet)','erlaubt (schaut noch nicht)'],
revoke:['إنهاء وصوله','End access','Zugriff beenden'],shared:['الشاشة مشاركة مع:','Screen shared with:','Bildschirm geteilt mit:'],
waitHelper:['بانتظار المساعد…','Waiting for the helper…','Warte auf den Helfer…'],stopped:['توقفت المشاركة.','Sharing stopped.','Freigabe beendet.'],
noApi:['هذا المتصفح لا يدعم مشاركة الشاشة. استخدم Chrome أو Edge أو Firefox على كمبيوتر.','This browser cannot share the screen. Use Chrome, Edge or Firefox on a computer.','Dieser Browser kann den Bildschirm nicht teilen. Nutze Chrome, Edge oder Firefox am Computer.'],
cancelled:['لم تُختر شاشة.','No screen was chosen.','Kein Bildschirm gewählt.'],netErr:['تعذّر الاتصال بخادم الوصل.','Could not reach the relay.','Relay nicht erreichbar.'],
lost:['انقطع الاتصال بخادم الوصل، جارٍ إعادة الاتصال…','Lost the relay, reconnecting…','Verbindung zum Relay verloren, verbinde neu…'],
msgs:['رسائل من المساعد','Messages from the helper','Nachrichten vom Helfer'],anon:['مساعد','Helper','Helfer'],
viaP2P:['مباشر','direct','direkt'],viaRelay:['عبر الخادم','via relay','über Relay'],
ctlTitle:['التحكم بالماوس والكيبورد (برنامج Windows)','Mouse and keyboard control (Windows helper)','Maus- und Tastatursteuerung (Windows-Helfer)'],
ctlOn:['البرنامج متصل: من تسمح له بالتحكم يستطيع تحريك الماوس والكتابة.','Helper app connected: anyone you allow to control can move the mouse and type.','Helfer-App verbunden: wem du Steuerung erlaubst, kann Maus und Tastatur nutzen.'],
ctlOff:['البرنامج غير مشغّل. المساعد يرى فقط. لتسمح بالتحكم شغّل «Device Agent PC Helper»، وإذا سأل المتصفح عن «الوصول إلى الأجهزة على الشبكة المحلية» فاختر «سماح» (البرنامج على هذا الكمبيوتر نفسه).','The helper app is not running. The helper can only watch. To allow control, run "Device Agent PC Helper", and if the browser asks about access to local network devices, choose Allow (the helper runs on this computer).','Die Helfer-App läuft nicht. Der Helfer kann nur zusehen. Für Steuerung „Device Agent PC Helper“ starten und die Browser-Frage nach Zugriff auf lokale Netzwerkgeräte mit „Zulassen“ beantworten (der Helfer läuft auf diesem Computer).'],
ctlWhole:['البرنامج متصل، لكن التحكم يحتاج مشاركة الشاشة كاملة (لا نافذة أو تبويب). أوقف وابدأ من جديد واختر «الشاشة بأكملها».','Helper app connected, but control needs the entire screen shared (not a window or tab). Stop, start again and choose "Entire screen".','Helfer-App verbunden, aber Steuerung braucht den ganzen Bildschirm (kein Fenster/Tab). Beenden, neu starten und „Gesamter Bildschirm“ wählen.'],
download:['تنزيل البرنامج (Windows)','Download the helper (Windows)','Helfer herunterladen (Windows)'],
giveCtl:['السماح بالتحكم','Allow control','Steuerung erlauben'],takeCtl:['إيقاف التحكم','Stop control','Steuerung beenden'],controlling:['يتحكم الآن','is controlling','steuert gerade'],
leave:['المشاركة ما زالت تعمل. هل تريد الخروج وإيقافها؟','Sharing is still running. Leave and stop it?','Freigabe läuft noch. Verlassen und beenden?'],
privacy:['الصورة تمر مباشرة ومشفّرة بين المتصفحين متى أمكن. لا شيء يُحفظ على الخادم. المتصفح نفسه يعرض شريط «تتم مشاركة الشاشة» وزر إيقاف.','The picture goes directly and encrypted between the browsers whenever possible. Nothing is stored on the server. The browser itself shows a "sharing" bar with a stop button.','Das Bild geht wenn möglich direkt und verschlüsselt zwischen den Browsern. Auf dem Server wird nichts gespeichert. Der Browser zeigt selbst eine Freigabe-Leiste mit Stopp-Taste.']};
const t=k=>I[k][{ar:0,en:1,de:2}[lang]];
document.querySelectorAll('[data-t]').forEach(e=>e.textContent=t(e.dataset.t));
const pcName=()=>(document.getElementById('pcName').value||'').trim().slice(0,32)||uaName();
document.getElementById('pcName').value=(()=>{try{return localStorage.getItem('pc_name')||''}catch(e){return ''}})();document.getElementById('pcName').placeholder=uaName();
document.getElementById('pcName').onchange=()=>{try{localStorage.setItem('pc_name',document.getElementById('pcName').value.trim().slice(0,32))}catch(e){}for(const ch of peers.keys())toViewer(ch,{t:'pcname',name:pcName()})};
function uaName(){const u=navigator.userAgent;
 const b=/Edg\\//.test(u)?'Edge':/OPR\\//.test(u)?'Opera':/SamsungBrowser/.test(u)?'Samsung':/Firefox\\//.test(u)?'Firefox':/Chrome\\//.test(u)?'Chrome':/Safari\\//.test(u)?'Safari':'Browser';
 const o=/Windows/.test(u)?'Windows':/Android/.test(u)?'Android':/iPhone|iPad/.test(u)?'iOS':/Mac OS/.test(u)?'Mac':/CrOS/.test(u)?'ChromeOS':/Linux/.test(u)?'Linux':'';return o?b+' · '+o:b}
const PCOL=['#22D3EE','#F472B6','#FBBF24','#34D399','#A78BFA','#FB923C'];   // same list as panel.html and Pointer.kt
function hashJ(s){let h=0;for(let i=0;i<s.length;i++)h=(h*31+s.charCodeAt(i))|0;return h&0x7fffffff}
const colorOf=n=>PCOL[hashJ(n)%PCOL.length];
// picture quality: "sharp" keeps full resolution (text, apps), "smooth" keeps 60 fps (video, games); the helper chooses
const QUALITY={sharp:{hint:'detail',deg:'maintain-resolution',bps:25e6},smooth:{hint:'motion',deg:'maintain-framerate',bps:25e6}};
const $=id=>document.getElementById(id),esc=s=>String(s).replace(/[&<>"']/g,c=>'&#'+c.charCodeAt(0)+';');
const st=(k,c)=>{$('st').className=c||'';$('st').textContent=k?t(k):''};
const wsOrigin=(location.protocol==='https:'?'wss://':'ws://')+location.host;
let stream=null,sess=null,ws=null,ice=[{urls:['stun:stun.cloudflare.com:3478']}],stopping=false,retries=0,pingT=0;
const asks=new Map();   // join id -> {name, from}
const helpers=new Map();// sid -> {name, ctl:false}
const peers=new Map();  // ch -> {sid, pc, jpeg:false, timer}
function sendWs(o){if(ws&&ws.readyState===1)ws.send(typeof o==='string'||o instanceof Uint8Array?o:JSON.stringify(o))}
function toViewer(ch,o){sendWs({t:'wtext',ch,d:JSON.stringify(o)})}
function notify(text){try{if(window.Notification&&Notification.permission==='granted'&&document.hidden)new Notification('Device Agent',{body:text})}catch(e){}}

$('start').onclick=async()=>{
 if(!navigator.mediaDevices||!navigator.mediaDevices.getDisplayMedia){st('noApi','err');return}
 try{stream=await navigator.mediaDevices.getDisplayMedia({video:{width:{ideal:3840},height:{ideal:2160},frameRate:{ideal:60,max:60},cursor:'always'},audio:{echoCancellation:false,noiseSuppression:false,autoGainControl:false},
  selfBrowserSurface:'exclude',surfaceSwitching:'include',systemAudio:'include',monitorTypeSurfaces:'include'});
  stream.getVideoTracks()[0].contentHint='detail'}
 catch(e){st('cancelled','err');return}
 try{if(window.Notification&&Notification.permission==='default')Notification.requestPermission()}catch(e){}
 stream.getVideoTracks()[0].addEventListener('ended',()=>stopAll());
 try{sess=await (await fetch('/v1/session',{method:'POST'})).json();if(!sess.code)throw 0}catch(e){st('netErr','err');stopTracks();return}
 try{const r=await (await fetch('/v1/ice',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({code:sess.code,key:sess.key})})).json();if(r.iceServers)ice=r.iceServers}catch(e){}
 $('start').style.display='none';$('codeBox').style.display='block';
 $('code').textContent=sess.code.replace(/(\\d{3})(?=\\d)/g,'$1 ');
 stopping=false;connect();st('waitHelper');ctlConnect();render();
};
$('copy').onclick=async()=>{const u=location.origin+'/?code='+sess.code;try{await navigator.clipboard.writeText(u);st('copied','okc')}catch(e){prompt('',u)}};
$('stop').onclick=()=>stopAll();
window.addEventListener('beforeunload',e=>{if(sess&&!stopping){e.preventDefault();e.returnValue=t('leave');return t('leave')}});
window.addEventListener('pagehide',()=>{if(sess)stopAll()});

function connect(){
 ws=new WebSocket(wsOrigin+'/v1/agent/'+sess.code+'?kind=pc&key='+encodeURIComponent(sess.key));ws.binaryType='arraybuffer';
 ws.onopen=()=>{retries=0;clearInterval(pingT);pingT=setInterval(()=>sendWs('{"t":"ping"}'),25000)};
 ws.onmessage=ev=>{if(typeof ev.data!=='string')return;let m;try{m=JSON.parse(ev.data)}catch(e){return}onMsg(m)};
 ws.onclose=ev=>{clearInterval(pingT);for(const ch of [...peers.keys()])closePeer(ch);
  if(stopping||!sess)return;
  if(ev.code===4000||ev.code===4001||retries>=5){stopAll();return}
  retries++;st('lost','err');setTimeout(()=>{if(!stopping&&sess)connect()},1500*retries)};
}
function onMsg(m){
 switch(m.t){
  case 'join':asks.set(m.id,{name:m.name||t('anon'),from:m.from||''});notify(m.name+' '+t('wants'));render();break;
  case 'left':asks.delete(m.id);render();break;
  case 'granted':helpers.set(m.sid,{name:m.name||t('anon'),ctl:false,dev:''});render();break;
  case 'wsopen':openPeer(m.ch,m.sid);break;
  case 'wtext':{let d;try{d=JSON.parse(m.d)}catch(e){return}fromViewer(m.ch,d);break}
  case 'wclose':closePeer(m.ch);render();break;
 }
}
function openPeer(ch,sid){
 if(!helpers.has(sid)||!stream){sendWs({t:'wclose',ch});return}
 const pc=new RTCPeerConnection({iceServers:ice});
 const p={sid,pc,jpeg:false,timer:0,mode:'',q:'sharp'};peers.set(ch,p);
 for(const tr of stream.getTracks())pc.addTrack(tr,stream);
 preferCodecs(pc);
 // low latency input: a direct data channel (messages are the same as over the relay WebSocket)
 const dc=pc.createDataChannel('in',{ordered:true});dc.onmessage=e=>{let d;try{d=JSON.parse(e.data)}catch(_){return}fromViewer(ch,d)};p.dc=dc;
 pc.onicecandidate=e=>{if(e.candidate)toViewer(ch,{t:'ice',c:e.candidate})};
 pc.onconnectionstatechange=()=>{if(pc.connectionState==='connected'){p.mode='p2p';applyQuality(p);render()}
  if(pc.connectionState==='failed')startJpeg(ch)};
 toViewer(ch,{t:'hello',ice,name:helpers.get(sid).name,pc:pcName(),color:colorOf(helpers.get(sid).name),ctl:helpers.get(sid).ctl&&ctlOk});
 pc.createOffer().then(o=>pc.setLocalDescription(o)).then(()=>toViewer(ch,{t:'offer',sdp:pc.localDescription})).catch(()=>startJpeg(ch));
 render();
}
function preferCodecs(pc){try{const caps=RTCRtpReceiver.getCapabilities('video');if(!caps)return;
 const rank=c=>/AV1/i.test(c.mimeType)?3:/VP9/i.test(c.mimeType)?0:/H264/i.test(c.mimeType)?1:/VP8/i.test(c.mimeType)?2:4;   // VP9: sharp text at low bitrate
 const list=caps.codecs.slice().sort((a,b)=>rank(a)-rank(b));
 for(const tc of pc.getTransceivers())if(tc.sender.track&&tc.sender.track.kind==='video'&&tc.setCodecPreferences)tc.setCodecPreferences(list)}catch(e){}}
function applyQuality(p){const q=QUALITY[p.q]||QUALITY.sharp;
 for(const s of p.pc.getSenders()){if(!s.track||s.track.kind!=='video')continue;
  try{s.track.contentHint=q.hint}catch(e){}
  const prm=s.getParameters();if(!prm.encodings||!prm.encodings.length)prm.encodings=[{}];
  prm.encodings[0].maxBitrate=q.bps;prm.encodings[0].maxFramerate=60;prm.encodings[0].scaleResolutionDownBy=1;prm.encodings[0].priority='high';prm.encodings[0].networkPriority='high';
  prm.degradationPreference=q.deg;s.setParameters(prm).catch(()=>{})}}
function fromViewer(ch,d){
 const p=peers.get(ch);if(!p)return;
 if(d.t==='who'){const h=helpers.get(p.sid);if(h){h.dev=String(d.dev||'').slice(0,40);render()}return}
 if(d.t==='quality'&&QUALITY[d.q]){p.q=d.q;applyQuality(p);return}
 if(d.t==='ptr'){const h=helpers.get(p.sid);if(h)ctlSend({t:'ptr',x:+d.x,y:+d.y,hide:!!d.hide,name:h.name,color:colorOf(h.name)});return}
 if(d.t==='answer')p.pc.setRemoteDescription(d.sdp).catch(()=>{});
 else if(d.t==='ice'&&d.c)p.pc.addIceCandidate(d.c).catch(()=>{});
 else if(d.t==='fallback')startJpeg(ch);
 else if(d.t==='chat'&&d.text){const h=helpers.get(p.sid);const n=h?h.name:t('anon');
  $('chatBox').style.display='block';const div=document.createElement('div');div.innerHTML='<b>'+esc(n)+':</b> '+esc(String(d.text).slice(0,500));$('chat').appendChild(div);$('chat').scrollTop=1e9;notify(n+': '+d.text)}
 else if(d.t==='in'){const h=helpers.get(p.sid);if(h&&h.ctl)ctlSend(d.e)}
}
// ---------------------------------------------------------------- JPEG fallback (no direct path, no TURN)
let vid=null,cv=null;
function startJpeg(ch){
 const p=peers.get(ch);if(!p||p.jpeg)return;p.jpeg=true;p.mode='relay';
 try{p.pc.close()}catch(e){}
 if(!vid){vid=document.createElement('video');vid.muted=true;vid.playsInline=true;vid.srcObject=stream;vid.play().catch(()=>{});cv=document.createElement('canvas')}
 toViewer(ch,{t:'jpeg'});
 const tick=()=>{if(!peers.has(ch)||!stream)return;
  if(ws&&ws.bufferedAmount<512*1024&&vid.videoWidth){
   const s=Math.min(1,1600/vid.videoWidth);cv.width=Math.round(vid.videoWidth*s);cv.height=Math.round(vid.videoHeight*s);
   cv.getContext('2d').drawImage(vid,0,0,cv.width,cv.height);
   cv.toBlob(b=>{if(!b||!peers.has(ch))return;b.arrayBuffer().then(a=>{const u=new Uint8Array(a.byteLength+4);new DataView(u.buffer).setUint32(0,ch);u.set(new Uint8Array(a),4);sendWs(u)})},'image/jpeg',0.7)}
  p.timer=setTimeout(tick,200)};
 tick();render();
}
function closePeer(ch){const p=peers.get(ch);if(!p)return;const h=helpers.get(p.sid);if(h&&h.ctl&&![...peers.values()].some(x=>x!==p&&x.sid===p.sid)){h.ctl=false;ctlSend({k:'release'});ctlState()}clearTimeout(p.timer);try{p.pc.close()}catch(e){}peers.delete(ch)}
function revoke(sid){if(helpers.get(sid)&&helpers.get(sid).ctl)setCtl(sid,false);sendWs({t:'revoke',sid});helpers.delete(sid);for(const [ch,p] of [...peers])if(p.sid===sid)closePeer(ch);render()}
function setCtl(sid,on){const h=helpers.get(sid);if(!h)return;if(on)for(const [o,x] of helpers)if(o!==sid&&x.ctl)setCtl(o,false);h.ctl=on&&ctlOk&&surface()==='monitor';if(h.ctl)ctlScreen();for(const [ch,p] of peers)if(p.sid===sid)toViewer(ch,{t:'ctl',on:h.ctl});if(!h.ctl)ctlSend({k:'release'});ctlState();render()}
function stopTracks(){if(stream){for(const tr of stream.getTracks())tr.stop()}stream=null}
function stopAll(){
 if(stopping)return;stopping=true;
 for(const ch of [...peers.keys()])closePeer(ch);
 sendWs({t:'end'});setTimeout(()=>{try{ws&&ws.close(1000)}catch(e){}},300);
 stopTracks();ctlSend({k:'release'});try{ctl&&ctl.close()}catch(e){}ctl=null;ctlOk=false;
 sess=null;asks.clear();helpers.clear();
 $('start').style.display='';$('codeBox').style.display='none';st('stopped');render();
}
// ---------------------------------------------------------------- Windows helper (mouse and keyboard), optional
let ctl=null,ctlOk=false,ctlT=0;
function ctlConnect(){
 clearTimeout(ctlT);if(!sess)return;
 let s;try{s=new WebSocket('ws://127.0.0.1:8767/ctl')}catch(e){ctlRetry();return}
 s.onopen=()=>{s.send(JSON.stringify({t:'hello',origin:location.origin}))};
 s.onmessage=ev=>{let m;try{m=JSON.parse(ev.data)}catch(e){return}if(m.t==='ready'){ctl=s;ctlOk=true;ctlScreen();render()}
  if(m.t==='ctl'&&!m.on){for(const [sid,h] of helpers)if(h.ctl)setCtl(sid,false)}};
 s.onclose=()=>{if(ctl===s){ctl=null;ctlOk=false;for(const [sid,h] of helpers)if(h.ctl)setCtl(sid,false);render()}ctlRetry()};
 s.onerror=()=>{};
}
function ctlRetry(){clearTimeout(ctlT);if(sess)ctlT=setTimeout(ctlConnect,5000)}
function ctlSend(e){if(ctl&&ctl.readyState===1&&e)ctl.send(JSON.stringify(e))}
// control only makes sense when a whole monitor is shared (a window or tab has no fixed place on the screen)
function surface(){try{const s=stream.getVideoTracks()[0].getSettings();return s.displaySurface||'monitor'}catch(e){return ''}}
function ctlScreen(){try{const s=stream.getVideoTracks()[0].getSettings();ctlSend({t:'screen',w:s.width|0,h:s.height|0})}catch(e){}}
function ctlState(){let who=null;for(const [,h] of helpers)if(h.ctl)who=h.name;ctlSend({t:'ctl',on:!!who,name:who||'',color:who?colorOf(who):''})}
// ---------------------------------------------------------------- UI
function render(){
 const list=$('list');let h='';
 for(const [id,a] of asks)h+='<div class="item ask"><b>'+esc(a.name)+'</b> '+(a.from?'('+esc(a.from)+') ':'')+esc(t('wants'))+
  '<div class="row"><button data-allow="'+id+'">'+t('allow')+'</button><button class="sec" data-deny="'+id+'">'+t('deny')+'</button></div></div>';
 const watching=[];
 for(const [sid,x] of helpers){const ps=[...peers.values()].filter(p=>p.sid===sid);if(ps.length)watching.push(x.name);
  const mode=ps.map(p=>p.mode==='relay'?t('viaRelay'):p.mode==='p2p'?t('viaP2P'):'').filter(Boolean)[0]||'';
  h+='<div class="item"><span style="display:inline-block;width:11px;height:11px;border-radius:50%;border:1.5px solid #000;background:'+colorOf(x.name)+';margin-inline-end:6px"></span><b>'+esc(x.name)+'</b>'+(x.dev?' <small>('+esc(x.dev)+')</small>':'')+' '+esc(x.ctl?t('controlling'):ps.length?t('watching'):t('allowed'))+(mode?' · <small>'+mode+'</small>':'')+
  '<div class="row">'+(ctlOk&&surface()==='monitor'?'<button class="sec" data-ctl="'+sid+'">'+t(x.ctl?'takeCtl':'giveCtl')+'</button>':'')+'<button class="bad" data-rev="'+sid+'">'+t('revoke')+'</button></div></div>'}
 list.innerHTML=h;
 list.querySelectorAll('[data-allow]').forEach(b=>b.onclick=()=>{const id=+b.dataset.allow;asks.delete(id);sendWs({t:'allow',id});render()});
 list.querySelectorAll('[data-deny]').forEach(b=>b.onclick=()=>{const id=+b.dataset.deny;asks.delete(id);sendWs({t:'deny',id});render()});
 list.querySelectorAll('[data-rev]').forEach(b=>b.onclick=()=>revoke(b.dataset.rev));
 list.querySelectorAll('[data-ctl]').forEach(b=>b.onclick=()=>{const x=helpers.get(b.dataset.ctl);setCtl(b.dataset.ctl,!(x&&x.ctl))});
 $('bar').style.display=watching.length?'block':'none';$('barT').textContent=t('shared')+' '+watching.join('، ');
 document.title=(watching.length?'🔴 ':'')+'Device Agent · '+t('title');
 $('ctlBox').style.display=sess?'block':'none';$('ctlSt').innerHTML=esc(ctlOk?(surface()==='monitor'?t('ctlOn'):t('ctlWhole')):t('ctlOff'))+(ctlOk?'':' <a href="/pc/helper">'+esc(t('download'))+'</a>');
 if(sess&&!watching.length&&!asks.size)st('waitHelper');else if(sess)st('');
}
</script></body></html>`;
