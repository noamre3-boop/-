'use strict';
const $=(s,r=document)=>r.querySelector(s),esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const I={chat:'<path d="M4 5h16v11H9l-5 4z"/>',auto:'<circle cx="12" cy="13" r="7.5"/><path d="M12 9v4l2.5 2M5 3 2.5 5.5M19 3l2.5 2.5"/>',link:'<path d="M9 7V3M15 7V3M6 7h12v4a6 6 0 0 1-12 0zM12 17v4"/>',set:'<path d="M4 7h9M17 7h3M4 17h3M11 17h9"/><circle cx="15" cy="7" r="2"/><circle cx="9" cy="17" r="2"/>',
hist:'<path d="M4 6h16M4 12h16M4 18h10"/>',plus:'<path d="M12 5v14M5 12h14"/>',mic:'<rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5 11a7 7 0 0 0 14 0M12 18v3"/>',up:'<path d="M12 19V5M6 11l6-6 6 6"/>',halt:'<rect x="7" y="7" width="10" height="10" rx="1.5" fill="currentColor"/>',pic:'<rect x="3" y="5" width="18" height="14" rx="2"/><path d="m4 17 5-5 4 4 3-3 4 4"/>',
feed:'<rect x="6" y="4" width="15" height="16" rx="2.5"/><path d="M6 9H4.5A1.5 1.5 0 0 0 3 10.500V18a2 2 0 0 0 2 2h3M10 9h7M10 13h7M10 16.500h4"/>',idea:'<path d="M8.500 15.500a6.500 6.500 0 1 1 7 0V18h-7zM10 21h4"/>',back:'<path d="m9 5 7 7-7 7"/>',next:'<path d="m15 5-7 7 7 7"/>',share:'<path d="M12 15V4M8 7.500 12 3.500l4 4M5 12v7a1.500 1.500 0 0 0 1.500 1.500h11A1.500 1.500 0 0 0 19 19v-7"/>',again:'<path d="M20 12a8 8 0 1 1-2.500-5.800M20 3.500V8h-4.500"/>',find:'<circle cx="10.500" cy="10.500" r="6.500"/><path d="m15.500 15.500 5 5"/>',star:'<path d="m12 3.500 2.600 5.400 5.900.8-4.300 4.100 1.100 5.900-5.300-2.900-5.300 2.900 1.100-5.900L3.500 9.700l5.900-.8z"/>',think:'<path d="M12 3v4M12 17v4M3 12h4M17 12h4M6 6l2.500 2.500M15.500 15.500 18 18M18 6l-2.500 2.500M8.500 15.500 6 18"/>',mind:'<circle cx="12" cy="12" r="8"/><path d="M12 8v4l3 2"/>',key:'<circle cx="8" cy="15" r="4"/><path d="m11 12 8-8M16 7l3 3"/>',chip:'<rect x="7" y="7" width="10" height="10" rx="2"/><path d="M10 3v4M14 3v4M10 17v4M14 17v4M3 10h4M3 14h4M17 10h4M17 14h4"/>',ok:'<path d="m5 12.500 4.500 4.500L19 7.500"/>',list:'<path d="M9 6h11M9 12h11M9 18h11M4.500 6h.01M4.500 12h.01M4.500 18h.01"/>',tool:'<path d="M14 7a4 4 0 0 0-5.500 4.700L3.500 16.700l3.800 3.800 5-5A4 4 0 0 0 17 10l-2.500 2.500L12 10z"/>',play:'<path d="M8 5v14l11-7z"/>',copy:'<rect x="8" y="8" width="12" height="12" rx="2"/><path d="M16 5H5v11"/>',say:'<path d="M4 10v4h4l5 4V6L8 10zM17 9a4 4 0 0 1 0 6"/>',x:'<path d="M6 6l12 12M18 6 6 18"/>',web:'<circle cx="12" cy="12" r="8.5"/><path d="M3.500 12h17M12 3.500c5 5 5 12 0 17M12 3.500c-5 5-5 12 0 17"/>',file:'<path d="M6 3h8l5 5v13H6zM14 3v5h5M9 13h7M9 17h5"/>',ext:'<path d="M10 4a2 2 0 0 1 4 0v2h4v4h1a2 2 0 0 1 0 4h-1v5H6v-5H5a2 2 0 0 1 0-4h1V6h4z"/>'};
const ic=n=>`<svg viewBox="0 0 24 24" aria-hidden="true">${I[n]}</svg>`;
/* our own character: a round Q whose tail is its arm. Its face shows what the model is doing */
const FACE=`<svg viewBox="0 0 100 100" aria-hidden="true"><path class="tail" d="M66 66 84 88"/><circle class="body" cx="50" cy="48" r="38"/><ellipse class="mask" cx="50" cy="47" rx="27" ry="20"/><g class="eyes"><circle cx="40" cy="46" r="4.500"/><circle cx="60" cy="46" r="4.500"/></g><path class="mouth" d="M45 55q5 4 10 0"/></svg>`;
let S={},view=[],cid='',pics=[],t0=0,talking=false,live=null,tab='chat',updUrl='',openTool=new Set();
const gb=n=>(n/1e9).toFixed(1);

