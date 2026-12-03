const {JSDOM}=require('jsdom');const fs=require('fs');
const html=fs.readFileSync('/home/claude/repo/app/src/main/assets/index.html','utf8');
const user=fs.readFileSync('/mnt/user-data/uploads/49dcc2c6-index_2.html','utf8');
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
 // the exact broken file the user got
 const dd=w.doctor(user);
 ok(/^<!DOCTYPE/.test(dd.html)&&!w.syntaxProblems(dd.html).length&&!dd.html.includes('&apos;'),'user file repaired by doctor: '+dd.notes.join(', '));
 fs.writeFileSync('/tmp/user_fixed.html',dd.html);
 // replay what the model did: patch lines 1-2 with only CFG, entity-escaped line
 replies=["<fix lines=\"1-2\">\nconst CFG={title:'סנייק ניוון',hint:'שליטה במגע או מקלדת',bg:'#0b1020',board:'#111a33',body:'#22c55e',head:'#86efac',food:'🍎',step:0.13,size:20};\n</fix>\n<fix lines=\"6\">\n  if(g.pressed(&apos;left&apos;)&&g.dir.x==0)g.next={x:-1,y:0};if(g.pressed(&apos;right&apos;)&&g.dir.x==0)g.next={x:1,y:0};\n</fix>"];
 w.eval('proj().files["index.html"]='+JSON.stringify(fs.readFileSync('/home/claude/kit/starters/snake.html','utf8'))+';save()');
 d.getElementById('q').value='תשנה את הכותרת לעברית';d.getElementById('send').click();await sleep(500);
 const f=files()['index.html'];
 ok(/^<!DOCTYPE/.test(f)&&f.includes("title:'סנייק ניוון'"),'header kept, CFG patched');
 ok(!f.includes('&apos;')&&!w.syntaxProblems(f).length,'entities decoded, compiles');
 ok(tested.length===1&&tested[0].includes('gami-css'),'tested with kit');
 // a patch that deletes the </script> line is rejected
 const files2={'index.html':'<!DOCTYPE html><html><body><script>\nlet a=1;\n</script></body></html>'};
 ok(w.structLost(files2['index.html'],'<!DOCTYPE html><html><body><script>\nlet a=1;').includes('</script>'),'structure loss detected');
 console.log(fails?fails+' FAILED':'ALL PASS');process.exit(0)})().catch(e=>{console.log('ERR',e.stack);process.exit(1)});
