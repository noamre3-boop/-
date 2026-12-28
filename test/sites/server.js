// The app's own browse.js in a real Chromium, driven over HTTP the way Browser.java drives the WebView.
const {chromium}=require('playwright'),http=require('http'),fs=require('fs'),site=require('./site.js');
const src=fs.readFileSync(__dirname+'/../../app/src/main/assets/browse.js','utf8').trim();let b,c,p,state={},w=ms=>new Promise(r=>setTimeout(r,ms));
async function fresh(){if(c)await c.close();state={};c=await b.newContext({viewport:{width:412,height:820},isMobile:true,hasTouch:true,ignoreHTTPSErrors:true});p=await c.newPage();p.on('dialog',d=>d.dismiss());
  await c.route('**/*',async r=>{const u=new URL(r.request().url());if(u.pathname=='/__state'){Object.assign(state,JSON.parse(r.request().postData()));return r.fulfill({body:'ok'})}const h=site(u);return h?r.fulfill({contentType:'text/html; charset=utf-8',body:'<!doctype html>'+h}):r.abort()})}
const J=async(o,a={})=>{const r=JSON.parse(await p.evaluate(src+'('+JSON.stringify(o)+','+JSON.stringify(a)+')'));if(r.error)throw new Error(r.error);return r};
async function settle(n=9000){const end=Date.now()+n;let was='',still=0;while(Date.now()<end){await w(160);let r;try{r=await J('ready')}catch(e){continue}if(r.wait){still=0;was=r.n;continue}still=r.n===was?still+1:0;was=r.n;if(still>=2&&r.r=='complete')return}}
async function see(){const r=await J('snap');return `Page: ${r.t}\n${r.u}\n${r.x}${r.up?'\n(more above: scroll up)':''}${r.more?'\n(more below: scroll down, or find)':''}${r.secret?'\n(To sign in or pay: action user. The user fills it, then you go on.)':''}`}
async function run(a){const act=a.action||(a.url?'open':'see'),id={id:a.id,text:a.text||''};if(act!='open'&&p.url()=='about:blank')throw new Error('no page is open yet. Start with action open.');
  if(act=='open'){let u=a.url||a.text;if(!/^https?:/.test(u))u='https://'+u;try{await p.goto(u,{timeout:9000})}catch(e){throw new Error('the page did not open')}await settle()}
  else if(act=='click'){const t=await J('aim',id),was=(await J('ready')).n;if(t.ok){await p.touchscreen.tap(t.x,t.y);await w(220)}let h={};try{h=await J('hit')}catch(e){}if(h.hit===false)await J('press',id);await w(150);await settle();for(let i=0;i<9;i++){let n;try{n=(await J('ready')).n}catch(e){break}if(n!==was)break;await w(200)}await settle(3000)}
  else if(act=='type'){const r=await J('type',id);if(r.page){await w(150);await settle();return see()}if(!a.submit)return `Field ${a.id} now has: ${r.now}`;await w(200);await J('enter',id);await w(300);await settle()}
  else if(act=='scroll'){await J('scroll',{text:a.text||'down'});await w(200)}
  else if(act=='back'){await p.goBack();await settle()}
  else if(act=='find')return(await J('find',id)).x||'Not found on this page.';
  else if(act=='choose')return(await J('choose',id)).x;
  else if(act=='read'){const r=await J('read',id);return `Text of ${r.t} (${r.u}):\n${r.x}`}
  else if(act=='user'){state.user=(state.user||0)+1;if(await p.$('#p')){await p.fill('#u','noam@example.org');await p.fill('#p','x');await p.click('#i')}await w(200);return '(The user did their part.)\n'+await see()}
  return see()}
// the code tool: the app's own code.js, with the app's gate played by the test program
const lib=fs.readFileSync(__dirname+'/../../app/src/main/assets/code.js','utf8');
const gate=(kind,data)=>new Promise((ok,no)=>{const q=http.request({host:'127.0.0.1',port:8098,path:'/'+kind,method:'POST'},r=>{let d='';r.on('data',x=>d+=x);r.on('end',()=>r.statusCode==200?ok(d):no(new Error(d)))});q.on('error',no);q.end(data)});
async function code(src){const x=await b.newContext(),g=await x.newPage();await g.route('**/*',r=>r.abort());return new Promise(async done=>{const end=v=>{clearTimeout(t);done(v);x.close()},t=setTimeout(()=>end('Error: the code did not finish'),240000);
  await g.exposeFunction('__post',async(i,k,j)=>{if(i==0){const v=JSON.parse(j).text;return end(k=='done'?v||'(it ran and printed nothing. Use print to see values, show to show a picture)':v.includes('Error: ')?'Error: '+v.replace('Error: ',''):'Error: '+v)}let ok=true,v;try{v=await gate(k,j)}catch(e){ok=false;v=e.message}g.evaluate(([i,o,v])=>__answer(i,o,v),[i,ok,v]).catch(()=>{})});
  await g.evaluate(lib);g.evaluate(s=>{__run(s)},src).catch(e=>end('Error: '+e.message))})}
(async()=>{b=await chromium.launch();await fresh();http.createServer((q,r)=>{let d='';q.on('data',x=>d+=x);q.on('end',async()=>{let o;try{if(q.url=='/code')o=await code(d);else if(q.url=='/fresh'){await fresh();o='ok'}else if(q.url=='/state')o=JSON.stringify(state);else if(q.url=='/label'){const l=await J('label',JSON.parse(d));o=JSON.stringify(l)}else o=await run(JSON.parse(d))}catch(e){o='Error: '+e.message}r.end(o)})}).listen(8099,'127.0.0.1',()=>console.log('sites ready'))})();