/* formulas as plain signs */
const tex=t=>t.replace(/\\d?frac\s*\{([^{}]*)\}\s*\{([^{}]*)\}/g,'($1)/($2)').replace(/\\(?:times|cdot)/g,'×').replace(/\\div/g,'÷').replace(/\\(?:approx)/g,'≈').replace(/\\(?:leq|le)\b/g,'≤').replace(/\\(?:geq|ge)\b/g,'≥').replace(/\\sqrt\s*\{([^{}]*)\}/g,'√($1)').replace(/\\(?:text|mathrm|mathbf)\s*\{([^{}]*)\}/g,'$1').replace(/\^\{?2\}?/g,'²').replace(/\^\{?3\}?/g,'³').replace(/\\[()[\]]|\$\$?(?=[^$\n]*[=×÷²³√≈\/+])|(?<=[=×÷²³√≈\/+][^$\n]*)\$\$?/g,'').replace(/\((\d+)\)\/\((\d+)\)/g,'$1/$2');
function md(t){t=/\\[a-z]+|\$[^$\n]+\$/i.test(t)&&!/```/.test(t)?tex(String(t)):t;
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
const TRY=()=>{const h=new Date().getHours(),d=Math.floor(Date.now()/864e5),any=['תמצא לי את המחיר הכי זול לאוזניות Sony XM5','תצייר לי לוגו לקבוצת כדורגל','תבנה לי משחק נחש','תשווה בין שני טלפונים בטבלה','תכין לי PDF עם תוכנית אימונים לשבוע','מה חדש היום בחדשות הטכנולוגיה?'];
  return[h>=5&&h<11?'מה יש לי היום ביומן ומה מזג האוויר?':h<17&&h>=11?'תמצא לי מקום טוב לאכול לידי':h>=17&&h<22?'מה יש לי מחר ביומן?':'תעיר אותי מחר ב-7:00',any[d%any.length],(S.mail||{}).user||(S.hubApps||[]).some(a=>a.slug=='gmail')?'אילו מיילים מחכים לתשובה שלי?':any[(d+3)%any.length]]};
const step=v=>v&&/^(tool|say|think)$/.test(v.k);
const LV={low:['מהיר','הכי מהיר. דרך קצרה, תשובה קצרה, בלי בדיקה חוזרת'],medium:['בינוני','איטי יותר. בודק שכל חלקי הבקשה בוצעו'],high:['גבוה','חושב לפני כל צעד ובודק את עצמו בסוף'],max:['מקס','חושב הכי הרבה. שאלות קשות הוא פותר כמה פעמים ומשווה']};
const UP={low:'medium',medium:'high',high:'max'};
const secs=ms=>{const s=Math.max(1,Math.round(ms/1000));return s<60?s+' שניות':`${Math.floor(s/60)}:${String(s%60).padStart(2,'0')} דקות`};
let drawn=[],lastHome='';const memo=new WeakMap();
function put(el,h){if(el._h!==h){el._h=h;el.innerHTML=h;return true}return false}
function drawChat(jump=true){
  $('#box').hidden=!S.ready&&!view.length;
  const g=$('#log'),home=!view.length&&!live;
  if(home){drawn=[];const h=S.ready?`<div class="hello"><h1>מה לעשות בשבילך?</h1>${TRY().map(t=>`<button class="try">${t}</button>`).join('')}<button class="try all" data-all>כל מה שקיו יודע</button></div>`:setupHtml();
    if(put(g,h)){bindSetup();g.querySelectorAll('.try').forEach(b=>b.onclick=()=>{if(b.dataset.all!==undefined)return can();$('#t').value=b.textContent;grow();$('#t').focus()})}return}
  if(!drawn.length||!g.querySelector('#live')){g._h='';g.innerHTML='<div id="live"></div>';drawn=[]}
  /* everything done for one message is one panel, also when cards came in between */
  const B=[];let cur=null,turn=0;view.forEach((v,i)=>{if(v.k=='user'){cur=null;turn++}if(v.k=='ideas'&&i<view.length-1)return;if(step(v)){if(cur)cur.l.push(v);else B.push(cur={s:1,at:i,l:[v],turn});return}if(v.k=='answer'&&cur)cur.end=v;B.push({at:i})});
  const end=$('#live');
  B.forEach((b,n)=>{let h;if(b.s)h=steps(b,b.turn==turn);else{const v=view[b.at],k=b.at+(v.k=='answer'?(b.at==view.length-1||view[b.at+1].k=='ideas')+(S.level||''):'');h=memo.get(v);if(!h||h.k!=k||h.t!=v.text){memo.set(v,h={k,t:v.text,h:item(v,b.at)})}h=h.h}
    if(!drawn[n]){const d=document.createElement('div');d.className=n>=B.length-2?'b in':'b';g.insertBefore(d,end);drawn[n]=d}put(drawn[n],h)});
  while(drawn.length>B.length)drawn.pop().remove();
  drawLive();if(jump)down()}
const chips=l=>l&&l.length?`<div class="sites">${[...new Map(l.map(x=>[x.host,x])).values()].map(x=>`<button data-url="${esc(x.url)}">${esc(x.host)}</button>`).join('')}</div>`:'';
const thought=v=>`<details class="stop mind"><summary>חשב ${secs(v.ms||1000)}</summary><p>${esc(v.text)}</p></details>`;
const stop1=v=>v.k=='think'?thought(v):`<div class="stop ${v.ok===false?'fail':v.k=='tool'&&v.ok===undefined?'now':''}">${esc(v.k=='say'?v.text:v.line)}${v.ms>1500?` <i class="tm">${(v.ms/1000).toFixed(0)} שנ׳</i>`:''}${v.ok===false?'<span class="dim sm">לא הצליח</span>':''}${chips(v.sites)}</div>`;
const clock=()=>{const s=Math.max(0,Math.round((Date.now()-t0)/1000));return Math.floor(s/60)+':'+String(s%60).padStart(2,'0')};
const now=t=>`<div class="panel"><div class="head"><i class="dots"><b></b><b></b><b></b></i><span>${esc(t)}</span><i class="num" id="clk">${clock()}</i></div><div id="th" hidden></div></div>`;
function steps(b,last){
  const all=b.l,open=openTool.has(b.at),run=live&&last,cur=all[all.length-1],n=all.filter(v=>v.k=='tool').length,bad=!run&&all.some(v=>v.ok===false)&&!b.end,sites=new Set(all.flatMap(v=>(v.sites||[]).map(s=>s.host))).size;
  if(run)return now(cur.k=='tool'&&cur.ok===undefined?cur.line:'חושב').replace('<div id="th"',`<div class="route">${(open?all:all.slice(-4)).map(stop1).join('')}${all.length>4&&!open?`<button class="more1" data-g="${b.at}">עוד ${all.length-4} צעדים קודמים</button>`:''}</div><div id="th"`);
  const what=[n==1?all.find(v=>v.k=='tool').line:n?n+' פעולות':'',sites==1&&n>1?'אתר אחד':sites>1?sites+' אתרים':'',b.end&&b.end.ms?(n?'':'חשב ')+secs(b.end.ms):''].filter(Boolean).join(', ')||'חשב';
  return `<button class="sum ${bad?'bad':''}" data-g="${b.at}" aria-expanded="${open}">${ic(n?'ok':'think')}<span>${esc(what)}</span></button>${open?`<div class="route">${all.map(stop1).join('')}</div>`:''}`}
setInterval(()=>{const c=$('#clk');if(c&&live)c.textContent=clock()},1000);
/* the last lines of what it is thinking right now */
function drawMind(){const e=$('#th');if(!e||!live)return;const t=live.th.trim();e.hidden=!t||!!live.text.trim();if(!e.hidden){e.firstChild?e.firstChild.nodeValue=t.slice(-260):e.textContent=t.slice(-260)}}
function item(v,i){
  if(v.k=='user')return `<div class="me" data-me="${i}">${(v.images||[]).map(s=>`<img src="${esc(s)}" alt="">`).join('')}${esc(v.text)}</div>`;
  if(v.k=='app')return `<button class="made" data-a="${esc(v.id)}" data-n="${esc(v.name)}">${ic('play')}<span><b>${esc(v.name)}</b><span class="sm">לפתוח</span></span></button>`;
  if(v.k=='web')return `<button class="web" data-web><img src="${esc(v.img)}" alt=""><span>${ic('web')}<b>${esc(v.host)}</b><i>לפתוח</i></span></button>`;
  if(v.k=='img')return `<button class="shot" data-uri="${esc(v.uri)}" data-mime="image/jpeg" aria-label="פתח את התמונה"><img src="${esc(v.src)}" alt=""></button>`;
  if(v.k=='file')return `<button class="made" data-uri="${esc(v.uri)}" data-mime="${esc(v.mime)}">${ic('file')}<span><b>${esc(v.name)}</b><span class="sm">לפתוח</span></span></button>`;
  if(v.k=='link'){const h=HUB.find(h=>h[1].toLowerCase()==v.name.toLowerCase()||h[0]==v.name.toLowerCase().replace(/[^a-z0-9]/g,''));return `<button class="made" data-lk="${h?h[0]:''}">${ic('link')}<span><b>לחבר את ${esc(v.name)}</b></span></button>`}
  if(v.k=='ideas')return `<div class="ideas">${v.l.map(t=>`<button data-idea>${esc(t)}</button>`).join('')}</div>`;
  if(v.k=='answer')return `<div class="ans">${md(v.text)}</div>${i==view.length-1||view[i+1].k=='ideas'?`<div class="acts"><button data-c="${i}" aria-label="העתק">${ic('copy')}</button><button data-s="${i}" aria-label="הקרא">${ic('say')}</button><button data-sh="${i}" aria-label="שתף">${ic('share')}</button><button data-re aria-label="לנסות שוב">${ic('again')}</button>${(S.level||'low')!='max'?`<button data-up2 class="txt">לנסות ברמה ${LV[UP[S.level||'low']][0]}</button>`:''}</div>`:''}`;
  return `<div class="note ${v.k=='stopped'?'':'err'}">${esc(v.text)}</div>`}
function drawLive(){const e=$('#live');if(!e)return;let w=$('#wait');if(!w){w=document.createElement('div');w.id='wait';e.after(w)}put(w,line.map(t=>`<div class="me later">${esc(t)}</div>`).join(''));if(!live){put(e,'');return}
  const t=/^\s*(<\|tool|call:|[a-z]+(_[a-z]+)*\s*[{(])/i.test(live.text)?'':live.text.replace(/<\|?tool_call[\s\S]*$/,'');
  let has=false;for(let i=view.length-1;i>=0&&view[i].k!='user';i--)if(step(view[i]))has=true;
  if(t.trim()){stream(e,t);return}
  put(e,has?'':now(S.engine=='ON'||S.engineUrl?'חושב':'מעיר את המודל'));drawMind()}
/* finished paragraphs are drawn once; only the last one changes */
function stream(e,t){let a=e._a;if(!a||!a.isConnected){e._h='*';e.innerHTML='<div class="ans live"><div></div><div></div></div>';a=e._a=e.firstChild;a._n=0}
  let cut=t.lastIndexOf('\n\n');while(cut>0&&(t.slice(0,cut).split('```').length%2==0))cut=t.lastIndexOf('\n\n',cut-1);
  if(cut>a._n&&!/^\s*\|/.test(t.slice(cut).trim())){const d=document.createElement('div');d.innerHTML=md(t.slice(a._n,cut));a.insertBefore(d,a.lastChild);a._n=cut}
  if(cut<a._n&&t.length<a._n){e._a=null;return stream(e,t)}
  a.lastChild.innerHTML=md(t.slice(a._n))}
