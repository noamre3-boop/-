// Gami end-to-end eval: the REAL app UI (index.html) in Chrome, a REAL model behind llama-server,
// the same hidden test procedure as the phone (MainActivity.testApp). Measures time, tokens, rounds, pass rate.
import { chromium } from 'playwright-core';
import fs from 'fs';
import path from 'path';
const path_ = path;

const SERVER = process.env.LLAMA || 'http://127.0.0.1:8080';
const FAST = process.env.FAST || '';   // second llama-server with the small fast model (duo mode)
const MODEL = process.env.MODEL_NAME || 'model';
const FMT = process.env.FMT || 'chatml';
const VISION = process.env.VISION === '1';
const ONLY = (process.env.ONLY || '').split(',').filter(Boolean);
const APP = process.env.APP || 'index';   // 'code' = the Gami Code front end (code.html)
const OUT = path.resolve('eval-out', MODEL);
fs.mkdirSync(OUT, { recursive: true });

// test procedure strings straight from the Android code, so the eval tests exactly what the phone tests
const java = fs.readFileSync('app/src/main/java/com/noam/gemma/MainActivity.java', 'utf8');
function javaStr(name) {
  const m = java.match(new RegExp('final String ' + name + ' = ((?:(?:"(?:[^"\\\\]|\\\\.)*"|[A-Z_]+)\\s*\\+?\\s*)+);'));
  return [...m[1].matchAll(/"((?:[^"\\]|\\.)*)"|\b([A-Z_]{3,})\b/g)].map(x => x[2] ? javaStr(x[2]) : JSON.parse('"' + x[1] + '"')).join('');
}
const PROBE = javaStr('probe'), POKE = javaStr('poke');
const ONERR = "<script>window.onerror=function(m,s,l,c,e){console.error((/^Uncaught/.test(m)?'':'Uncaught ')+m+(l?' (line '+l+')':''));};window.addEventListener('unhandledrejection',function(e){console.error('Unhandled promise: '+(e.reason&&e.reason.message||e.reason))});</script>";

const prompts = JSON.parse(fs.readFileSync('eval/prompts.json', 'utf8')).filter(p => !ONLY.length || ONLY.includes(p.name));
const IMAGES = new Map();
const browser = await chromium.launch({ executablePath: process.env.CHROME || '/usr/bin/google-chrome', args: ['--no-sandbox'] });
const ctx = await browser.newContext({ viewport: { width: 420, height: 900 } });
const page = await ctx.newPage();
const appErrors = [];
page.on('pageerror', e => { appErrors.push(String(e)); console.log('APP PAGEERROR', String(e).slice(0, 300)); });
page.on('console', m => { if (m.type() === 'error') console.log('APP console.error', m.text().slice(0, 200)); });

let runs = [], abort = null, cur = null;
await page.exposeFunction('__log', m => console.log('  ·', m));
// stands in for the phone's on-device translator (ML Kit): Hebrew prompts -> their English version
const TR = {}; for (const p of JSON.parse(fs.readFileSync('eval/prompts.json', 'utf8'))) if (p.en) TR[p.text] = p.en;
await page.exposeFunction('__translate', async (argsJson) => { const [id, text, src] = JSON.parse(argsJson);
  const out = src === 'he' ? (TR[text.trim()] || '') : text; console.log('  [translate ' + src + '] ' + (out ? 'ok' : 'none'));
  await page.evaluate(([i, o]) => window.onTranslated(i, o), [id, out]); });
