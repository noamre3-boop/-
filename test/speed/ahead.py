"""Megamix with and without guessing ahead, on the kinds of text the app really writes."""
import json, subprocess, sys, time, urllib.request, os, signal
BIN = sys.argv[1]
def post(p, d, t=600):
    r = urllib.request.Request("http://127.0.0.1:8080" + p, json.dumps(d).encode(), {"Content-Type": "application/json"}); return json.load(urllib.request.urlopen(r, timeout=t))
SNAKE = open("test/speed/sample.html").read()
JOBS = {
 "hebrew": ("ספר לי בעברית פשוטה איך כדאי לארגן את השבוע שלי כשיש לי לימודים, עבודה וחברים. שלוש פסקאות.", 260),
 "code": ("Write a small complete HTML page with a canvas breakout game: paddle, ball, bricks, score, touch control. Only the code.", 700),
 "change": ("Here is a page:\n" + SNAKE + "\nReturn the whole page again, complete, with one change: the snake is orange and the score text is bigger.", 900),
 "tool": ("Answer only with JSON: a list of 12 calendar events for a student's week, each with title, date (YYYY-MM-DD), start, end, place.", 500),
}
WAYS = [("plain", []), ("mtp2", ["-md", "side.gguf", "--spec-type", "draft-mtp", "--spec-draft-n-max", "2"]), ("mtp3", ["-md", "side.gguf", "--spec-type", "draft-mtp", "--spec-draft-n-max", "3"]),
 ("ngram", ["--spec-type", "ngram-mod"]), ("mtp3+ngram", ["-md", "side.gguf", "--spec-type", "ngram-mod,draft-mtp", "--spec-draft-n-max", "3"])]
base = {}
for name, extra in WAYS:
    log = open(f"log-{name}.txt", "w")
    p = subprocess.Popen([BIN, "--host", "127.0.0.1", "--port", "8080", "-m", "m.gguf", "-c", "16384", "-t", "4", "-tb", "4", "-np", "2", "--kv-unified", "--no-cache-idle-slots", "--jinja", "-fa", "on", "--cache-ram", "1000", "--ctx-checkpoints", "6", "-ngl", "0"] + extra, stdout=log, stderr=log)
    for _ in range(200):
        try: urllib.request.urlopen("http://127.0.0.1:8080/health", timeout=2); break
        except Exception: time.sleep(.5)
        if p.poll() is not None: break
    if p.poll() is not None: print(name, "did not start:", open(f"log-{name}.txt").read()[-900:], flush=True); continue
    rss = [l for l in open(f"/proc/{p.pid}/status") if "VmRSS" in l][0].split()[1]
    for j, (q, n) in JOBS.items():
        try:
            o = post("/v1/chat/completions", {"messages": [{"role": "user", "content": q}], "max_tokens": n, "temperature": 0.3, "min_p": 0.08, "seed": 7, "chat_template_kwargs": {"enable_thinking": False}})
            t = o["timings"]; v = t["predicted_per_second"]; base.setdefault(j, v)
            print(f"{name:11} {j:7} {v:6.1f}/s  x{v / base[j]:.2f}  read {t['prompt_per_second']:.0f}/s  wrote {t['predicted_n']}  guesses {t.get('draft_n', 0)} right {t.get('draft_n_accepted', 0)}", flush=True)
        except Exception as e: print(name, j, "ERROR", e, flush=True)
    print(name, "memory MB", int(rss) // 1024, flush=True)
    p.send_signal(signal.SIGKILL); p.wait()