const near=()=>{const g=$('#log');return g.scrollHeight-g.scrollTop-g.clientHeight<160},down=()=>{const g=$('#log');g.scrollTo({top:g.scrollHeight,behavior:live&&live.text?'auto':'smooth'})};
function need(p){const n=$('#need');if(!p){n.hidden=true;return}n.hidden=false;
  if(p.hand){n.innerHTML=`<b>צריך אותך בדפדפן</b><div class="t">${esc(p.hand)}</div><div class="row"><button class="y">פתח את הדף</button><button class="n">דלג</button></div>`;$('.y',n).onclick=()=>N.webShow();$('.n',n).onclick=()=>{N.webDone(false);need(null)};return}
  if(p.ask){n.innerHTML=`<b>קיו שואל</b><div class="t">${esc(p.ask)}</div><input id="na" placeholder="התשובה שלך"><div class="row"><button class="y">ענה</button></div>`;const go=()=>{const v=$('#na').value.trim();if(v){N.answer(v);need(null)}};$('.y',n).onclick=go;$('#na').onkeydown=e=>{if(e.key=='Enter')go()}}
  else{n.innerHTML=`<b>${p.hard?'פעולה שאי אפשר לבטל':'לאשר?'}</b><div class="t">${esc(p.line)}</div><div class="row"><button class="y">אשר</button><button class="n">אל תעשה</button></div>`;$('.y',n).onclick=()=>{N.approve(true);need(null)};$('.n',n).onclick=()=>{N.approve(false);need(null)}}}
let line=[];
function press(){if($('#t').value.trim()||pics.length)send();else if(S.busy){line=[];N.stop()}else mic()}
function send(){
  const t=$('#t').value.trim();if(!t&&!pics.length)return;
  if(!S.ready){toast('קודם צריך להוריד את המודל');return}
  if(S.busy){line.push(t||'תמונה');drawLive();setTimeout(down,30)}N.hush();S.busy=true;const im=pics;pics=[];$('#t').value='';grow();drawPics();goBtn();
  N.send(t||'מה רואים בתמונה?',JSON.stringify(im),S.level||'low')}
function goBtn(){const b=$('#go'),m=$('#t').value.trim()||pics.length?'up':S.busy?'halt':'mic';if(b._m!==m){b._m=m;b.className='ic '+m;b.innerHTML=ic(m);b.setAttribute('aria-label',{halt:'עצור',up:'שלח',mic:'דבר'}[m])}}
const fits=CSS.supports('field-sizing','content');
function grow(){if(fits){goBtn();return}const t=$('#t');t.style.height='auto';t.style.height=Math.min(150,t.scrollHeight)+'px';goBtn()}
function drawPics(){$('#pics').innerHTML=pics.map((p,i)=>`<button data-p="${i}" aria-label="הסר תמונה"><img src="${p}" alt=""></button>`).join('');$('#pics').hidden=!pics.length;goBtn()}

/* ---------- choosing a model ---------- */
const MOD=[['G4','Gemma 4 E4B','מומלץ. הכי מדויק בבדיקות שלנו, עם ראייה','6.0'],['G5','Gemma 4 E4B QAT','קטן יותר, קצת פחות מדויק, עם ראייה','5.3'],['G2','Gemma 4 E2B','קטן ומהיר יותר, עם ראייה','4.1'],['S4','Qwen3.5 4B','קטן, עם ראייה','3.4'],['M','Qwen4 35B','ניסיוני. דחוס מאוד, ונתקע לפעמים','14.8']];
let found;
const modList=()=>`${(S.mine||[]).map((m,i)=>`<div class="item pick ${S.tier=='local'&&S.localPath==m.path?'on':''}"><i data-mi="${i}"></i><div data-mi="${i}"><b>${esc(m.name)}</b><span class="dim sm">מיובא, ${m.gb.toFixed(1)} ג׳יגה${m.eyes?', עם ראייה':''}</span></div><button class="ic" data-mx="${i}" aria-label="מחק את ${esc(m.name)}">${ic('x')}</button></div>`).join('')}
  <button class="item pick" data-md="local"><i class="plus">${ic('plus')}</i><div><b>ייבוא מודל מהטלפון</b><span class="dim sm">קיו מוצא לבד את הקבצים ומעתיק אליו</span></div></button>
  ${MOD.map(m=>`<button class="item pick ${S.tier==m[0]?'on':''}" data-md="${m[0]}"><i></i><div><b>${m[1]}</b><span class="dim sm">${m[2]}</span></div><span class="dim sm">${(S.have||[]).includes(m[0])?'מותקן':`<span class="num">${m[3]}</span> ג׳יגה`}</span></button>`).join('')}`;
const redraw=()=>{pull();if(tab=='chat')drawChat();else draw()};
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
const DAYS=['א','ב','ג','ד','ה','ו','ש'],WH={once:'פעם אחת',daily:'כל יום',weekly:'בימים קבועים',every:'כל כמה זמן',notification:'כשמגיעה התראה',email:'כשמגיע מייל'};
function when(a){return a.when=='every'?`כל ${a.minutes||60} דקות`:a.when=='notification'?`כשמגיעה התראה${a.app?' מ-'+esc(a.app):''}${a.contains?' עם "'+esc(a.contains)+'"':''}`:a.when=='email'?`כשמגיע מייל${a.app?' מ-'+esc(a.app):''}${a.contains?' עם "'+esc(a.contains)+'"':''}`:a.when=='weekly'?`ימים ${String(a.days||'0').split(',').map(d=>DAYS[+d]).join(', ')} ב-${esc(a.time)}`:`${WH[a.when]} ב-${esc(a.time)}`}
function editAuto(a){const draw=()=>{sheet(`<h1>${a.id?'עריכה':'משימה חדשה'}</h1><div class="f"><label>מה לעשות</label><textarea id="fP" rows="3" placeholder="תבדוק את היומן ואת מזג האוויר ותסכם לי את היום">${esc(a.prompt||'')}</textarea></div>
  <div class="f"><label>מתי</label><select id="fW">${Object.entries(WH).map(([k,v])=>`<option value="${k}" ${a.when==k?'selected':''}>${v}</option>`).join('')}</select></div>
  ${a.when=='weekly'?`<div class="seg">${DAYS.map((d,i)=>`<button data-d="${i}" class="${String(a.days||'').split(',').includes(''+i)?'on':''}">${d}</button>`).join('')}</div>`:''}
  ${/daily|weekly/.test(a.when)?`<div class="f"><label>שעה</label><input id="fT" type="time" value="${esc((a.time||'08:00').slice(-5))}"></div>`:''}${a.when=='once'?`<div class="f"><label>תאריך ושעה</label><input id="fT" type="datetime-local" value="${esc((a.time||'').replace(' ','T'))}"></div>`:''}
  ${a.when=='every'?`<div class="f"><label>כל כמה דקות (לפחות 15)</label><input id="fM" type="number" min="15" value="${a.minutes||60}"></div>`:''}${/^(notification|email)$/.test(a.when)?`<div class="f"><label>${a.when=='email'?'ממי':'מאיזו אפליקציה'} (אפשר להשאיר ריק)</label><input id="fA" value="${esc(a.app||'')}" placeholder="${a.when=='email'?'bank':'וואטסאפ'}"></div><div class="f"><label>רק אם כתוב בה</label><input id="fC" value="${esc(a.contains||'')}"></div>`:''}
  <button class="btn" id="fS">שמור</button>${a.id?'<button class="btn q" id="fR">הרץ עכשיו</button><button class="btn bad" id="fD">מחק</button>':''}`);
  const grab=()=>{a.prompt=$('#fP').value;if($('#fT'))a.time=$('#fT').value.replace('T',' ');if($('#fM'))a.minutes=+$('#fM').value;if($('#fA')){a.app=$('#fA').value;a.contains=$('#fC').value}};
  $('#fW').onchange=e=>{grab();a.when=e.target.value;draw()};document.querySelectorAll('[data-d]').forEach(b=>b.onclick=()=>{grab();const s=new Set(String(a.days||'').split(',').filter(Boolean));s.has(b.dataset.d)?s.delete(b.dataset.d):s.add(b.dataset.d);a.days=[...s].sort().join(',');draw()});
  $('#fS').onclick=()=>{grab();if(!a.id)a.title=a.prompt.slice(0,40);delete a.next;const e=N.autoSave(JSON.stringify(a));if(e)toast(e);else{close();pull()}};if(a.id){$('#fR').onclick=()=>{N.autoRun(a.id);close();toast('רץ ברקע. התוצאה תגיע בהתראה')};$('#fD').onclick=()=>{N.autoDel(a.id);close();pull()}}};draw()}

