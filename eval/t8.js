const {JSDOM}=require('jsdom');const fs=require('fs');
const html=fs.readFileSync('/home/claude/repo/app/src/main/assets/index.html','utf8');
const runs=[];let replies=[],tested=[];
const lib=JSON.stringify({models:[{path:'/d/q',file:'q.gguf',gb:1,arch:'qwen35',kind:'llm',name:'q',vision:true,visionFile:'/d/mm',mtp:'',active:true,cfg:{tps:40,roles:['chat','code','vision']}}],extras:[],storage:true});
const dom=new JSDOM(html,{url:'https://app.local/',runScripts:'dangerously',beforeParse(w){w.confirm=()=>false;
  w.Android=new Proxy({},{get:(_,k)=>(...a)=>{
    if(k==='state')return JSON.stringify({active:'x',hasModel:true,loaded:true,ramGB:12,threads:4,autoThreads:4,cores:8,storage:true,models:[]});
    if(k==='library')return lib;if(k==='useModel')return true;if(k==='promptFormat')return 'chatml';if(k==='engineInfo')return '{}';
    if(k==='visionReady'||k==='storageOk'||k==='hasImage')return true;if(k==='downloading'||k==='restore')return '';
    if(k==='testApp'){tested.push(a[1]);setTimeout(()=>w.onTested(a[0],JSON.stringify({probe:{blank:false,gami:{frames:60,state:'play',t:1,overAt:-1}},errors:[],shot:'',shotId:''})),5);return}
    if(k==='run'){const m=JSON.parse(a[1]);runs.push(m.msgs.at(-1).text);const r=replies.shift()||'DONE';setTimeout(()=>{w.onToken(r);w.onRaw(r,'{"tps":30,"gen":5}')},5)}}});}});
const w=dom.window,d=w.document,sleep=ms=>new Promise(r=>setTimeout(r,ms));
const files=()=>{const P=JSON.parse(w.localStorage.getItem('gc_projects'));return P[w.localStorage.getItem('gc_cur')].files};
let fails=0;const ok=(c,m)=>{console.log((c?'PASS ':'FAIL ')+m);if(!c)fails++};
(async()=>{await sleep(80);
 const send=async(t)=>{d.getElementById('q').value=t;d.getElementById('send').click();await sleep(400)};
 await send('תבנה משחק סנייק');
 ok(runs.length===1&&runs[0].includes('working, tested starter')&&runs[0].includes('2| const CFG='),'one round, starter shown numbered, no plan');
 ok(files()['index.html'].includes('Neon Snake')&&tested.length===1,'starter file tested');
 ok(/נבדק ועובד/.test(d.querySelector('.res').textContent)&&d.body.textContent.includes('מתחיל מתבנית'),'result card + starter note');
 runs.length=0;tested.length=0;
 replies=["<fix lines=\"2\">\nGami.game({title:'oops',\n</fix>","<fix lines=\"2\">\nconst CFG={title:'דרקון זהב',hint:'החליקו או חצים',bg:'#1a0b0b',board:'#2a0f0f',body:'#f59e0b',head:'#fde68a',food:'⭐',step:0.13,size:20};\n</fix>"];
 await send('/new x');await send('תבנה משחק נחש של דרקון זהב');
 console.log(JSON.stringify(files()['index.html'].split('\n').slice(0,3)), files()['index.html'].split('\n').length);ok(files()['index.html'].includes("title:'דרקון זהב'"),'patch applied to the starter');
 ok(runs.length===2&&runs[1].includes('was NOT applied')&&tested.length===1&&tested[0].includes('gami-css'),'bad patch rejected, retried, then tested with kit');
 runs.length=0;await send('/new y');await send('תבנה משחק בועות שעולות');
 ok(runs[0].includes('First plan it'),'non-starter request goes through planning');
 w.renderHistory();ok(!d.getElementById('chat').textContent.includes('starter for this kind'),'starter instruction hidden in history');
 console.log(fails?fails+' FAILED':'ALL PASS');process.exit(0)})().catch(e=>{console.log('ERR',e.stack);process.exit(1)});
