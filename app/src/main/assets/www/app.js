'use strict';
const $=(s,r=document)=>r.querySelector(s),esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const I={chat:'<path d="M4 5h16v11H9l-5 4z"/>',auto:'<circle cx="12" cy="13" r="7.5"/><path d="M12 9v4l2.5 2M5 3 2.5 5.5M19 3l2.5 2.5"/>',link:'<path d="M9 7V3M15 7V3M6 7h12v4a6 6 0 0 1-12 0zM12 17v4"/>',set:'<path d="M4 7h9M17 7h3M4 17h3M11 17h9"/><circle cx="15" cy="7" r="2"/><circle cx="9" cy="17" r="2"/>',
hist:'<path d="M4 6h16M4 12h16M4 18h10"/>',plus:'<path d="M12 5v14M5 12h14"/>',mic:'<rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5 11a7 7 0 0 0 14 0M12 18v3"/>',up:'<path d="M12 19V5M6 11l6-6 6 6"/>',halt:'<rect x="7" y="7" width="10" height="10" rx="1.5" fill="currentColor"/>',pic:'<rect x="3" y="5" width="18" height="14" rx="2"/><path d="m4 17 5-5 4 4 3-3 4 4"/>',
feed:'<rect x="6" y="4" width="15" height="16" rx="2.5"/><path d="M6 9H4.5A1.5 1.5 0 0 0 3 10.500V18a2 2 0 0 0 2 2h3M10 9h7M10 13h7M10 16.500h4"/>',idea:'<path d="M8.500 15.500a6.500 6.500 0 1 1 7 0V18h-7zM10 21h4"/>',play:'<path d="M8 5v14l11-7z"/>',copy:'<rect x="8" y="8" width="12" height="12" rx="2"/><path d="M16 5H5v11"/>',say:'<path d="M4 10v4h4l5 4V6L8 10zM17 9a4 4 0 0 1 0 6"/>',x:'<path d="M6 6l12 12M18 6 6 18"/>'};
const ic=n=>`<svg viewBox="0 0 24 24" aria-hidden="true">${I[n]}</svg>`;
/* our own character: a round Q whose tail is its arm. Its face shows what the model is doing */
const FACE=`<svg viewBox="0 0 100 100" aria-hidden="true"><path class="tail" d="M66 66 84 88"/><circle class="body" cx="50" cy="48" r="38"/><ellipse class="mask" cx="50" cy="47" rx="27" ry="20"/><g class="eyes"><circle cx="40" cy="46" r="4.500"/><circle cx="60" cy="46" r="4.500"/></g><path class="mouth" d="M45 55q5 4 10 0"/></svg>`;
let S={},view=[],cid='',pics=[],deep=false,talking=false,live=null,tab='chat',updUrl='',openTool=new Set();
const gb=n=>(n/1e9).toFixed(1);

