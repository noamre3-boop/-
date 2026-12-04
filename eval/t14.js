// Flash LFM + Hebrew: translate in, translate the prose out, code untouched
const {JSDOM}=require('jsdom');const fs=require('fs');
const html=fs.readFileSync('/home/claude/repo/app/src/main/assets/index.html','utf8');
const lib=JSON.stringify({models:[{path:'/d/LFM2.5-230M-Q4_0.gguf',file:'LFM2.5-230M-Q4_0.gguf',gb:.15,arch:'lfm2',kind:'llm',name:'lfm',vision:false,visionFile:'',mtp:'',active:true,cfg:{tps:120}},
  {path:'/d/Huihui-Qwen3.5-4B-abliterated.Q4_K_S.gguf',file:'Huihui-Qwen3.5-4B-abliterated.Q4_K_S.gguf',gb:2.5,arch:'qwen35',kind:'llm',name:'q',vision:true,visionFile:'/d/mm',mtp:'',active:false,cfg:{tps:10}}],extras:[],storage:true});
let runs=[],trs=[],temps=[],deleted=[];
const dom=new JSDOM(html,{url:'https://app.local/',runScripts:'dangerously',beforeParse(w){w.confirm=()=>true;
  w.Android=new Proxy({},{get:(_,k)=>(...a)=>{
    if(k==='state')return JSON.stringify({active:'x',hasModel:true,loaded:true,ramGB:12,threads:4,autoThreads:4,cores:8,storage:true,models:[]});
    if(k==='library')return lib;if(k==='useModel')return true;if(k==='promptFormat')return 'chatml';if(k==='engineInfo')return '{}';
    if(k==='visionReady'||k==='storageOk'||k==='hasImage')return true;if(k==='downloading'||k==='restore')return '';
    if(k==='deleteFile'){deleted.push(a[0]);return}
    if(k==='translate'){trs.push([a[2],a[3],a[1]]);const out=a[2]==='he'?'Hi, what is a black hole?':'חור שחור הוא אזור בחלל.';setTimeout(()=>w.onTranslated(a[0],out),5);return}
    if(k==='run'){const m=JSON.parse(a[1]);runs.push(m.msgs.at(-1).text);temps.push(a[6]);const r='A black hole is a region of space.';setTimeout(()=>{w.onToken(r);w.onRaw(r,'{"tps":120,"gen":9}')},5)}}});}});
const w=dom.window,d=w.document,sleep=ms=>new Promise(r=>setTimeout(r,ms));
let f=0;const ok=(c,m)=>{console.log((c?'PASS ':'FAIL ')+m);if(!c)f++};
(async()=>{await sleep(80);
 ok(/LFM/.test(w.route('שלום',0).id),'Flash LFM is the one model');
 d.getElementById('q').value='היי, מה זה חור שחור?';d.getElementById('send').click();await sleep(300);
 ok(trs[0]&&trs[0][0]==='he'&&trs[0][1]==='en','request translated he→en');
 ok(runs[0]==='Hi, what is a black hole?','the model sees English');
 ok(temps[0]===0.3,'LFM temperature 0.3');
 ok(trs[1]&&trs[1][0]==='en'&&trs[1][1]==='he','reply translated en→he');
 ok(d.getElementById('chat').textContent.includes('חור שחור הוא אזור בחלל'),'user reads Hebrew');
 const P=JSON.parse(w.localStorage.getItem('gc_projects'))[w.localStorage.getItem('gc_cur')];
 ok(P.hist[0].text==='היי, מה זה חור שחור?'&&P.hist[0].mt==='Hi, what is a black hole?'&&P.hist[1].he,'history keeps both languages');
 w.renderHistory();ok(d.getElementById('chat').textContent.includes('חור שחור הוא אזור בחלל'),'history shows Hebrew');
 // code is never translated
 const he=await w.translateProse('Here is your game:\n```html\n<b>Score</b>\n```\nHave fun!');
 ok(he.includes('```html\n<b>Score</b>\n```'),'code blocks untouched');
 // keep only LFM
 w.openModels&&w.openModels();w.renderLib(false);const b=[...d.querySelectorAll('button')].find(x=>x.textContent.includes('להשאיר רק את Flash LFM'));
 ok(!!b,'keep-only-LFM button shown');if(b){b.click();ok(deleted.length===1&&/Qwen3.5-4B/.test(deleted[0]),'deletes the other model only after confirm')}
 console.log(f?f+' FAILED':'ALL PASS');process.exit(0)})().catch(e=>{console.log('ERR',e.stack);process.exit(1)});
