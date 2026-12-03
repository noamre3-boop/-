const {JSDOM}=require('jsdom');const fs=require('fs');
const html=fs.readFileSync('/home/claude/repo/app/src/main/assets/index.html','utf8');
const dom=new JSDOM(html,{url:'https://app.local/',runScripts:'dangerously',beforeParse(w){w.Android=new Proxy({},{get:(_,k)=>(...a)=>k==='state'?'{"models":[]}':k==='library'?'{"models":[],"extras":[]}':k==='engineInfo'?'{}':''})}});
const w=dom.window;let f=0;const ok=(c,m)=>{console.log((c?'PASS ':'FAIL ')+m);if(!c)f++};
for(const n of ['flappy','snake','whack']){const src=fs.readFileSync('/tmp/e8/'+n+'/q4-'+n+'/'+n+'.src.html','utf8');const d=w.doctor(src);const sp=w.syntaxProblems(d.html);
  ok(!sp.length,n+': '+(sp[0]||'compiles')+' · '+d.notes.join(', '));fs.writeFileSync('/tmp/e8/'+n+'.fixed.html',d.html)}
ok(w.autoBalance("a({b(){x(1)\n});")!==null,'missing } inserted');
ok(w.fixScript("t('Don’t stop');x(",[]).includes('Don’t'),'word apostrophe kept');
ok(!w.jsError(w.fixScript("f(’a’,‘b’);g(’c’)",[])),'delimiter curly quotes fixed');
console.log(f?f+' FAILED':'ALL PASS');process.exit(0);