/* ---------- updates and ideas ---------- */
const ago=t=>{const m=Math.round((Date.now()-t)/60000);return m<1?'עכשיו':m<60?`לפני ${m} דקות`:m<1440?new Date(t).toLocaleTimeString('he-IL',{hour:'2-digit',minute:'2-digit'}):new Date(t).toLocaleDateString('he-IL',{day:'numeric',month:'long'})};
function drawFeed(){const l=S.feed||[];if(put($('#pFeed'),`<h1>עדכונים</h1>${l.map((f,i)=>`<article class="post"><button data-w="${esc(f.chat)}"><b>${esc(f.title)}</b><span class="dim sm">${ago(f.ts)}</span></button><div class="ans">${md(f.text)}</div></article>`).join('')||'<p>כאן קיו כותב לך מיוזמתו: סיכום בוקר, הודעות חשובות, מעקב מחירים.</p><button class="btn" id="fI">לבחור מה הוא ישלח</button>'}`))
  {if($('#fI'))$('#fI').onclick=()=>go('idea');document.querySelectorAll('[data-w]').forEach(b=>b.onclick=()=>{N.open(b.dataset.w);Q.reload()})}if(S.fresh){S.fresh=false;N.flag('fresh',false)}}
const MAIL=()=>(S.mail||{}).user||(S.hubApps||[]).some(h=>h.slug=='gmail');
const PRO=[['מייל חשוב','כשמגיע מייל','email','','הגיע מייל חדש. אם הוא חשוב או מחכה לתשובה שלי, תסכם במשפט אחד ותציע תשובה קצרה. אם זו פרסומת, תכתוב רק: פרסומת.',2],['סיכום מיילים','כל יום ב-8:00','daily','08:00','תבדוק את המיילים שלא נקראו מאתמול. תסכם רק מה שחשוב ומה שמחכה לתשובה שלי. תתעלם מפרסומות.',2],['סיכום בוקר','כל יום ב-7:30','daily','07:30','תסכם לי את היום: מה יש ביומן היום, מה מזג האוויר אצלי, ושלוש כותרות חשובות מהחדשות עם מקור. קצר.'],['מה פספסתי','כל יום ב-20:00','daily','20:00','תעבור על ההתראות שלי. מה חשוב ומחכה לתשובה שלי? תתעלם מפרסומות.',1],['מחר ביומן','כל יום ב-21:30','daily','21:30','תבדוק מה יש לי מחר ביומן, ומתי אני צריך לצאת מהבית. אם אין כלום, תגיד במשפט אחד.'],['חדשות AI','ימי ראשון ב-9:00','weekly','09:00','תחפש את חדשות ה-AI הכי חשובות מהשבוע האחרון ותסכם חמש, עם קישור לכל אחת.']];
function drawIdea(){const au=S.autos||[],ap=S.apps||[],ls=PRO.filter(p=>(!p[5]||(p[5]==2?MAIL():!S.lite))&&!au.find(a=>a.title==p[0]));
  if(!put($('#pIdea'),`<h1>משימות</h1><p class="dim">דברים שקיו עושה לבד ומעדכן אותך.</p>
  <div class="group">${au.map(a=>`<div class="item"><div data-e="${a.id}"><b>${esc(a.title)}</b><span class="dim sm">${when(a)}</span></div><button class="sw ${a.on!==false?'on':''}" data-o="${a.id}" role="switch" aria-checked="${a.on!==false}" aria-label="${esc(a.title)}"></button></div>`).join('')}<button class="item add1" id="aN">${ic('plus')}<div><b>משימה חדשה</b></div></button></div>
  ${ls.length?`<h2>הצעות</h2><div class="group">${ls.map((p,i)=>`<button class="item" data-p2="${i}"><div><b>${p[0]}</b><span class="dim sm">${p[1]}</span></div><span class="add">הפעל</span></button>`).join('')}</div>`:''}
  <h2>אפליקציות שקיו בנה</h2>${ap.length?`<div class="group">${ap.map(a=>`<div class="item"><div data-a="${esc(a.id)}" data-n="${esc(a.name)}"><b>${esc(a.name)}</b></div><button class="ic" data-ad="${esc(a.id)}" aria-label="מחק את ${esc(a.name)}">${ic('x')}</button><button class="ic" data-a="${esc(a.id)}" data-n="${esc(a.name)}" aria-label="פתח את ${esc(a.name)}">${ic('play')}</button></div>`).join('')}</div>`:'<button class="item card" data-tr="תבנה לי מחשבון טיפים"><div><b>תבנה לי מחשבון טיפים</b><span class="dim sm">לנסות בשיחה</span></div></button>'}`))return;
  $('#aN').onclick=()=>editAuto({when:'daily',time:'08:00',days:'0,1,2,3,4'});
  document.querySelectorAll('#pIdea [data-e]').forEach(b=>b.onclick=()=>editAuto({...au.find(a=>a.id==b.dataset.e)}));
  document.querySelectorAll('#pIdea [data-o]').forEach(b=>b.onclick=()=>{N.autoOn(+b.dataset.o,!b.classList.contains('on'));pull()});
  document.querySelectorAll('#pIdea [data-p2]').forEach(b=>b.onclick=()=>{const p=ls[b.dataset.p2],e=N.autoSave(JSON.stringify({title:p[0],when:p[2],time:p[3],days:'0',prompt:p[4]}));toast(e||p[0]+' הופעל');pull()});
  document.querySelectorAll('#pIdea [data-a]').forEach(b=>b.onclick=()=>N.app(b.dataset.a,b.dataset.n));document.querySelectorAll('[data-ad]').forEach(b=>b.onclick=()=>{N.appDel(b.dataset.ad);pull()});document.querySelectorAll('[data-tr]').forEach(b=>b.onclick=()=>Q.fill(b.dataset.tr))}

/* ---------- connections ---------- */
// how: open = works at once, login = sign in in the browser, key = paste one key, google = needs a client of your own
const CAT=[['Notion','https://mcp.notion.com/mcp','login','דפים, מסמכים ומאגרי מידע'],['Todoist','https://ai.todoist.net/mcp','login','משימות ופרויקטים'],['Linear','https://mcp.linear.app/mcp','login','משימות של צוות פיתוח'],['Canva','https://mcp.canva.com/mcp','login','עיצובים ומצגות'],
['GitHub','https://api.githubcopilot.com/mcp/','key','קוד, בעיות ובקשות מיזוג','https://github.com/settings/personal-access-tokens/new'],['Zapier','https://mcp.zapier.com/api/v1/connect','login','אלפי אפליקציות דרך חיבור אחד'],
['Exa','https://mcp.exa.ai/mcp','open','חיפוש עמוק באינטרנט'],['Hugging Face','https://huggingface.co/mcp','open','מודלים, מאמרים וכלי AI'],
['Gmail','https://gmailmcp.googleapis.com/mcp/v1','google','קריאת מיילים וטיוטות'],['Google Drive','https://drivemcp.googleapis.com/mcp/v1','google','חיפוש וקריאת קבצים']];
let joining='';
const TOP=['gmail','googledrive','googlesheets','googledocs','outlook','slack','notion','github','spotify','todoist','trello','dropbox','instagram','youtube','linkedin','canva'];
const CLR={gmail:'#ea4335',googledrive:'#1fa463',googlesheets:'#0f9d58',googledocs:'#4285f4',outlook:'#0f6cbd',slack:'#611f69',notion:'#444',github:'#57606a',spotify:'#1db954',todoist:'#e44332',trello:'#0079bf',dropbox:'#0061ff',instagram:'#d62976',youtube:'#e62117',linkedin:'#0a66c2',canva:'#7d2ae8'};
const hubName=g=>(HUB.find(h=>h[0]==g)||[g,g])[1],tile=(g,n)=>`<i class="tile" style="background:${CLR[g]||'#3a4845'}">${esc(n[0].toUpperCase())}</i>`;
let conOpen=false;
function drawLink(){const l=(S.mcp||[]).map((m,i)=>({...m,i})).filter(m=>!m.hub),hb=S.hubApps||[],ml=(S.mail||{}).user,has=g=>hb.some(h=>h.slug==g);
  if(!put($('#pLink'),`${upTo('חיבורים')}<p class="dim">לוחצים, נכנסים עם החשבון בדפדפן, וקיו יכול לעבוד שם.</p>
  ${hb.length||ml||l.length?`<div class="group"><button class="item" id="cO">${ic('ok')}<div><b>מחוברים</b></div><span class="dim sm num">${hb.length+l.length+(ml?1:0)}</span></button>${conOpen?`${hb.map(h=>`<div class="item">${tile(h.slug,h.name)}<div><b>${esc(h.name)}</b></div><button class="ic" data-hx="${esc(h.slug)}" aria-label="נתק את ${esc(h.name)}">${ic('x')}</button></div>`).join('')}${ml?`<div class="item"><div id="mlO"><b>מייל בסיסמת אפליקציה</b><span class="dim sm">${esc(ml)}, ${S.mail.send?'קריאה ושליחה':'קריאה בלבד'}</span></div><button class="ic" id="mlX" aria-label="נתק מייל">${ic('x')}</button></div>`:''}${l.map(m=>`<div class="item"><div data-t2="${m.i}"><b>${esc(m.name)}</b><span class="dim sm">${(m.tools||[]).length} פעולות</span></div><button class="ic" data-x="${m.i}" aria-label="נתק את ${esc(m.name)}">${ic('x')}</button><button class="sw ${m.on!==false?'on':''}" data-m="${m.i}" role="switch" aria-label="${esc(m.name)}"></button></div>`).join('')}`:''}</div>`:''}
  <h2>להוסיף</h2><div class="tiles">${TOP.filter(g=>!has(g)&&HUB.some(h=>h[0]==g)).map(g=>`<button data-h2="${g}">${tile(g,hubName(g))}<span>${esc(hubName(g))}</span></button>`).join('')}</div>
  <div class="group"><button class="item" id="hA">${ic('list')}<div><b>כל השירותים</b></div><span class="dim sm num">${HUB.length}</span></button><button class="item" id="mO">${ic('link')}<div><b>בלי מתווך</b><span class="dim sm">חיבור ישיר: מייל, Notion, GitHub ועוד</span></div></button></div>
  ${S.hub?`<button class="btn bad" id="hL">להתנתק מ-Composio</button>`:''}`))return;
  const on=(q,f)=>document.querySelectorAll('#pLink '+q).forEach(b=>b.onclick=()=>f(b.dataset,b));
  on('[data-h2]',d=>hubAdd(d.h2));on('[data-hx]',d=>{N.hubDrop(d.hx);pull()});on('[data-x]',d=>{N.mcpDel(+d.x);pull()});on('[data-m]',(d,b)=>{N.mcpOn(+d.m,!b.classList.contains('on'));pull()});on('[data-t2]',d=>toolSheet(+d.t2));
  if($('#cO'))$('#cO').onclick=()=>{conOpen=!conOpen;drawLink()};$('#hA').onclick=hubAll;$('#mO').onclick=direct;if($('#hL'))$('#hL').onclick=()=>{N.hubLeave();pull()};if($('#mlX'))$('#mlX').onclick=()=>{N.mailDrop();pull()};if($('#mlO'))$('#mlO').onclick=()=>{N.mailSend(!S.mail.send);pull();toast(S.mail.send?'קיו יכול לשלוח, אחרי אישור שלך':'קריאה בלבד')}}
