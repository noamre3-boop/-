/* The screen was written for the phone. Here it talks to the program on this computer instead. */
(()=>{
const call=(k,a)=>{const x=new XMLHttpRequest();x.open('POST','/n/'+k,false);x.setRequestHeader('X-Key',KEY);x.send(JSON.stringify(a));return x.status==200?x.responseText:''};
const post=(k,a)=>fetch('/n/'+k,{method:'POST',headers:{'X-Key':KEY},body:JSON.stringify(a)}).then(r=>r.text());
const READ=/^(state|chat|chats|seek|source|problems|linkOpen|linkCode|startUse|phones|skills|lessons|projects|acts|appUrl|info|learned|freeNow|freeFiles|freeFile|exams|airNow|airClose|mapOf|measured|ext|extSave)$/,NOW=/^(open|fresh|drop|name|pin|set|flag|forget)$/;
const own={
 app(id,name){Desk.show(id,name)},
 copy(t){navigator.clipboard.writeText(t).then(()=>Q.toast('הועתק'))},
 shareText(t){navigator.clipboard.writeText(t).then(()=>Q.toast('הועתק'))},
 pick(){const i=document.createElement('input');i.type='file';i.accept='image/*';i.multiple=true;i.onchange=()=>[...i.files].slice(0,3).forEach(Desk.picture);i.click()},
 pickDoc(){const i=document.createElement('input');i.type='file';i.accept='.txt,.md,.csv,.json,.html,.js,.css,.py,.java,.log';i.onchange=async()=>{const f=i.files[0];if(!f)return;const t=(await f.text()).slice(0,24000);Q.about('הקובץ '+f.name+':\n'+t)};i.click()},
 speak(t){const u=new SpeechSynthesisUtterance(t.replace(/[*#`|]/g,''));u.lang=/[א-ת]/.test(t)?'he-IL':'en-US';speechSynthesis.cancel();speechSynthesis.speak(u)},hush(){speechSynthesis.cancel()},
 listen(){Q.heard('',true,'הקלטת קול עוד לא קיימת במחשב')},tick(){},awake(){},
};
window.N=new Proxy(own,{get:(t,k)=>t[k]||((...a)=>READ.test(k)?call(k,a):NOW.test(k)?call(k,a):void post(k,a))});
const es=new EventSource('/events?k='+KEY);es.onmessage=e=>{const d=JSON.parse(e.data);if(d.type=='check')return Desk.check(d);if(d.type=='pair')return Desk.pair(d);if(d.type=='note')return Q.toast(d.t);try{Desk.live(d)}catch(e){}if(window.Q)Q.on(d);if(d.type=='app')setTimeout(()=>Desk.show(d.id,d.name),0)};
let lost=0;es.onerror=()=>{if(++lost==4)document.body.insertAdjacentHTML('beforeend','<div id="gone">קיו נסגר. אפשר לפתוח אותו שוב מהקובץ Qiu.bat</div>')};es.onopen=()=>{lost=0;const g=document.getElementById('gone');if(g)g.remove()};
})();
