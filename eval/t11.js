const {JSDOM}=require('jsdom');const fs=require('fs');
const html=fs.readFileSync('/home/claude/repo/app/src/main/assets/index.html','utf8');
const mk=(file,gb,v)=>({path:'/d/'+file,file,gb,arch:'qwen35',kind:'llm',name:file,vision:v,visionFile:v?'/d/mm':'',mtp:'',cfg:{tps:20}});
const lib=JSON.stringify({models:[mk('LFM2.5-230M-Q4_0.gguf',.15,false),mk('Huihui-Qwen3.5-4B-abliterated.Q4_K_S.gguf',2.56,true),mk('gemma-4-E4B-it-abliterated-q4_0.gguf',5.2,true)],extras:[],storage:true});
const dom=new JSDOM(html,{url:'https://app.local/',runScripts:'dangerously',beforeParse(w){w.Android=new Proxy({},{get:(_,k)=>(...a)=>k==='state'?'{"models":[]}':k==='library'?lib:k==='engineInfo'?'{}':''})}});
const w=dom.window;let f=0;const ok=(c,m)=>{console.log((c?'PASS ':'FAIL ')+m);if(!c)f++};
for(const t of ['hello','מה שלומך','תבנה משחק','מה רואים בתמונה'])ok(/4B/.test(w.route(t,t.includes('תמונה')?1:0).id),'"'+t+'" -> '+w.route(t,0).id.split('/').pop());
ok(w.eval('cfg.temp')===0.6&&w.eval('cfg.starters')===false,'temp 0.6, no starters');
console.log(f?f+' FAILED':'ALL PASS');process.exit(0);