await page.exposeFunction('__stop', () => { if (abort) abort.abort(); });
let fastAbort = null;
await page.exposeFunction('__fastStop', () => { if (fastAbort) fastAbort.abort(); });
await page.exposeFunction('__fastRun', async (argsJson) => {
  const [path, msgsJson, stopsJson, nCtx, maxTok, temp, tag] = JSON.parse(argsJson);
  const m = JSON.parse(msgsJson), stops = JSON.parse(stopsJson);
  const messages = [{ role: 'system', content: m.system }, ...m.msgs.map(x => ({ role: x.role === 'model' ? 'assistant' : 'user', content: x.text.replace(/<__media__>\n?/g, '') }))];
  const body = { messages, stream: true, max_tokens: maxTok, temperature: temp, top_k: 20, top_p: 0.95, min_p: 0.05, cache_prompt: true, chat_template_kwargs: { enable_thinking: false } };
  if (stops.length) body.stop = stops;
  fastAbort = new AbortController(); const t0 = Date.now(); let raw = '', timings = null, buf = '';
  try {
    const r = await fetch(FAST + '/v1/chat/completions', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body), signal: fastAbort.signal });
    const dec = new TextDecoder();
    for await (const chunk of r.body) { buf += dec.decode(chunk, { stream: true }); let i;
      while ((i = buf.indexOf('\n')) >= 0) { const line = buf.slice(0, i).trim(); buf = buf.slice(i + 1); if (!line.startsWith('data:')) continue; const d = line.slice(5).trim(); if (d === '[DONE]') continue;
        const j = JSON.parse(d); if (j.timings) timings = j.timings; const t = j.choices && j.choices[0] && j.choices[0].delta && j.choices[0].delta.content; if (t) raw += t; } }
  } catch (e) { if (e.name !== 'AbortError') { await page.evaluate(([t, m]) => window.onFastError(t, m), [tag, e.message]); return; } }
  const rec = { stage: 'fast:' + tag.replace(/\d+$/, ''), secs: +((Date.now() - t0) / 1000).toFixed(1), prompt_n: timings ? timings.prompt_n : 0, gen_n: timings ? timings.predicted_n : 0, tps: timings ? +timings.predicted_per_second.toFixed(1) : 0, pps: timings ? +timings.prompt_per_second.toFixed(1) : 0 };
  runs.push(rec); console.log(`  [${rec.stage}] prompt ${rec.prompt_n} · gen ${rec.gen_n} tok @${rec.tps}/s · ${rec.secs}s`);
  fs.appendFileSync(path_.join(OUT, cur + '.raw.txt'), '\n\n===== ' + rec.stage + ' =====\n' + raw);
  await page.evaluate(([t, r, o]) => window.onFastRaw(t, r, o), [tag, raw, JSON.stringify({ tps: rec.tps, gen: rec.gen_n })]);
});
await page.exposeFunction('__run', async (argsJson) => {
  const [prompt, msgsJson, imgJson, stopsJson, nCtx, maxTok, temp] = JSON.parse(argsJson);
  const m = JSON.parse(msgsJson), imgs = JSON.parse(imgJson), stops = JSON.parse(stopsJson);
  const stage = await page.evaluate('task&&task.stage').catch(() => '?');
  const messages = [{ role: 'system', content: m.system }];
  for (const x of m.msgs) {
    const role = x.role === 'model' ? 'assistant' : 'user';
    const n = (x.text.match(/<__media__>/g) || []).length, text = x.text.replace(/<__media__>\n?/g, '');
    if (n && imgs.length && VISION) messages.push({ role, content: [...imgs.slice(0, n).map(id => ({ type: 'image_url', image_url: { url: IMAGES.get(id) } })), { type: 'text', text }] });
    else if (m.keepThink && role === 'assistant' && /^\s*<think>[\s\S]*?<\/think>/.test(text)) {
      // same split as the phone engine: this task's earlier thinking goes back as reasoning_content (exact KV reuse)
      const mm = text.match(/^\s*<think>\n*([\s\S]*?)\n*<\/think>\n*([\s\S]*)$/);
      messages.push({ role, content: mm[2], reasoning_content: mm[1] });
    } else messages.push({ role, content: text });
  }
  const body = { messages, stream: true, max_tokens: maxTok, temperature: temp, top_k: 20, top_p: 0.95, min_p: 0.05, repeat_penalty: 1.0, presence_penalty: +(process.env.PRESENCE || 0), cache_prompt: true, chat_template_kwargs: { enable_thinking: !!m.think }, timings_per_token: false };
  if (stops.length) body.stop = stops;
  if (m.grammar) body.grammar = m.grammar;   // same GBNF the app passes to its own engine
  // the app's model settings and thinking budget (the same values the phone engine gets)
  if (m.effort) body.chat_template_kwargs = Object.assign({}, body.chat_template_kwargs || {}, { reasoning_effort: m.effort });
  const so = m.sampling || {};
  if (so.topK >= 0) body.top_k = so.topK; if (so.topP >= 0) body.top_p = so.topP; if (so.minP >= 0) body.min_p = so.minP;
  if (so.presence >= 0) body.presence_penalty = so.presence; if (so.repeat >= 0) body.repeat_penalty = so.repeat; if (so.lastN >= 0) body.repeat_last_n = so.lastN; if (so.seed >= 0) body.seed = so.seed;
  body.reasoning_format = 'none';   // keep the thinking in the text, like the phone
  abort = new AbortController();
  const t0 = Date.now(); let raw = '', timings = null, buf = '', pending = '', lastFlush = 0;
  try {
    let url = SERVER + '/v1/chat/completions', payload = body;
    if (m.prefill) {
      // like the phone: render the conversation with the template, then append the forced start as raw text
      // (as a chat message the server re-renders it differently, so its cache would not match the phone's)
      const tp = await (await fetch(SERVER + '/apply-template', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ messages, chat_template_kwargs: body.chat_template_kwargs }), signal: abort.signal })).json();
      let pre = m.prefill; if (/<think>\n?$/.test(tp.prompt)) pre = pre.replace(/^\s*<think>\n?/, '');
      url = SERVER + '/completion';
      payload = { prompt: tp.prompt + pre, n_predict: maxTok, stream: true, cache_prompt: true, temperature: body.temperature, top_k: body.top_k, top_p: body.top_p, min_p: body.min_p,
        presence_penalty: body.presence_penalty, repeat_penalty: body.repeat_penalty, repeat_last_n: body.repeat_last_n, seed: body.seed, stop: body.stop || [] };
    }
    const r = await fetch(url, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(payload), signal: abort.signal });
    if (!r.ok) throw new Error('server ' + r.status + ' ' + (await r.text()).slice(0, 300));
    const dec = new TextDecoder();
    for await (const chunk of r.body) {
      buf += dec.decode(chunk, { stream: true });
      let i;
      while ((i = buf.indexOf('\n')) >= 0) {
        const line = buf.slice(0, i).trim(); buf = buf.slice(i + 1);
        if (!line.startsWith('data:')) continue;
        const d = line.slice(5).trim(); if (d === '[DONE]') continue;
        const j = JSON.parse(d); if (j.timings) timings = j.timings;
        const t = j.choices ? (j.choices[0] && j.choices[0].delta && j.choices[0].delta.content) : j.content;   // chat stream or /completion stream
        if (t) { raw += t; pending += t; }
      }
      if (pending && Date.now() - lastFlush > 150) { const p = pending; pending = ''; lastFlush = Date.now(); await page.evaluate(t => window.onToken(t), p); }
    }
  } catch (e) { if (e.name !== 'AbortError') { console.log('RUN ERROR', e.message); await page.evaluate(msg => window.onError(msg), e.message); return; } }
  if (pending) await page.evaluate(t => window.onToken(t), pending);
  const secs = (Date.now() - t0) / 1000;
  const rec = { stage, secs: +secs.toFixed(1), prompt_n: timings ? timings.prompt_n : 0, gen_n: timings ? timings.predicted_n : 0,
    pps: timings ? +timings.prompt_per_second.toFixed(1) : 0, tps: timings ? +timings.predicted_per_second.toFixed(1) : 0, maxTok, imgs: imgs.length };
  runs.push(rec);
  console.log(`  [${stage}] prompt ${rec.prompt_n} tok @${rec.pps}/s · gen ${rec.gen_n} tok @${rec.tps}/s · ${rec.secs}s`);
  fs.appendFileSync(path.join(OUT, cur + '.raw.txt'), '\n\n===== ' + stage + ' =====\n' + raw);
  await page.evaluate(([r, o]) => window.onRaw(r, o), [raw, JSON.stringify({ tps: rec.tps, pps: rec.pps, gen: rec.gen_n, stop: '' })]);
});

