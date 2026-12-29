# Starts a model exactly the way the phone does, and shows what really happens: does it load, how long is the first answer, does it call tools.
import json,subprocess,sys,time,urllib.request,os,glob
kind,way,model,eyes=sys.argv[1:5]; helper=sys.argv[5] if len(sys.argv)>5 else ""
d=json.load(open("dump.json")); SYS={"role":"system","content":d["system"]}; T=d["tools"]
os.makedirs("slots",exist_ok=True); os.makedirs("kv",exist_ok=True); os.makedirs("spill",exist_ok=True)
P="http://127.0.0.1:8080"
if kind=="llama":
    cmd=["/tmp/%s/bin/llama-server"%("b" if way=="arm" else "a"),"--host","127.0.0.1","--port","8080","-m",model,"--alias","qwen4","-c","16384","-t","4","-tb","4","-np","2","--kv-unified","--no-cache-idle-slots","--jinja","-fa","on","--cache-ram","1000","--ctx-checkpoints","6","--poll","50","-ngl","0","--slot-save-path","slots"]
    if eyes!="-": cmd+=["--mmproj",eyes]
    if helper=="own": cmd+=["--spec-type","draft-mtp","--spec-draft-n-max","3"]
    elif helper: cmd+=["-md",helper,"--spec-type","draft-mtp","--spec-draft-n-max","3"]
else:
    cmd=["./qc","--server","--host","127.0.0.1","--port","8080","--model",model,"--alias","qwen4","--ctx-size","16384","--threads","4","--slot-save-path","slots","--log-progress","--ram-reserve-mib","2048","--kv-cache-dir","kv","--kv-k4v4","--kv-binkv-q4","--kv-binkv-adaptive","--compute-mode","cpu"]+sys.argv[6:]
    if helper: cmd+=["--dflash2",helper,"--spec-k","4","--draft-conf","0.45"]
    if eyes!="-": cmd+=["--mmproj",eyes]
def post(path,b,t=900):
    r=urllib.request.Request(P+path,json.dumps(b).encode(),{"Content-Type":"application/json"}); return json.load(urllib.request.urlopen(r,timeout=t))
def up():
    p=subprocess.Popen(cmd,stdout=open("server.log","a"),stderr=subprocess.STDOUT); t=time.time()
    while time.time()-t<240:
        if p.poll() is not None: print("DID NOT START:\n"+open("server.log").read()[-2500:],flush=True); sys.exit(1)
        try:
            if urllib.request.urlopen(P+"/health",timeout=3).status==200: break
        except Exception: time.sleep(.3)
    print(f"started in {time.time()-t:.1f}s",flush=True); return p
def chat(m,n=400,tools=True,think=False):
    b=dict(model="qwen4",messages=m,max_tokens=n,temperature=0.3,top_p=0.9,reasoning_effort="high" if think else "none",chat_template_kwargs={"enable_thinking":think},stop=["<|im_start|>","<|im_end|>","<start_of_turn>","<|turn>"])
    if kind=="llama": b["id_slot"]=0
    if think: b["reasoning_budget_tokens"]=900
    if tools: b["tools"]=T
    t=time.time(); r=post("/v1/chat/completions",b); return r,time.time()-t
def show(name,m,**k):
    try: r,s=chat(m,**k)
    except Exception as e:
        time.sleep(2); print(f"[{name}] ERROR {e} {getattr(e,'read',lambda:b'')()[:400]} engine exit code {p.poll()}\n"+"\n".join(open("server.log",errors="replace").read().splitlines()[-6:])[:900],flush=True)
        if p.poll() is not None: sys.exit(1)
        return None
    c=r["choices"][0]; g=c["message"]; t=r.get("timings",{})
    print(f"[{name}] {s:.1f}s  read {t.get('prompt_n')} (kept {t.get('cache_n')}) at {t.get('prompt_per_second',0):.0f}/s  wrote {t.get('predicted_n')} at {t.get('predicted_per_second',0):.1f}/s  end={c.get('finish_reason')}\n    text: {(g.get('content') or '')[:300]!r}\n    think: {(g.get('reasoning_content') or '')[:120]!r}\n    calls: {json.dumps([x['function'] for x in g.get('tool_calls') or []],ensure_ascii=False)[:400]}",flush=True)
    return g
U=lambda s:{"role":"user","content":s}
p=up()
show("beginning",[SYS,U("hi")],n=1)
if kind=="llama":
    for a in ("save",): print(a,json.dumps(post("/slots/0?action="+a,{"filename":"x.bin"}))[:300],flush=True)
    p.kill(); p.wait(); time.sleep(1); p=up(); t=time.time()
    try: print("restore",f"{time.time()-t:.2f}s",json.dumps(post("/slots/0?action=restore",{"filename":"x.bin"}))[:300],flush=True)
    except Exception as e: print("restore ERROR",e,getattr(e,'read',lambda:b'')()[:300],flush=True)
show("hello",[SYS,U("היי מה קורה?")])
show("battery",[SYS,U("כמה סוללה יש לי?")])
m=[SYS,U("תזכיר לי מחר ב-8 לקנות חלב")]; g=show("reminder",m)
if g and g.get("tool_calls"):
    m+=[{"role":"assistant","content":g.get("content") or "","tool_calls":g["tool_calls"]},{"role":"tool","tool_call_id":g["tool_calls"][0].get("id","c"),"content":"Done. Saved for 2026-12-30 08:00."}]; show("after the tool",m)
show("search",[SYS,U("חפש לי אוזניות אלחוטיות עד 300 שקל")])
show("game",[SYS,U("תבנה לי משחק נחש")])
show("explain",[SYS,U("תסביר לי בקצרה למה השמיים כחולים")])
show("thinking",[SYS,U("רכבת יצאה ב-08:40 והגיעה ב-11:15 עם עצירה של 20 דקות. כמה דקות היא נסעה בפועל?")],n=1400,think=True)
show("plain",[U("Write the numbers from 1 to 20 separated by commas. Nothing else.")],n=80,tools=False)
print("memory",[l for l in open(f"/proc/{p.pid}/status").read().splitlines() if l.startswith(("RssAnon","RssFile"))],flush=True)
os.system("grep -iE 'error|warn|fail|unsupported|not support|forcing full' server.log | sort | uniq -c | sort -rn | head -12")
if "stay" not in os.environ.get("AFTER",""): p.kill()
