# Does the model do what was asked? The same requests with the instructions before and after.
import json, re, sys, time, urllib.request
which, seed = sys.argv[1], int(sys.argv[2]); d = json.load(open(f"test/ask/{which}.json", encoding="utf-8"))
TALK = ["תכין לי טבלה מה עדיף, אייפון או אנדרואיד", "תעשה לי השוואה בין שני אתרי הזמנת טיסות", "תכין לי רשימה של 5 משחקי קופסה לילדים", "תעשה לי תקציר של דף אחד על מלחמת העולם השנייה", "תכין לי טיפים לאפליקציה שאני רוצה להמציא", "תיצור לי שם לאתר על כלבים", "תכין לי דף שאלות בחשבון לכיתה ג", "make me happy, tell me a joke", "כמה ימים יש בין 3 במרץ ל-19 ביולי?", "כמה זה 348+917+265+731?"]
MAKE = [("תבנה לי משחק נחש", "2"), ("תכין לי אתר קטן לפיצרייה", "2")]
OLD = "\n(The user wants to see what you write yourself: create_app with one whole page, all the code by you. For 3D write <script src=\"three.js\"></script>: it gives the global THREE, r147, without add-ons. Draw textures on a canvas. Touch control, a score, and it starts at once.)" # what the program itself added, whenever these letters stood somewhere in the sentence
def pushed(q): return which == "old" and re.search("(?i)(תבנה|בנה|תיצור|צור|תכין|הכן|תעשה|build|make|create)", q) and re.search("(?i)(אתר|אפליקציה|דף|game|site|app|page)", q)
bad = 0; lost = 0; t0 = time.time()
for q, kit in [(q, "") for q in TALK] + MAKE:
    u = q + (OLD if pushed(q) else "") + (d.get("kit" + kit, "") if kit else "") + ("" if kit else "\n(Be quick: the shortest way. Answer in one to three short lines, unless the user asked for a text, a list or a table.)")
    b = dict(messages=[{"role": "system", "content": d["system"]}, {"role": "user", "content": u}], tools=d["tools"], stream=True, max_tokens=420, temperature=.6, seed=seed, cache_prompt=True, id_slot=0, reasoning_budget_tokens=150, reasoning_budget_message="\nI know enough.\n")
    r = urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8080/v1/chat/completions", json.dumps(b).encode(), {"Content-Type": "application/json"}), timeout=900); tool = text = ""
    for l in r:
        if not l.startswith(b"data: {"): continue
        c = json.loads(l[6:]).get("choices") or [{}]; x = c[0].get("delta", {}); text += x.get("content") or ""
        for y in x.get("tool_calls") or []: tool = tool or y["function"].get("name", "")
        if tool: break
    r.close(); wrong = tool in ("create_app", "game", "document") if not kit else tool != "create_app"
    if wrong: bad += not kit; lost += bool(kit)
    print(("pushed " if pushed(q) else "") + ("WRONG " if wrong else "ok    ") + (f"[{tool}]" if tool else "[words]").ljust(16), q, "|", re.sub(r"\s+", " ", text)[:110], flush=True)
print(f"RESULT {which} seed {seed}: an app nobody asked for {bad} of {len(TALK)}, a build not started {lost} of {len(MAKE)}, {time.time()-t0:.0f} s")
