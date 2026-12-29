# The same short jobs on each way of running the model. Prints reading and writing speed.
import json,subprocess,sys,time,urllib.request,os
shop="\n".join(f"{i+1}. {n} | {p} ש\"ח | דירוג {r} | {s}" for i,(n,p,r,s) in enumerate([("Sony WH-1000XM5",1290,4.8,"במלאי"),("Bose QC Ultra",1590,4.7,"אזל"),("JBL Tune 770NC",299,4.4,"במלאי"),("Soundcore Space One",279,4.6,"במלאי"),("Sennheiser Accentum",649,4.5,"במלאי"),("Beats Studio Pro",999,4.3,"במלאי"),("Edifier W820NB",189,4.2,"במלאי"),("Marshall Major V",549,4.6,"אזל")]))
J=[("hebrew","תסביר לי בקצרה למה השמיים כחולים ביום ואדומים בשקיעה.",160),
("table","אלה המוצרים בדף:\n"+shop+"\n\nתכתוב טבלה של כל המוצרים שבמלאי: שם, מחיר, דירוג.",220),
("call","Tools: browse(action, url, id, text). The page is open.\n"+shop+"\n[14] field (search) empty\n[15] button: חיפוש\nWrite the next three tool calls as JSON lines to search for JBL Tune 770NC, open it and add it to the cart.",120)]
def post(m,n):
    r=urllib.request.Request("http://127.0.0.1:8090/v1/chat/completions",json.dumps({"messages":m,"max_tokens":n,"temperature":0.1,"cache_prompt":False,"chat_template_kwargs":{"enable_thinking":False}}).encode(),{"Content-Type":"application/json"})
    return json.load(urllib.request.urlopen(r,timeout=300))
def bench(label,cmd,env={}):
    p=subprocess.Popen(cmd+["--host","127.0.0.1","--port","8090","-c","8192","-np","1","--jinja","-fa","on","-t","4","-tb","4"],stdout=open("/tmp/s.log","w"),stderr=subprocess.STDOUT,env={**os.environ,**env}); t=time.time()
    while time.time()-t<180:
        if p.poll() is not None: print(f"{label:34} DID NOT START: "+open('/tmp/s.log').read()[-300:].replace("\n"," / ")); return
        try: urllib.request.urlopen("http://127.0.0.1:8090/health"); break
        except Exception: time.sleep(.5)
    load=time.time()-t; out=[];pp=[]
    try:
        for name,q,n in J:
            r=post([{"role":"user","content":q}],n)["timings"]; out.append((name,r["predicted_per_second"],r.get("draft_n_accepted",0),r.get("draft_n",0))); pp.append(r["prompt_per_second"])
        print(f"{label:34} write {sum(x[1] for x in out)/3:5.1f}  read {sum(pp)/3:6.1f}  load {load:4.1f}s | "+"  ".join(f"{a} {b:.1f}"+(f" ({c}/{d})" if d else "") for a,b,c,d in out),flush=True)
    except Exception as e: print(label,"FAILED",e)
    print(' '*34,'memory',{k:v for k,v in (l.split(':\t') for l in open(f'/proc/{p.pid}/status').read().splitlines() if l.startswith(('RssAnon','RssFile')))},flush=True)
    p.kill(); p.wait(); time.sleep(1)
A,B="/tmp/a/bin/llama-server","/tmp/b/bin/llama-server"
M,H="m.gguf","h.gguf"
mtp=lambda n,t="draft-mtp",*x:["-md",H,"--spec-type",t,"--spec-draft-n-max",str(n),*x]
bench("warm up",[A,"-m",M])
bench("plain",[A,"-m",M])
bench("helper that rests",[A,"-m",M,*mtp(3)])
bench("arm kernels",[B,"-m",M])
bench("arm kernels + helper that rests",[B,"-m",M,*mtp(3)])
bench("arm kernels + helper 4 that rests",[B,"-m",M,*mtp(4)])
bench("arm, helper, copying",[B,"-m",M,*mtp(3,"draft-mtp,ngram-mod")])
if os.path.exists("e2.gguf"):
    E=["-md","h2.gguf","--spec-type","draft-mtp","--spec-draft-n-max","3"]
    bench("E2B",[A,"-m","e2.gguf"]); bench("E2B arm kernels",[B,"-m","e2.gguf"]); bench("E2B arm kernels + helper",[B,"-m","e2.gguf",*E])
