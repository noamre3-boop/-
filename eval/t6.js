// kit injection, numbered patches, live view
const {JSDOM}=require('jsdom');const fs=require('fs');
const html=fs.readFileSync('/home/claude/repo/app/src/main/assets/index.html','utf8');
const runs=[];let active='/d/Huihui-Qwen3.5-2B-abliterated.Q4_K_S.gguf';
const models=[{path:active,file:'Huihui-Qwen3.5-2B-abliterated.Q4_K_S.gguf',gb:1.21,arch:'qwen35',kind:'llm',name:'q',vision:true,visionFile:'/d/mm',mtp:'',cfg:{tps:40,roles:['chat','code','vision']}}];
const lib=()=>JSON.stringify({models:models.map(m=>Object.assign({},m,{active:true})),extras:[],storage:true});
let replies=[],tests=[],testHtml=[];
const APP=['<!DOCTYPE html><html><head><meta charset="utf-8"><title>Dodge</title><script src="gami.js"></script></head><body><script>',
'Gami.game({title:"Dodge",controls:"mouse",',
' init(g){g.p={x:100,y:500,r:14};g.rocks=[]},',
' update(g,dt){g.p.x=g.mouse.x;g.rocks.forEach(r=>r.y+=r.v*dt);g.boom()},',
' draw(g){g.circle(g.p.x,g.p.y,g.p.r,"#22d3ee")}',
'});','</script></body></html>'].join('\n');
const dom=new JSDOM(html,{url:'https://app.local/',runScripts:'dangerously',beforeParse(w){
  w.confirm=()=>false;w.alert=()=>{};
  w.Android=new Proxy({},{get:(_,k)=>(...a)=>{
    if(k==='state')return JSON.stringify({active:'x',hasModel:true,loaded:true,ramGB:12,threads:4,autoThreads:4,cores:8,storage:true,models:[]});
    if(k==='library')return lib();if(k==='useModel')return true;
    if(k==='promptFormat')return 'chatml';if(k==='engineInfo')return '{}';if(k==='visionReady'||k==='storageOk'||k==='hasImage')return true;if(k==='downloading'||k==='restore')return '';
    if(k==='testApp'){testHtml.push(a[1]);const r=tests.shift()||{probe:{blank:false,gami:{frames:60,state:'play',t:1,overAt:-1}},errors:[]};setTimeout(()=>w.onTested(a[0],JSON.stringify(Object.assign({shot:'',shotId:'shot_'+a[0]},r))),5);return}
    if(k==='run'){const m=JSON.parse(a[1]);runs.push({msgs:m.msgs,sys:m.system,max:a[5]});const r=replies.shift()||'ok';
      setTimeout(()=>{let i=0;const step=()=>{if(i<r.length){w.onToken(r.slice(i,i+60));i+=60;setTimeout(step,2)}else w.onRaw(r,JSON.stringify({tps:30,gen:50,stop:''}))};step()},5)}
  }});
}});
const w=dom.window,d=w.document,sleep=ms=>new Promise(r=>setTimeout(r,ms));
const files=()=>{const P=JSON.parse(w.localStorage.getItem('gc_projects'));return P[w.localStorage.getItem('gc_cur')].files};
let fails=0;const ok=(c,m)=>{console.log((c?'PASS ':'FAIL ')+m);if(!c)fails++};
(async()=>{await sleep(80);w.eval('cfg.plan=false');
 const send=async(t,ms=900)=>{d.getElementById('q').value=t;d.getElementById('send').click();await sleep(ms)};
 // build -> test error at line 4 -> numbered patch -> test ok
 replies=['הנה:\n```html\n'+APP+'\n```','<fix lines="4">\n update(g,dt){g.p.x=g.mouse.x;g.rocks.forEach(r=>r.y+=r.v*dt)},\n</fix>'];
 tests=[{probe:{blank:false,gami:{frames:2,state:'play',t:0,overAt:-1}},errors:['TypeError: g.boom is not a function in update() (line 4)']}];
 d.getElementById('q').value='תבנה משחק התחמקות מכדורים';d.getElementById('send').click();
 await sleep(60);
 ok(!!d.querySelector('.live'),'live panel appears while writing');
 await sleep(900);
 ok(runs[0].sys.includes('Gami.game({title')&&runs[0].sys.includes('<fix lines='),'system prompt has kit docs + patch syntax');
 ok(testHtml[0].includes("window.Gami")||testHtml[0].includes('Gami.v'),'tested html has the kit inlined');
 const kitLine=testHtml[0].split('\n').findIndex(l=>l.includes('gami-css'));
 ok(kitLine===0&&testHtml[0].split('\n')[3].includes('g.boom()'),'kit inlined on line 1, user line numbers unchanged');
 const fx=runs[1]&&runs[1].msgs.at(-1).text;
 ok(fx&&fx.includes('4|  update(g,dt)')&&!fx.includes('gami-css')&&fx.includes('<fix lines'),'fix prompt: numbered file, no kit, patch instructions');
 ok(fx&&fx.includes('The game loop does not run'),'kit state turned into a problem description');
 ok(!files()['index.html'].includes('g.boom')&&files()['index.html'].split('\n').length===7,'patch applied to line 4 only');
 ok(testHtml.length===2,'retested after patch: '+testHtml.length);
 ok(!d.querySelector('.live iframe'),'live iframes removed at the end');
 ok(/נבדק ועובד/.test(d.querySelector('.res').textContent),'final card says tested');
 ok([...d.querySelectorAll('#chat .tool .nm')].some(e=>e.textContent==='תיקון'),'patch shown as a row');
 // numbered full-file reply gets cleaned; bad patch -> retry message with numbers
 runs.length=0;testHtml.length=0;
 replies=['<fix lines="90-95">\nx\n</fix>','```html\n'+APP.replace('g.boom()','').split('\n').map((l,i)=>(i+1)+'| '+l).join('\n').replace(' update(g,dt){g.p.x=g.mouse.x;g.rocks.forEach(r=>r.y+=r.v*dt);}',' update(g,dt){g.p.x=g.mouse.x}')+'\n```'];
 await send('תשנה שהשחקן יהיה כתום');
 ok(runs.length===2&&runs[1].msgs.at(-1).text.includes('could not be applied')&&runs[1].msgs.at(-1).text.includes('1| <!DOCTYPE'),'bad patch -> retry with numbered listing');
 ok(!/^\d+\| /m.test(files()['index.html']),'line-number prefixes stripped from a full rewrite');
 ok(runs[0].msgs.at(-1).text.includes('numbered')&&runs[0].msgs.at(-1).text.includes('1| <!DOCTYPE'),'change request sees numbered snapshot');
 // download keeps the kit
 const v=JSON.parse(w.localStorage.getItem('gc_projects'))[w.localStorage.getItem('gc_cur')].versions.at(-1).html;
 ok(v.includes('gami-css')&&!v.includes('src="gami.js"'),'saved version is standalone (kit inlined)');
 console.log(fails?fails+' FAILED':'ALL PASS');process.exit(0);
})().catch(e=>{console.log('ERR',e.message,e.stack);process.exit(1)});
