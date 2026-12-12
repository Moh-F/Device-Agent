// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
// Viewer for a shared computer screen (served at /s/{code}/{sid}/ once the owner allowed this helper).
// Talks to the sharing page over the tunnel WebSocket ./view: WebRTC signalling, chat, and input when the owner allows it.

export const VIEWER_PAGE = `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Device Agent · Shared screen</title>
<style>
:root{--bg:#05080f;--card:#121a33;--fg:#e6f1ff;--mut:#8aa0c8;--acc:#22d3ee;--bad:#f87171;--ok:#34d399;--warn:#fbbf24}
*{box-sizing:border-box}html,body{margin:0;height:100%;background:var(--bg);color:var(--fg);font:15px/1.4 system-ui,-apple-system,"Segoe UI",Tahoma,sans-serif}
body{display:flex;flex-direction:column}
#top{display:flex;gap:8px;align-items:center;padding:8px 10px;background:var(--card);flex-wrap:wrap}
#top .sp{flex:1}#st{color:var(--mut)}.okc{color:var(--ok)!important}.err{color:var(--bad)!important}
button{padding:8px 12px;border:0;border-radius:10px;background:#24305a;color:var(--fg);font-weight:600;cursor:pointer}
button:focus-visible,input:focus-visible{outline:3px solid var(--warn);outline-offset:2px}
input{padding:8px 10px;border-radius:10px;border:1px solid #2a3866;background:#0b1328;color:var(--fg);min-width:160px}
#stage{flex:1;position:relative;overflow:hidden;display:grid;place-items:center}
video,img{max-width:100%;max-height:100%;width:100%;height:100%;object-fit:contain;display:block}
#img{display:none}#stage.ctl{cursor:crosshair;outline:2px solid var(--warn);outline-offset:-2px}
#msg{position:absolute;inset:0;display:grid;place-items:center;text-align:center;padding:20px;color:var(--mut)}
#badge{display:none;background:var(--warn);color:#2a1a00;border-radius:8px;padding:2px 8px;font-weight:700}
</style></head><body>
<div id="top"><b data-t="title"></b><span id="st"></span><span id="badge" data-t="ctl"></span><span class="sp"></span>
<form id="cf" style="display:flex;gap:6px"><input id="ci" maxlength="500" autocomplete="off"><button data-t="send"></button></form>
<button id="fs" data-t="full"></button><button id="snd" data-t="sound"></button></div>
<div id="stage" tabindex="0"><video id="v" autoplay playsinline muted></video><img id="img" alt=""><div id="msg"></div></div>
<script>
const L=(navigator.language||'en').slice(0,2),lang=['ar','de'].includes(L)?L:'en';
if(lang==='ar'){document.documentElement.dir='rtl';document.documentElement.lang='ar'}else document.documentElement.lang=lang;
const I={title:['الشاشة المشاركة','Shared screen','Geteilter Bildschirm'],send:['إرسال','Send','Senden'],full:['ملء الشاشة','Full screen','Vollbild'],
sound:['الصوت','Sound','Ton'],msgPh:['رسالة تظهر على الكمبيوتر…','Message shown on the computer…','Nachricht für den Computer…'],
connecting:['جارٍ الاتصال…','Connecting…','Verbinde…'],p2p:['مباشر','direct','direkt'],relay:['عبر الخادم (أبطأ)','via relay (slower)','über Relay (langsamer)'],
ended:['انتهت المشاركة.','Sharing has ended.','Die Freigabe wurde beendet.'],revoked:['أنهى صاحب الكمبيوتر وصولك.','The owner ended your access.','Der Besitzer hat deinen Zugriff beendet.'],
offline:['الكمبيوتر غير متصل.','The computer is not connected.','Der Computer ist nicht verbunden.'],ctl:['تتحكم الآن','You are in control','Du steuerst'],
waitPic:['بانتظار الصورة…','Waiting for the picture…','Warte auf das Bild…']};
const t=k=>I[k][{ar:0,en:1,de:2}[lang]];
document.querySelectorAll('[data-t]').forEach(e=>e.textContent=t(e.dataset.t));
const $=id=>document.getElementById(id);$('ci').placeholder=t('msgPh');
const st=(k,c)=>{$('st').className=c||'';$('st').textContent=t(k)};
const msg=k=>{$('msg').textContent=k?t(k):'';$('msg').style.display=k?'grid':'none'};
let ws,pc=null,jpeg=false,url=null,ctl=false,done=false,fbT=0;
function send(o){if(ws&&ws.readyState===1)ws.send(JSON.stringify(o))}
function open(){
 ws=new WebSocket((location.protocol==='https:'?'wss://':'ws://')+location.host+location.pathname.replace(/\\/?$/,'/')+'view');ws.binaryType='arraybuffer';
 st('connecting');msg('waitPic');
 ws.onmessage=ev=>{
  if(typeof ev.data!=='string'){showJpeg(ev.data);return}
  let m;try{m=JSON.parse(ev.data)}catch(e){return}
  if(m.t==='hello'){setupPc(m.ice);setCtl(!!m.ctl)}
  else if(m.t==='offer'&&pc){pc.setRemoteDescription(m.sdp).then(()=>pc.createAnswer()).then(a=>pc.setLocalDescription(a)).then(()=>send({t:'answer',sdp:pc.localDescription})).catch(()=>fallback())}
  else if(m.t==='ice'&&pc&&m.c)pc.addIceCandidate(m.c).catch(()=>{});
  else if(m.t==='jpeg'){jpeg=true;st('relay');$('v').style.display='none';$('img').style.display='block';if(pc){try{pc.close()}catch(e){}pc=null}}
  else if(m.t==='ctl')setCtl(!!m.on);
 };
 ws.onclose=ev=>{done=true;setCtl(false);if(pc){try{pc.close()}catch(e){}}
  st(ev.code===4003?'revoked':ev.code===1012||ev.code===1006?'offline':'ended','err');msg(ev.code===4003?'revoked':'ended')};
}
function setupPc(ice){
 pc=new RTCPeerConnection({iceServers:ice||[]});
 pc.onicecandidate=e=>{if(e.candidate)send({t:'ice',c:e.candidate})};
 pc.ontrack=e=>{$('v').srcObject=e.streams[0];msg('')};
 pc.onconnectionstatechange=()=>{if(!pc)return;if(pc.connectionState==='connected'){clearTimeout(fbT);st('p2p','okc')}if(pc.connectionState==='failed')fallback()};
 clearTimeout(fbT);fbT=setTimeout(()=>{if(pc&&pc.connectionState!=='connected')fallback()},12000);
}
function fallback(){if(jpeg||done)return;send({t:'fallback'})}
function showJpeg(buf){
 if(!jpeg){jpeg=true;st('relay');$('v').style.display='none';$('img').style.display='block'}
 const u=URL.createObjectURL(new Blob([buf],{type:'image/jpeg'}));const im=$('img');im.onload=()=>{if(url)URL.revokeObjectURL(url);url=u};im.src=u;msg('')}
$('cf').onsubmit=e=>{e.preventDefault();const v=$('ci').value.trim();if(v){send({t:'chat',text:v});$('ci').value=''}};
$('fs').onclick=()=>{const s=$('stage');(document.fullscreenElement?document.exitFullscreen():s.requestFullscreen()).catch(()=>{})};
$('snd').onclick=()=>{$('v').muted=!$('v').muted};
// ---------------------------------------------------------------- input (only while the owner allows control)
function setCtl(on){ctl=on;$('badge').style.display=on?'inline':'none';$('stage').classList.toggle('ctl',on);if(on)$('stage').focus()}
function pos(e){const el=jpeg?$('img'):$('v');const r=el.getBoundingClientRect();const w=jpeg?el.naturalWidth:el.videoWidth,h=jpeg?el.naturalHeight:el.videoHeight;if(!w||!h)return null;
 const s=Math.min(r.width/w,r.height/h),dw=w*s,dh=h*s,ox=r.left+(r.width-dw)/2,oy=r.top+(r.height-dh)/2;
 const x=(e.clientX-ox)/dw,y=(e.clientY-oy)/dh;if(x<0||y<0||x>1||y>1)return null;return{x:Math.round(x*10000)/10000,y:Math.round(y*10000)/10000}}
const inp=e=>send({t:'in',e});let lastMove=0;
const stage=$('stage');
stage.addEventListener('mousemove',e=>{if(!ctl)return;const n=Date.now();if(n-lastMove<30)return;lastMove=n;const p=pos(e);if(p)inp({k:'move',...p})});
stage.addEventListener('mousedown',e=>{if(!ctl)return;e.preventDefault();stage.focus();const p=pos(e);if(p)inp({k:'down',b:e.button,...p})});
stage.addEventListener('mouseup',e=>{if(!ctl)return;e.preventDefault();const p=pos(e);inp({k:'up',b:e.button,...(p||{})})});
stage.addEventListener('contextmenu',e=>{if(ctl)e.preventDefault()});
stage.addEventListener('wheel',e=>{if(!ctl)return;e.preventDefault();inp({k:'wheel',dy:Math.sign(e.deltaY),dx:Math.sign(e.deltaX)})},{passive:false});
stage.addEventListener('keydown',e=>{if(!ctl)return;e.preventDefault();inp({k:'kd',code:e.code,key:e.key})});
stage.addEventListener('keyup',e=>{if(!ctl)return;e.preventDefault();inp({k:'ku',code:e.code,key:e.key})});
stage.addEventListener('blur',()=>{if(ctl)inp({k:'release'})});
open();
</script></body></html>`;
