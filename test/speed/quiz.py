# Questions of the kind that model rankings use, asked to the exact model on the phone. Real public test sets, a fixed sample.
import json,subprocess,sys,time,urllib.request,urllib.parse,re,random,os,tempfile
from quiz_helpers import collect_exact, final_answer
model,mode,sets,N=sys.argv[1],sys.argv[2],sys.argv[3].split(","),int(sys.argv[4])
random.seed(int(os.environ.get('SEED','7')))
def rows(ds,cfg,split,n,span):
    o=random.randrange(0,max(1,span-n)); u="https://datasets-server.huggingface.co/rows?"+urllib.parse.urlencode(dict(dataset=ds,config=cfg,split=split,offset=o,length=n))
    for k in range(6):
        try: return [r["row"] for r in json.load(urllib.request.urlopen(u,timeout=60))["rows"]]
        except Exception as e: print("retry",ds,e,flush=True); time.sleep(8*(k+1))
    return []
def spread(ds,cfg,split,n,span):
    return collect_exact(lambda count: rows(ds,cfg,split,count,span),n)
cmd=["/tmp/b/bin/llama-server","-m",model,"--host","127.0.0.1","--port","8090","-c","12288","-np","1","--jinja","-fa","on","-t","4","-tb","4"]+(["-md","h.gguf","--spec-type","draft-mtp","--spec-draft-n-max","3"] if os.path.exists("h.gguf") else [])
if os.environ.get("BIN"): cmd=os.environ["BIN"].split("|")
subprocess.Popen(cmd,stdout=open("/tmp/s.log","w"),stderr=subprocess.STDOUT)
for i in range(240):
    try: urllib.request.urlopen("http://127.0.0.1:8090/health"); break
    except Exception: time.sleep(1)
