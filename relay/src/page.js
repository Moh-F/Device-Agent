// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
// Helper page: enter the support code shown on the device, wait for the owner's "allow", then open the control page.

export const HELPER_PAGE = `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Device Agent · Remote help</title>
<style>
:root{--bg:#0b1020;--card:#121a33;--fg:#e6f1ff;--mut:#8aa0c8;--acc:#22d3ee;--bad:#f87171;--ok:#34d399}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--fg);font:16px/1.5 system-ui,-apple-system,"Segoe UI",Tahoma,sans-serif;min-height:100vh;display:grid;place-items:center;padding:16px}
main{width:100%;max-width:420px;background:var(--card);border-radius:18px;padding:28px 22px;box-shadow:0 10px 40px #0007}
h1{margin:0 0 4px;font-size:22px}p{color:var(--mut);margin:0 0 18px}
label{display:block;font-size:14px;color:var(--mut);margin:14px 0 6px}
input{width:100%;padding:12px 14px;border-radius:12px;border:1px solid #2a3866;background:#0b1328;color:var(--fg);font-size:18px}
#code{font-size:28px;letter-spacing:4px;text-align:center;direction:ltr;font-variant-numeric:tabular-nums}
button{margin-top:20px;width:100%;padding:13px;border:0;border-radius:12px;background:var(--acc);color:#04202a;font-weight:700;font-size:17px;cursor:pointer}
button:disabled{opacity:.5;cursor:default}
#st{margin-top:16px;min-height:24px;text-align:center}.bad{color:var(--bad)}.ok{color:var(--ok)}
.spin{display:inline-block;width:14px;height:14px;border:2px solid var(--acc);border-top-color:transparent;border-radius:50%;animation:r 1s linear infinite;vertical-align:-2px;margin-inline-end:8px}
@keyframes r{to{transform:rotate(360deg)}}
</style></head><body><main>
<h1 data-t="title"></h1><p data-t="intro"></p>
<form id="f"><label for="code" data-t="code"></label><input id="code" inputmode="numeric" autocomplete="off" maxlength="11" placeholder="123 456 789" required>
<label for="name" data-t="name"></label><input id="name" maxlength="40" autocomplete="name">
<label for="pw" data-t="pw"></label><input id="pw" type="password" maxlength="64" autocomplete="current-password">
<button id="go" data-t="connect"></button></form><div id="st" aria-live="polite"></div>
<p style="margin:22px 0 0;text-align:center"><a id="pc" href="/pc" style="color:var(--acc)" data-t="sharePc"></a></p>
</main><script>
const L=(navigator.language||'en').slice(0,2),lang=['ar','de'].includes(L)?L:'en';
if(lang==='ar'){document.documentElement.dir='rtl';document.documentElement.lang='ar'}else document.documentElement.lang=lang;
const I={title:['مساعدة عن بعد','Remote help','Fernhilfe'],
intro:['أدخل الرمز الظاهر على شاشة الجهاز الذي تريد مساعدته.','Enter the code shown on the screen of the device you want to help.','Gib den Code ein, der auf dem Bildschirm des Geräts steht, dem du helfen willst.'],
code:['رمز الدعم (9 أرقام)','Support code (9 digits)','Support-Code (9 Ziffern)'],name:['اسمك (يظهر على الجهاز)','Your name (shown on the device)','Dein Name (wird am Gerät angezeigt)'],
connect:['اتصال','Connect','Verbinden'],wait:['بانتظار الموافقة على شاشة الجهاز…','Waiting for approval on the device screen…','Warte auf Bestätigung am Gerät…'],
connecting:['جارٍ الاتصال…','Connecting…','Verbinde…'],ok:['تمت الموافقة. جارٍ فتح صفحة التحكم…','Approved. Opening the control page…','Bestätigt. Steuerseite wird geöffnet…'],
denied:['رفض صاحب الجهاز الطلب.','The device owner declined.','Der Gerätebesitzer hat abgelehnt.'],
offline:['الجهاز غير متصل الآن. اطلب منه فتح «مساعدة عن بعد» من جديد.','The device is not connected. Ask them to open "Remote help" again.','Das Gerät ist nicht verbunden. Bitte „Fernhilfe“ dort erneut öffnen.'],
bad:['الرمز غير صحيح أو انتهت صلاحيته.','Wrong or expired code.','Falscher oder abgelaufener Code.'],full:['الجهاز مشغول بطلبات أخرى.','The device is busy with other requests.','Das Gerät ist mit anderen Anfragen beschäftigt.'],
invalid:['الرمز 9 أرقام.','The code has 9 digits.','Der Code hat 9 Ziffern.'],
pw:['كلمة سر الوصول الدائم (فقط لكمبيوتر بوصول دائم)','Permanent access password (only for a computer with permanent access)','Passwort für Daueranzugriff (nur bei Computern mit Daueranzugriff)'],
badpw:['كلمة السر غير صحيحة.','Wrong password.','Falsches Passwort.'],
sharePc:['تحتاج مساعدة على هذا الكمبيوتر؟ شارك شاشتك','Need help on this computer? Share your screen','Hilfe an diesem Computer? Bildschirm teilen']};
const t=k=>I[k][{ar:0,en:1,de:2}[lang]];
document.querySelectorAll('[data-t]').forEach(e=>e.textContent=t(e.dataset.t));
const $=id=>document.getElementById(id),st=(k,c,spin)=>{$('st').className=c||'';$('st').innerHTML=(spin?'<span class="spin"></span>':'')+t(k)};
let hid='';try{hid=localStorage.getItem('hid')||'';if(!hid){hid=Array.from(crypto.getRandomValues(new Uint8Array(16)),b=>b.toString(16).padStart(2,'0')).join('');localStorage.setItem('hid',hid)}$('name').value=localStorage.getItem('name')||''}catch(e){hid=hid||String(Math.random()).slice(2)}
const pre=new URLSearchParams(location.search).get('code');if(pre)$('code').value=pre;
$('code').oninput=e=>{const d=e.target.value.replace(/\\D/g,'').slice(0,9);e.target.value=d.replace(/(\\d{3})(?=\\d)/g,'$1 ')};
let ws;
$('f').onsubmit=e=>{e.preventDefault();const code=$('code').value.replace(/\\D/g,'');if(code.length!==9){st('invalid','bad');return}
 const name=$('name').value.trim();try{localStorage.setItem('name',name)}catch(_){}
 if(ws)ws.close();$('go').disabled=true;st('connecting','',true);let answered=false;
 ws=new WebSocket((location.protocol==='https:'?'wss://':'ws://')+location.host+'/v1/help/'+code+'?hid='+encodeURIComponent(hid)+'&name='+encodeURIComponent(name)+($('pw').value?'&pw='+encodeURIComponent($('pw').value):''));
 ws.onmessage=ev=>{const m=JSON.parse(ev.data);
  if(m.t==='wait')st('wait','',true);
  else if(m.t==='offline')st('offline','bad');
  else if(m.t==='denied'){answered=true;st(m.why==='pw'?'badpw':'denied','bad');$('go').disabled=false}
  else if(m.t==='ok'){answered=true;st('ok','ok');location.href='/s/'+code+'/'+m.sid+'/'}};
 ws.onerror=()=>{};ws.onclose=ev=>{$('go').disabled=false;if(!answered&&ev.code!==1000)st(ev.code===1006&&!ws._open?'bad':'offline','bad')};
 ws.onopen=()=>ws._open=true};
</script></body></html>`;