// the hidden test runner, same steps as the phone
async function testHtml(html, waitMs, shotPath) {
  const c = await browser.newContext({ viewport: { width: 360, height: 640 }, hasTouch: true, isMobile: true, deviceScaleFactor: 1.5 });
  const p = await c.newPage(); const errors = [];
  p.on('console', m => { if (m.type() === 'error' && errors.length < 20) errors.push(m.text()); });
  let probe = {}, shot = '';
  try {
    const GL = '<script>(function(){var g=HTMLCanvasElement.prototype.getContext;HTMLCanvasElement.prototype.getContext=function(t,o){if(/webgl/i.test(t))o=Object.assign({},o||{},{preserveDrawingBuffer:true});return g.call(this,t,o)}})()</script>';
    await p.setContent(ONERR + GL + html, { timeout: 15000 });
    await p.waitForTimeout(Math.max(800, waitMs)); await p.evaluate(POKE); await p.waitForTimeout(2600);
    probe = JSON.parse(await p.evaluate(PROBE)); delete probe.snap;
    const buf = await p.screenshot({ type: 'jpeg', quality: 80 }); if (shotPath) fs.writeFileSync(shotPath, buf);
    shot = 'data:image/jpeg;base64,' + buf.toString('base64');
  } catch (e) { errors.push('test harness: ' + e.message); }
  await c.close();
  return { probe, errors, shot };
}
let nTest = 0;
await page.exposeFunction('__test', async (id, html, waitMs) => {
  const r = await testHtml(html, waitMs, path.join(OUT, cur + '.test' + (++nTest) + '.jpg'));
  IMAGES.set('shot_' + id, r.shot);
  console.log(`  [test] errors ${r.errors.length} ${r.errors.slice(0, 2).join(' | ').slice(0, 220)} · gami ${JSON.stringify(r.probe.gami || null)} · blank ${r.probe.blank} · play ${JSON.stringify(r.probe.play || null)}`);
  await page.evaluate(([id, j]) => { window.__imgs.add('shot_' + id); window.onTested(id, j); }, [id, JSON.stringify(Object.assign({ shotId: r.shot ? 'shot_' + id : '' }, r))]);
});

