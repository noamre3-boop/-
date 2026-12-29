/* Runs inside a web page: turns it into short numbered text, and carries out one step on it. */
(function(op,a){
'use strict';
const W=window,Q=W.__qiu||(W.__qiu={ids:new WeakMap(),els:new Map(),n:0});
const INT='a[href],button,input:not([type=hidden]),select,textarea,summary,[role=button],[role=link],[role=checkbox],[role=radio],[role=switch],[role=tab],[role=menuitem],[role=option],[role=combobox],[role=textbox],[role=searchbox],[contenteditable=""],[contenteditable=true],[onclick]';
const SKIP=/^(SCRIPT|STYLE|NOSCRIPT|TEMPLATE|HEAD|SVG|PATH|OBJECT|EMBED)$/i,cl=s=>String(s==null?'':s).replace(/[\s\u200b-\u200f\u202a-\u202e\u2066-\u2069]+/g,' ').trim(),cut=(s,n)=>s.length>n?s.slice(0,n)+'…':s;
const css=e=>e.ownerDocument.defaultView.getComputedStyle(e);
function box(e){let r=e.getBoundingClientRect(),x=r.left,y=r.top,w=e.ownerDocument.defaultView;while(w!==W&&w.frameElement){const f=w.frameElement.getBoundingClientRect();x+=f.left+w.frameElement.clientLeft;y+=f.top+w.frameElement.clientTop;w=w.parent}return{x,y,w:r.width,h:r.height}}
function id(e){let i=Q.ids.get(e);if(!i){i=++Q.n;Q.ids.set(e,i);Q.els.set(i,e)}return i}
const secret=e=>e.type=='password'||/cc-|one-time-code|current-password|new-password/.test(e.autocomplete||e.getAttribute('autocomplete')||'')||/card.?num|cardnumber|\bcvv|\bcvc|security.?code/i.test((e.name||'')+' '+(e.id||''));
function name(e){
  const lb=e.getAttribute('aria-labelledby');let n=e.getAttribute('aria-label')||(lb?lb.split(' ').map(i=>{const x=e.getRootNode().getElementById&&e.getRootNode().getElementById(i);return x?x.innerText:''}).join(' '):'');
  if(!cl(n)&&e.labels&&e.labels.length)n=[...e.labels].map(l=>{const k=l.cloneNode(true);k.querySelectorAll('select,input,textarea,button,style,script').forEach(x=>x.remove());return k.textContent}).join(' ');
  if(!cl(n)&&/^(INPUT|TEXTAREA|SELECT)$/.test(e.tagName))n=e.placeholder||(/^(submit|button|reset)$/.test(e.type)?e.value:'')||e.title||e.name;
  else if(!cl(n))n=e.innerText||e.textContent&&!e.querySelector('style,script')&&e.textContent||'';
  if(!cl(n)){const i=e.querySelector('img[alt],svg title,[aria-label],[title]');n=e.title||(i?i.alt||i.getAttribute('aria-label')||i.textContent||i.title:'')||''}
  if(!cl(n)&&e.href)n=cut(decodeURIComponentSafe(e.href.replace(/^https?:\/\/[^/]+/,'')),50);
  return cut(cl(n),110)}
function decodeURIComponentSafe(s){try{return decodeURIComponent(s)}catch(x){return s}}
function kind(e){const r=e.getAttribute('role'),t=e.tagName;if(t=='SELECT')return'choice';if(t=='TEXTAREA'||e.isContentEditable||r=='textbox'||r=='searchbox')return'field';if(t=='INPUT')return/^(checkbox|radio)$/.test(e.type)?e.type:/^(submit|button|reset|image)$/.test(e.type)?'button':e.type=='file'?'file':'field';if(r&&/checkbox|radio|switch|tab|option/.test(r))return r;return t=='A'||r=='link'?'link':'button'}
function line(e){const k=kind(e);let s=`[${id(e)}] ${k}: ${name(e)}`;
  if(k=='field')s=`[${id(e)}] field (${name(e)})`+(secret(e)?' (secret, only the user fills it)':cl(e.value||(e.isContentEditable?e.innerText:''))?`: ${cut(cl(e.value||e.innerText),80)}`:' empty');
  if(k=='choice'){const o=[...e.options];s=`[${id(e)}] choice (${name(e)}) now: ${cl((e.selectedOptions[0]||{}).text)}`+o.slice(0,16).filter(x=>!x.disabled&&!x.selected).map(x=>`\n  [${id(x)}] option: ${cl(x.text)}`).join('')+(o.length>16?`\n  (${o.length-16} more: action type with the option's name)`:'')}
  if(/checkbox|radio|switch/.test(k))s+=(e.checked||e.getAttribute('aria-checked')=='true')?' [on]':' [off]';
  if(e.getAttribute('aria-selected')=='true'||e.getAttribute('aria-current')&&e.getAttribute('aria-current')!='false')s+=' [selected]';
  if(e.getAttribute('aria-expanded')=='true')s+=' [open]';
  if(e.disabled||e.getAttribute('aria-disabled')=='true')s+=' [disabled]';return s}
function modal(){let best=null;for(const d of document.querySelectorAll('dialog[open],[aria-modal=true],[role=dialog],[role=alertdialog]')){const b=box(d),s=css(d);if(b.w>120&&b.h>60&&s.visibility!='hidden'&&s.display!='none'&&b.y<innerHeight&&b.y+b.h>0)best=d}return best}
function snap(max){
  let out=[],buf='',size=0,full=false,below=false,secretSeen=false;const H=W.innerHeight;
  const flush=()=>{const t=cl(buf);buf='';if(!t)return;add(cut(t,420))};
  const add=t=>{if(out[out.length-1]===t)return;if(size+t.length>max){full=true;return}size+=t.length+1;out.push(t)};
  function walk(n,inside){
    if(full)return;
    if(n.nodeType==3){if(!inside)buf+=n.nodeValue;return}
    if(n.nodeType!=1||SKIP.test(n.tagName))return;
    const s=css(n);if(s.display=='none'||n.getAttribute('aria-hidden')=='true'&&!n.querySelector('input,button'))return;
    const b=box(n),flat=s.display=='contents'||b.w<1||b.h<1;
    if(!flat&&b.y+b.h<0&&s.position!='fixed'&&s.overflow!='visible')return;           // above what is shown
    if(s.visibility=='hidden'&&!n.children.length)return;
    const block=!/^inline|table-cell/.test(s.display);if(block&&!inside)flush();
    if(!flat&&(b.y>H*3.2)){below=true;return}
    if(n.tagName=='IFRAME'){let d;try{d=n.contentDocument}catch(e){}if(d&&d.body){flush();walk(d.body,false)}else if(b.w>120&&b.h>60){flush();add('(embedded frame: '+cut(n.title||(n.src||'').replace(/^https?:\/\/([^/]+).*/,'$1'),50)+')')}return}
    let hit=n.matches(INT)&&n.tagName!='BODY';
    if(!hit&&!inside&&s.cursor=='pointer'&&n.parentElement&&css(n.parentElement).cursor!='pointer'&&!n.querySelector(INT)&&cl(n.innerText))hit=true;
    if(n.tagName=='LABEL'&&n.control){hit=false;const c=n.control;if(c.type!='hidden'){const q=box(c);if((q.w<3||css(c).display=='none')&&b.y+b.h>0&&!flat){flush();add(line(c))}for(const k of n.childNodes)walk(k,true);return}}
    const seen=!flat&&b.y+b.h>0&&b.w>3&&b.h>3&&s.visibility!='hidden'&&(+s.opacity>.05||/^(checkbox|radio)$/.test(n.type));
    if(hit&&seen){flush();if(secret(n))secretSeen=true;add(line(n));inside=true;if(/^(INPUT|SELECT|TEXTAREA)$/.test(n.tagName)||n.isContentEditable)return}
    else if(!inside&&/^H[1-6]$/.test(n.tagName)&&b.y+b.h>0){flush();if(!n.querySelector(INT)){const t=cl(n.innerText);if(t)add('# '+cut(t,160));return}}
    else if(!inside&&n.tagName=='IMG'){const t=cl(n.alt);if(t&&b.w>60&&b.y+b.h>0)add('(picture: '+cut(t,70)+')')}
    else if(!flat&&b.y+b.h<=0&&!n.children.length)return;
    if(n.tagName=='DETAILS'&&!n.open){for(const c of n.children)if(c.tagName=='SUMMARY')walk(c,inside);const t=cl([...n.childNodes].filter(c=>c.tagName!='SUMMARY').map(c=>c.textContent).join(' '));flush();if(t&&!inside)add('(folded: '+cut(t,300)+')');return}
    if(n.shadowRoot)for(const c of n.shadowRoot.childNodes)walk(c,inside);
    if(n.tagName=='SLOT'){const l=n.assignedNodes();if(l.length){l.forEach(c=>walk(c,inside));return}}
    for(const c of n.childNodes)walk(c,inside);
    if((n.tagName=='TD'||n.tagName=='TH')&&!inside)buf+=' | ';
    if(block&&n.tagName!='TD'&&n.tagName!='TH'&&!inside)flush()}
  const m=modal();if(document.body)walk(m||document.body,false);flush();
  const de=document.scrollingElement||document.documentElement;
  return{t:cl(document.title),u:location.href,x:(m?'(a window is open over the page)\n':'')+out.join('\n'),more:full||below||scrollY+innerHeight<de.scrollHeight-40,up:scrollY>40,secret:secretSeen}}
const get=i=>{const e=Q.els.get(+i);if(!e||!e.isConnected)throw new Error('no element '+i+' on this page now. Use the numbers from the latest page.');return e};
/* no number was given: the field or the button that is meant, when there is only one sensible one */
const meant=typing=>{if(+a.id)return get(a.id);const on=e=>{const b=box(e);return b.w>3&&b.h>3&&css(e).visibility!='hidden'&&!e.disabled};
  if(typing){const l=[...document.querySelectorAll('input,textarea,[contenteditable=true],[role=searchbox],[role=textbox]')].filter(e=>on(e)&&!secret(e)&&!/^(checkbox|radio|submit|button|file|hidden|reset|image)$/.test(e.type)),s=l.find(searchy);if(s||l.length==1){a.id=id(s||l[0]);return s||l[0]}throw new Error(l.length?'which field? Give id: '+l.slice(0,8).map(line).join('; '):'there is no field to type into on this page yet. Something has to be pressed first, such as an hour, a product or a button: '+[...document.querySelectorAll(INT)].filter(on).slice(0,14).map(line).join('; '))}
  const w=cl(a.text).toLowerCase(),l=w?[...document.querySelectorAll(INT)].filter(e=>on(e)&&name(e).toLowerCase().includes(w)):[];if(l.length){a.id=id(l[0]);return l[0]}throw new Error('which element? Give id: the number in brackets on the page.')};
const setv=(e,v)=>{const p=e.tagName=='TEXTAREA'?e.ownerDocument.defaultView.HTMLTextAreaElement:e.ownerDocument.defaultView.HTMLInputElement;Object.getOwnPropertyDescriptor(p.prototype,'value').set.call(e,v);e.dispatchEvent(new InputEvent('input',{bubbles:true,composed:true,data:v,inputType:'insertText'}));e.dispatchEvent(new Event('change',{bubbles:true}))};
const searchy=e=>/search|חיפוש|חפש|query|^q$/i.test([e.type,e.name,e.id,e.getAttribute('role'),e.placeholder,e.getAttribute('aria-label')].join(' '))||!!(e.form&&(e.form.getAttribute('role')=='search'||/search/i.test(e.form.action||'')));
const OPS={
  snap:()=>snap(a.max||4600),
  ready(){const de=document.body,sp=[...document.querySelectorAll('[aria-busy=true],[class*=spinner],[class*=loading],[class*=skeleton],progress')].some(x=>{const b=box(x);return b.w>8&&b.h>8&&b.y<innerHeight&&css(x).visibility!='hidden'&&+css(x).opacity>.1})||!!de&&/(^|\n)\s*(טוען|מחפש|מעבד|loading|please wait|searching)[ .…]*(\n|$)/i.test(de.innerText.slice(0,6000));return{wait:sp,r:document.readyState,n:de?de.innerText.length+'/'+de.getElementsByTagName('*').length:'0'}},
  label(){const e=get(a.id);if(e.tagName=='OPTION')return{label:'',secret:false,search:false};return{label:name(e),secret:secret(e),search:searchy(e),file:e.type=='file'}},
  /* where to touch. ok=false: something covers it, or it is too small, so a scripted click is used */
  aim(){const e=meant(false);Q.hit=false;if(e.tagName=='OPTION')return{ok:false,option:true};if(e.tagName=='SELECT')throw new Error('to choose, click one of its options: '+[...e.options].slice(0,40).map(x=>`[${id(x)}] ${cl(x.text)}`).join(', '));if(e.disabled)throw new Error('this button is disabled. Something on the page has to be filled or chosen first.');if(e.target=='_blank')e.target='_self';
    e.scrollIntoView({block:'center',inline:'center',behavior:'instant'});const b=box(e),x=b.x+b.w/2,y=b.y+b.h/2,v=W.visualViewport||{offsetLeft:0,offsetTop:0,scale:1};
    let t=document.elementFromPoint(x,y),ok=e.ownerDocument==document&&b.w>3&&b.h>3&&!!t;while(ok&&t&&t.shadowRoot){const k=t.shadowRoot.elementFromPoint(x,y);if(!k||k==t)break;t=k}ok=ok&&(e.contains(t)||t.contains(e)&&css(t).cursor=='pointer'||!!(t.closest&&t.closest('label')&&t.closest('label').control==e));
    Q.hit=false;W.addEventListener('click',()=>Q.hit=true,{capture:true,once:true});
    return{id:+a.id,ok,x:(x-v.offsetLeft)*v.scale*devicePixelRatio,y:(y-v.offsetTop)*v.scale*devicePixelRatio}},
  hit:()=>({hit:Q.hit}),
  press(){const e=get(a.id);if(e.tagName=='OPTION'){const s=e.closest('select');s.value=e.value;e.selected=true;s.dispatchEvent(new Event('input',{bubbles:true}));s.dispatchEvent(new Event('change',{bubbles:true}));return{}}e.focus&&e.focus();e.click();return{}},
  type(){const none=!+a.id,e=meant(true);if(secret(e))throw new Error('only the user may fill this field. Use action user.');const v=String(a.text);
    if(e.tagName=='SELECT'){const w=cl(v).toLowerCase(),o=[...e.options].find(x=>cl(x.text).toLowerCase()==w||x.value.toLowerCase()==w)||[...e.options].find(x=>cl(x.text).toLowerCase().includes(w));if(!o)throw new Error('no such option. Options: '+[...e.options].slice(0,60).map(x=>cl(x.text)).join(', '));e.value=o.value;e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));return{now:cl(o.text),page:true}}
    e.scrollIntoView({block:'center',behavior:'instant'});e.focus();
    if(e.isContentEditable||!('value' in e)){const g=e.ownerDocument.getSelection();g.selectAllChildren(e);if(!e.ownerDocument.execCommand('insertText',false,v))e.textContent=v;e.dispatchEvent(new InputEvent('input',{bubbles:true}))}
    else if(/^(checkbox|radio)$/.test(e.type)){if(e.checked!=/^(on|true|yes|1)$/i.test(v))e.click()}
    else{if(e.readOnly)throw new Error('this field cannot be typed into. Click it and choose from what opens.');setv(e,v)}
    return{id:+a.id,go:none&&searchy(e),now:cut(cl('value' in e&&!e.isContentEditable?e.value:e.innerText),120)}},
  enter(){const e=get(a.id),o={key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true,cancelable:true,composed:true},go=e.dispatchEvent(new KeyboardEvent('keydown',o));e.dispatchEvent(new KeyboardEvent('keypress',o));e.dispatchEvent(new KeyboardEvent('keyup',o));if(go&&e.form&&e.tagName!='TEXTAREA'){const b=e.form.querySelector('[type=submit],button:not([type])');b?b.click():e.form.requestSubmit?e.form.requestSubmit():e.form.submit()}if(go&&!e.form&&searchy(e)){const b=[...document.querySelectorAll('button,[role=button],input[type=button]')].find(x=>/^(חפש|חיפוש|search|מצא|find)/i.test(name(x))&&box(x).w>3);if(b)b.click()}return{}},
  scroll(){const d=a.text=='up'?-1:1;let e=document.scrollingElement||document.documentElement;if(e.scrollHeight<=innerHeight+20||css(document.body).overflowY=='hidden'){let b=null,s=0;for(const x of document.querySelectorAll('*')){if(x.scrollHeight>x.clientHeight+60&&/(auto|scroll)/.test(css(x).overflowY)&&x.clientHeight*x.clientWidth>s){b=x;s=x.clientHeight*x.clientWidth}}if(b)e=b}const was=e.scrollTop;e.scrollBy({top:d*(e==document.scrollingElement?innerHeight:e.clientHeight)*(d>0?2.4:1),behavior:'instant'});return{moved:e.scrollTop!=was}},
  find(){const w=cl(a.text).toLowerCase().split(' ').filter(Boolean),o=[];for(const e of document.querySelectorAll(INT)){const b=box(e);if(b.w<3||b.h<3||css(e).visibility=='hidden')continue;const l=line(e),t=l.toLowerCase(),k=w.filter(x=>t.includes(x)).length;if(k)o.push([k,l])}o.sort((x,y)=>y[0]-x[0]);const tx=(document.body.innerText||'').split('\n').map(cl).filter(l=>l&&w.every(x=>l.toLowerCase().includes(x))).slice(0,8).map(l=>cut(l,240));return{x:[...o.slice(0,14).map(x=>x[1]),...tx].join('\n')}},
  /* picks from a list by conditions, so that the model does not have to compare numbers itself */
  choose(){
    const T=e=>cl(e.innerText),PR=/(?:₪|\$|€|£|ש"ח|ש״ח|NIS)\s*([\d.,]*\d)|([\d.,]*\d)\s*(?:₪|\$|€|£|ש"ח|ש״ח|שקל|NIS)(?!\s*\d)/g,TM=/(?:^|[^\d:.])([01]?\d|2[0-3]):([0-5]\d)(?![\d:])/g,num=s=>parseFloat(String(s).replace(/,(?=\d{3})/g,'').replace(/[^\d.]/g,''));
    const facts=e=>{PR.lastIndex=TM.lastIndex=0;const t=T(e),p=[...t.matchAll(PR)].map(m=>num(m[1]||m[2])).filter(x=>x>0),h=[...t.matchAll(TM)].map(m=>+m[1]*60+ +m[2]),r=t.match(/(?:דירוג|ציון|rating|rated|stars?|★|⭐)[^\d]{0,8}(\d(?:[.,]\d+)?)|(\d(?:[.,]\d+)?)\s*(?:\/\s*5|★|⭐|כוכבים|stars?|out of 5)/i);
      return{e,t,price:p.length?Math.min(...p):null,times:h,rating:r?num((r[1]||r[2]).replace(',','.')):null,out:/אזל|לא במלאי|חסר במלאי|אין במלאי|תפוס|מלא$|sold ?out|out of stock|unavailable|fully booked/i.test(t)||e.disabled||e.getAttribute('aria-disabled')=='true'}};
    const good=e=>{if(!/^(LI|DIV|TR|ARTICLE|A|BUTTON|SECTION|LABEL|OPTION|MY-|TIME)/.test(e.tagName)&&!e.getAttribute('role'))return false;const b=box(e);if(e.tagName!='OPTION'&&(b.w<8||b.h<8||css(e).visibility=='hidden'))return false;const t=T(e);PR.lastIndex=TM.lastIndex=0;return t.length>1&&t.length<420&&(PR.test(t)||(TM.lastIndex=0,TM.test(t))||/דירוג|★|rating/i.test(t))};
    const root=modal()||document.body,all=[...root.querySelectorAll('*')].filter(good),kids=new Map();all.forEach(e=>{const k=e.parentElement;if(k)kids.set(k,(kids.get(k)||[]).concat(e))});
    const sig=e=>{const f=facts(e);return(f.price!=null?'P':'')+(f.rating!=null?'R':'')+(f.times.length?'T':'')},groups=[];
    kids.forEach(l=>{const by={};l.forEach(e=>{if(/^T[DH]$/.test(e.tagName))return;const k=e.tagName+':'+sig(e);(by[k]=by[k]||[]).push(e)});for(const k in by)if(by[k].length>1)groups.push({g:by[k],k,n:k.split(':')[1].length})});
    groups.sort((x,y)=>y.n-x.n||y.g.length-x.g.length);let items=groups.length?groups.filter(x=>x.k==groups[0].k).flatMap(x=>x.g):[];
    items=items.filter(e=>!items.some(o=>o!==e&&e.contains(o)));if(items.length){const pa=items[0].parentElement;for(const e of all)if(e.parentElement==pa&&e.tagName==items[0].tagName&&!items.includes(e)&&T(e).length>12)items.push(e)}
    else items=all.filter(e=>!/^T[DH]$/.test(e.tagName)&&!all.some(o=>o!==e&&e.contains(o)&&!/^T[DH]$/.test(o.tagName)));
    if(!items.length)return{x:'No list with prices, ratings or hours is on this page now. Open the list first.'};
    const L=items.map(facts),q=String(a.text||'').replace(/[\u200e\u200f]/g,''),need=[],why=[];let sort=null;
    const cmp=(s)=>/<=|עד|up to|at most|max/i.test(s)?(x,v)=>x<=v:/<|מתחת|פחות|under|below|less|before|לפני/i.test(s)?(x,v)=>x<v:/>=|לפחות|at least|min\b|from|החל/i.test(s)?(x,v)=>x>=v:/>|מעל|יותר|over|above|more|after|אחרי/i.test(s)?(x,v)=>x>v:(x,v)=>x==v;
    for(let c of q.split(/[;,\n]| and | וגם /)){c=cl(c);if(!c)continue;const m=c.match(/(\d{1,2}):(\d{2})/),n=c.match(/\d[\d.,]*/);
      if(/cheap|lowest|זול/i.test(c)){sort=['price',1]}else if(/expensive|יקר/i.test(c)){sort=['price',-1]}
      else if(/(best|highest|top)[ -]*(rat|scor|review)|דירוג (הכי )?גבוה|הכי מדורג/i.test(c)&&!n)sort=['rating',-1];
      else if(/earliest|soonest|first|next|מוקדם|הבא|ראשון/i.test(c)&&!m)sort=['time',1];else if(/latest|last|מאוחר|אחרון/i.test(c)&&!m)sort=['time',-1];
      else if(m){const v=+m[1]*60+ +m[2],f=/[<>=]|after|before|אחרי|לפני|from|עד/i.test(c)?cmp(c):(x,y)=>x>=y;if(/earliest|first|next|מוקדם|הבא/i.test(c))sort=['time',1];need.push([c,o=>(o.times=o.times.filter(x=>f(x,v))).length>0]);if(!sort)sort=['time',1]}
      else if(/rat|star|דירוג|ציון|כוכב/i.test(c)&&n){const v=num(n[0]),f=cmp(c);need.push([c,o=>o.rating!=null&&f(o.rating,v)])}
      else if(/price|cost|מחיר|₪|\$|€|ש"ח|budget/i.test(c)&&n){const v=num(n[0]),f=/[<>=]|מתחת|מעל|עד|under|over|below|above|פחות|יותר|max|min/i.test(c)?cmp(c):(x,y)=>x<=y;need.push([c,o=>o.price!=null&&f(o.price,v)])}
      else if(/stock|availab|במלאי|פנוי/i.test(c))need.push([c,o=>!o.out]);
      else{const w=c.replace(/^(name|contains|word|שם)\s*[:=]?\s*/i,'').toLowerCase().split(' ').filter(x=>x.length>1);const h=w.filter(x=>L.some(o=>o.t.toLowerCase().includes(x)));if(h.length&&L.some(o=>h.every(x=>o.t.toLowerCase().includes(x)))){need.push([c,o=>h.every(x=>o.t.toLowerCase().includes(x))]);if(h.length<w.length)why.push('only "'+h.join(' ')+'" was found of "'+c+'"')}else if(w.length)why.push('NOT CHECKED: nothing in this list says "'+c+'"')}}
    /* words of the request itself that split the list ("direct", "without a stop") count even when the model forgot them */
    const said=cl(a.ask||'').toLowerCase().replace(/[^\p{L}\d ]/gu,' ').split(' ').filter(Boolean);
    if(L.length>2&&!/וגם|השווה|תשווה| or | vs |מול/.test(a.ask||''))said.forEach((w,i)=>{if(w.length<3||/^\d/.test(w))return;const vs=[w,w.replace(/^[הבלמכ]/,''),w.replace(/^(וה|של|שה)/,'')].filter(x=>x.length>2),v=vs.find(x=>L.some(o=>o.t.toLowerCase().split(/[^\p{L}\d]+/u).includes(x)));if(!v||q.toLowerCase().includes(v))return;const hits=L.filter(o=>o.t.toLowerCase().split(/[^\p{L}\d]+/u).includes(v)).length;if(hits==0||hits==L.length)return;const no=/^(בלי|ללא|לא|without|no|not)$/.test(said[i-1]||''),t=o=>o.t.toLowerCase().split(/[^\p{L}\d]+/u).includes(v)!=no;if(L.some(o=>need.every(n=>n[1](o))&&t(o)&&!o.out)){need.push([(no?'without ':'')+v,t]);why.push('Also from the request: '+(no?'without ':'')+v)}});
    if(!need.some(n=>/stock|availab|במלאי|פנוי/i.test(n[0])))need.push(['available',o=>!o.out]);
    const ok=[],no=[];for(const o of L){const f=need.find(n=>!n[1](o));f?no.push([o,f[0]]):ok.push(o)}
    const key=o=>!sort?0:sort[0]=='time'?(o.times.length?(sort[1]>0?Math.min(...o.times):Math.max(...o.times)):1e9*sort[1]):o[sort[0]]==null?1e9*sort[1]:o[sort[0]];if(sort)ok.sort((x,y)=>(key(x)-key(y))*sort[1]);
    const btn=e=>e.matches(INT)||e.tagName=='OPTION'||css(e).cursor=='pointer'?e:e.querySelector('a[href],button,[role=button]'),hm=x=>String(Math.floor(x/60)).padStart(2,'0')+':'+String(x%60).padStart(2,'0'),say=o=>{const b=btn(o.e);return(b?'['+id(b)+'] ':'')+cut(o.t,110)+(sort&&sort[0]=='time'&&o.times.length?' -> '+hm(key(o)):'')};
    const nx=[...document.querySelectorAll(INT)].find(e=>/^(הבא|לעמוד הבא|עוד|טען עוד|הצג עוד|next|more|load more|show more|›|»|>)\s*[›»>]?$/i.test(name(e))&&box(e).w>3&&!e.disabled);
    return{best:ok.length?{k:sort?key(ok[0])*sort[1]:0,t:cut(ok[0].t,110)}:null,next:nx?id(nx):0,x:(why.length?why.join('; ')+'\n':'')+(ok.length?'BEST: '+say(ok[0])+(ok.length>1?'\nThen: '+ok.slice(1,6).map(say).join(' || '):''):'Nothing on this page meets every condition.')+(no.length?'\nLeft out: '+no.slice(0,8).map(([o,r])=>cut(o.t,60)+' ('+(r=='available'?'not available':'not '+r)+')').join(' || '):'')+''}},
  read(){const m=document.querySelector('article,main,[role=main]'),t=((m&&m.innerText.length>500?m:document.body).innerText||'').replace(/[ \t\u00a0]+/g,' ').replace(/\s*\n\s*/g,'\n').trim();const w=cl(a.text||'').toLowerCase();let s=0;if(w){const i=t.toLowerCase().indexOf(w);if(i>0)s=Math.max(0,i-600)}return{t:cl(document.title),u:location.href,x:a.all?t.slice(0,60000):t.slice(s,s+5400)+(t.length>s+5400?'…':'')}}
};
try{return JSON.stringify(OPS[op]())}catch(e){return JSON.stringify({error:e.message})}})
