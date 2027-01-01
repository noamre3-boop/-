/* What Qiu does while it learns or sits an exam: its thoughts as whole sentences, what it reads, the code as it grows, every try with its picture and mark, and the numbers of the computer. */
(()=>{
const el=document.createElement('section');el.id='lv';el.hidden=true;el.setAttribute('aria-label','מה קיו עושה עכשיו');
el.innerHTML=`<div class="lh"><b id="lvT">לומד</b><span id="lvS"></span><button id="lvA">כל המחשבות</button><button id="lvX">להקטין</button></div>
<div class="lg"><div class="lw"><div id="lvMain"><canvas id="lvC" width="900" height="520"></canvas><img id="lvI" alt="" hidden><div id="lvCap"></div></div><ol id="lvR" aria-label="ניסיונות"></ol></div>
<div class="lt"><p id="lvQ" dir="auto"></p><ul id="lvP"></ul><div id="lvW"></div></div>
<div class="lm" id="lvM"></div></div><pre id="lvL" hidden dir="auto"></pre>`;
document.body.appendChild(el);const $=q=>el.querySelector(q),esc=t=>String(t).replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
let fresh=true,on=false,said='',log='',old=[],wait=[],code='',lines=0,t0=0,shots=[],small=false,drawn=0,x=14,y=14,showing=0;
const pill=document.createElement('button');pill.id='lvB';pill.hidden=true;pill.textContent='לראות מה קיו עושה';document.body.appendChild(pill);
const size=s=>{small=s;el.hidden=!on||s;pill.hidden=!on||!s};$('#lvX').onclick=()=>size(true);pill.onclick=()=>size(false);$('#lvA').onclick=()=>{const l=$('#lvL');l.hidden=!l.hidden;l.textContent=log;l.scrollTop=1e9;$('#lvA').textContent=l.hidden?'כל המחשבות':'חזרה'};
/* thoughts: one whole sentence at a time, long enough to read */
const think=t=>{log=(log+t).slice(-60000);said+=t;let m;while((m=said.match(/^([\s\S]*?[.!?:\n])(\s+|$)/))&&m[0].length<said.length){const s=m[1].replace(/[*`#]/g,'').trim();said=said.slice(m[0].length);if(s.length>18)wait.push(s.slice(0,240))}if(wait.length>4)wait=wait.slice(-3)};
const speak=()=>{if(!on||!wait.length||Date.now()-showing<1700)return;showing=Date.now();const q=$('#lvQ');if(q.textContent)old.unshift(q.textContent);old=old.slice(0,4);q.textContent=wait.shift();q.classList.remove('new');void q.offsetWidth;q.classList.add('new');$('#lvP').innerHTML=old.map(s=>`<li dir="auto">${esc(s)}</li>`).join('')};
/* the code as a map: one bar for each line, coloured by what it does */
const C=$('#lvC'),g=C.getContext('2d'),TINT=[[/^\s*(\/\/|\/\*|\*)/,'#4a5f59'],[/THREE|K\.\w+/,'#4fd1b5'],[/function|=>|class /,'#e3b04b'],[/for|while|if|else|switch/,'#8fb4ff'],[/fillRect|arc\(|stroke|fill|draw/,'#f08a6b'],[/^\s*<|style|color/,'#c79bf2']];
const clear=()=>{g.fillStyle='#0d1413';g.fillRect(0,0,900,520);x=14;y=14;drawn=0;code='';lines=0};
const write=t=>{code+=t;const l=code.split('\n');code=l.pop();for(const s of l){lines++;const n=s.trim().length;if(n){const c=(TINT.find(k=>k[0].test(s))||[0,'#7d918b'])[1],ind=Math.min(60,(s.length-s.trimStart().length)*4);g.fillStyle=c;g.fillRect(x+ind,y,Math.max(5,Math.min(205-ind,n*2.3)),4)}y+=7;if(y>508){y=14;x+=222;if(x>700){const im=g.getImageData(222,0,678,520);clearHalf(im)}}}};
const clearHalf=im=>{const n=lines;g.fillStyle='#0d1413';g.fillRect(0,0,900,520);g.putImageData(im,0,0);x=680;y=14;lines=n};
const main=(pic,cap)=>{$('#lvI').hidden=!pic;C.hidden=!!pic;if(pic)$('#lvI').src=pic;$('#lvCap').textContent=cap};
const tries=()=>{$('#lvR').innerHTML=shots.slice(-7).map(s=>`<li>${s.img?`<img src="${esc(s.img)}" alt="">`:'<i></i>'}<b class="${s.v>=75?'hi':s.v<50?'lo':''}">${Math.round(s.v)}</b></li>`).join('')};
/* numbers */
const H={},M=[['v','מהירות','טוק׳/שנ׳',120],['gu','כרטיס מסך','%',100],['gm','זיכרון הכרטיס','GB',8],['ram','זיכרון המחשב','GB',16],['cpu','מעבד','%',100],['gt','חום הכרטיס','°',95],['w','חשמל לכרטיס','W',130],['n','טוקנים בתשובה','',0]];
$('#lvM').innerHTML=M.map(m=>`<div class="mt" data-k="${m[0]}"><span>${m[1]}</span><b>-</b><small>${m[2]}</small><svg viewBox="0 0 120 30" preserveAspectRatio="none"><path/></svg></div>`).join('');
const meter=d=>{for(const[k,,,top]of M){if(d[k]==null)continue;const e=$(`[data-k=${k}]`),h=H[k]=H[k]||[];h.push(+d[k]);if(h.length>60)h.shift();e.querySelector('b').textContent=+d[k]>=100||k=='gt'||k=='gu'||k=='cpu'||k=='w'||k=='n'?Math.round(d[k]):(+d[k]).toFixed(1);if(k=='gm'&&d.gmAll)e.querySelector('small').textContent='מתוך '+d.gmAll+' GB';if(k=='ram'&&d.ramAll)e.querySelector('small').textContent='מתוך '+d.ramAll+' GB';const mx=top||Math.max(1,...h);e.querySelector('path').setAttribute('d',h.map((v,i)=>(i?'L':'M')+(120-(h.length-1-i)*2)+' '+(29-Math.min(1,v/mx)*27).toFixed(1)).join(''))}};
const clock=()=>{if(!on)return;const s=Math.floor((Date.now()-t0)/1000);const md=(window.lvModel&&lvModel())||'';$('#lvS').textContent=(md?md+'   ':'')+Math.floor(s/60)+':'+String(s%60).padStart(2,'0');speak()};setInterval(clock,400);
const box=(t,h)=>{const w=$('#lvW');for(const o of [...w.children])if(t!='קורא'&&o.firstChild.textContent==t)o.remove();const e=document.createElement('div');e.className='lb';e.innerHTML=`<span>${t}</span>${h}`;w.prepend(e);while(w.children.length>4)w.lastChild.remove()};
const live0=Desk.live;Desk.live=d=>{
 if(d.type=='learning'){on=true;t0=Date.now();said=log='';old=[];wait=[];shots=[];$('#lvQ').textContent='מתחיל';$('#lvP').innerHTML=$('#lvW').innerHTML='';tries();clear();main('','');size(matchMedia('(max-width:760px)').matches)}
 if(d.type=='meter')meter(d);
 if(on){if(d.type=='stage')$('#lvT').textContent=d.t;if(d.type=='end'){on=false;el.hidden=pill.hidden=true}
  if(d.type=='lab'){const k=d.k;if(k=='think')think(d.t);else if(k=='write'){if(fresh){fresh=false;clear();main('','')}write(d.t);$('#lvCap').textContent=lines+' שורות קוד'}else if(k=='pace')meter({v:d.v,n:d.n});else if(k=='new'){fresh=true;said+='\n';log+='\n\n'}
   else if(k=='ask')box('מחפש באינטרנט',`<p dir="auto">${esc(d.t)}</p>`);else if(k=='site')box('קורא',`<p dir="ltr">${esc(d.t)}</p>`);else if(k=='mark'){const q=$('#lvW .mk');const h=`<i class="${d.ok?'hi':'lo'}" style="font-style:normal;margin-inline-end:10px;color:${d.ok?'#4fd1b5':'#f08a6b'}">${d.ok?'✓':'✗'} ${esc(d.t)}</i>`;if(q&&q.children.length<8)q.insertAdjacentHTML('beforeend',h);else box('המבחן של הסביבה',`<p class="mk">${h}</p>`)}else if(k=='goal')box('המטרה שבחר',`<p dir="auto">${esc(d.t)}</p>`);else if(k=='do')box('עושה עכשיו',`<p dir="auto">${esc(d.t)}</p>`);else if(k=='out')box('מה יצא',`<pre dir="ltr" style="white-space:pre-wrap;max-height:9em;overflow:auto;margin:0;font-size:12px">${esc(d.t)}</pre>`);else if(k=='idea')box('הרעיון שלו',`<p dir="auto">${esc(d.t)}</p>`);
   else if(k=='shot'){shots.push({img:d.img,v:d.v});tries();main(d.img,'ציון '+Math.round(d.v)+' מתוך 100');const f=(d.t||'').trim();if(f)box('מה הבדיקה מצאה',`<p dir="auto">${esc(f.slice(0,260))}</p>`)}
   else if(k=='verdict')box(d.ok?'שמר את זה':'לא שמר',`<p dir="auto">${esc(d.t)}</p><div class="ba"><i style="width:${Math.min(100,d.a)}%"></i><i class="${d.ok?'hi':'lo'}" style="width:${Math.min(100,d.b)}%"></i></div>`);return}}
 live0(d)};
window.LabView={say:think};
})();