await page.addInitScript(([model, fmt, vision, fast, MF, MGB]) => {
  window.__imgs = new Set();
  const LIB = { models: [{ path: '/m/' + MF, file: MF, gb: MGB, arch: fmt === 'gemma' ? 'gemma4' : 'qwen35', kind: 'llm', name: model, vision, visionFile: vision ? '/m/mm' : '', mtp: '', active: true, cfg: { tps: 20, roles: ['chat', 'code', 'think', 'vision', 'fast'] } }].concat(fast ? [{ path: '/m/LFM2.5-VL-450M-Q8_0.gguf', file: 'LFM2.5-VL-450M-Q8_0.gguf', gb: 0.38, arch: 'qwen35', kind: 'llm', name: 'fast', vision: false, visionFile: '', mtp: '', active: false, cfg: { tps: 50 } }] : []), extras: [], storage: true };
  window.Android = new Proxy({}, { get: (_, k) => (...a) => {
    switch (k) {
      case 'state': return JSON.stringify({ active: 'x', hasModel: true, loaded: true, ramGB: 12, threads: 4, autoThreads: 4, cores: 8, storage: true, models: [] });
      case 'library': return JSON.stringify(LIB);
      case 'useModel': return true;
      case 'promptFormat': return fmt;
      case 'engineInfo': return '{}';
      case 'visionReady': case 'storageOk': return true;
      case 'hasImage': return window.__imgs.has(a[0]);
      case 'downloading': case 'restore': case 'imageTokens': return '';
      case 'run': window.__run(JSON.stringify(a)); return;
      case 'testApp': window.__test(a[0], a[1], a[2]); return;
      case 'stop': window.__stop(); return;
      case 'fastRun': window.__fastRun(JSON.stringify(a)); return;
      case 'translate': window.__translate(JSON.stringify(a)); return;
      case 'prepareTranslate': return;
      case 'fastStop': window.__fastStop(); return;
      case 'dropImage': window.__imgs.delete(a[0]); return;
      default: return undefined;
    }
  } });
}, [MODEL, FMT, VISION, !!FAST, process.env.MODEL_FILE || 'LFM2.5-230M-Q4_0.gguf', +(process.env.MODEL_GB || 0.15)]);
await page.goto('file://' + path.resolve('app/src/main/assets/' + APP + '.html'));
await page.waitForTimeout(1500);
if (APP === 'code') await page.evaluate(([vis, think]) => { cfg.visual = vis; cfg.autoTest = true; cfg.steps = 8; cfg.fixes = 3; cfg.realFiles = false; cfg.ctx = 16384; cfg.thinkLvl = think || 'off'; save(true); }, [process.env.VISUAL === '1', process.env.THINK || 'off']);
else await page.evaluate(([duo, open, lean]) => { cfg.loops = 3; cfg.vloops = 2; cfg.plan = true; cfg.web = false; cfg.auto = true; cfg.duo = duo; cfg.lean = lean; if (open) { cfg.lfmOnly = false; cfg.mtAll = true; cfg.single = false; cfg.ctx = 32768; } save(); }, [!!FAST, !!process.env.OPEN, process.env.LEAN !== '0']);

