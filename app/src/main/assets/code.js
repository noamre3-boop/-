/* What the model's own code can use. Everything outside goes through one gate, the same one its tools go through. */
(function(){
'use strict';
let n=0;const wait=new Map(),out=[];let size=0;
const say=(...a)=>{const s=a.map(x=>typeof x=='string'?x:x instanceof Error?x.message:x instanceof HTMLCanvasElement?`[canvas ${x.width}x${x.height}]`:(()=>{try{return JSON.stringify(x)}catch(e){return String(x)}})()).join(' ');if(size<6000){out.push(s);size+=s.length}};
const ask=(kind,data)=>new Promise((ok,no)=>{const i=++n;wait.set(i,[ok,no]);window.__post(i,kind,JSON.stringify(data||{}))});
window.__answer=(i,good,v)=>{const w=wait.get(i);if(!w)return;wait.delete(i);good?w[0](v):w[1](new Error(v))};
let looked=false,last=null,kept=false,shows=0;const all=[];
const pic=src=>new Promise((ok,no)=>{const i=new Image();i.onload=()=>{const c=made('canvas');c.width=i.naturalWidth;c.height=i.naturalHeight;c.getContext('2d').drawImage(i,0,0);c.ctx=c.getContext('2d');last=c;all.push([c,c.toDataURL('image/jpeg',.3)]);ok(c)};i.onerror=()=>no(new Error('the picture could not be opened'));i.src=src});
/* canvas(...) used without keeping what it returns still works: the name itself then stands for the last one */
/* the drawing words work on the canvas itself too: c.fillRect is c.ctx.fillRect */
const ease=c=>{const x=c.ctx=c.ctx||c.getContext('2d');for(let p=x;p&&p!==Object.prototype;p=Object.getPrototypeOf(p))for(const k of Object.getOwnPropertyNames(p)){if(k in c||k=='constructor'||k=='canvas')continue;try{if(typeof x[k]=='function')c[k]=(...a)=>x[k](...a);else Object.defineProperty(c,k,{get:()=>x[k],set:v=>{x[k]=v},configurable:true})}catch(e){}}
  for(const k of ['pixel','line','label','circle','box','look','show','crop','effect','mirror','cut','paste'])if(!(k in c))c[k]=(...a)=>window[k](c,...a);if(!c.find){c.find=w=>window.find(w,c);c.findAll=w=>window.findAll(w,c)}
  window.c=c;window.ctx=x;return c};
const made=document.createElement.bind(document),loose=[];document.createElement=(t,...a)=>{const e=made(t,...a);if(/^canvas$/i.test(t))loose.push([e,'']);return e};
const blank=(w,h)=>{const c=made('canvas');c.width=Math.max(1,Math.round(w));c.height=Math.max(1,Math.round(h));return ease(c)};
const same=c=>{ease(c);for(const f of [window.canvas,window.picture])if(f)for(const k of ['ctx','width','height'])try{Object.defineProperty(f,k,{get:()=>c[k],set:v=>{c[k]=v},configurable:true})}catch(e){}if(window.canvas){window.canvas.getContext=()=>c.ctx;window.canvas.toDataURL=(...a)=>c.toDataURL(...a)}return c};
const canvasOf=x=>x instanceof HTMLCanvasElement?x:x&&x.canvas instanceof HTMLCanvasElement?x.canvas:last;
Object.assign(window,{
  print:say,
  /* a canvas with the picture on it: c.width, c.height, c.ctx */
  picture:async(name='attached')=>{let u;if(/^(canvas|blank|new|empty|white|page)$/i.test(String(name)))return window.canvas();try{u=await ask('picture',{name:String(name)})}catch(e){if(/no pictures|no picture is attached/i.test(e.message)){say('(no picture was attached, so this is an empty canvas)');return window.canvas()}throw e}return same(await pic(u))},
  canvas:(w=1000,h=1000,color='white')=>{const c=made('canvas');c.width=w;c.height=h;c.ctx=c.getContext('2d');if(color){c.ctx.fillStyle=color;c.ctx.fillRect(0,0,w,h)}last=c;all.push([c,'']);return same(c)},
  /* new canvases made from one that exists */
  effect:(c,filter)=>{c=canvasOf(c);const n=blank(c.width,c.height);n.ctx.filter=filter;if(filter&&filter!='none'&&n.ctx.filter=='none')throw new Error('effect does not know "'+filter+'". It takes CSS filters: grayscale(1), brightness(1.4), contrast(1.3), sepia(1), invert(1), blur(8px), saturate(2). For a mirror image use mirror(c)');n.ctx.drawImage(c,0,0);n.ctx.filter='none';all.push([n,'']);return n},
  mirror:c=>{c=canvasOf(c);const n=blank(c.width,c.height);n.ctx.translate(c.width,0);n.ctx.scale(-1,1);n.ctx.drawImage(c,0,0);n.ctx.setTransform(1,0,0,1,0,0);all.push([n,'']);return n},
  crop:(c,b)=>{c=canvasOf(c);const n=blank(b.w,b.h);n.ctx.drawImage(c,b.x,b.y,b.w,b.h,0,0,n.width,n.height);all.push([n,'']);return n},
  /* puts a box of one canvas on the same place in another, or on another place */
  paste:(to,from,b,at)=>{to=canvasOf(to);from=canvasOf(from);b=b||{x:0,y:0,w:from.width,h:from.height};at=at||b;to.ctx.drawImage(from,b.x,b.y,b.w,b.h,at.x,at.y,at.w||b.w,at.h||b.h);return to},
  /* where a thing is, in pixels: {x,y,w,h,cx,cy,left,top,right,bottom}. An error when it is not there */
  find:async(what,c)=>{const l=await window.findAll(what,c);if(!l.length)throw new Error('"'+what+'" was not found in the picture');return l[0]},
  findAll:async(what,c)=>{c=canvasOf(c);if(!c)throw new Error('load a picture first: const c = await picture()');const k=Math.min(1,1400/Math.max(c.width,c.height)),t=made('canvas');t.width=Math.round(c.width*k);t.height=Math.round(c.height*k);t.getContext('2d').drawImage(c,0,0,t.width,t.height);
    const b=JSON.parse(await ask('find',{what:String(what),image:t.toDataURL('image/jpeg',.9)}));return b.map(v=>{const y=v[0]*c.height/1000,x=v[1]*c.width/1000,B=v[2]*c.height/1000,R=v[3]*c.width/1000;return{x,y,w:R-x,h:B-y,cx:(x+R)/2,cy:(y+B)/2,left:x,top:y,right:R,bottom:B,at:(a,b)=>({x:x+(R-x)*a,y:y+(B-y)*b})}})},
  /* only the thing, along its outline, on an empty canvas of the same size */
  cut:async(c,what)=>{c=canvasOf(await c);const f=typeof what=='string'?await window.find(what,c):what||null,k=Math.min(1,1600/Math.max(c.width,c.height)),t=made('canvas');t.width=Math.round(c.width*k);t.height=Math.round(c.height*k);t.getContext('2d').drawImage(c,0,0,t.width,t.height);const n=blank(c.width,c.height);
    try{const u=await ask('cut',{image:t.toDataURL('image/jpeg',.93),box:f?[f.y*1000/c.height,f.x*1000/c.width,(f.y+f.h)*1000/c.height,(f.x+f.w)*1000/c.width]:null});const i=await new Promise((o,x)=>{const q=new Image();q.onload=()=>o(q);q.onerror=x;q.src=u});n.ctx.drawImage(i,0,0,c.width,c.height)}
    catch(e){if(!f)throw new Error('the outline is not available now');n.ctx.drawImage(c,f.x,f.y,f.w,f.h,f.x,f.y,f.w,f.h)}return n},
  show:async(c,name)=>{c=canvasOf(await c);kept=true;if(!c)throw new Error('nothing to show: pass a canvas');const o=made('canvas');o.width=c.width;o.height=c.height;const x=o.getContext('2d');x.fillStyle='white';x.fillRect(0,0,o.width,o.height);x.drawImage(c,0,0);shows++;const s=await ask('show',{image:o.toDataURL('image/jpeg',.93),name:name||''});say(s);return s},
  /* a straight line, and words that stay readable on anything */
  line:(c,x1,y1,x2,y2,color='gold',width)=>{c=canvasOf(c);const x=c.ctx;x.save();x.strokeStyle=color;x.lineWidth=width||Math.max(2,c.width/170);x.beginPath();x.moveTo(x1,y1);x.lineTo(x2,y2);x.stroke();x.restore();return c},
  /* a filled box: a bar of a chart, a background */
  rect:(c,x,y,w,h,color='black')=>{c=canvasOf(c);if(x&&typeof x=='object'){color=typeof y=='string'?y:color;({x,y,w,h}=x)}for(const v of [x,y,w,h])if(typeof v!='number'||!isFinite(v))throw new Error('rect needs numbers: rect(c, x, y, width, height, color)');const k=c.ctx;k.save();k.fillStyle=color;k.fillRect(x,y,w,h);k.restore();return c},
  /* the color of one point, and a private look: the model sees it, the user does not */
  pixel:(c,x,y)=>{c=canvasOf(c);const d=c.ctx.getImageData(Math.max(0,Math.min(c.width-1,Math.round(x))),Math.max(0,Math.min(c.height-1,Math.round(y))),1,1).data;return '#'+[...d].slice(0,3).map(v=>v.toString(16).padStart(2,'0')).join('')},
  look:async(c,b)=>{c=canvasOf(await c);if(!c)throw new Error('load a picture first');b=b||{x:0,y:0,w:c.width,h:c.height};
    const x0=Math.max(0,b.x),y0=Math.max(0,b.y),w=Math.min(c.width-x0,b.w),h=Math.min(c.height-y0,b.h),k=900/Math.max(w,h),o=made('canvas'),M=46;o.width=Math.round(w*k)+M;o.height=Math.round(h*k)+M;const g=o.getContext('2d');g.fillStyle='white';g.fillRect(0,0,o.width,o.height);g.drawImage(c,x0,y0,w,h,M,M,w*k,h*k);
    g.font='bold 17px sans-serif';g.textAlign='center';g.textBaseline='middle';const step=(n=>{const p=10**Math.floor(Math.log10(n)),r=n/p;return(r<1.5?1:r<3.5?2:r<7.5?5:10)*p})(Math.max(w,h)/6);
    for(let v=Math.ceil(x0/step)*step;v<=x0+w;v+=step){const X=M+(v-x0)*k;g.fillStyle='black';g.fillText(v,X,M/2);g.strokeStyle='rgba(255,255,255,.7)';g.lineWidth=1;g.beginPath();g.moveTo(X,M);g.lineTo(X,o.height);g.stroke()}
    for(let v=Math.ceil(y0/step)*step;v<=y0+h;v+=step){const Y=M+(v-y0)*k;g.fillStyle='black';g.fillText(v,M/2,Y);g.strokeStyle='rgba(255,255,255,.7)';g.beginPath();g.moveTo(M,Y);g.lineTo(o.width,Y);g.stroke()}
    looked=true;const s=await ask('look',{image:o.toDataURL('image/jpeg',.9)});say(s);return s},
  /* the outline of a box; with no box, a frame around the whole picture */
  box:(c,b,color='red',width)=>{c=canvasOf(c);const x=c.ctx,w=width||Math.max(3,c.width/(b?140:28));x.save();x.strokeStyle=color;x.lineWidth=w;b?x.strokeRect(b.x,b.y,b.w,b.h):x.strokeRect(w/2,w/2,c.width-w,c.height-w);x.restore();return c},
  circle:(c,x,y,r,color='red')=>{c=canvasOf(c);const k=c.ctx;k.save();k.fillStyle=color;k.beginPath();k.arc(x,y,r,0,7);k.fill();k.restore();return c},
  /* color('white') and the like: some write it this way */
  color:(...a)=>typeof a[0]=='number'?`rgba(${a[0]},${a[1]},${a[2]},${a[3]==null?1:a[3]})`:a[0],
  rgb:(r,g,b)=>`rgb(${r},${g},${b})`,rgba:(r,g,b,a=1)=>`rgba(${r},${g},${b},${a})`,
  label:(c,text,px,py,size,color='black')=>{c=canvasOf(c);const x=c.ctx;x.save();x.font='bold '+(size||Math.round(c.width/25))+'px sans-serif';x.textAlign='center';x.textBaseline='middle';x.fillStyle=color;x.fillText(String(text),px,py);x.restore();return c},
  save:async(name,text)=>{kept=true;text=await text;const s=await ask('save',text instanceof HTMLCanvasElement?{name:String(name),image:text.toDataURL('image/png')}:{name:String(name),text:typeof text=='string'?text:JSON.stringify(text,null,1)});say(s);return s},
  /* any other tool, by the names and arguments the model already knows */
  tool:async(name,args)=>ask('tool',{name:String(name),args:args||{}}),
  sleep:ms=>new Promise(r=>setTimeout(r,Math.min(ms,20000)))
});
window.read=url=>window.tool('web_read',{url});window.search=q=>window.tool('web_search',{query:q});
console.log=console.info=console.warn=console.error=say;
window.__run=async code=>{
  let ok=true;
  code=code.replace(/^[ \t]*#(?![0-9a-fA-F]{3,8}['"`;, ]).*$/gm,''); // notes in the manner of Python
  /* small habits from Python that have one meaning in JavaScript */
  if(!/\/\/|\/\*/.test(code))code=code.replace(/([\w)\];'"])[ \t]+#[ \t].*$/gm,'$1');
  code=code.replace(/\bf(["'])((?:(?!\1)[^\\\n]|\\.)*)\1/g,(m,q,t)=>'`'+t.replace(/\{([^{}:]+)(?::[^{}]*?\.(\d)f)?[^{}]*\}/g,(m,e,d)=>d?'${('+e+').toFixed('+d+')}':'${'+e+'}')+'`');
  /* canvas = ... without a declaration: a name of its own, so the helper stays */
  for(const n of ['canvas','picture','line','label','box','rect','find','cut','show'])if(new RegExp('(^|[;\\n{])\\s*'+n+'\\s*=(?!=)').test(code)){code='let '+n+'_;\n'+code.replace(new RegExp('(?<![\\w.$\'"`])'+n+'\\b(?!\\s*\\()(?![\'"`])','g'),n+'_')}
  /* const canvas = canvas(...) would hide the helper from itself */
  if(/^\s*(from\s+[\w.]+\s+import\s|import\s+[\w., ]+$|def\s+\w+\s*\(.*\)\s*(->.*)?:\s*$|print\s+['"\w])/m.test(code)&&!/\b(const|let|function)\b/.test(code)){say('Error: this is Python, and only JavaScript runs here. Write it in JavaScript: const a = new Date(\'2026-12-28\'), b = new Date(\'2027-03-14\'); print(Math.round((b-a)/864e5)); lists are arrays, print(...) prints.');window.__post(0,'failed',JSON.stringify({text:out.join('\n')}));return}
  const soon='picture|find|findAll|cut|show|look|save|tool|read|search|sleep';
  code=code.replace(/\b(const|let|var)(\s+)([A-Za-z]\w*)\s*=\s*(?:await\s+)?\3\s*\(/g,(m,k,g,x)=>typeof window[x]=='function'?`${k}${g}${x} = ${soon.split('|').includes(x)?'await ':''}window.${x}(`:m);
  const awaited=code.replace(/(^|[^\w.$])(?<!await\s)(?<!function\s)(picture|find|findAll|cut|show|look|save|tool|read|search|sleep)\s*\(/g,(m,a,b)=>`${a}await ${b}(`).replace(/await\s+await/g,'await'),lines=code.split('\n');
  try{
    const F=Object.getPrototypeOf(async function(){}).constructor;let f;
for(const src of [awaited,code]){try{f=new F('return (\n'+src.trim().replace(/;+\s*$/,'')+'\n)');break}catch(e){}try{f=new F('\n'+src);break}catch(e){if(src===code)throw e}}
    const v=await f();if(v instanceof HTMLCanvasElement&&!kept)await window.show(v);
    if(!kept&&!looked){const ch=([c,was])=>c.width>40&&c.height>40&&c.toDataURL('image/jpeg',.3)!=was,d=all.filter(ch).pop()||loose.filter(ch).sort((a,b)=>a[0].width*a[0].height-b[0].width*b[0].height).pop();if(d)await window.show(d[0])}
    if(v!==undefined&&!(v instanceof HTMLCanvasElement))say(v);
    if(shows>1)say('Note: '+shows+' separate pictures were shown. If one picture was asked for, such as a collage, make one canvas, paste each part into its own place with paste(big,part,null,{x,y,w,h}), and show once.');
  }catch(e){ok=false;const m=/^(Type|Reference|Range|Syntax)Error$/.test(e.name)&&/<anonymous>:(\d+)/.exec(e.stack||'');const n=m?Math.max(1,m[1]-3):0,l=n&&lines[n-1]?lines[n-1].trim().slice(0,120):'';say('Error: '+e.message+(l?' (line '+n+': '+l+')':'')+(/undefined|not defined|null/.test(e.message)?'. Remember: const c = await picture(\'attached\') or const c = canvas(w,h,\'white\'); draw with c.ctx; const f = await find(\'face\') gives f.x f.y f.w f.h.':''))}
  window.__post(0,ok?'done':'failed',JSON.stringify({text:out.join('\n')}));
};
})();
