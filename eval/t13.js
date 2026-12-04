// duo: fast model plans, drafts and races the main model on a fix
const {JSDOM}=require('jsdom');const fs=require('fs');
const html=fs.readFileSync('/home/claude/repo/app/src/main/assets/index.html','utf8');
const mk=(file,gb)=>({path:'/d/'+file,file,gb,arch:'qwen35',kind:'llm',name:file,vision:true,visionFile:'/d/mm',mtp:'',cfg:{tps:10}});
let active='/d/Huihui-Qwen3.5-4B-abliterated.Q4_K_S.gguf';
const LIBM=[mk('Huihui-Qwen3.5-4B-abliterated.Q4_K_S.gguf',2.56),mk('Huihui-Qwen3.5-0.8B-abliterated.Q4_K_S.gguf',0.5)];
const lib=()=>JSON.stringify({models:LIBM.map(m=>Object.assign({},m,{active:m.path===active})),extras:[],storage:true});
const GOOD='<!DOCTYPE html><html><head><meta charset="utf-8"><title>Pong</title><script src="gami.js"></script></head><body><script>\nGami.game({title:"Pong",init(g){g.spawn("ball",{r:8,vx:200,vy:200,bounce:true})}});\n</script></body></html>';
const BAD=GOOD.replace('g.spawn("ball"','g.spawn(ball');
let mainRuns=[],fastRuns=[],tested=[],mainPending=null,stops=0;
const dom=new JSDOM(html,{url:'https://app.local/',runScripts:'dangerously',beforeParse(w){w.confirm=()=>false;
  w.Android=new Proxy({},{get:(_,k)=>(...a)=>{
    if(k==='state')return JSON.stringify({active:'x',hasModel:true,loaded:true,ramGB:12,threads:4,autoThreads:4,cores:8,storage:true,models:[]});
    if(k==='library')return lib();if(k==='useModel'){active=a[0];return true}if(k==='promptFormat')return 'chatml';if(k==='engineInfo')return '{}';
    if(k==='visionReady'||k==='storageOk'||k==='hasImage')return true;if(k==='downloading'||k==='restore')return '';
    if(k==='testApp'){tested.push(a[1]);const bad=a[1].includes('g.spawn(ball');setTimeout(()=>w.onTested(a[0],JSON.stringify({probe:{blank:false,gami:{frames:bad?1:60,state:'play',t:1,overAt:-1}},errors:bad?['Uncaught ReferenceError: ball is not defined (line 2)']:[],shot:'',shotId:''})),5);return}
    if(k==='stop'){stops++;if(mainPending){const p=mainPending;mainPending=null;clearTimeout(p.t);w.onRaw(p.partial,'{"tps":3,"gen":5}')}return}
    if(k==='fastStop')return;
    if(k==='run'){const m=JSON.parse(a[1]);const last=m.msgs.at(-1).text;mainRuns.push(last.slice(0,60));
      const r=last.includes('found these problems')?'```html\n'+GOOD+'\n```':'```html\n'+BAD+'\n```';
      const delay=last.includes('found these problems')?3000:50;   // the main model is slow on the fix
      const p={partial:'```html\n<!DOCTYPE html>',t:setTimeout(()=>{mainPending=null;w.onToken(r);w.onRaw(r,'{"tps":3,"gen":50}')},delay)};mainPending=p;return}
    if(k==='fastRun'){const [path,msgs,,,,,tag]=a;fastRuns.push(tag);const last=JSON.parse(msgs).msgs.at(-1).text;
      const r=tag.startsWith('plan')?'- a pong game\n- paddle and ball':tag.startsWith('draft')?'```html\n'+GOOD+'\n```':'```html\n'+GOOD+'\n```';
      setTimeout(()=>{w.onFastToken(tag,r);w.onFastRaw(tag,r,'{"tps":40,"gen":20}')},tag.startsWith('draft')?400:100);return}
  }});}});
const w=dom.window,d=w.document,sleep=ms=>new Promise(r=>setTimeout(r,ms));
const files=()=>{const P=JSON.parse(w.localStorage.getItem('gc_projects'));return P[w.localStorage.getItem('gc_cur')].files};
let f=0;const ok=(c,m)=>{console.log((c?'PASS ':'FAIL ')+m);if(!c)f++};
(async()=>{await sleep(80);w.eval('cfg.mt=false;cfg.duo=true');
 ok(w.duoOn()&&/0\.8B/.test(w.fastModel().file),'duo on with Qwen 0.8B as the fast model');
 d.getElementById('q').value='תבנה משחק פינג פונג';d.getElementById('send').click();
 await sleep(1500);
 ok(fastRuns[0].startsWith('plan')&&!mainRuns.some(x=>x.includes('First plan it')),'plan done by the fast model');
 ok(fastRuns.some(t=>t.startsWith('draft')),'fast draft started next to the main build');
 ok(fastRuns.some(t=>t.startsWith('fix')),'fast fix raced the main fix');
 ok(stops>=1,'main fix stopped after the fast fix won');
 ok(files()['index.html']===GOOD.replace(/\n$/,'')||files()['index.html'].includes('g.spawn("ball"'),'project has the fixed file');
 ok(d.body.textContent.includes('המודל המהיר תיקן ראשון'),'chat shows who fixed it');
 ok(/נבדק ועובד/.test((d.querySelector('.res')||{}).textContent||''),'final card: tested and working');
 ok(!w.eval('busy'),'task finished');
 console.log(f?f+' FAILED':'ALL PASS');process.exit(0)})().catch(e=>{console.log('ERR',e.stack);process.exit(1)});
