const {JSDOM}=require('jsdom');const fs=require('fs');
const html=fs.readFileSync('/home/claude/repo/app/src/main/assets/index.html','utf8');
const dom=new JSDOM(html,{url:'https://app.local/',runScripts:'dangerously',beforeParse(w){w.Android=new Proxy({},{get:(_,k)=>(...a)=>k==='state'?'{"models":[]}':k==='library'?'{"models":[],"extras":[]}':k==='engineInfo'?'{}':''})}});
const w=dom.window;let fails=0;const ok=(c,m)=>{console.log((c?'PASS ':'FAIL ')+m);if(!c)fails++};
const E='/tmp/ev4/';
const q4=fs.readFileSync(E+'qwen4b/qwen4b/snake.src.html','utf8');
let d=w.doctor(q4);
ok(d.notes.includes('typographic quotes → normal quotes')&&d.notes.some(n=>n.includes('duplicated')),'qwen4b snake: '+d.notes.join(', '));
ok(w.syntaxProblems(d.html).length===0,'qwen4b snake compiles after doctor: '+w.syntaxProblems(d.html).join('|'));
const qf=fs.readFileSync(E+'qwen4b/qwen4b/flappy.src.html','utf8');
d=w.doctor(qf);ok(w.syntaxProblems(d.html).length===0,'qwen4b flappy compiles after doctor ('+d.notes.join(', ')+') '+w.syntaxProblems(d.html).join('|'));
const gs=fs.readFileSync(E+'gemma-e4b/gemma-e4b/snake.src.html','utf8');
d=w.doctor(gs);const sp=w.syntaxProblems(d.html);ok(sp.length===1,'gemma snake still broken (do without while) -> reported: '+sp[0]);
// bracket report
ok(w.bracketReport('function a(){\n if(x){\n  y(1;\n }\n}',0).includes("line 3"),'bracket: '+w.bracketReport('function a(){\n if(x){\n  y(1;\n }\n}',0));
ok(w.bracketReport("const s='a{';\nf(/[)]/g,1)\n",0)==='','brackets inside strings/regex ignored');
ok(w.bracketReport("a={\nb:1\n",10)==="line 11: '{' is never closed",'unclosed: '+w.bracketReport("a={\nb:1\n",10));
// colors inside strings untouched
const c=w.fixScript("ctx.fillStyle=#111a33;\nel.style.cssText='color:#fff';x(",[]);
ok(c.includes("ctx.fillStyle='#111a33'")&&c.includes("'color:#fff'"),'bare color quoted, string untouched');
// loop detection on qwen2b runaway
const q2=fs.readFileSync(E+'qwen2b/qwen2b/snake.raw.txt','utf8').split('===== build =====')[1].split('=====')[0];
const k=w.loopStart(q2);ok(k>0,'qwen2b loop detected at '+k+' of '+q2.length);
const normal=fs.readFileSync('/home/claude/kit/ex/breakout.html','utf8')+fs.readFileSync('/home/claude/kit/ex/lobby.html','utf8');
ok(w.loopStart(normal)<0,'no false loop on normal code');
ok(w.loopStart('a\n'+'}\n'.repeat(6))<0,'closing braces are not a loop');
// whole-document patch replaces the file
const files={'index.html':'<html>\nold\n</html>'};
ok(w.applyFixes(files,'index.html',[{a:1,b:2,nw:'<!DOCTYPE html><html><body>new</body></html>'}])===''&&files['index.html'].startsWith('<!DOCTYPE'),'whole-document fix replaces file');
// special tokens
ok(w.doctor('<html><body>x</body></html>\n<|im_start|>assistant').html.indexOf('im_start')<0,'model tokens cut');
console.log(fails?fails+' FAILED':'ALL PASS');process.exit(0);