function hubAll(){sheet(`<h1>כל השירותים</h1><div class="f"><input id="hQ" placeholder="חיפוש" autocomplete="off"></div><div id="hR"></div>`);const d=()=>{const q=$('#hQ').value.trim().toLowerCase();$('#hR').innerHTML=HUB.filter(h=>!(S.hubApps||[]).some(x=>x.slug==h[0])).filter(h=>!q||h[1].toLowerCase().includes(q)||h[0].includes(q)).slice(0,60).map(h=>`<button class="item" data-h3="${h[0]}">${tile(h[0],h[1])}<div><b>${esc(h[1])}</b></div><span class="add">חבר</span></button>`).join('')||'<p class="dim">לא נמצא שירות כזה.</p>';document.querySelectorAll('[data-h3]').forEach(b=>b.onclick=()=>hubAdd(b.dataset.h3))};$('#hQ').oninput=d;d()}
let hubFor='';
function hubGo(g){hubFor=hubName(g);sheet(`<h1>${esc(hubFor)}</h1><p id="hS">מכין את דף הכניסה.</p><i class="dots"><b></b><b></b><b></b></i><button class="btn q" id="hX">בטל</button>`);$('#hX').onclick=()=>{N.hubCancel();hubFor='';close()};N.hub(g,hubFor)}
function hubAdd(g){if(S.hub){hubGo(g);return}const n=hubName(g);sheet(`<h1>חיבור ${esc(n)}</h1><p>שתי כניסות קצרות בדפדפן. הראשונה ל-Composio, שירות שמחזיק את החיבורים (פעם אחת בלבד), והשנייה ל-${esc(n)} עצמו.</p><p class="dim sm">מה שקיו קורא או שולח בשירותים האלה עובר דרך השרתים של Composio. קיו לא רואה את הסיסמאות שלך. למי שמעדיף בלי מתווך יש חיבור ישיר.</p><button class="btn" id="hG">להמשיך</button>`);$('#hG').onclick=()=>hubGo(g)}
function direct(){sheet(`<h1>חיבור ישיר</h1>${(S.mail||{}).user?'':'<button class="item" id="mlA"><div><b>Gmail ומייל אחר</b><span class="dim sm">עם סיסמת אפליקציה</span></div><span class="add">חבר</span></button>'}${CAT.map((c,i)=>(S.mcp||[]).some(m=>m.name==c[0])?'':`<button class="item" data-j="${i}"><div><b>${c[0]}</b><span class="dim sm">${c[3]}</span></div><span class="add">חבר</span></button>`).join('')}<button class="item" id="mO2"><div><b>כתובת MCP אחרת</b></div><span class="add">הוסף</span></button>`);if($('#mlA'))$('#mlA').onclick=mailSheet;$('#mO2').onclick=other;document.querySelectorAll('[data-j]').forEach(b=>b.onclick=()=>join(CAT[b.dataset.j]))}
function toolSheet(mi){const m=S.mcp[mi];sheet(`<h1>${esc(m.name)}</h1><div class="seg"><button data-ro="1" class="${m.readOnly?'on':''}">קריאה בלבד</button><button data-ro="0" class="${m.readOnly?'':'on'}">גם שינויים, באישור</button></div>${(m.tools||[]).map(t=>`<div class="item"><div><b class="ltr">${esc(t.name)}</b><span class="dim sm">${t.ro?'קריאה בלבד':'מבקש אישור'}</span></div></div>`).join('')}`);document.querySelectorAll('[data-ro]').forEach(x=>x.onclick=()=>{N.mcpRead(mi,x.dataset.ro=='1');close();pull()})}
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
const upTo=t=>`<button class="up1" data-up>${ic('back')}<h1>${t}</h1></button>`;
function drawSet(){const on=(S.perms||[]).filter(p=>p.on).length,cn=(S.mcp||[]).length+((S.mail||{}).user?1:0),R=(id,i,t,d)=>`<button class="item" data-go="${id}">${ic(i)}<div><b>${t}</b></div><span class="dim sm v">${d}</span>${ic('next')}</button>`;
  if(!put($('#pSet'),`<h1>הגדרות</h1><div class="group">${R('model','chip','מודל',esc(S.model))}${R('link','link','חיבורים','')}${R('ext','ext','הרחבות','')}${R('can','star','מה קיו יודע','')}${R('perm','key','הרשאות',`${on} מתוך ${(S.perms||[]).length}`)}</div>
  <div class="group">${sw('auto','לשלוח בלי לשאול','תשלום ומחיקה תמיד מחכים לאישור',S.auto)}${sw('speak','להקריא תשובות','כשמדברים אל קיו בקול',S.speak)}${sw('ideas','להציע מה לעשות אחר כך','הצעות קצרות מתחת לתשובה',S.ideas!==false)}</div>
  <div class="group">${R('mem','mind','מה קיו זוכר',(S.memory||[]).length||'')}${R('acts','list','מה קיו עשה','')}${R('help','tool','תקלות','')}</div>${S.lite?'<p class="dim sm">בגרסה הזו קיו עובד בדפדפן שלו ולא לוחץ באפליקציות אחרות. הגרסה המלאה כן.</p>':''}`))return;
  bindSet('#pSet')}
function bindSet(p){document.querySelectorAll(p+' [data-go]').forEach(b=>b.onclick=()=>b.dataset.go=='acts'?actSheet():b.dataset.go=='can'?can():go(b.dataset.go));
  document.querySelectorAll(p+' [data-f]').forEach(b=>b.onclick=()=>{N.flag(b.dataset.f,!$('.sw',b).classList.contains('on'));pull()});document.querySelectorAll(p+' [data-k]').forEach(b=>b.onclick=()=>{N.set(b.dataset.k,b.dataset.v);pull()})}