tok=[0,0.0]
def ask(q,n=700):
    b={"messages":[{"role":"user","content":q}],"max_tokens":n+(1400 if mode=="think" else 0),"temperature":0.1 if mode=="fast" else 0.4,"reasoning_effort":"high" if mode=="think" else "none","chat_template_kwargs":{"enable_thinking":mode=="think"},"stop":["<|im_start|>","<|im_end|>"]}
    if mode=="think": b["reasoning_budget_tokens"]=1200
    try:
        r=json.load(urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8090/v1/chat/completions",json.dumps(b).encode(),{"Content-Type":"application/json"}),timeout=900))
        t=r["timings"]; tok[0]+=t["predicted_n"]; tok[1]+=t["predicted_ms"]/1000
        return r["choices"][0]["message"].get("content") or ""
    except Exception as e: return "ERR "+str(e)
num=lambda s:(re.findall(r"-?\d[\d,]*\.?\d*",s.replace("$","")) or [""])[-1].replace(",","").rstrip(".")
def final(a):
    return final_answer(a)
def report(name,ok,n,t0,bad): print(f"SCORE {name:12} {ok}/{n}  {100*ok/max(1,n):.0f}%  {time.time()-t0:.0f}s  wrong: {bad}",flush=True)
def choice(name,items):
    ok=0;bad=[];t0=time.time()
    for q,ch,g in items:
        a=final(ask(q+"\n"+"\n".join(f"{chr(65+i)}. {c}" for i,c in enumerate(ch))+"\n\n"+("Think briefly, then end" if mode=="fast" else "End")+" with 'Answer: X'.",400)); ok+=a==g
        if a!=g: bad.append(q[:50].replace("\n"," "))
    report(name,ok,len(items),t0,bad[:6])
for s in sets:
    if s=="math":
        it=spread("openai/gsm8k","main","test",N,1319);ok=0;bad=[];t0=time.time()
        for r in it:
            g=r["answer"].split("####")[1].strip().replace(",",""); a=num(ask(r["question"]+"\n\nSolve step by step. The last line is only the final number."))
            try: good=abs(float(a)-float(g))<1e-6
            except Exception: good=False
            ok+=good
            if not good: bad.append(r["question"][:40]+f" {a}!={g}")
        report("math",ok,len(it),t0,bad[:6])
    if s=="knowledge": choice("knowledge",[(r["question"],r["choices"],chr(65+r["answer"])) for r in spread("cais/mmlu","all","test",N,14042)])
    if s=="science": choice("science",[(r["question"],r["choices"]["text"],chr(65+r["choices"]["label"].index(r["answerKey"]))) for r in spread("allenai/ai2_arc","ARC-Challenge","test",N,1172)])
    if s=="hard": choice("hard",[(r["question"],r["options"],r["answer"]) for r in spread("TIGER-Lab/MMLU-Pro","default","test",N,12032)])
    if s=="code":
        it=spread("openai/openai_humaneval","openai_humaneval","test",N,164);ok=0;bad=[];t0=time.time()
        for r in it:
            a=ask("Complete this Python function. Give the whole function in one code block.\n\n"+r["prompt"]); m=re.findall(r"```(?:python)?\n(.*?)```",a,re.S); c=(m[0] if m else a)
            pre="\n".join(l for l in r["prompt"].split("\n") if l.startswith(("import","from")))
            f=tempfile.NamedTemporaryFile("w",suffix=".py",delete=False); f.write(pre+"\n"+r["prompt"].split("def ")[0]+"\n"+c+"\n"+r["test"]+f"\ncheck({r['entry_point']})\n"); f.close()
            try: good=subprocess.run([sys.executable,"-I",f.name],capture_output=True,timeout=15,cwd=tempfile.mkdtemp()).returncode==0
            except Exception: good=False
            ok+=good
            if not good: bad.append(r["entry_point"])
        report("code",ok,len(it),t0,bad)
    if s=="hebrew":
        Q=[("לדני יש 3 קופסאות ובכל אחת 12 עפרונות. הוא נתן 7 לאחותו וחילק את השאר שווה בשווה ל-צמצם: כמה נשארו לו לפני החלוקה?",r"\b29\b"),("רכבת יצאה ב-08:40 והגיעה ב-11:15. כמה דקות נמשכה הנסיעה?",r"\b155\b"),("מחיר חולצה 120 ש\"ח. יש 25% הנחה ואז עוד 10% על המחיר החדש. כמה משלמים?",r"\b81\b"),("אם היום יום שלישי, איזה יום יהיה בעוד 100 ימים?","חמישי"),("מה ההיפך של המילה 'נדיר'? מילה אחת.","נפוץ|שכיח|רגיל"),("תן את צורת הרבים של 'חלון' ושל 'שולחן'.","(?s)חלונות.*שולחנות"),("מי כתב את 'התקווה'?","אימבר"),("יעל גבוהה מנועה. נועה גבוהה מתמר. רון נמוך מתמר. מי הכי נמוך?","רון"),("כמה פעמים מופיעה האות ל' במילה 'שלושלת'?",r"\b2\b|שתי|פעמיים"),("הפוך למשפט פעיל: 'הספר נקרא על ידי הילד'.","הילד קור?א"),("ב-5 דקות מכונה אחת עושה 5 בורגים. כמה זמן ייקח ל-100 מכונות לעשות 100 ברגים, אם כל מכונה עובדת באותו קצב של 5 ברגים ב-5 דקות?",r"\bדקה\b|\b1\b"),("תרגם לאנגלית: 'אני מתגעגע לסבתא שלי'","(?i)miss my (grandmother|grandma)")]
        Q[0]=("לדני יש 3 קופסאות ובכל אחת 12 עפרונות. הוא נתן 7 לאחותו. כמה נשארו לו?",r"\b29\b"); ok=0;bad=[];t0=time.time()
        for q,p in Q:
            a=ask(q,400); good=bool(re.search(p,a)); ok+=good
            if not good: bad.append(q[:30]+" => "+a[-60:].replace("\n"," "))
        report("hebrew",ok,len(Q),t0,bad)
    if s=="orders": # does it keep to the exact form that was asked for
        T=[("Name three fruits. Use only lowercase letters.",lambda a:a==a.lower() and len(a)>8),("Write one sentence about the sea with exactly 8 words.",lambda a:len(re.findall(r"[A-Za-z']+",a))==8),("Give the capital of France as JSON with the key city. Only the JSON.",lambda a:json.loads(re.sub(r"```(json)?","",a))["city"]=="Paris"),("List 5 animals as a numbered list, nothing else.",lambda a:len([l for l in a.strip().split("\n") if re.match(r"\d+\.",l)])==5),("Explain rain without using the letter 'z' and end with the word DONE.",lambda a:"z" not in a.lower() and a.strip().rstrip(".").endswith("DONE")),("ענה במילה אחת בלבד: מה צבע השמיים ביום?",lambda a:len(a.split())==1),("כתוב שתי שורות על חורף. כל שורה מתחילה במילה 'גשם'.",lambda a:len([l for l in a.strip().split("\n") if l.strip()])==2 and all(l.strip().startswith("גשם") for l in a.strip().split("\n") if l.strip())),("Write a title for a story in Title Case, wrapped in double square brackets [[ ]]. Nothing else.",lambda a:bool(re.fullmatch(r"\[\[.+\]\]",a.strip()))),("Reply with exactly three bullet points starting with '*' about sleep.",lambda a:len([l for l in a.split("\n") if l.strip().startswith("*")])==3),("כתוב את המספרים 1 עד 5 מהגדול לקטן, מופרדים בפסיק, בלי שום מילה.",lambda a:re.sub(r"\s","",a)=="5,4,3,2,1")]
        ok=0;bad=[];t0=time.time()
        for q,f in T:
            a=ask(q,300)
            try: good=bool(f(a.strip()))
            except Exception: good=False
            ok+=good
            if not good: bad.append(q[:34]+" => "+a[:60].replace("\n"," "))
        report("orders",ok,len(T),t0,bad)
    if s=="fluency": # how much of its free Hebrew is made of real words. hspell knows the language, also with prefixes
        Q=["היי מה קורה? ספר לי על עצמך בשתי שורות","תסביר לי בקצרה למה השמיים כחולים","תן לי רעיון לארוחת ערב מהירה","מה כדאי לעשות בסוף שבוע גשום?","תסביר לי מה זה אינפלציה כמו לילד בן עשר","תכתוב הודעה קצרה לחבר שאני מאחר","איך מחליפים גלגל ברכב? בקצרה","תכתוב סיפור קצר מאוד על כלב שהלך לאיבוד","מה ההבדל בין וירוס לחיידק?","תן לי שלוש סיבות להתחיל לרוץ","איך מתכוננים לראיון עבודה?","ספר לי עובדה מעניינת על הירח"]
        t0=time.time(); words=[]; odd=0; out=[]
        for q in Q:
            a=ask("ענה בעברית. "+q,260); odd+=len(re.findall(r"[\u0600-\u06ff\u0400-\u04ff\u4e00-\u9fff]+|[a-z]{2,}[\u05d0-\u05ea]",a)); words+=[w for w in re.findall(r"[\u05d0-\u05ea]{2,}(?:['\"\u05f3\u05f4][\u05d0-\u05ea]+)?",a)]; out.append(a)
        try:
            r=subprocess.run(["hspell"],input="\n".join(w for w in words if '"' not in w and "'" not in w).encode("iso8859-8","ignore"),capture_output=True).stdout.decode("iso8859-8","ignore").split()
            bad=set(r); n=sum(w in bad for w in words); print(f"SCORE fluency      {len(words)-n-odd*3}/{len(words)}  {100*(len(words)-n-odd*3)/max(1,len(words)):.1f}%  {time.time()-t0:.0f}s  not words: {sorted(bad)[:14]} other letters: {odd}",flush=True)
        except Exception as e: print("no hspell",e)
        print("SAYS",out[1][:260].replace("\n"," / "),flush=True)
print(f"TOKENS {tok[0]} in {tok[1]:.0f}s = {tok[0]/max(1,tok[1]):.1f} per second")
