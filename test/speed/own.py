# What a model can write alone: one request, the errors it made come back to it at most twice, and a picture of the result.
import json,subprocess,sys,time,urllib.request,re,os
name,model=sys.argv[1],sys.argv[2]; think=os.environ.get("THINK")=="1"
os.makedirs("made",exist_ok=True)
cmd=["/tmp/b/bin/llama-server","-m",model,"--host","127.0.0.1","--port","8090","-c","20480","-np","1","--jinja","-fa","on","-t","4","-tb","4"]+(["-md","h.gguf","--spec-type","draft-mtp","--spec-draft-n-max","3"] if os.path.exists("h.gguf") else [])
if os.environ.get("BIN"): cmd=os.environ["BIN"].split("|")
p=subprocess.Popen(cmd,stdout=open("/tmp/s.log","w"),stderr=subprocess.STDOUT)
for i in range(240):
    try: urllib.request.urlopen("http://127.0.0.1:8090/health"); break
    except Exception: time.sleep(1)
RULES="Write one complete HTML page for a phone (touch, full screen, portrait). It must work as it is: all CSS and JavaScript inside, no other files%s. Touch controls and arrow keys. Show the score. Start at once, without a menu. Give only the code, in one ```html block."
THREE=", except <script src=\"three.js\"></script>, which gives the global THREE (r147, no add-ons)"
T={"race":("Build a 3D car race with three.js: a road with a texture drawn on a canvas, grass, trees at the sides, a car made of boxes seen from behind, other cars to avoid, light and shadows, speed that grows. "+RULES%THREE),
"cubes":("Build a 3D world of blocks like Minecraft with three.js: ground with hills made of cubes with grass and dirt textures drawn on a canvas, trees, light and shadows, walking and looking around, tap to remove a block. "+RULES%THREE),
"snake":("Build a beautiful snake game on a canvas: smooth movement, food, growing speed, swipe control, best score that is kept. "+RULES%"")}
def ask(m):
    b={"messages":m,"max_tokens":7500,"temperature":0.3,"top_p":0.9,"reasoning_effort":"high" if think else "none","chat_template_kwargs":{"enable_thinking":think},"stop":["<|im_start|>","<|im_end|>"]}
    if think: b["reasoning_budget_tokens"]=1500
    r=json.load(urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8090/v1/chat/completions",json.dumps(b).encode(),{"Content-Type":"application/json"}),timeout=1500))
    return r["choices"][0]["message"].get("content") or "",r["timings"],r["choices"][0]["finish_reason"]
def page(a):
    m=re.search(r"```(?:html)?\s*\n(.*?)(?:```|$)",a,re.S); return (m.group(1) if m else a).strip()
for k,q in T.items():
    if os.environ.get("ONLY") and k!=os.environ["ONLY"]: continue
    m=[{"role":"user","content":q}]; best=None; t0=time.time()
    for turn in range(3):
        try: a,t,end=ask(m)
        except Exception as e: print("ERR",e); break
        h=page(a); f=f"made/{name}-{k}.html"; open(f,"w").write(h)
        r=subprocess.run(["node","test/speed/look.js",f,f"made/{name}-{k}.png"],capture_output=True,text=True,timeout=120); out=(r.stdout or r.stderr[-300:]).strip()
        print(f"[{name} {k} try {turn+1}] {len(h)} letters, {t['predicted_n']} pieces at {t['predicted_per_second']:.1f}/s, end={end}: {out[:400]}",flush=True)
        if out.startswith("OK"): break
        m=[m[0],{"role":"assistant","content":a},{"role":"user","content":"I ran it. "+out[:500]+("\nThe page was cut in the middle: write it shorter." if end=="length" else "")+"\nFind the cause, fix it, and give the whole corrected page in one ```html block."}]
    print(f"RESULT {name} {k}: {out[:80]} | {turn+1} tries, {time.time()-t0:.0f}s",flush=True)
p.kill()