function drawPerm(){if(!put($('#pPerm'),`${upTo('הרשאות')}<p class="dim">להדליק רק מה שרוצים שקיו יוכל לעשות.</p><div class="group">${(S.perms||[]).map(p=>`<button class="item" data-g="${p.id}"><div><b>${p.name}</b><span class="dim sm">${p.why}</span></div><span class="sw ${p.on?'on':''}"></span></button>`).join('')}</div>`))return;
  document.querySelectorAll('[data-g]').forEach(b=>{if(b.closest('#pPerm'))b.onclick=()=>{const id=b.dataset.g;if((id=='eye'||id=='notifs')&&!$('.sw',b).classList.contains('on'))guide(id);else N.grant(id)}})}
function drawMem(){if(!put($('#pMem'),`${upTo('מה קיו זוכר')}${(S.memory||[]).length?`<div class="group">${S.memory.map((m,i)=>`<div class="item"><div>${esc(m)}</div><button class="ic" data-r="${i}" aria-label="שכח">${ic('x')}</button></div>`).join('')}</div>`:'<p class="dim">עדיין כלום. אפשר לומר לו "תזכור ש...".</p>'}`))return;
  document.querySelectorAll('[data-r]').forEach(b=>b.onclick=()=>{N.forget(+b.dataset.r);pull()})}
function drawModel(){const d=S.dl||{};if(!put($('#pModel'),`${upTo('מודל')}<div class="group">${modList()}</div>${!S.ready&&S.tier!='local'?`<button class="btn" id="sD">${d.on?'להורדה':'הורד את '+esc(S.model)}</button>`:''}${S.tier=='local'&&S.boost?`<p class="dim sm">${{on:'האצה פעילה: קובץ עזר קטן מנחש קדימה, והמודל שלך בודק כל ניחוש.',now:'מוריד קובץ האצה, 100 מגה.',wifi:'קובץ האצה למודל שלך. ב-Wi-Fi הוא יורד לבד.'}[S.boost]}</p>${S.boost=='wifi'?'<button class="btn" id="gB">להאיץ עכשיו, 100 מגה</button>':''}`:''}${S.tps>0?`<p class="dim sm">מהירות אחרונה: <span class="num">${S.tps.toFixed(0)}</span> מילים-חלקים בשנייה</p>`:''}
  ${S.canGpu&&!/^[ML]$/.test(S.tier)?`<div class="group"><button class="item" id="gT"><div><b>${S.way=='gpu'?'רץ על המעבד הגרפי':S.way=='cpu'?'רץ על המעבד הרגיל':'עוד לא נמדד'}</b><span class="dim sm">${esc(S.wayNote||'בפתיחה הבאה קיו מודד לבד מה הכי מהיר בטלפון שלך')}</span></div><span class="add">למדוד</span></button></div>`:''}
  <h2>כוונון</h2>${S.ram>=15&&/^[ML]$/.test(S.tier)?seg('tier',S.tier,[['M','רגיל'],['L','מדויק, 18.4 ג׳יגה']]):''}${/^[ML]$/.test(S.tier)?`<div class="f"><label>איזון</label>${seg('mode',S.mode,[['fast','מהיר'],['best','איכות מלאה']])}</div>`:''}<div class="f"><label>כמה שיחה לזכור</label>${seg('ctx',S.ctx,[['16384','16K'],['32768','32K'],['65536','64K']])}</div><div class="f"><label>ליבות מעבד</label>${seg('threads',S.threads,[['0','אוטומטי'],['4','4'],['6','6'],['8','8']])}</div><div class="f"><label>לסגור את המודל אחרי</label>${seg('idle',S.idle,[['3','3 דק׳'],['10','10 דק׳'],['60','שעה']])}</div>`))return;
  bindMod();bindSet('#pModel');if($('#gB'))$('#gB').onclick=()=>{N.boost();toast('מוריד קובץ האצה')};if($('#gT'))$('#gT').onclick=()=>{if(S.busy)return toast('קיו באמצע משימה');N.retune();toast('מודד. זה לוקח דקה או שתיים')};if($('#sD'))$('#sD').onclick=()=>{if(!d.on)N.download();if(view.length){N.fresh();Q.reload()}go('chat');setTimeout(()=>{pull();drawChat()},400)}}
function drawExt(){const l=JSON.parse(N.skills()||'[]');if(!put($('#pExt'),`${upTo('הרחבות')}<p class="dim">דרכי עבודה שקיו פותח לבד כשמשימה מתאימה. אפשר לכתוב אחת משלך, או ללמד אותו בשיחה: "תשמור את זה כהרחבה".</p><div class="group"><button class="item add1" id="xN">${ic('plus')}<div><b>הרחבה חדשה</b></div></button>${l.map((k,i)=>`<div class="item"><div data-xs="${i}"><b>${esc(k.name)}</b></div>${k.mine?`<button class="ic" data-xd="${i}" aria-label="מחק את ${esc(k.name)}">${ic('x')}</button>`:''}<button class="sw ${k.on?'on':''}" data-xo="${i}" role="switch" aria-checked="${k.on}" aria-label="${esc(k.name)}"></button></div>`).join('')}</div>`))return;
  const on=(q,f)=>document.querySelectorAll('#pExt '+q).forEach(b=>b.onclick=()=>f(b));$('#xN').onclick=()=>extSheet({});on('[data-xo]',b=>{N.skillOn(l[b.dataset.xo].name,!b.classList.contains('on'));drawExt()});on('[data-xd]',b=>{N.skillDel(l[b.dataset.xd].name);drawExt()});on('[data-xs]',b=>{const k=l[b.dataset.xs];k.mine?extSheet(k):sheet(`<h1>${esc(k.name)}</h1><p class="ext">${esc(k.text)}</p>`)})}
function extSheet(k){sheet(`<h1>${k.name?'הרחבה':'הרחבה חדשה'}</h1><div class="f"><label>שם</label><input id="xA" value="${esc(k.name||'')}"></div><div class="f"><label>מתי להשתמש בה</label><input id="xW" value="${esc(k.when||'')}" placeholder="כשאני מבקש לסכם שיעור"></div><div class="f"><label>מה לעשות, שלב אחרי שלב</label><textarea id="xT" rows="7">${esc(k.text||'')}</textarea></div><button class="btn" id="xS">שמור</button><button class="btn q" id="xU">להביא מקישור</button>`);
  $('#xS').onclick=()=>{const e=N.skillSave($('#xA').value,$('#xW').value,$('#xT').value);if(e)toast(e);else{close();drawExt()}};$('#xU').onclick=()=>{sheet(`<h1>הרחבה מקישור</h1><p>קישור לקובץ SKILL.md. תראה מה כתוב בו לפני השמירה. להוסיף רק ממקור שסומכים עליו.</p><div class="f"><input id="xL" class="ltr" type="url" placeholder="https://"></div><button class="btn" id="xG">הבא</button>`);$('#xG').onclick=()=>N.skillGet($('#xL').value)}}
function drawHelp(){if(!put($('#pHelp'),`${upTo('תקלות')}<div class="group">${sw('gpu','האצה גרפית','רק ל-Qwen4. לכבות אם יש קריסות',S.gpu)}</div><button class="btn q" id="sL">העתק יומן מנוע</button><button class="btn q" id="sF">לצאת מכל האתרים בדפדפן של קיו</button><button class="btn bad" id="sW">מחק את המודל שירד</button><p class="dim sm">קיו <span class="num">${esc(S.version)}</span>. מנועים: llama.cpp (MIT), Tarkh מאת Ruben Torney (AGPL-3.0). מודלים: Gemma של Google, Qwen של Alibaba.</p>`))return;
  bindSet('#pHelp');$('#sF').onclick=()=>{N.webForget();toast('יצאת מכל האתרים')};$('#sL').onclick=()=>{N.copy(N.log()||'ריק');toast('הועתק')};
  $('#sW').onclick=()=>{sheet(`<h1>למחוק את המודל?</h1><p>כדי להשתמש שוב תצטרך להוריד הכול מחדש.</p><button class="btn bad" id="yW">מחק</button><button class="btn q" id="nW">השאר</button>`);$('#yW').onclick=()=>{N.wipe();close()};$('#nW').onclick=close}}