const summary = [];
for (const pr of prompts) {
  cur = pr.name; runs = []; nTest = 0; appErrors.length = 0;
  console.log('\n### ' + pr.name + ': ' + pr.text);
  await page.evaluate(n => submit('/new ' + n), 'eval-' + pr.name);
  if (pr.image) {
    const url = 'data:image/jpeg;base64,' + fs.readFileSync(pr.image).toString('base64');
    IMAGES.set('img_ref', url);
    await page.evaluate(u => { window.__imgs.add('img_ref'); window.onImage('img_ref', u); }, url);
  }
  const t0 = Date.now();
  await page.evaluate(t => submit(t), pr.text);
  while (await page.evaluate('busy')) {
    if (Date.now() - t0 > 30 * 60 * 1000) { console.log('TIMEOUT'); await page.evaluate('stopTask()'); await page.waitForTimeout(3000); break; }
    await page.waitForTimeout(1000);
  }
  // follow-up requests in the same project: the app must keep (not forget / rebuild) what it made
  let forgot = '';
  for (const t of (pr.then || [])) {
    const before = await page.evaluate(() => (proj().files['index.html'] || '').split('\n').length);
    console.log('\n### ' + pr.name + ' + ' + t);
    const t1 = Date.now();
    await page.evaluate(x => submit(x), t);
    while (await page.evaluate('busy')) {
      if (Date.now() - t1 > 20 * 60 * 1000) { console.log('TIMEOUT'); await page.evaluate('stopTask()'); await page.waitForTimeout(3000); break; }
      await page.waitForTimeout(1000);
    }
    const after = await page.evaluate(() => (proj().files['index.html'] || '').split('\n').length);
    console.log(`   lines ${before} -> ${after}`);
    if (after < before * 0.6) forgot = `forgot the game on "${t}": ${before} -> ${after} lines`;
  }
  const secs = (Date.now() - t0) / 1000;
  const st = APP === 'code' ? await page.evaluate(() => { const p = proj(); return { files: p.files, html: buildPage(p.files), tests: [...document.querySelectorAll('.tool')].filter(t => /^Run/.test(t.querySelector('b').textContent)).map(t => t.classList.contains('ok')), meta: [...document.querySelectorAll('#chat .note')].map(e => e.textContent).pop() || '' }; }) : await page.evaluate(() => { const p = proj(); const v = p.versions[p.versions.length - 1]; return { files: p.files, html: v ? v.html : '', tests: [...document.querySelectorAll('#chat .test')].map(e => e.classList.contains('ok')), meta: [...document.querySelectorAll('#chat .meta')].map(e => e.textContent).pop() || '' }; });
  fs.writeFileSync(path.join(OUT, pr.name + '.html'), st.html || '');
  if (st.files['index.html']) fs.writeFileSync(path.join(OUT, pr.name + '.src.html'), st.files['index.html']);
  await page.screenshot({ path: path.join(OUT, pr.name + '.chat.png'), fullPage: false });
  // independent final check: run it longer with more input
  let fin = { errors: ['no html produced'], probe: {} };
  if (st.html) fin = await testHtml(st.html, 1500, path.join(OUT, pr.name + '.final.jpg'));
  const gm = fin.probe.gami;
  // code shown as text / broken structure fails too (a page full of source text has no errors but is not an app)
  const shown = (st.html || '').replace(/<script\b[\s\S]*?(<\/script>|$)/gi, ' ').replace(/<style\b[\s\S]*?(<\/style>|$)/gi, ' ').replace(/<[^>]+>/g, ' ');
  const codeAsText = (shown.match(/\bfunction\s+\w+\s*\(|=>|\b(const|let|var)\s+\w+\s*=|\bdocument\.\w+|\);/g) || []).length >= 3;
  if (codeAsText) fin.errors.push('code shown as text on the page');
  if (forgot) fin.errors.push(forgot);
  { const total = Object.values(st.files || {}).join('\n').split('\n').length; if (total < 40) fin.errors.push('too small for the request: ' + total + ' lines'); }
  if (APP === 'code' && fin.probe.fill >= 0) { const fill = fin.probe.fill; const is3 = /THREE\./.test(st.html || ''), moving = !is3 && fin.probe.play && fin.probe.play.changed; const need = is3 ? 0.05 : 0.006; if (!moving && fill < need) fin.errors.push('almost nothing visible: ' + (fill * 100).toFixed(1) + '% drawn'); }
  // a page that links CSS/JS files that were never written is unstyled / dead
  if (APP === 'code') { const miss = await page.evaluate(() => missingFiles(proj()).concat(staticProblems(buildPage(proj().files)).filter(x => /canvas stays 300x150/.test(x)))); fin.errors.push(...miss); }
  const pass = !!st.html && !fin.errors.length && !fin.probe.blank && (!gm || (gm.frames > 10 && gm.state !== 'menu'));
  const genTok = runs.reduce((a, r) => a + r.gen_n, 0), promptTok = runs.reduce((a, r) => a + r.prompt_n, 0);
  const rec = { name: pr.name, pass, secs: +secs.toFixed(0), rounds: runs.length, stages: runs.map(r => r.stage).join('>'), genTok, promptTok,
    avgTps: runs.length ? +(runs.reduce((a, r) => a + r.tps, 0) / runs.length).toFixed(1) : 0, avgPps: runs.length ? +(runs.reduce((a, r) => a + r.pps, 0) / runs.length).toFixed(1) : 0,
    srcLines: (st.files['index.html'] || '').split('\n').length, tests: st.tests.map(x => x ? 'ok' : 'bad').join(','), finalErrors: fin.errors.slice(0, 3), gami: gm || null, appErrors: appErrors.slice(0, 3), meta: st.meta, runs };
  summary.push(rec);
  console.log(`=> ${pr.name}: ${pass ? 'PASS' : 'FAIL'} · ${rec.secs}s · rounds ${rec.rounds} (${rec.stages}) · gen ${genTok} tok · prompt ${promptTok} tok · ${rec.srcLines} lines · final errors: ${fin.errors.slice(0, 2).join(' | ').slice(0, 200)}`);
  fs.writeFileSync(path.join(OUT, 'summary.json'), JSON.stringify(summary, null, 1));
  // publish partial results right away (the full run takes long on CPU runners)
  if (process.env.TAG) try {
    const { execSync } = await import('child_process');
    fs.copyFileSync(path.join(OUT, 'summary.json'), 'summary-' + MODEL + '.json');
    execSync(`gh release upload ${process.env.TAG} summary-${MODEL}.json --clobber`, { stdio: 'ignore' });
  } catch (e) { }
}
const passN = summary.filter(s => s.pass).length;
console.log(`\nTOTAL ${MODEL}: ${passN}/${summary.length} pass · avg ${(summary.reduce((a, s) => a + s.secs, 0) / summary.length).toFixed(0)}s · avg gen ${(summary.reduce((a, s) => a + s.genTok, 0) / summary.length).toFixed(0)} tok`);
await browser.close();