function md(t){
  const blocks=[];t=String(t).replace(/```\w*\n?([\s\S]*?)(```|$)/g,(m,c)=>{blocks.push(`<pre><code>${esc(c.trimEnd())}</code></pre>`);return `\n\u0001${blocks.length-1}\u0001\n`});
  const inl=s=>{const L=[];s=esc(s).replace(/`([^`]+)`/g,(m,c)=>{L.push(`<code>${c}</code>`);return `\u0002${L.length-1}\u0002`})
    .replace(/\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g,(m,a,u)=>{L.push(`<a href="${u}">${a}</a>`);return `\u0002${L.length-1}\u0002`})
    .replace(/https?:\/\/[^\s<\u0002)]+/g,u=>{L.push(`<a href="${u}">${u.replace(/^https?:\/\/(www\.)?/,'').slice(0,42)}</a>`);return `\u0002${L.length-1}\u0002`})
    .replace(/\*\*([^*]+)\*\*/g,'<b>$1</b>').replace(/(^|\s)\*([^*\s][^*]*)\*/g,'$1<i>$2</i>');return s.replace(/\u0002(\d+)\u0002/g,(m,i)=>L[i])};
  let o='',list='',tb=[];const endL=()=>{if(list){o+=`</${list}>`;list=''}},endT=()=>{if(tb.length){o+='<table>'+tb.map((r,i)=>'<tr>'+r.map(c=>`<${i?'td':'th'}>${inl(c)}</${i?'td':'th'}>`).join('')+'</tr>').join('')+'</table>';tb=[]}};
  for(const l of t.split('\n')){let m;
    if(/^\s*\|.*\|\s*$/.test(l)){endL();if(!/^[\s|:-]+$/.test(l))tb.push(l.trim().slice(1,-1).split('|').map(x=>x.trim()));continue}endT();
    if(m=l.match(/^\u0001(\d+)\u0001$/)){endL();o+=blocks[m[1]]}
    else if(m=l.match(/^#{1,6}\s+(.*)/)){endL();o+=`<h3>${inl(m[1])}</h3>`}
    else if(m=l.match(/^\s*[-*•]\s+(.*)/)){if(list!='ul'){endL();o+='<ul>';list='ul'}o+=`<li>${inl(m[1])}</li>`}
    else if(m=l.match(/^\s*(\d+)[.)]\s+(.*)/)){if(list!='ol'){endL();o+=`<ol start="${m[1]}">`;list='ol'}o+=`<li>${inl(m[2])}</li>`}
    else if(!l.trim())endL();else{endL();o+=`<p>${inl(l)}</p>`}}
  endL();endT();return o}

/* ---------- chat ---------- */
let TRY=['תזכיר לי כל בוקר ב-7:30 מה יש לי ביומן','תפתח וואטסאפ ותסכם לי מה לא קראתי','מה מזג האוויר מחר, ומתי כדאי לצאת לרוץ?','תנווט אותי לתחנת הדלק הקרובה'];
function drawChat(){
  $('#box').hidden=!S.ready&&!view.length;
  if(S.lite)TRY[1]='מה החדשות הכי חשובות היום? עם מקורות';
  const g=$('#log');
  if(!view.length&&!live){g.innerHTML=S.ready?`<div class="hello"><h1>מה לעשות בשבילך?</h1><p class="dim">${esc(S.model||'Qwen4 35B')} רץ כאן בטלפון. לכתוב, לדבר או לבחור:</p>${(S.mail||{}).user?'':`<button class="made" id="hM">${ic('link')}<span><b>לחבר את המייל</b><span class="sm">ואז קיו יסכם לך כל בוקר</span></span></button>`}<div>${TRY.map(t=>`<button class="try">${t}</button>`).join('')}</div></div>`:setupHtml();bindSetup();
    if($('#hM'))$('#hM').onclick=()=>{go('link');mailSheet()};g.querySelectorAll('.try').forEach(b=>b.onclick=()=>{$('#t').value=b.textContent;grow();$('#t').focus()});return}
  let h='';view.forEach((v,i)=>{h+=item(v,i)});
  {const t=view[view.length-1],o=live&&t&&/^(tool|say)$/.test(t.k);g.innerHTML=h+(o?'<div id="live"></div></div>':'<div id="live"></div>')};drawLive();g.scrollTop=g.scrollHeight}
function item(v,i){
  const p=view[i-1],n=view[i+1],T=x=>x&&/^(tool|say)$/.test(x.k),now=v.ok===undefined&&live;
  if(v.k=='user')return `<div class="me">${(v.images||[]).map(s=>`<img src="${esc(s)}" alt="">`).join('')}${esc(v.text)}</div>`;
  if(T(v))return `${T(p)?'':'<div class="steps">'}<div class="stop ${T(p)?'':'first'} ${T(n)||live&&!n&&!now?'':'last'} ${v.ok===false?'fail':''} ${v.k=='tool'&&now?'live':''}">${v.k=='say'?esc(v.text):`<button class="l" data-i="${i}">${esc(v.line)}</button>${openTool.has(i)&&v.text?`<pre>${esc(v.text)}</pre>`:''}`}</div>${T(n)||live&&!n?'':'</div>'}`;
  if(v.k=='app')return `<button class="made" data-a="${esc(v.id)}" data-n="${esc(v.name)}">${ic('play')}<span><b>${esc(v.name)}</b><span class="sm">לפתוח את האפליקציה</span></span></button>`;
  if(v.k=='answer')return `<div class="ans">${md(v.text)}</div><div class="acts"><button data-c="${i}" aria-label="העתק">${ic('copy')}</button><button data-s="${i}" aria-label="הקרא">${ic('say')}</button>${v.tps>0?`<span class="num">${(+v.tps).toFixed(0)} tok/s</span>`:''}</div>`;
  if(v.k=='stopped')return `<div class="dim sm" style="margin:8px 6px">${esc(v.text)}</div>`;
  return `<div class="err">${esc(v.text)}</div>`}
function drawLive(){const e=$('#live');if(!e)return;if(!live){e.innerHTML='';return}
  const last=view[view.length-1],tool=last&&last.k=='tool';
  if(tool&&last.ok===undefined){e.innerHTML='';return}
  e.innerHTML=live.text&&!/^\s*<tool/.test(live.text)?`<div class="ans">${md(live.text.replace(/<tool_call>[\s\S]*$/,''))}</div>`:`${/^(tool|say)$/.test((last||{}).k)?'':'<div class="steps">'}<div class="stop live last ${/^(tool|say)$/.test((last||{}).k)?'':'first'}">${live.th?`<div class="think">${esc(live.th.slice(-260))}</div>`:S.engine=='ON'||S.engineUrl?'חושב':'מעיר את המודל. בפעם הראשונה זה לוקח עד דקה'}</div>`+(/^(tool|say)$/.test((last||{}).k)?'':'</div>')}
const near=()=>{const g=$('#log');return g.scrollHeight-g.scrollTop-g.clientHeight<140},down=()=>{const g=$('#log');g.scrollTop=g.scrollHeight};
function need(p){const n=$('#need');if(!p){n.hidden=true;return}n.hidden=false;
  if(p.ask){n.innerHTML=`<b>קיו שואל</b><div class="t">${esc(p.ask)}</div><input id="na" placeholder="התשובה שלך"><div class="row"><button class="y">ענה</button></div>`;const go=()=>{const v=$('#na').value.trim();if(v){N.answer(v);need(null)}};$('.y',n).onclick=go;$('#na').onkeydown=e=>{if(e.key=='Enter')go()}}
  else{n.innerHTML=`<b>${p.hard?'פעולה שאי אפשר לבטל':'לאשר?'}</b><div class="t">${esc(p.line)}</div><div class="row"><button class="y">אשר</button><button class="n">אל תעשה</button></div>`;$('.y',n).onclick=()=>{N.approve(true);need(null)};$('.n',n).onclick=()=>{N.approve(false);need(null)}}}
function send(){
  if(S.busy){N.stop();return}
  const t=$('#t').value.trim();if(!t&&!pics.length)return;
  if(!S.ready){toast('קודם צריך להוריד את המודל');return}
  N.hush();S.busy=true;const im=pics;pics=[];$('#t').value='';grow();drawPics();goBtn();
  N.send(t||'מה רואים בתמונה?',JSON.stringify(im),deep?'low':'none')}
function goBtn(){const b=$('#go');b.className='ic'+(S.busy?' halt':'');b.innerHTML=ic(S.busy?'halt':'up');b.setAttribute('aria-label',S.busy?'עצור':'שלח')}
function grow(){const t=$('#t');t.style.height='auto';t.style.height=Math.min(150,t.scrollHeight)+'px'}
function drawPics(){$('#pics').innerHTML=pics.map((p,i)=>`<button data-p="${i}" aria-label="הסר תמונה"><img src="${p}" alt=""></button>`).join('');$('#pics').hidden=!pics.length}

/* ---------- choosing a model ---------- */
const MOD=[['G4','Gemma 4 E4B','מומלץ. עברית טובה, עם ראייה','6.0'],['G2','Gemma 4 E2B','קטן ומהיר יותר, עם ראייה','4.1'],['S4','Qwen3.5 4B','קטן, עם ראייה','3.4'],['M','Qwen4 35B','ניסיוני. דחוס מאוד, ונתקע לפעמים','14.8']];
let found;
const modList=()=>`${(S.mine||[]).map((m,i)=>`<div class="item pick ${S.tier=='local'&&S.localPath==m.path?'on':''}"><i data-mi="${i}"></i><div data-mi="${i}"><b>${esc(m.name)}</b><span class="dim sm">מיובא, ${m.gb.toFixed(1)} ג׳יגה${m.eyes?', עם ראייה':''}</span></div><button class="ic" data-mx="${i}" aria-label="מחק את ${esc(m.name)}">${ic('x')}</button></div>`).join('')}
  <button class="item pick" data-md="local"><i class="plus">${ic('plus')}</i><div><b>ייבוא מודל מהטלפון</b><span class="dim sm">קיו מוצא לבד את הקבצים ומעתיק אליו</span></div></button>
  ${MOD.map(m=>`<button class="item pick ${S.tier==m[0]?'on':''}" data-md="${m[0]}"><i></i><div><b>${m[1]}</b><span class="dim sm">${m[2]}</span></div><span class="dim sm">${(S.have||[]).includes(m[0])?'מותקן':`<span class="num">${m[3]}</span> ג׳יגה`}</span></button>`).join('')}`;
const redraw=()=>{pull();if(tab=='set')drawSet();else drawChat()};
function bindMod(){document.querySelectorAll('[data-md]').forEach(b=>b.onclick=()=>{const m=b.dataset.md;if(m=='local'){localSheet();return}if(S.dl&&S.dl.on)return toast('קודם להשהות את ההורדה');if(S.busy)return toast('קיו באמצע משימה');N.set('tier',m);redraw()});
  document.querySelectorAll('[data-mi]').forEach(b=>b.onclick=()=>{const m=S.mine[b.dataset.mi];if(S.busy)return toast('קיו באמצע משימה');N.useLocal(m.path,m.eyes,m.name);setTimeout(redraw,200)});
  document.querySelectorAll('[data-mx]').forEach(b=>b.onclick=()=>{const m=S.mine[b.dataset.mx];sheet(`<h1>למחוק את ${esc(m.name)}?</h1><p>העותק שבתוך קיו יימחק. הקובץ המקורי בטלפון נשאר.</p><button class="btn bad" id="yW">מחק</button><button class="btn q" id="nW">השאר</button>`);$('#yW').onclick=()=>{N.dropMine(m.path);close();setTimeout(redraw,400)};$('#nW').onclick=close})}
function localSheet(){found=undefined;sheet('<h1>ייבוא מודל</h1><p>מחפש קובצי מודל.</p>');N.scan()}
function drawFound(l){if(l===null){sheet(`<h1>ייבוא מודל</h1><p>כדי למצוא מודלים לבד, קיו צריך גישה לקבצים. אפשר גם לבחור קובץ אחד.</p><button class="btn" id="lG">תן גישה וחפש</button><button class="btn q" id="lP">בחר קובץ</button>`);$('#lG').onclick=()=>{N.grant('files');close();waitScan=true}}
  else{l=l.filter(m=>!m.path.includes('/files/local/'));sheet(`<h1>ייבוא מודל</h1>${l.map((m,i)=>`<button class="item" data-lf="${i}"><div><b>${esc(m.name)}</b><span class="dim sm">${m.eyes?'עם ראייה':'בלי ראייה'}, <span class="num">${m.gb.toFixed(1)}</span> ג׳יגה</span></div><span class="add">ייבא</span></button>`).join('')||'<p>לא נמצאו קובצי GGUF חדשים בטלפון. מודלים ששמורים בתוך אפליקציה אחרת לא נגישים.</p>'}<button class="btn q" id="lP">בחר קובץ בעצמי</button>`);document.querySelectorAll('[data-lf]').forEach(b=>b.onclick=()=>{const m=l[b.dataset.lf];N.importLocal(m.path,m.eyes);impSheet()})}
  $('#lP').onclick=()=>{close();N.pickModel()}}
let waitScan=false,impOpen=false;
function impSheet(){impOpen=true;sheet(`<h1>מייבא לתוך קיו</h1><p id="iN" class="ltr"></p><div class="track"><i id="iB"></i></div><p id="iT" class="dim sm" style="margin-top:10px"></p><button class="btn q" id="iX">בטל</button>`);$('#iX').onclick=()=>{N.importStop();impOpen=false;close()}}
function drawImp(){const p=S.imp||{};if(!p.name){if(impOpen){impOpen=false;close()}return}if(!impOpen&&$('#sheet').hidden)impSheet();if($('#iB')){$('#iN').textContent=p.name;$('#iB').style.width=(p.total?p.done/p.total*100:0)+'%';$('#iT').textContent=`${gb(p.done)} מתוך ${gb(p.total)} ג׳יגה`}}

/* ---------- first run ---------- */
function setupHtml(){const d=S.dl||{},p=d.total?d.done/d.total*100:0,room=S.free-(d.total-d.done)>2e9;
  return `<div class="hello">${d.on||d.done>0?`<h1>${esc(S.model)} בתוך הטלפון שלך</h1>`:`<h1>איזה מודל לשים בטלפון?</h1>`}${d.on?'':modList()}
  <div class="dl" ${d.on||d.done>0?'':'hidden'}><div class="row" style="align-items:flex-end;margin-bottom:12px"><span class="big num">${p.toFixed(p&&p<10?1:0)}%</span><span class="sp"></span><span class="dim sm"><span class="num">${gb(d.done||0)}</span> מתוך <span class="num">${gb(d.total||0)}</span> ג׳יגה${d.on&&d.speed>1e5?`<br><span class="num">${(d.speed/1e6).toFixed(0)}</span> מגה בשנייה, עוד ${left(d)}`:''}</span></div><div class="track"><i style="width:${p}%"></i></div></div>
  ${d.error?`<div class="err">${esc(d.error)}</div>`:''}${!room&&!d.on?`<div class="err">פנוי בטלפון ${gb(S.free)} ג׳יגה. צריך לפנות עוד מקום לפני ההורדה.</div>`:''}
  ${d.on?`<p class="dim sm">${d.phase=='verify'?'בודק שהקובץ ירד שלם.':'אפשר לצאת מהאפליקציה. ההורדה ממשיכה ברקע.'}</p><button class="btn q" id="dlP">השהה</button>`:`<p class="dim sm">כדאי להתחבר ל-Wi-Fi ולמטען. אם החיבור נופל, ההורדה ממשיכה מאותה נקודה.</p><button class="btn" id="dlG">${d.done>0?'המשך הורדה':'הורד את '+esc(S.model)}</button>`}</div>`}
const left=d=>{const m=Math.ceil((d.total-d.done)/d.speed/60);return m>90?(m/60).toFixed(1)+' שעות':m+' דקות'};
function bindSetup(){bindMod();const a=$('#dlG'),b=$('#dlP');if(a)a.onclick=()=>{if(S.perms&&!S.perms.find(p=>p.id=='post').on)N.grant('post');N.download();setTimeout(pull,400)};if(b)b.onclick=()=>{N.pause();setTimeout(pull,600)}}

/* ---------- automations ---------- */
const DAYS=['א','ב','ג','ד','ה','ו','ש'],WH={once:'פעם אחת',daily:'כל יום',weekly:'בימים קבועים',every:'כל כמה זמן',notification:'כשמגיעה התראה'};
function when(a){return a.when=='every'?`כל ${a.minutes||60} דקות`:a.when=='notification'?`כשמגיעה התראה${a.app?' מ-'+esc(a.app):''}${a.contains?' עם "'+esc(a.contains)+'"':''}`:a.when=='weekly'?`ימים ${String(a.days||'0').split(',').map(d=>DAYS[+d]).join(', ')} ב-${esc(a.time)}`:`${WH[a.when]} ב-${esc(a.time)}`}
function drawAuto(){const l=S.autos||[];$('#pAuto').innerHTML=`<h1>משימות</h1><p class="dim">קיו עושה את זה לבד ושולח לך עדכון. שליחה, קנייה ומחיקה עדיין מחכות לאישור.</p>${l.map(a=>`<div class="item"><div data-e="${a.id}"><b>${esc(a.title)}</b><span class="dim sm">${when(a)}</span></div><button class="sw ${a.on!==false?'on':''}" data-o="${a.id}" role="switch" aria-checked="${a.on!==false}" aria-label="${esc(a.title)}"></button></div>`).join('')||'<p style="margin-top:26px">אין עדיין משימות. אפשר גם לבקש בשיחה: "כל בוקר ב-8 תגיד לי מה החדשות".</p>'}<button class="btn" id="aN">משימה חדשה</button>`;
  $('#aN').onclick=()=>editAuto({when:'daily',time:'08:00',days:'0,1,2,3,4'});
  document.querySelectorAll('[data-e]').forEach(b=>b.onclick=()=>editAuto({...l.find(a=>a.id==b.dataset.e)}));
  document.querySelectorAll('[data-o]').forEach(b=>b.onclick=()=>{N.autoOn(+b.dataset.o,!b.classList.contains('on'));pull()})}
function editAuto(a){const draw=()=>{sheet(`<h1>${a.id?'עריכה':'משימה חדשה'}</h1><div class="f"><label>מה לעשות</label><textarea id="fP" rows="3" placeholder="תבדוק את היומן ואת מזג האוויר ותסכם לי את היום">${esc(a.prompt||'')}</textarea></div>
  <div class="f"><label>מתי</label><select id="fW">${Object.entries(WH).map(([k,v])=>`<option value="${k}" ${a.when==k?'selected':''}>${v}</option>`).join('')}</select></div>
  ${a.when=='weekly'?`<div class="seg">${DAYS.map((d,i)=>`<button data-d="${i}" class="${String(a.days||'').split(',').includes(''+i)?'on':''}">${d}</button>`).join('')}</div>`:''}
  ${/daily|weekly/.test(a.when)?`<div class="f"><label>שעה</label><input id="fT" type="time" value="${esc((a.time||'08:00').slice(-5))}"></div>`:''}${a.when=='once'?`<div class="f"><label>תאריך ושעה</label><input id="fT" type="datetime-local" value="${esc((a.time||'').replace(' ','T'))}"></div>`:''}
  ${a.when=='every'?`<div class="f"><label>כל כמה דקות (לפחות 15)</label><input id="fM" type="number" min="15" value="${a.minutes||60}"></div>`:''}${a.when=='notification'?`<div class="f"><label>מאיזו אפליקציה (אפשר להשאיר ריק)</label><input id="fA" value="${esc(a.app||'')}" placeholder="וואטסאפ"></div><div class="f"><label>רק אם כתוב בה</label><input id="fC" value="${esc(a.contains||'')}"></div>`:''}
  <button class="btn" id="fS">שמור</button>${a.id?'<button class="btn q" id="fR">הרץ עכשיו</button><button class="btn bad" id="fD">מחק</button>':''}`);
  const grab=()=>{a.prompt=$('#fP').value;if($('#fT'))a.time=$('#fT').value.replace('T',' ');if($('#fM'))a.minutes=+$('#fM').value;if($('#fA')){a.app=$('#fA').value;a.contains=$('#fC').value}};
  $('#fW').onchange=e=>{grab();a.when=e.target.value;draw()};document.querySelectorAll('[data-d]').forEach(b=>b.onclick=()=>{grab();const s=new Set(String(a.days||'').split(',').filter(Boolean));s.has(b.dataset.d)?s.delete(b.dataset.d):s.add(b.dataset.d);a.days=[...s].sort().join(',');draw()});
  $('#fS').onclick=()=>{grab();a.title=a.prompt.slice(0,40);delete a.next;const e=N.autoSave(JSON.stringify(a));if(e)toast(e);else{close();pull()}};if(a.id){$('#fR').onclick=()=>{N.autoRun(a.id);close();toast('רץ ברקע. התוצאה תגיע בהתראה')};$('#fD').onclick=()=>{N.autoDel(a.id);close();pull()}}};draw()}

/* ---------- updates and ideas ---------- */
const ago=t=>{const m=Math.round((Date.now()-t)/60000);return m<1?'עכשיו':m<60?`לפני ${m} דקות`:m<1440?new Date(t).toLocaleTimeString('he-IL',{hour:'2-digit',minute:'2-digit'}):new Date(t).toLocaleDateString('he-IL',{day:'numeric',month:'long'})};
function drawFeed(){const l=S.feed||[];$('#pFeed').innerHTML=`<h1>עדכונים</h1>${l.map((f,i)=>`<article class="post"><button data-w="${esc(f.chat)}"><b>${esc(f.title)}</b><span class="dim sm">${ago(f.ts)}</span></button><div class="ans">${md(f.text)}</div></article>`).join('')||'<p>כאן קיו כותב לך מיוזמתו: סיכום בוקר, הודעות חשובות, מעקב מחירים.</p><button class="btn" id="fI">לבחור מה הוא ישלח</button>'}`;
  if($('#fI'))$('#fI').onclick=()=>go('idea');document.querySelectorAll('[data-w]').forEach(b=>b.onclick=()=>{N.open(b.dataset.w);Q.reload()});if(S.fresh){S.fresh=false;N.flag('fresh',false)}}
const PRO=[['סיכום מיילים','כל יום ב-8:00','daily','08:00','תבדוק את המיילים שלא נקראו מאתמול. תסכם רק מה שחשוב ומה שמחכה לתשובה שלי. תתעלם מפרסומות.',2],['סיכום בוקר','כל יום ב-7:30','daily','07:30','תסכם לי את היום: מה יש ביומן היום, מה מזג האוויר אצלי, ושלוש כותרות חשובות מהחדשות עם מקור. קצר.'],['מה פספסתי','כל יום ב-20:00','daily','20:00','תעבור על ההתראות שלי. מה חשוב ומחכה לתשובה שלי? תתעלם מפרסומות.',1],['מחר ביומן','כל יום ב-21:30','daily','21:30','תבדוק מה יש לי מחר ביומן, ומתי אני צריך לצאת מהבית. אם אין כלום, תגיד במשפט אחד.'],['חדשות AI','ימי ראשון ב-9:00','weekly','09:00','תחפש את חדשות ה-AI הכי חשובות מהשבוע האחרון ותסכם חמש, עם קישור לכל אחת.']];
const ASK=['תבנה לי משחק סנייק עם שיא שנשמר','תבנה לי מחשבון טיפים','תשווה מחירים של אוזניות Sony WH-1000XM6 בישראל','תכין לי תוכנית לימודים לשבוע ותכניס ליומן','מה הקבצים הכי חדשים בתיקיית ההורדות?'];
function drawIdea(){const au=S.autos||[],ap=S.apps||[],ls=PRO.filter(p=>!p[5]||(p[5]==2?(S.mail||{}).user:!S.lite));$('#pIdea').innerHTML=`<h1>רעיונות</h1><h2>שיכתוב לך לבד</h2>${ls.map((p,i)=>{const on=au.find(a=>a.title==p[0]&&a.on!==false);return `<button class="item" data-p2="${i}"><div><b>${p[0]}</b><span class="dim sm">${p[1]}</span></div><span class="sw ${on?'on':''}"></span></button>`}).join('')}
  <h2>האפליקציות שבנית</h2>${ap.map(a=>`<div class="item"><div data-a="${esc(a.id)}" data-n="${esc(a.name)}"><b>${esc(a.name)}</b></div><button class="ic" data-ad="${esc(a.id)}" aria-label="מחק את ${esc(a.name)}">${ic('x')}</button><button class="ic" data-a="${esc(a.id)}" data-n="${esc(a.name)}" aria-label="פתח את ${esc(a.name)}">${ic('play')}</button></div>`).join('')||'<p class="dim sm">מבקשים בשיחה "תבנה לי..." והאפליקציה נשמרת כאן.</p>'}
  <h2>לנסות בשיחה</h2>${ASK.map(t=>`<button class="item" data-tr="${t}"><div>${t}</div></button>`).join('')}`;
  document.querySelectorAll('[data-p2]').forEach(b=>b.onclick=()=>{const p=ls[b.dataset.p2],a=au.find(x=>x.title==p[0]);if(a)N.autoOn(a.id,a.on===false);else{const e=N.autoSave(JSON.stringify({title:p[0],when:p[2],time:p[3],days:'0',prompt:p[4]}));if(e)toast(e)}pull();drawIdea()});
  document.querySelectorAll('#pIdea [data-a]').forEach(b=>b.onclick=()=>N.app(b.dataset.a,b.dataset.n));document.querySelectorAll('[data-ad]').forEach(b=>b.onclick=()=>{N.appDel(b.dataset.ad);pull();drawIdea()});document.querySelectorAll('[data-tr]').forEach(b=>b.onclick=()=>Q.fill(b.dataset.tr))}

/* ---------- connections ---------- */
// how: open = works at once, login = sign in in the browser, key = paste one key, google = needs a client of your own
const CAT=[['Notion','https://mcp.notion.com/mcp','login','דפים, מסמכים ומאגרי מידע'],['Todoist','https://ai.todoist.net/mcp','login','משימות ופרויקטים'],['Linear','https://mcp.linear.app/mcp','login','משימות של צוות פיתוח'],['Canva','https://mcp.canva.com/mcp','login','עיצובים ומצגות'],
['GitHub','https://api.githubcopilot.com/mcp/','key','קוד, בעיות ובקשות מיזוג','https://github.com/settings/personal-access-tokens/new'],['Zapier','https://mcp.zapier.com/api/v1/connect','key','אלפי אפליקציות דרך חיבור אחד','https://mcp.zapier.com'],
['Exa','https://mcp.exa.ai/mcp','open','חיפוש עמוק באינטרנט'],['Hugging Face','https://huggingface.co/mcp','open','מודלים, מאמרים וכלי AI'],
['Gmail','https://gmailmcp.googleapis.com/mcp/v1','google','קריאת מיילים וטיוטות'],['Google Drive','https://drivemcp.googleapis.com/mcp/v1','google','חיפוש וקריאת קבצים']];
let joining='';
function drawLink(){const l=S.mcp||[],has=n=>l.some(m=>m.name.toLowerCase()==n.toLowerCase()),ml=(S.mail||{}).user;$('#pLink').innerHTML=`<h1>חיבורים</h1><p class="dim">בוחרים שירות ונכנסים לחשבון. מאותו רגע קיו משתמש בו בשיחה. שינויים מחכים לאישור שלך.</p>
  ${l.length||ml?`<h2>מחובר</h2>${ml?`<div class="item"><div id="mlO"><b>מייל</b><span class="dim sm">${esc(ml)}, ${S.mail.send?'קריאה ושליחה':'קריאה בלבד'}</span></div><button class="ic" id="mlX" aria-label="נתק מייל">${ic('x')}</button></div>`:''}${l.map((m,i)=>`<div class="item"><div data-t2="${i}"><b>${esc(m.name)}</b><span class="dim sm">${(m.tools||[]).length} פעולות</span></div><button class="ic" data-x="${i}" aria-label="נתק את ${esc(m.name)}">${ic('x')}</button><button class="sw ${m.on!==false?'on':''}" data-m="${i}" role="switch" aria-checked="${m.on!==false}" aria-label="${esc(m.name)}"></button></div>`).join('')}`:''}
  <h2>להוסיף</h2>${ml?'':`<button class="item" id="mlA"><div><b>Gmail ומייל אחר</b><span class="dim sm">לקרוא, לחפש ולענות על מיילים</span></div><span class="add">חבר</span></button>`}${CAT.map((c,i)=>has(c[0])?'':`<button class="item" data-j="${i}"><div><b>${c[0]}</b><span class="dim sm">${c[3]}</span></div><span class="add">${joining==c[0]?'מתחבר':'חבר'}</span></button>`).join('')}<button class="item" id="mO"><div><b>שירות אחר</b><span class="dim sm">כל כתובת MCP</span></div><span class="add">הוסף</span></button>`;
  document.querySelectorAll('[data-j]').forEach(b=>b.onclick=()=>join(CAT[b.dataset.j]));$('#mO').onclick=()=>other();if($('#mlA'))$('#mlA').onclick=mailSheet;if($('#mlX'))$('#mlX').onclick=()=>{N.mailDrop();pull();drawLink()};if($('#mlO'))$('#mlO').onclick=()=>{N.mailSend(!S.mail.send);pull();drawLink();toast(S.mail.send?'קיו יכול לשלוח, אחרי אישור שלך':'קריאה בלבד')};
  document.querySelectorAll('[data-t2]').forEach(b=>b.onclick=()=>{const m=l[b.dataset.t2],mi=+b.dataset.t2;setTimeout(()=>document.querySelectorAll('[data-ro]').forEach(x=>x.onclick=()=>{N.mcpRead(mi,x.dataset.ro=='1');close();pull();drawLink()}));sheet(`<h1>${esc(m.name)}</h1><div class="seg"><button data-ro="1" class="${m.readOnly?'on':''}">קריאה בלבד</button><button data-ro="0" class="${m.readOnly?'':'on'}">גם שינויים, באישור</button></div>${(m.tools||[]).map(t=>`<div class="item"><div><b class="ltr">${esc(t.name)}</b><span class="dim sm">${t.ro?'קריאה בלבד':'מבקש אישור'}</span></div></div>`).join('')}`)});
  document.querySelectorAll('[data-m]').forEach(b=>b.onclick=()=>{N.mcpOn(+b.dataset.m,!b.classList.contains('on'));pull();drawLink()});document.querySelectorAll('[data-x]').forEach(b=>b.onclick=()=>{N.mcpDel(+b.dataset.x);pull();drawLink()})}
function add(n,u,t='',id='',sec=''){joining=n;N.mcpAdd(n,u,t,id,sec);drawLink();sheet(`<h1>מתחבר אל ${esc(n)}</h1><p id="mW">בודק את השירות.</p><button class="btn q" id="mX">בטל</button>`);$('#mX').onclick=()=>{N.mcpCancel();joining='';close();drawLink()}}
function join(c){
  if(c[2]=='key'){sheet(`<h1>${c[0]}</h1><p>צריך מפתח אחד מהאתר של ${c[0]}. יוצרים אותו שם, מעתיקים ומדביקים כאן.</p><button class="btn q" id="kO">פתח את האתר</button><div class="f"><label>מפתח</label><input id="kT" class="ltr" type="password" autocomplete="off"></div><button class="btn" id="kG">חבר</button>`);$('#kO').onclick=()=>N.link(c[4]);$('#kG').onclick=()=>{const v=$('#kT').value.trim();if(!v)return toast('חסר מפתח');add(c[0],c[1],v)}}
  else if(c[2]=='google'){sheet(`<h1>${c[0]}</h1><p>Google דורשת מזהה לקוח משלך. מגדירים פעם אחת, ואז נכנסים עם החשבון.</p><button class="btn q" id="kO">פתח את ההוראות של Google</button><div class="f"><label>Client ID מסוג Desktop</label><input id="kI" class="ltr"></div><div class="f"><label>Client secret</label><input id="kS" class="ltr" type="password" autocomplete="off"></div><button class="btn" id="kG">חבר</button>`);$('#kO').onclick=()=>N.link('https://developers.google.com/workspace/guides/configure-mcp-servers');$('#kG').onclick=()=>{if(!$('#kI').value.trim())return toast('חסר Client ID');add(c[0],c[1],'',$('#kI').value,$('#kS').value)}}
  else add(c[0],c[1])}
function mailSheet(){let snd=false;sheet(`<h1>חיבור מייל</h1><p>ב-Gmail צריך סיסמת אפליקציה: 16 אותיות ש-Google יוצרת רק בשביל קיו. היא דורשת אימות דו-שלבי, ואפשר לבטל אותה מתי שרוצים. הסיסמה נשמרת מוצפנת בטלפון.</p><button class="btn q" id="kO">צור סיסמת אפליקציה ב-Google</button><div class="f"><label>כתובת מייל</label><input id="kI" class="ltr" type="email" autocomplete="off"></div><div class="f"><label>סיסמת אפליקציה</label><input id="kT" class="ltr" type="password" autocomplete="off"></div><button class="item" id="kS"><div><b>לאפשר גם שליחה</b><span class="dim sm">כל מייל מחכה לאישור שלך</span></div><span class="sw"></span></button><button class="btn" id="kG">חבר</button>`);
  $('#kO').onclick=()=>N.link('https://myaccount.google.com/apppasswords');$('#kS').onclick=()=>{snd=!snd;$('#kS .sw').classList.toggle('on',snd)};$('#kG').onclick=()=>{const u=$('#kI').value.trim(),p=$('#kT').value;if(!u||!p)return toast('חסרה כתובת או סיסמה');joining='מייל';sheet('<h1>מתחבר למייל</h1><p>בודק את החיבור.</p>');N.mailAdd(u,p,snd)}}
function actSheet(){const l=JSON.parse(N.acts());sheet(`<h1>מה קיו עשה</h1>${l.map(a=>`<div class="item"><div><span>${esc(a.line)}</span><span class="dim sm">${ago(a.ts)}${a.ok?'':', לא הצליח'}</span></div></div>`).join('')||'<p class="dim">עוד לא נעשו פעולות.</p>'}`)}
function other(){sheet(`<h1>שירות אחר</h1><div class="f"><label>כתובת MCP</label><input id="mU" class="ltr" type="url" placeholder="https://"></div><div class="f"><label>שם</label><input id="mN"></div><div class="f"><label>מפתח, רק אם השירות נתן לך</label><input id="mT" class="ltr" type="password" autocomplete="off"></div><button class="btn" id="mA">חבר</button>`);
  $('#mU').onchange=()=>{try{const h=new URL($('#mU').value).hostname.replace(/^(mcp|api|www)\./,'').split('.')[0];if(!$('#mN').value)$('#mN').value=h[0].toUpperCase()+h.slice(1)}catch(e){}};
  $('#mA').onclick=()=>{const u=$('#mU').value.trim();$('#mU').onchange();if(!/^https?:\/\/.+/.test(u)||!$('#mN').value.trim())return toast('צריך כתובת שמתחילה ב-https');add($('#mN').value.trim(),u,$('#mT').value.trim())}}

/* ---------- settings ---------- */
const seg=(k,v,o)=>`<div class="seg">${o.map(([a,b])=>`<button data-k="${k}" data-v="${a}" class="${v==a?'on':''}">${b}</button>`).join('')}</div>`,sw=(k,t,d,v)=>`<button class="item" data-f="${k}"><div><b>${t}</b><span class="dim sm">${d}</span></div><span class="sw ${v?'on':''}"></span></button>`;
function drawSet(){const d=S.dl||{};$('#pSet').innerHTML=`<h1>הגדרות</h1>${S.lite?'<p class="dim">זו הגרסה הקלה, בלי שליטה במסך ובלי התראות. מתקינים מעליה את המלאה והמודל נשאר.</p>':''}<h2>הרשאות</h2><p class="dim sm">מדליקים רק מה שרוצים שקיו יוכל לעשות.</p>${(S.perms||[]).map(p=>`<button class="item" data-g="${p.id}"><div><b>${p.name}</b><span class="dim sm">${p.why}</span></div><span class="sw ${p.on?'on':''}"></span></button>`).join('')}
  <h2>איך קיו פועל</h2>${sw('auto','בלי לשאול על שליחה','הודעות ושיחות יוצאות מיד. תשלום ומחיקה תמיד מחכים לאישור.',S.auto)}${sw('speak','להקריא תשובות','אחרי שמדברים אליו, הוא עונה בקול.',S.speak)}
  <h2>המודל</h2>${modList()}<p class="dim sm" style="margin-top:12px">${esc(S.model)}, ${S.ready?'מותקן':'עוד לא ירד'}${S.tps>0?`. מהירות אחרונה: <span class="num">${S.tps.toFixed(0)} tok/s</span>`:''}</p>
  ${!S.ready&&S.tier!='local'?'<button class="btn" id="sD">'+(d.on?'להורדה':'הורד')+'</button>':''}${S.ram>=15&&/^[ML]$/.test(S.tier)?seg('tier',S.tier,[['M','רגיל, 14.8 ג׳יגה'],['L','מדויק יותר, 18.4 ג׳יגה']]):''}<div class="f"><label>איזון</label>${seg('mode',S.mode,[['fast','מהיר'],['best','איכות מלאה']])}</div><div class="f"><label>זיכרון שיחה</label>${seg('ctx',S.ctx,[['16384','16K'],['32768','32K'],['65536','64K']])}</div><div class="f"><label>ליבות מעבד</label>${seg('threads',S.threads,[['0','אוטומטי'],['4','4'],['6','6'],['8','8']])}</div><div class="f"><label>לסגור את המודל אחרי</label>${seg('idle',S.idle,[['3','3 דק׳'],['10','10 דק׳'],['60','שעה']])}</div>
  ${sw('gpu','האצה גרפית','אם יש קריסות, לכבות.',S.gpu)}
  <h2>יומן</h2><button class="item" id="sA"><div><b>מה קיו עשה</b><span class="dim sm">כל הפעולות, לפי זמן</span></div></button>
  <h2>מה קיו זוכר</h2>${(S.memory||[]).map((m,i)=>`<div class="item"><div>${esc(m)}</div><button class="ic" data-r="${i}" aria-label="שכח">${ic('x')}</button></div>`).join('')||'<p class="dim sm">עדיין כלום. אפשר להגיד לו "תזכור ש...".</p>'}
  <h2>תקלות</h2><button class="btn q" id="sL">העתק יומן מנוע</button><button class="btn bad" id="sW">מחק את המודל מהטלפון</button><p class="dim sm">קיו <span class="num">${esc(S.version)}</span>. מנוע: Tarkh מאת Ruben Torney, רישיון AGPL-3.0. מודלים קטנים: llama.cpp, רישיון MIT. מודלים: Qwen, Apache-2.0.</p>`;
  bindMod();if($('#sD'))$('#sD').onclick=()=>{if(!d.on)N.download();if(view.length){N.fresh();Q.reload()}go('chat');setTimeout(()=>{pull();drawChat()},400)};
  document.querySelectorAll('[data-g]').forEach(b=>b.onclick=()=>{const id=b.dataset.g;if((id=='eye'||id=='notifs')&&!$('.sw',b).classList.contains('on'))guide(id);else N.grant(id)});
  document.querySelectorAll('[data-f]').forEach(b=>b.onclick=()=>{N.flag(b.dataset.f,!$('.sw',b).classList.contains('on'));pull()});document.querySelectorAll('[data-k]').forEach(b=>b.onclick=()=>{N.set(b.dataset.k,b.dataset.v);pull()});
  document.querySelectorAll('[data-r]').forEach(b=>b.onclick=()=>{N.forget(+b.dataset.r);pull()});$('#sA').onclick=actSheet;$('#sL').onclick=()=>{N.copy(N.log()||'ריק');toast('הועתק')};
  $('#sW').onclick=()=>{sheet(`<h1>למחוק את המודל?</h1><p>כדי להשתמש שוב תצטרך להוריד הכול מחדש.</p><button class="btn bad" id="yW">מחק</button><button class="btn q" id="nW">השאר</button>`);$('#yW').onclick=()=>{N.wipe();close()};$('#nW').onclick=close}}
function guide(id){sheet(`<h1>${id=='eye'?'שליטה במסך':'קריאת התראות'}</h1><p>אנדרואיד חוסם את זה באפליקציות שלא מהחנות, עד שמאשרים פעם אחת:</p><ol><li>לחץ "פתח" ונסה להדליק את קיו. אם מופיע "הגדרה מוגבלת", חזור לכאן.</li><li>לחץ "פרטי האפליקציה", אחר כך שלוש הנקודות למעלה, ואז "אפשר הגדרות מוגבלות".</li><li>חזור ולחץ "פתח" שוב${id=='eye'?', בחר "אפליקציות מותקנות", ואז קיו':''}.</li></ol><button class="btn" id="g1">פתח</button><button class="btn q" id="g2">פרטי האפליקציה</button>`);$('#g1').onclick=()=>N.grant(id);$('#g2').onclick=()=>N.grant('info')}

/* ---------- frame ---------- */
function sheet(h){const s=$('#sheet');s.innerHTML=`<div>${h}</div>`;s.hidden=false;s.onclick=e=>{if(e.target==s)close()}}
function close(){$('#sheet').hidden=true}
let tT;function toast(t){const e=$('#toast');e.textContent=t;e.hidden=false;clearTimeout(tT);tT=setTimeout(()=>e.hidden=true,3200)}
function go(t){tab=t;document.querySelectorAll('.page').forEach(p=>p.classList.toggle('on',p.id=='p'+t[0].toUpperCase()+t.slice(1)));document.querySelectorAll('nav button').forEach(b=>b.classList.toggle('on',b.dataset.t==t));draw()}
function draw(){({chat:()=>{},feed:drawFeed,idea:drawIdea,auto:drawAuto,link:drawLink,set:drawSet})[tab]()}
function head(){const d=S.dl||{};let c='sleep',t='קיו ישן';if(S.pending){c='wait';t='מחכה לך'}else if(S.busy){c='work';t=S.status||'חושב'}else if(d.on){c='work';t=d.phase=='verify'?'בודק את הקובץ':'מוריד '+Math.floor(d.done/d.total*100)+'%'}else if(S.engine=='ON'||S.ready&&S.engineUrl){c='';t='קיו'}else if(S.engine=='STARTING'){c='work';t='מתעורר'}else if(!S.ready)t='עוד לא ירד';else if(S.engine=='FAILED'){c='bad';t='לא עלה'}
  $('#face').className=c;$('#pill').textContent=t.length>26?t.slice(0,26)+'…':t;document.querySelector('nav [data-t=feed]').classList.toggle('dot',!!S.fresh)}
function pull(){const was=S.ready;S=JSON.parse(N.state());drawImp();if(waitScan&&(S.perms||[]).some(p=>p.id=='files'&&p.on)){waitScan=false;localSheet()}head();goBtn();need(S.pending);if(!view.length&&!live&&(!S.ready||was!==S.ready))drawChat();if(tab!='chat'&&!/INPUT|TEXTAREA|SELECT/.test(document.activeElement.tagName)){if(tab!='link')draw()}}
function hist(){const l=JSON.parse(N.chats());sheet(`<h1>שיחות</h1>${l.map(c=>`<div class="item"><div data-h="${esc(c.id)}"><b>${esc(c.title||'בלי שם')}</b><span class="dim sm">${new Date(c.ts).toLocaleString('he-IL',{day:'numeric',month:'long',hour:'2-digit',minute:'2-digit'})}</span></div><button class="ic" data-q="${esc(c.id)}" aria-label="מחק שיחה">${ic('x')}</button></div>`).join('')||'<p class="dim">עוד לא היו שיחות.</p>'}`);
  document.querySelectorAll('[data-h]').forEach(b=>b.onclick=()=>{N.open(b.dataset.h);close();Q.reload()});document.querySelectorAll('[data-q]').forEach(b=>b.onclick=()=>{N.drop(b.dataset.q);hist();if(b.dataset.q==cid)Q.reload()})}

window.Q={
  found(l){drawFound(l)},imported(n,e){impOpen=false;close();N.fresh();Q.reload();toast(n+' יובא'+(e?', עם ראייה':''))},
  reload(){const c=JSON.parse(N.chat());cid=c.id;view=c.view||[];openTool.clear();S=JSON.parse(N.state());live=S.busy&&S.runChat==cid?{text:'',th:''}:null;go('chat');drawChat();pull()},
  back(){if(!$('#sheet').hidden){close();return true}if(tab!='chat'){go('chat');return true}return false},
  fill(t){go('chat');$('#t').value=t;grow()},talk(){go('chat');mic()},toast,image(u){pics.push(u);if(pics.length>3)pics.shift();drawPics()},
  wait(){const e=$('#mW');if(e)e.textContent='נפתח דף כניסה בדפדפן. אחרי שמאשרים שם, חוזרים לכאן.'},
  mcp(ok,e){const n=joining;joining='';if(ok){close();toast(n+' מחובר');pull();drawLink()}else{drawLink();if(n){sheet(`<h1>לא התחבר</h1><p>${esc(e)}</p><button class="btn q" id="mX">סגור</button>`);$('#mX').onclick=close}}},
  update(u,v){updUrl=u;const b=$('#upd');b.hidden=false;b.textContent='יש גרסה חדשה ('+v+'). הורד';b.onclick=()=>N.link(u)},
  level(v){const m=$('#mic');if(talking)m.style.transform=`scale(${1+Math.max(0,Math.min(10,v))/40})`},
  heard(t,end,err){if(t){$('#t').value=t;grow()}if(end){talking=false;$('#mic').classList.remove('on');$('#mic').style.transform='';if(err)toast(err);else if(t){spoke=true;send()}}},
  on(e){
    if(e.type=='state'){pull();return}
    if(e.type=='approve'||e.type=='ask'){S.pending=e;need(e);head();return}if(e.type=='approved'){S.pending=null;need(null);head();return}
    if(e.chat!==cid){if(e.type=='end')pull();return}
    const n=near();
    switch(e.type){
      case 'begin':view.push(e.item);live={text:'',th:''};S.busy=true;goBtn();drawChat();return;
      case 'app':view=view.filter(v=>!(v.k=='app'&&v.id==e.id));view.push({k:'app',id:e.id,name:e.name});drawChat();return;
      case 'thinking':live={text:'',th:''};S.engine='ON';S.status='חושב';head();break;
      case 'token':if(live){live[e.th?'th':'text']+=e.t}break;
      case 'say':if(e.text.trim())view.push({k:'say',text:e.text});live={text:'',th:''};drawChat();return;
      case 'tool':view.push({k:'tool',id:e.id,line:e.line});S.status=e.line;head();drawChat();return;
      case 'result':for(let i=view.length-1;i>=0;i--)if(view[i].id==e.id){view[i].ok=e.ok;view[i].text=e.text;break}live={text:'',th:''};drawChat();return;
      case 'answer':view.push({k:'answer',text:e.text,tps:S.tps});live=null;drawChat();if(S.speak&&spoke)N.speak(e.text);spoke=false;return;
      case 'speed':S.tps=e.tps;break;
      case 'error':live=null;view.push({k:e.stopped?'stopped':'error',text:e.text});drawChat();return;
      case 'end':live=null;S.busy=false;pull();drawLive();return}
    drawLive();if(n)down()}};
let spoke=false;
function mic(){if(talking){N.hush();return}talking=true;$('#mic').classList.add('on');N.listen()}

$('#pages').innerHTML=`<section class="page on" id="pChat"><div id="log"></div><div id="need" hidden></div><button id="upd" hidden></button><div id="box"><div id="in"><div id="pics" hidden></div><textarea id="t" rows="1" placeholder="מה לעשות?" aria-label="הודעה"></textarea><div class="row"><button class="ic" id="pic" aria-label="הוסף תמונה">${ic('pic')}</button><button id="deep">חשיבה מעמיקה</button><span class="sp"></span><button class="ic" id="mic" aria-label="דבר">${ic('mic')}</button><button class="ic" id="go"></button></div></div></div></section><section class="page" id="pFeed"></section><section class="page" id="pIdea"></section><section class="page" id="pAuto"></section><section class="page" id="pLink"></section><section class="page" id="pSet"></section>`;
$('#nav').innerHTML=[['chat','שיחה','chat'],['feed','עדכונים','feed'],['idea','רעיונות','idea'],['auto','משימות','auto'],['link','חיבורים','link'],['set','הגדרות','set']].map(([t,n,i])=>`<button data-t="${t}">${ic(i)}<span>${n}</span></button>`).join('');
document.querySelectorAll('nav button').forEach(b=>b.onclick=()=>go(b.dataset.t));
$('#face').innerHTML=FACE;$('#bHist').innerHTML=ic('hist');$('#bNew').innerHTML=ic('plus');$('#bHist').onclick=hist;$('#bNew').onclick=()=>{N.fresh();Q.reload()};$('#state').onclick=()=>go('set');
$('#go').onclick=send;$('#mic').onclick=mic;$('#pic').onclick=()=>N.pick();$('#deep').onclick=()=>{deep=!deep;$('#deep').classList.toggle('on',deep);$('#deep').setAttribute('aria-pressed',deep)};
$('#t').oninput=grow;$('#pics').onclick=e=>{const b=e.target.closest('[data-p]');if(b){pics.splice(+b.dataset.p,1);drawPics()}};
$('#log').onclick=e=>{const ap=e.target.closest('.made');if(ap){N.app(ap.dataset.a,ap.dataset.n);return}const l=e.target.closest('.l');if(l){const i=+l.dataset.i;openTool.has(i)?openTool.delete(i):openTool.add(i);const g=$('#log'),y=g.scrollTop;drawChat();g.scrollTop=y;return}const c=e.target.closest('[data-c]');if(c){N.copy(view[+c.dataset.c].text);toast('הועתק')}const s=e.target.closest('[data-s]');if(s)N.speak(view[+s.dataset.s].text)};
let H=innerHeight;addEventListener('resize',()=>{H=Math.max(H,innerHeight);document.body.classList.toggle('kb',innerHeight<H-140);if(near())down()});
if(window.N)Q.reload();