function guide(id){sheet(`<h1>${id=='eye'?'שליטה במסך':'קריאת התראות'}</h1><p>אנדרואיד חוסם את זה באפליקציות שלא מהחנות, עד שמאשרים פעם אחת:</p><ol><li>לחץ "פתח" ונסה להדליק את קיו. אם מופיע "הגדרה מוגבלת", חזור לכאן.</li><li>לחץ "פרטי האפליקציה", אחר כך שלוש הנקודות למעלה, ואז "אפשר הגדרות מוגבלות".</li><li>חזור ולחץ "פתח" שוב${id=='eye'?', בחר "אפליקציות מותקנות", ואז קיו':''}.</li></ol><button class="btn" id="g1">פתח</button><button class="btn q" id="g2">פרטי האפליקציה</button>`);$('#g1').onclick=()=>N.grant(id);$('#g2').onclick=()=>N.grant('info')}

/* ---------- frame ---------- */
function sheet(h){const s=$('#sheet');s.innerHTML=`<div>${h}</div>`;const was=!s.hidden&&!s.classList.contains('off');s.hidden=false;s.classList.remove('off');s.classList.toggle('still',was);s.onclick=e=>{if(e.target==s)close()}}
function close(){const s=$('#sheet');if(s.hidden||s.classList.contains('off'))return;s.classList.add('off');setTimeout(()=>{if(s.classList.contains('off'))s.hidden=true},190)}
let tT;function toast(t){const e=$('#toast');e.textContent=t;e.hidden=false;clearTimeout(tT);tT=setTimeout(()=>e.hidden=true,3200)}
const SUB=['link','model','perm','mem','help','ext'];
function go(t){const root=SUB.includes(t)?'set':t;tab=t;document.querySelectorAll('.page').forEach(p=>p.classList.toggle('on',p.id=='p'+t[0].toUpperCase()+t.slice(1)));document.querySelectorAll('nav button').forEach(b=>b.classList.toggle('on',b.dataset.t==root));document.body.dataset.tab=t;draw()}
function draw(){({chat:()=>{},feed:drawFeed,idea:drawIdea,link:drawLink,set:drawSet,model:drawModel,perm:drawPerm,mem:drawMem,help:drawHelp,ext:drawExt})[tab]()}
function head(){const d=S.dl||{};let c='sleep',t='קיו ישן';if(S.pending){c='wait';t='מחכה לך'}else if(S.busy){c='work';t=S.status||'חושב'}else if(d.on){c='work';t=d.phase=='verify'?'בודק את הקובץ':'מוריד '+Math.floor(d.done/d.total*100)+'%'}else if(S.engine=='ON'||S.ready&&S.engineUrl){c='';t='קיו'}else if(S.engine=='STARTING'){c='work';t='מתעורר'}else if(!S.ready)t='עוד לא ירד';else if(S.engine=='FAILED'){c='bad';t='לא עלה'}
  $('#face').className=c;$('#pill').textContent=t.length>26?t.slice(0,26)+'…':t;$('#pill').hidden=t=='קיו'||t=='קיו ישן';document.querySelector('nav [data-t=feed]').classList.toggle('dot',!!S.fresh)}
function pull(){take(JSON.parse(N.state()))}
function take(s){const was=S.ready;S=s;drawImp();lvl();if(waitScan&&(S.perms||[]).some(p=>p.id=='files'&&p.on)){waitScan=false;localSheet()}head();goBtn();need(S.pending);if(!view.length&&!live&&(!S.ready||was!==S.ready))drawChat(false);if(tab!='chat'&&!/INPUT|TEXTAREA|SELECT/.test(document.activeElement.tagName))draw()}
const chatRow=c=>`<div class="item"><div data-h="${esc(c.id)}"><b>${esc(c.title||'בלי שם')}</b><span class="dim sm">${c.hit?esc(c.hit):new Date(c.ts).toLocaleString('he-IL',{day:'numeric',month:'long',hour:'2-digit',minute:'2-digit'})}</span></div><button class="ic" data-q="${esc(c.id)}" aria-label="מחק שיחה">${ic('x')}</button></div>`;
function hist(){sheet(`<h1>שיחות</h1><div class="f"><input id="hF" placeholder="חיפוש בכל השיחות" aria-label="חיפוש בכל השיחות"></div><div id="hL"></div>`);let q='';const show=()=>{const l=JSON.parse(q?N.seek(q):N.chats());$('#hL').innerHTML=l.map(chatRow).join('')||`<p class="dim">${q?'לא נמצא.':'עוד לא היו שיחות.'}</p>`;
  document.querySelectorAll('[data-h]').forEach(b=>b.onclick=()=>{N.open(b.dataset.h);close();Q.reload()});document.querySelectorAll('[data-q]').forEach(b=>b.onclick=()=>{N.drop(b.dataset.q);show();if(b.dataset.q==cid)Q.reload()})};
  let w;$('#hF').oninput=e=>{q=e.target.value.trim();clearTimeout(w);w=setTimeout(show,220)};show()}
/* everything it can do, one tap to try */
function can(){const n=CAN.reduce((a,c)=>a+c[1].length,0);sheet(`<h1>מה קיו יודע</h1><p class="dim">${n} דוגמאות. לחיצה שמה את המשפט בתיבה.</p><div class="f"><input id="cF" placeholder="חיפוש" aria-label="חיפוש"></div><div id="cL"></div>`);const show=q=>{$('#cL').innerHTML=CAN.map(([h,l])=>{const m=l.filter(x=>!q||x.includes(q)||h.includes(q));return m.length?`<h2>${h}</h2><div class="cans">${m.map(x=>`<button data-can>${esc(x)}</button>`).join('')}</div>`:''}).join('')||'<p class="dim">אין דוגמה כזאת. אפשר פשוט לבקש.</p>';document.querySelectorAll('[data-can]').forEach(b=>b.onclick=()=>{close();Q.fill(b.textContent)})};$('#cF').oninput=e=>show(e.target.value.trim());show('')}

window.Q={about(t){go('chat');$('#t').value='\n\n'+t;grow();$('#t').focus();$('#t').setSelectionRange(0,0);toast('מה לעשות עם הטקסט?')},page(p){go(p)},skill(k){extSheet(k)},
  hubStep(n){const e=$('#hS');if(e)e.textContent=n==1?'נפתחה כניסה ל-Composio בדפדפן. אחרי שמאשרים, חוזרים לכאן.':'נפתח דף הכניסה של '+hubFor+'. אחרי שמאשרים, חוזרים לכאן.'},
  hubDone(ok,t){hubFor='';if(ok){close();toast(t+' מחובר');pull()}else{pull();sheet(`<h1>לא התחבר</h1><p>${esc(t)}</p><button class="btn q" id="mX">סגור</button>`);$('#mX').onclick=close}},
  found(l){drawFound(l)},imported(n,e){impOpen=false;close();N.fresh();Q.reload();toast(n+' יובא'+(e?', עם ראייה':''))},
  reload(){const c=JSON.parse(N.chat());cid=c.id;view=c.view||[];openTool.clear();S=JSON.parse(N.state());live=S.busy&&S.runChat==cid?{text:'',th:''}:null;if(live)for(const v of view)if(v.k=='user')t0=v.ts||Date.now();drawn=[];$('#log')._h='';$('#log').innerHTML='';go('chat');drawChat(false);const g=$('#log');g.scrollTop=g.scrollHeight;pull()},
  back(){if(!$('#sheet').hidden&&!$('#sheet').classList.contains('off')){close();return true}if(SUB.includes(tab)){go('set');return true}if(tab!='chat'){go('chat');return true}return false},
  fill(t){go('chat');$('#t').value=t;grow()},talk(){go('chat');mic()},toast,image(u){pics.push(u);if(pics.length>3)pics.shift();drawPics()},
  wait(){const e=$('#mW');if(e)e.textContent='נפתח דף כניסה בדפדפן. אחרי שמאשרים שם, חוזרים לכאן.'},
  mcp(ok,e){const n=joining;joining='';if(ok){close();toast(n+' מחובר');pull();drawLink()}else{drawLink();if(n){sheet(`<h1>לא התחבר</h1><p>${esc(e)}</p><button class="btn q" id="mX">סגור</button>`);$('#mX').onclick=close}}},
  update(u,v){updUrl=u;const b=$('#upd');b.hidden=false;b.textContent='יש גרסה חדשה ('+v+'). הורד';b.onclick=()=>N.link(u)},
  level(v){const m=$('#go');if(talking)m.style.transform=`scale(${1+Math.max(0,Math.min(10,v))/40})`},
  heard(t,end,err){if(t){$('#t').value=t;grow()}if(end){talking=false;$('#go').classList.remove('on');$('#go').style.transform='';if(err)toast(err);else if(t){spoke=true;send()}}},
  on(e){
    if(e.type=='state'){if(e.s)take(e.s);else pull();return}
    if(e.type=='approve'||e.type=='ask'||e.type=='hand'){S.pending=e;need(e);head();return}if(e.type=='approved'){S.pending=null;need(null);head();return}
    if(e.chat!==cid){if(e.type=='end')pull();return}
    if(e.type=='token'){if(live){live[e.th?'th':'text']+=e.t;soon()}return}
    const n=near();
    switch(e.type){
      case 'begin':line.shift();t0=Date.now();view=view.filter(v=>v.k!='ideas');view.push(e.item);live={text:'',th:''};S.busy=true;N.awake(true);goBtn();drawChat();return;
      case 'app':view=view.filter(v=>!(v.k=='app'&&v.id==e.id));view.push({k:'app',id:e.id,name:e.name});drawChat();return;
      case 'web':{let u=view.length-1;while(u>=0&&view[u].k!='user')u--;view=view.filter((v,i)=>!(i>u&&v.k=='web'));view.push(e.item);drawChat(near());return}
      case 'card':view.push(e.item);drawChat();return;
      case 'offer':view.push({k:'link',name:e.name});drawChat();return;
      case 'thinking':live={text:'',th:''};S.engine='ON';S.status='חושב';head();break;
      case 'token':if(live){live[e.th?'th':'text']+=e.t}break;
      case 'ideas':view.push(e.item);drawChat(n);return;
      case 'thought':view.push({k:'think',text:e.text,ms:e.ms});live={text:'',th:''};drawChat(n);return;
      case 'again':view.push({k:'tool',id:'again'+e.n,line:e.line,ok:true});live={text:'',th:''};drawChat(n);return;
      case 'site':for(let i=view.length-1;i>=0;i--)if(view[i].id==e.id){(view[i].sites=view[i].sites||[]).push({host:e.host,url:e.url});break}drawChat(n);return;
      case 'say':if(e.text.trim())view.push({k:'say',text:e.text});live={text:'',th:''};drawChat();return;
      case 'tool':view.push({k:'tool',id:e.id,line:e.line});S.status=e.line;head();drawChat();return;
      case 'result':for(let i=view.length-1;i>=0;i--)if(view[i].id==e.id){view[i].ok=e.ok;view[i].text=e.text;view[i].ms=e.ms;break}live={text:'',th:''};drawChat();return;
      case 'answer':view.push({k:'answer',text:e.text,tps:S.tps,ms:e.ms});live=null;drawChat();if(S.speak&&spoke)N.speak(e.text);spoke=false;return;
      case 'speed':S.tps=e.tps;break;
      case 'error':live=null;view.push({k:e.stopped?'stopped':'error',text:e.text});drawChat();return;
      case 'end':live=null;S.busy=false;N.awake(false);N.tick();pull();drawChat(near());return}
    soon()}};
