/* The window of the computer, opened on the phone. It stands in for shim.js there: every question to the computer takes a way of its own over the network, so what is known already is answered at once and brought up to date behind it. */
(()=>{
const url=k=>'/n/'+k,head={'X-Key':KEY},wait=ms=>new Promise(r=>setTimeout(r,ms));
const last={};
const call=(k,a)=>{const id=k+JSON.stringify(a);for(let i=0;i<2;i++)try{const x=new XMLHttpRequest();x.open('POST',url(k),false);x.setRequestHeader('X-Key',KEY);x.send(JSON.stringify(a));if(x.status==200)return last[id]=x.responseText}catch(e){}bad(true);return last[id]||(/^(chat|state|info|learned|exams|airNow|source)$/.test(k)?'{}':'')};
const post=(k,a)=>fetch(url(k),{method:'POST',headers:head,body:JSON.stringify(a)}).then(r=>{if(!r.ok)throw 0;bad(false);return r.text()});
/* what the phone may not do on the computer is answered here */
const HOME=/^(airClose|extSave|linkOpen|linkCode|linkSame|phoneDrop|startUse|roadUse|folder|appOut|browser|files)$/;
const READ=/^(chat|chats|seek|source|problems|phones|skills|lessons|projects|acts|appUrl|info|mapOf|measured|ext|undo|projUndo|projSave|projFile|project)$/,NOW=/^(open|fresh|drop|name|pin|forget|projChat)$/;
let bar=null;const bad=on=>{if(on&&!bar){bar=document.createElement('div');bar.id='farBad';bar.textContent='אין כרגע קשר למחשב. מנסה שוב';bar.style.cssText='position:fixed;top:0;left:0;right:0;z-index:90;padding:9px;text-align:center;background:#7a4a12;color:#fff;font-size:14px';document.body&&document.body.appendChild(bar)}else if(!on&&bar){bar.remove();bar=null}};
/* the state: one copy here, asked for again when something moved, never twice at a time */
let state='',inside=false,asking=false,more=false;
const deliver=()=>{inside=true;try{window.Q&&Q.on({type:'state'})}catch(e){console.error(e)}inside=false};
const fresh=async()=>{if(asking){more=true;return}asking=true;do{more=false;try{const s=await post('state',[]);if(s&&s!=state){state=s;deliver()}}catch(e){bad(true);await wait(1500)}}while(more);asking=false};
const patch=o=>{try{state=JSON.stringify(Object.assign(JSON.parse(state),o))}catch(e){}};
const toast=t=>window.Q&&Q.toast(t),voice=window.speechSynthesis;
const own={
 state(){if(!state)state=call('state',[]);else if(!inside)setTimeout(fresh,30);return state},
 send(t,im,l){patch({busy:true});const go=()=>post('send',[t,im,l]);go().then(()=>fresh()).catch(async()=>{await wait(1200);try{const s=JSON.parse(await post('state',[]));if(!s.busy)await go();fresh()}catch(e){patch({busy:false});deliver();const b=document.getElementById('t');if(b&&!b.value){b.value=t;b.dispatchEvent(new Event('input'))}toast('ההודעה לא נשלחה, אין קשר למחשב')}})},
 app(id,name){Desk.show(id,name)},
 copy(t){navigator.clipboard.writeText(t).then(()=>toast('הועתק')).catch(()=>toast('ההעתקה לא הצליחה'))},shareText(t){own.copy(t)},
 pick(){const i=document.createElement('input');i.type='file';i.accept='image/*';i.multiple=true;i.onchange=()=>[...i.files].slice(0,3).forEach(Desk.picture);i.click()},
 pickDoc(){const i=document.createElement('input');i.type='file';i.onchange=async()=>{const f=i.files[0];if(!f)return;const t=(await f.text()).slice(0,24000);Q.about('הקובץ '+f.name+':\n'+t)};i.click()},
 speak(t){if(!voice)return;const u=new SpeechSynthesisUtterance(t.replace(/[*#`|]/g,''));u.lang=/[א-ת]/.test(t)?'he-IL':'en-US';voice.cancel();voice.speak(u)},hush(){voice&&voice.cancel()},
 listen(){Q.heard('',true,'אפשר להכתיב מהמקלדת של הטלפון')},tick(){},awake(){}
};
window.N=new Proxy(own,{get:(t,k)=>t[k]||((...a)=>{if(HOME.test(k)){if(k!='linkCode'&&k!='linkOpen')toast('את זה עושים במחשב עצמו');return''}if(READ.test(k)||NOW.test(k)){const r=call(k,a);if(NOW.test(k))setTimeout(fresh,30);return r}post(k,a).then(()=>fresh()).catch(()=>bad(true))})});
let es,lost=false;const listen=()=>{es=new EventSource('/events?k='+KEY);es.onmessage=e=>{const d=JSON.parse(e.data);
 if(d.type=='check'){if(d.away)Desk.check(d);return}if(d.type=='pair'){if(d.away)Desk.pair(d);return}
 if(d.type=='note')return toast(d.t);if(d.type=='state'&&!d.s)return void fresh();if(d.type=='begin')patch({busy:true});if(d.type=='end')patch({busy:false});
 try{Desk.live(d)}catch(x){}if(window.Q)Q.on(d);if(d.type=='app')setTimeout(()=>Desk.show(d.id,d.name),0)};
 es.onerror=()=>{lost=true;bad(true);if(es.readyState==2)setTimeout(listen,2500)};es.onopen=()=>{bad(false);if(lost){lost=false;fresh();try{Q.reload()}catch(x){}}}};listen();
document.addEventListener('visibilitychange',()=>{if(!document.hidden)fresh()});
/* a game that nobody sees stands still, and one that was closed during the work does not jump up again */
addEventListener('load',()=>{const d=document.getElementById('desk');if(!d)return;let tap=0,shut=false;addEventListener('pointerdown',()=>{tap=Date.now()},true);
 const say=m=>{const f=d.querySelector('iframe:not(.pre)');try{f&&f.contentWindow.postMessage({qiuDo:m},'*')}catch(e){}};
 new MutationObserver(()=>{const by=Date.now()-tap<900;if(d.hidden){say('pause');if(window.farShut||by)shut=true;window.farShut=false}else if(shut&&!by&&S.busy){d.hidden=true;document.body.classList.remove('split')}else{shut=false;say('play')}}).observe(d,{attributes:true,attributeFilter:['hidden']});
 const b=window.farBack;if(b)window.farBack=()=>{const was=!d.hidden,r=b();if(was&&d.hidden)window.farShut=true;return r}});
})();
