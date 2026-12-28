/* What the model's own code can use. Everything outside goes through one gate, the same one its tools go through. */
(function(){
'use strict';
let n=0;const wait=new Map(),out=[];let size=0;
const say=(...a)=>{const s=a.map(x=>typeof x=='string'?x:x instanceof Error?x.message:x instanceof HTMLCanvasElement?`[canvas ${x.width}x${x.height}]`:(()=>{try{return JSON.stringify(x)}catch(e){return String(x)}})()).join(' ');if(size<6000){out.push(s);size+=s.length}};
const ask=(kind,data)=>new Promise((ok,no)=>{const i=++n;wait.set(i,[ok,no]);window.__post(i,kind,JSON.stringify(data||{}))});
window.__answer=(i,good,v)=>{const w=wait.get(i);if(!w)return;wait.delete(i);good?w[0](v):w[1](new Error(v))};
let last=null,kept=false;const all=[];
const pic=src=>new Promise((ok,no)=>{const i=new Image();i.onload=()=>{const c=document.createElement('canvas');c.width=i.naturalWidth;c.height=i.naturalHeight;c.getContext('2d').drawImage(i,0,0);c.ctx=c.getContext('2d');last=c;all.push([c,c.toDataURL('image/jpeg',.3)]);ok(c)};i.onerror=()=>no(new Error('the picture could not be opened'));i.src=src});
const canvasOf=x=>x instanceof HTMLCanvasElement?x:x&&x.canvas instanceof HTMLCanvasElement?x.canvas:last;
Object.assign(window,{
  print:say,
  /* a canvas with the picture on it: c.width, c.height, c.ctx */
  picture:async(name='attached')=>pic(await ask('picture',{name:String(name)})),
  canvas:(w=1000,h=1000,color)=>{const c=document.createElement('canvas');c.width=w;c.height=h;c.ctx=c.getContext('2d');if(color){c.ctx.fillStyle=color;c.ctx.fillRect(0,0,w,h)}last=c;all.push([c,'']);return c},
  /* where a thing is, in pixels: {x,y,w,h,cx,cy,left,top,right,bottom}. An error when it is not there */
  find:async(what,c)=>{const l=await window.findAll(what,c);if(!l.length)throw new Error('"'+what+'" was not found in the picture');return l[0]},
  findAll:async(what,c)=>{c=canvasOf(c);if(!c)throw new Error('load a picture first: const c = await picture()');const k=Math.min(1,1400/Math.max(c.width,c.height)),t=document.createElement('canvas');t.width=Math.round(c.width*k);t.height=Math.round(c.height*k);t.getContext('2d').drawImage(c,0,0,t.width,t.height);
    const b=JSON.parse(await ask('find',{what:String(what),image:t.toDataURL('image/jpeg',.9)}));return b.map(v=>{const y=v[0]*c.height/1000,x=v[1]*c.width/1000,B=v[2]*c.height/1000,R=v[3]*c.width/1000;return{x,y,w:R-x,h:B-y,cx:(x+R)/2,cy:(y+B)/2,left:x,top:y,right:R,bottom:B}})},
  show:async(c,name)=>{c=canvasOf(await c);kept=true;if(!c)throw new Error('nothing to show: pass a canvas');const s=await ask('show',{image:c.toDataURL('image/jpeg',.93),name:name||''});say(s);return s},
  save:async(name,text)=>{kept=true;text=await text;const s=await ask('save',text instanceof HTMLCanvasElement?{name:String(name),image:text.toDataURL('image/png')}:{name:String(name),text:typeof text=='string'?text:JSON.stringify(text,null,1)});say(s);return s},
  /* any other tool, by the names and arguments the model already knows */
  tool:async(name,args)=>ask('tool',{name:String(name),args:args||{}}),
  sleep:ms=>new Promise(r=>setTimeout(r,Math.min(ms,20000)))
});
window.read=url=>window.tool('web_read',{url});window.search=q=>window.tool('web_search',{query:q});
console.log=console.info=console.warn=console.error=say;
window.__run=async code=>{
  let ok=true;
  try{
    const F=Object.getPrototypeOf(async function(){}).constructor;let f;
    try{f=new F('return (\n'+code.trim().replace(/;+\s*$/,'')+'\n)')}catch(e){f=new F(code)}
    const v=await f();if(v instanceof HTMLCanvasElement&&!kept)await window.show(v);
    if(!kept){const d=all.filter(([c,was])=>c.toDataURL('image/jpeg',.3)!=was).pop();if(d)await window.show(d[0])} // a picture was made and nobody showed itif(v!==undefined&&!(v instanceof HTMLCanvasElement))say(v);
  }catch(e){ok=false;const m=/^(Type|Reference|Range|Syntax)Error$/.test(e.name)&&/<anonymous>:(\d+)/.exec(e.stack||'');say('Error: '+e.message+(m?' (line '+Math.max(1,m[1]-2)+')':''))}
  window.__post(0,ok?'done':'failed',JSON.stringify({text:out.join('\n')}));
};
})();