let waits=0,lastDraw=0;
function soon(){if(waits)return;waits=1;const go=()=>{waits=0;lastDraw=performance.now();const n=near();drawLive();if(n)down()};setTimeout(()=>requestAnimationFrame(go),Math.max(0,95-(performance.now()-lastDraw)))}
let spoke=false;
setInterval(()=>{const f=$('#face');if(document.hidden||f.className)return;f.className='blink';setTimeout(()=>{if(f.className=='blink')f.className=''},160)},6500);
function mic(){if(talking){N.hush();return}talking=true;$('#go').classList.add('on');N.listen()}

$('#pages').innerHTML=`<section class="page on" id="pChat"><div id="log"></div><div id="need" hidden></div><button id="upd" hidden></button><div id="box"><div id="pics" hidden></div><div id="in"><button class="ic" id="more" aria-label="עוד">${ic('plus')}</button><button id="lvl" aria-label="רמת המאמץ"></button><textarea id="t" rows="1" placeholder="הודעה" aria-label="הודעה"></textarea><button class="ic" id="go"></button></div></div></section>`+['Feed','Idea','Set','Link','Model','Perm','Mem','Help','Ext'].map(p=>`<section class="page" id="p${p}"></section>`).join('');
$('#nav').innerHTML=[['chat','שיחה','chat'],['feed','עדכונים','feed'],['idea','משימות','auto'],['set','הגדרות','set']].map(([t,n,i])=>`<button data-t="${t}">${ic(i)}<span>${n}</span></button>`).join('');
document.querySelectorAll('nav button').forEach(b=>b.onclick=()=>go(b.dataset.t));
$('#pages').addEventListener('click',e=>{if(e.target.closest('[data-up]'))go('set')});
$('#face').innerHTML=FACE;$('#bHist').innerHTML=ic('hist');$('#bNew').innerHTML=ic('plus');$('#bHist').onclick=hist;$('#bNew').onclick=()=>{if(S.busy&&S.runChat==cid)return toast('קיו באמצע משימה');N.fresh();Q.reload()};$('#state').onclick=()=>go('model');
$('#go').onclick=press;$('#more').onclick=()=>{sheet(`<div class="group"><button class="item" id="oP">${ic('pic')}<div><b>תמונה</b></div></button></div>`);$('#oP').onclick=()=>{close();N.pick()};};
function lvl(){const b=$('#lvl'),t=LV[S.level||'low'][0];if(b.textContent!=t)b.textContent=t}
$('#lvl').onclick=()=>{sheet(`<h1>כמה להתאמץ</h1><div class="group">${Object.entries(LV).map(([k,v])=>`<button class="item pick ${(S.level||'low')==k?'on':''}" data-lv="${k}"><i></i><div><b>${v[0]}</b><span class="dim sm">${v[1]}</span></div></button>`).join('')}</div>`);document.querySelectorAll('[data-lv]').forEach(b=>b.onclick=()=>{S.level=b.dataset.lv;N.set('level',S.level);lvl();close()})};
$('#t').oninput=grow;$('#t').addEventListener('focus',()=>{if(S.engine=='OFF')N.wake()});$('#pics').onclick=e=>{const b=e.target.closest('[data-p]');if(b){pics.splice(+b.dataset.p,1);drawPics()}};
const lastUser=()=>{for(let i=view.length-1;i>=0;i--)if(view[i].k=='user')return view[i]};
const say2=(t,im,l)=>{if(S.busy)return toast('קיו באמצע משימה');N.send(t,JSON.stringify(im||[]),l||S.level||'low');S.busy=true;goBtn()};
$('#log').onclick=e=>{const sh=e.target.closest('[data-sh]');if(sh){N.shareText(view[+sh.dataset.sh].text);return}
  if(e.target.closest('[data-re]')){const u=lastUser();if(u)say2(u.text,u.images);return}
  if(e.target.closest('[data-up2]')){const u=lastUser();if(u)say2(u.text,u.images,UP[S.level||'low']);return}
  const me=e.target.closest('[data-me]');if(me&&!e.target.closest('img')){const v=view[+me.dataset.me];sheet(`<div class="group"><button class="item" id="mE">${ic('again')}<div><b>לערוך ולשלוח שוב</b></div></button><button class="item" id="mC">${ic('copy')}<div><b>להעתיק</b></div></button><button class="item" id="mS">${ic('share')}<div><b>לשתף</b></div></button></div>`);$('#mE').onclick=()=>{close();pics=(v.images||[]).slice();drawPics();$('#t').value=v.text;grow();$('#t').focus()};$('#mC').onclick=()=>{N.copy(v.text);close();toast('הועתק')};$('#mS').onclick=()=>{close();N.shareText(v.text)};return}
  const id=e.target.closest('[data-idea]');if(id){$('#t').value=id.textContent;send();return}const su=e.target.closest('[data-url]');if(su){N.link(su.dataset.url);return}if(e.target.closest('[data-web]')){N.webShow();return}const fu=e.target.closest('[data-uri]');if(fu){N.openFile(fu.dataset.uri,fu.dataset.mime);return}const ap=e.target.closest('.made');if(ap&&ap.dataset.lk!==undefined){ap.dataset.lk?hubAdd(ap.dataset.lk):go('link');return}if(ap){N.app(ap.dataset.a,ap.dataset.n);return}const l=e.target.closest('.sum,.more1');if(l){const i=+l.dataset.g;openTool.has(i)?openTool.delete(i):openTool.add(i);drawChat(false);return}const c=e.target.closest('[data-c]');if(c){N.copy(view[+c.dataset.c].text);toast('הועתק')}const s=e.target.closest('[data-s]');if(s)N.speak(view[+s.dataset.s].text)};
let H=innerHeight;addEventListener('resize',()=>{H=Math.max(H,innerHeight);document.body.classList.toggle('kb',innerHeight<H-140);if(near())down()});
if(window.N)Q.reload();
