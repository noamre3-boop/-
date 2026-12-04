// Gami pipeline: plan -> build -> test -> fix -> test ; truncated -> continue ; image copy -> compare ; chat html -> test
const {JSDOM}=require('jsdom');const fs=require('fs');
const html=fs.readFileSync('/home/claude/repo/app/src/main/assets/index.html','utf8');
const runs=[];let active='/d/Huihui-Qwen3.5-2B-abliterated.Q4_K_S.gguf';
const mk=(file,gb,vision,tps,roles)=>({path:'/d/'+file,file,gb,arch:'qwen35',kind:'llm',name:file,vision,visionFile:vision?'/d/mm':'',mtp:'',cfg:{tps,roles}});
const models=[mk('Huihui-Qwen3.5-2B-abliterated.Q4_K_S.gguf',1.21,true,40,['chat','code','vision']),mk('LFM2.5-230M-Q4_0.gguf',0.15,false,120,['fast'])];
const lib=()=>JSON.stringify({models:models.map(m=>Object.assign({},m,{active:m.path===active})),extras:[],storage:true});
let replies=[],tests=[],testCalls=[];
const GOOD='<!DOCTYPE html><html><head><title>Snake</title></head><body><canvas id=c></canvas><script>\nlet s=0;\nfunction loop(){s++;requestAnimationFrame(loop)}\nloop();\n</script></body></html>';
const BAD=GOOD.replace('s++','s.x++');
const dom=new JSDOM(html,{url:'https://app.local/',runScripts:'dangerously',beforeParse(w){
  w.confirm=()=>false;w.alert=()=>{};
  w.Android=new Proxy({},{get:(_,k)=>(...a)=>{
    if(k==='state')return JSON.stringify({active:'x',hasModel:true,loaded:true,ramGB:12,threads:4,autoThreads:4,cores:8,storage:true,models:[]});
    if(k==='library')return lib();if(k==='useModel'){active=a[0];return true}
    if(k==='promptFormat')return 'chatml';if(k==='engineInfo')return '{}';if(k==='visionReady'||k==='storageOk'||k==='hasImage')return true;if(k==='downloading'||k==='restore')return '';
    if(k==='testApp'){testCalls.push(a[1]);const r=tests.shift()||{probe:{blank:false},errors:[]};setTimeout(()=>w.onTested(a[0],JSON.stringify(Object.assign({shot:'data:image/jpeg;base64,AA',shotId:'shot_'+a[0]},r))),5);return}
    if(k==='run'){const m=JSON.parse(a[1]);runs.push({model:active.split('/').pop(),imgs:JSON.parse(a[2]),max:a[5],msgs:m.msgs,sys:m.system});const r=replies.shift()||'ok';
      setTimeout(()=>{for(let i=0;i<r.length;i+=40)w.onToken(r.slice(i,i+40));w.onRaw(r,JSON.stringify({tps:30,gen:50,stop:''}))},5)}
  }});
}});
const w=dom.window,d=w.document,sleep=ms=>new Promise(r=>setTimeout(r,ms));
const files=()=>{const P=JSON.parse(w.localStorage.getItem('gc_projects'));return P[w.localStorage.getItem('gc_cur')].files};
let fails=0;const ok=(c,m)=>{console.log((c?'PASS ':'FAIL ')+m);if(!c)fails++};
(async()=>{await sleep(80);w.eval("cfg.mt=false;cfg.duo=false;cfg.main=''");
 const send=async(t,ms=500)=>{d.getElementById('q').value=t;d.getElementById('send').click();await sleep(ms)};
 // 1) plan -> build (bug) -> test (error) -> fix -> test ok
 replies=['- canvas snake\n- arrow keys + swipe','הנה המשחק:\n```html\n'+BAD+'\n```','תוקן:\n```html\n'+GOOD+'\n```'];
 tests=[{probe:{blank:false},errors:['TypeError: Cannot read properties of undefined (reading \'x\')']},{probe:{blank:false},errors:[]}];
 await send('תבנה משחק בועות');
 ok(runs.length===3,'three model rounds (plan, build, fix): '+runs.length);
 ok(runs[0].msgs.at(-1).text.includes('First plan it')&&runs[0].max<=500,'plan stage asks for a plan with a small budget');
 ok(runs[1].msgs.at(-1).text.includes('Now build it'),'build stage follows the plan');
 ok(runs[2].msgs.at(-1).text.includes("reading 'x'")&&runs[2].msgs.at(-1).text.includes('s.x++'),'fix stage gets the error and the current code only');
 ok(testCalls.length===2,'tested twice: '+testCalls.length);
 ok(files()['index.html']===GOOD,'index.html is the fixed version');
 ok(!d.querySelector('#chat .cb'),'no raw code block shown');
 ok(d.querySelectorAll('#chat .tool .ar').length>=2&&[...d.querySelectorAll('#chat .tool .ar')].every(e=>e.textContent==='index.html'),'code shown as file rows');
 ok(/נבדק ועובד/.test(d.querySelector('.res').textContent),'result card says tested');
 ok(d.getElementById('pipe').classList.contains('hidden'),'pipeline bar hidden after finish');
 ok(!/Qwen|LFM|gguf/i.test(d.getElementById('chat').textContent),'no model names in chat');
 ok(d.querySelectorAll('#chat .msg.um').length===1,'automatic steps are not user bubbles');
 // 2) truncated output -> continuation joined
 runs.length=0;testCalls.length=0;
 const half=GOOD.slice(0,GOOD.indexOf('loop();'));
 replies=['```html\n'+half,'```html\nfunction loop(){s++;requestAnimationFrame(loop)}\nloop();\n</script></body></html>\n```'];
 await send('שנה את המשחק שיהיה מהיר יותר');
 ok(runs.length===2&&runs[1].msgs.at(-1).text.includes('cut off'),'continuation stage ran');
 ok(files()['index.html'].replace(/\s/g,'')===GOOD.replace(/\s/g,''),'continuation joined without duplicates');
 ok(testCalls.length===1,'joined file tested');
 // 3) image copy -> test -> compare -> fix -> test -> compare MATCH
 runs.length=0;testCalls.length=0;
 w.onImage('img1','data:image/png;base64,AA');
 replies=['- copy layout','```html\n'+GOOD+'\n```','- the background should be blue\n- the score is missing','```html\n'+GOOD.replace('<canvas','<div id=score>0</div><canvas')+'\n```','MATCH'];
 tests=[{probe:{blank:false},errors:[]},{probe:{blank:false},errors:[]}];
 await send('תבנה העתק של המשחק בתמונה',700);
 ok(JSON.stringify(runs.map(r=>r.imgs.length))==='[1,1,2,0,2]','images per stage [plan,build,compare,fix,compare]: '+JSON.stringify(runs.map(r=>r.imgs.length)));
 ok(JSON.stringify(runs[2].imgs)==='["img1","shot_'+'t'+runs[2].imgs[1].slice(6)+'"]'&&runs[2].msgs.at(-1).text.includes('Image 1 is the TARGET'),'compare gets [reference, screenshot]');
 ok((runs[2].msgs.at(-1).text.match(/__media__/g)||[]).length===2&&(runs[3].msgs.at(-1).text.match(/__media__/g)||[]).length===0,'media markers match images (2 in compare, 0 in fix)');
 ok(files()['index.html'].includes('id=score'),'visual fix applied');
 // 4) chat answer that produced an html app is tested too
 runs.length=0;testCalls.length=0;
 replies=['בטח:\n```html\n'+GOOD+'\n```'];
 await send('אפשר דף עם שעון?');
 ok(testCalls.length===1,'chat-produced html got tested: '+testCalls.length);
 // 5) small html snippet in an explanation is NOT a file
 runs.length=0;testCalls.length=0;const before=files()['index.html'];
 replies=['תגית כותרת:\n```html\n<h1>שלום</h1>\n```'];
 await send('מה זה h1?');
 ok(files()['index.html']===before&&d.querySelectorAll('#chat .cb').length===1,'snippet stays a snippet');
 // 6) settings
 d.getElementById('gear').click();
 ok(d.getElementById('loops').value==='3'&&d.getElementById('vloops').value==='2'&&d.getElementById('planon').checked,'settings show loops 3 / visual 2 / plan on');
 w.eval('cfg.ctx')===12288?ok(true,'ctx 12288'):ok(false,'ctx '+w.eval('cfg.ctx'));
 // history re-render keeps auto steps as notes
 w.renderHistory();ok(d.querySelectorAll('#chat .msg.um').length===5&&d.querySelectorAll('#chat .stage').length>5,'history: 5 user bubbles, auto steps as notes ('+d.querySelectorAll('#chat .msg.um').length+')');
 console.log(fails?fails+' FAILED':'ALL PASS');process.exit(0);
})().catch(e=>{console.log('ERR',e.message,e.stack);process.exit(1)});
