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
#stage.ctl video,#stage.ctl img,#stage.pt video,#stage.pt img{cursor:none}
.ptr{position:absolute;left:0;top:0;pointer-events:none;z-index:3;display:none;will-change:transform}
.ptr.on{display:block}.ptr svg{display:block;filter:drop-shadow(0 1px 2px rgba(0,0,0,.6))}
.ptr .ring{position:absolute;left:-14px;top:-14px;width:28px;height:28px;border-radius:50%;background:var(--pc);opacity:0;transform:scale(.4);transition:opacity .15s,transform .15s}
.ptr.down .ring{opacity:.45;transform:scale(1)}
.ptr b{position:absolute;left:16px;top:24px;white-space:nowrap;font:700 12px system-ui,sans-serif;color:#0b1220;background:var(--pc);border:1.5px solid #000;border-radius:11px;padding:2px 8px;direction:auto;unicode-bidi:plaintext}
#stats{color:var(--mut);font-size:12px;direction:ltr;font-variant-numeric:tabular-nums}
#pcn{font-weight:700}button.on{background:var(--acc);color:#04202a}
#badge{display:none;background:var(--warn);color:#2a1a00;border-radius:8px;padding:2px 8px;font-weight:700}
</style></head><body>
<div id="top"><b>🖥 <span id="pcn" data-t="title"></span></b><span id="st"></span><span id="stats"></span><span id="badge" data-t="ctl"></span><span class="sp"></span>
<form id="cf" style="display:flex;gap:6px"><input id="ci" maxlength="500" autocomplete="off"><button data-t="send"></button></form>
<button id="q" data-t="sharp"></button><button id="pt" data-t="point"></button><button id="fs" data-t="full"></button><button id="snd" data-t="sound"></button></div>
<div id="stage" tabindex="0"><video id="v" autoplay playsinline muted></video><img id="img" alt=""><div class="ptr" id="ptr"><span class="ring"></span><svg width="22" height="30" viewBox="0 0 22 30"><path d="M1.5 1.5v24l6.5-6 4.8 9.5 3.8-1.9-4.7-9.2h8.6z" fill="var(--pc)" stroke="#000" stroke-width="2" stroke-linejoin="round"/></svg><b id="ptrName"></b></div><div id="msg"></div></div>
<script>
const L=(navigator.language||'en').slice(0,2),lang=['ar','de'].includes(L)?L:'en';
if(lang==='ar'){document.documentElement.dir='rtl';document.documentElement.lang='ar'}else document.documentElement.lang=lang;
const I={title:['الشاشة المشاركة','Shared screen','Geteilter Bildschirm'],send:['إرسال','Send','Senden'],full:['ملء الشاشة','Full screen','Vollbild'],
sound:['الصوت','Sound','Ton'],msgPh:['رسالة تظهر على الكمبيوتر…','Message shown on the computer…','Nachricht für den Computer…'],
connecting:['جارٍ الاتصال…','Connecting…','Verbinde…'],p2p:['مباشر','direct','direkt'],relay:['عبر الخادم (أبطأ)','via relay (slower)','über Relay (langsamer)'],
ended:['انتهت المشاركة.','Sharing has ended.','Die Freigabe wurde beendet.'],revoked:['أنهى صاحب الكمبيوتر وصولك.','The owner ended your access.','Der Besitzer hat deinen Zugriff beendet.'],
offline:['الكمبيوتر غير متصل.','The computer is not connected.','Der Computer ist nicht verbunden.'],ctl:['تتحكم الآن','You are in control','Du steuerst'],
sharp:['جودة: حدة','Quality: sharp','Qualität: scharf'],smooth:['جودة: سلاسة','Quality: smooth','Qualität: flüssig'],
qTip:['حدة: أعلى دقة للنصوص والبرامج. سلاسة: 60 إطاراً للفيديو والحركة.','Sharp: full resolution for text and apps. Smooth: 60 fps for video and motion.','Scharf: volle Auflösung für Text und Apps. Flüssig: 60 fps für Video und Bewegung.'],
point:['👆 تأشير','👆 Point','👆 Zeigen'],
waitPic:['بانتظار الصورة…','Waiting for the picture…','Warte auf das Bild…']};
const t=k=>I[k][{ar:0,en:1,de:2}[lang]];
document.querySelectorAll('[data-t]').forEach(e=>e.textContent=t(e.dataset.t));
const $=id=>document.getElementById(id);$('ci').placeholder=t('msgPh');$('q').title=t('qTip');
function uaName(){const u=navigator.userAgent;
 const b=/Edg\\//.test(u)?'Edge':/OPR\\//.test(u)?'Opera':/SamsungBrowser/.test(u)?'Samsung':/Firefox\\//.test(u)?'Firefox':/Chrome\\//.test(u)?'Chrome':/Safari\\//.test(u)?'Safari':'Browser';
 const o=/Windows/.test(u)?'Windows':/Android/.test(u)?'Android':/iPhone|iPad/.test(u)?'iOS':/Mac OS/.test(u)?'Mac':/CrOS/.test(u)?'ChromeOS':/Linux/.test(u)?'Linux':'';return o?b+' · '+o:b}
let myName='';try{myName=localStorage.getItem('name')||''}catch(e){}
const st=(k,c)=>{$('st').className=c||'';$('st').textContent=t(k)};
const msg=k=>{$('msg').textContent=k?t(k):'';$('msg').style.display=k?'grid':'none'};
let ws,pc=null,dc=null,jpeg=false,url=null,ctl=false,pointing=false,done=false,fbT=0,quality='sharp',statT=0;
// input and pointer go over the direct data channel when there is one (lowest delay), everything else over the relay
function send(o){const s=JSON.stringify(o);if((o.t==='in'||o.t==='ptr')&&dc&&dc.readyState==='open'){dc.send(s);return}if(ws&&ws.readyState===1)ws.send(s)}
function open(){
 ws=new WebSocket((location.protocol==='https:'?'wss://':'ws://')+location.host+location.pathname.replace(/\\/?$/,'/')+'view');ws.binaryType='arraybuffer';
 ws.onopen=()=>send({t:'who',dev:uaName()});
 st('connecting');msg('waitPic');
 ws.onmessage=ev=>{
  if(typeof ev.data!=='string'){showJpeg(ev.data);return}
  let m;try{m=JSON.parse(ev.data)}catch(e){return}
  if(m.t==='hello'){setupPc(m.ice);setCtl(!!m.ctl);if(m.name)myName=m.name;$('ptrName').textContent=myName;$('ptr').style.setProperty('--pc',m.color||'#22D3EE');if(m.pc){$('pcn').textContent=m.pc;document.title='🖥 '+m.pc+' · Device Agent'}}
  else if(m.t==='pcname'&&m.name){$('pcn').textContent=m.name;document.title='🖥 '+m.name+' · Device Agent'}
  else if(m.t==='offer'&&pc){pc.setRemoteDescription(m.sdp).then(()=>pc.createAnswer()).then(a=>pc.setLocalDescription(a)).then(()=>send({t:'answer',sdp:pc.localDescription})).catch(()=>fallback())}
  else if(m.t==='ice'&&pc&&m.c)pc.addIceCandidate(m.c).catch(()=>{});
  else if(m.t==='jpeg'){jpeg=true;st('relay');$('v').style.display='none';$('img').style.display='block';if(pc){try{pc.close()}catch(e){}pc=null}}
  else if(m.t==='ctl')setCtl(!!m.on);
 };
 ws.onclose=ev=>{done=true;setCtl(false);setPoint(false);clearInterval(statT);$('stats').textContent='';if(pc){try{pc.close()}catch(e){}}
  st(ev.code===4003?'revoked':ev.code===1012||ev.code===1006?'offline':'ended','err');msg(ev.code===4003?'revoked':'ended')};
}
function setupPc(ice){
 pc=new RTCPeerConnection({iceServers:ice||[]});
 pc.onicecandidate=e=>{if(e.candidate)send({t:'ice',c:e.candidate})};
 pc.ontrack=e=>{try{e.receiver.playoutDelayHint=0;e.receiver.jitterBufferTarget=0}catch(_){}$('v').srcObject=e.streams[0];msg('')};
 pc.ondatachannel=e=>{dc=e.channel};
 clearInterval(statT);statT=setInterval(stats,1000);
 pc.onconnectionstatechange=()=>{if(!pc)return;if(pc.connectionState==='connected'){clearTimeout(fbT);st('p2p','okc')}if(pc.connectionState==='failed')fallback()};
 clearTimeout(fbT);fbT=setTimeout(()=>{if(pc&&pc.connectionState!=='connected')fallback()},12000);
}
let lastBytes=0,lastTs=0;
async function stats(){if(!pc||jpeg)return;try{const r=await pc.getStats();let v=null,rtt=null;
 r.forEach(x=>{if(x.type==='inbound-rtp'&&x.kind==='video')v=x;if(x.type==='candidate-pair'&&x.nominated&&x.state==='succeeded'&&x.currentRoundTripTime!=null)rtt=x.currentRoundTripTime});
 if(!v)return;const mbps=lastTs?((v.bytesReceived-lastBytes)*8/((v.timestamp-lastTs)/1000)/1e6):0;lastBytes=v.bytesReceived;lastTs=v.timestamp;
 $('stats').textContent=(v.frameWidth?v.frameWidth+'×'+v.frameHeight:'')+(v.framesPerSecond?' · '+Math.round(v.framesPerSecond)+' fps':'')+(mbps?' · '+mbps.toFixed(1)+' Mbit/s':'')+(rtt!=null?' · '+Math.round(rtt*1000)+' ms':'')}catch(e){}}
$('q').onclick=()=>{quality=quality==='sharp'?'smooth':'sharp';$('q').textContent=t(quality);send({t:'quality',q:quality})};
function setPoint(on){pointing=on&&!ctl;$('pt').classList.toggle('on',pointing);$('stage').classList.toggle('pt',pointing);if(!pointing){$('ptr').classList.remove('on');send({t:'ptr',hide:true,x:0,y:0})}}
$('pt').onclick=()=>setPoint(!pointing);
function fallback(){if(jpeg||done)return;send({t:'fallback'})}
function showJpeg(buf){
 if(!jpeg){jpeg=true;st('relay');$('v').style.display='none';$('img').style.display='block'}
 const u=URL.createObjectURL(new Blob([buf],{type:'image/jpeg'}));const im=$('img');im.onload=()=>{if(url)URL.revokeObjectURL(url);url=u};im.src=u;msg('')}
$('cf').onsubmit=e=>{e.preventDefault();const v=$('ci').value.trim();if(v){send({t:'chat',text:v});$('ci').value=''}};
$('fs').onclick=()=>{const s=$('stage');(document.fullscreenElement?document.exitFullscreen():s.requestFullscreen()).catch(()=>{})};
// full screen while in control: also catch Alt+Tab, Win, Esc… (Chrome/Edge; hold Esc to leave)
document.addEventListener('fullscreenchange',()=>{try{if(document.fullscreenElement&&ctl&&navigator.keyboard)navigator.keyboard.lock();else if(navigator.keyboard)navigator.keyboard.unlock()}catch(e){}});
$('snd').onclick=()=>{$('v').muted=!$('v').muted};
// ---------------------------------------------------------------- input (only while the owner allows control)
function setCtl(on){ctl=on;if(on&&pointing)setPoint(false);$('pt').style.display=on?'none':'';if(!on&&!pointing)$('ptr').classList.remove('on');$('badge').style.display=on?'inline':'none';$('stage').classList.toggle('ctl',on);if(on)$('stage').focus()}
function pos(e){const el=jpeg?$('img'):$('v');const r=el.getBoundingClientRect();const w=jpeg?el.naturalWidth:el.videoWidth,h=jpeg?el.naturalHeight:el.videoHeight;if(!w||!h)return null;
 const s=Math.min(r.width/w,r.height/h),dw=w*s,dh=h*s,ox=r.left+(r.width-dw)/2,oy=r.top+(r.height-dh)/2;
 const x=(e.clientX-ox)/dw,y=(e.clientY-oy)/dh;if(x<0||y<0||x>1||y>1)return null;return{x:Math.round(x*10000)/10000,y:Math.round(y*10000)/10000}}
const inp=e=>send({t:'in',e});let lastMove=0,lastPtr=0;
const stage=$('stage');
function drawPtr(e){const r=stage.getBoundingClientRect();const el=$('ptr');el.classList.add('on');el.style.transform='translate('+(e.clientX-r.left-1.5)+'px,'+(e.clientY-r.top-1.5)+'px)'}
stage.addEventListener('mousemove',e=>{if(!ctl&&!pointing)return;const p=pos(e);if(!p){$('ptr').classList.remove('on');return}drawPtr(e);
 if(pointing){const n=Date.now();if(n-lastPtr>=30){lastPtr=n;send({t:'ptr',...p})}}});
stage.addEventListener('mouseleave',()=>{$('ptr').classList.remove('on');if(pointing)send({t:'ptr',hide:true,x:0,y:0})});
stage.addEventListener('mousedown',()=>{if(ctl||pointing)$('ptr').classList.add('down')});
window.addEventListener('mouseup',()=>$('ptr').classList.remove('down'));
stage.addEventListener('mousemove',e=>{if(!ctl)return;const n=Date.now();if(n-lastMove<16)return;lastMove=n;const p=pos(e);if(p)inp({k:'move',...p})});
stage.addEventListener('mousedown',e=>{if(!ctl)return;e.preventDefault();stage.focus();const p=pos(e);if(p)inp({k:'down',b:e.button,...p})});
stage.addEventListener('mouseup',e=>{if(!ctl)return;e.preventDefault();const p=pos(e);inp({k:'up',b:e.button,...(p||{})})});
stage.addEventListener('contextmenu',e=>{if(ctl)e.preventDefault()});
stage.addEventListener('wheel',e=>{if(!ctl)return;e.preventDefault();inp({k:'wheel',dy:Math.sign(e.deltaY),dx:Math.sign(e.deltaX)})},{passive:false});
stage.addEventListener('keydown',e=>{if(!ctl)return;e.preventDefault();inp({k:'kd',code:e.code,key:e.key})});
stage.addEventListener('keyup',e=>{if(!ctl)return;e.preventDefault();inp({k:'ku',code:e.code,key:e.key})});
stage.addEventListener('blur',()=>{if(ctl)inp({k:'release'})});
open();
</script></body></html>`;
