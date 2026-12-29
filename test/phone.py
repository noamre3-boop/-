"""Uses the real app on a virtual phone the way a person would: open, import a model, talk, visit every screen."""
import subprocess, time, re, os, sys, xml.etree.ElementTree as ET
P = "com.noam.qwen4"
os.makedirs("shots", exist_ok=True)
def sh(*a, t=120):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=t); return (r.stdout + r.stderr).decode("utf8", "replace")
def shot(n):
    open(f"shots/{n}.png", "wb").write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout); print("shot", n, flush=True)
def nodes():
    for _ in range(6):
        sh("shell", "rm", "-f", "/sdcard/u.xml")  # the reader itself can crash; an old picture must not pass for a new one
        sh("shell", "uiautomator", "dump", "/sdcard/u.xml")
        x = subprocess.run(["adb", "exec-out", "cat", "/sdcard/u.xml"], capture_output=True).stdout.decode("utf8", "replace")
        if ">Wait<" in x or 'text="Wait"' in x:
            m = re.search(r'text="Wait"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
            if m: a = list(map(int, m.groups())); sh("shell", "input", "tap", str((a[0] + a[2]) // 2), str((a[1] + a[3]) // 2)); time.sleep(2); continue
        try: return [("הודעה" if n.get("class") == "android.widget.EditText" and not n.get("text") else n.get("text") or n.get("content-desc") or "", list(map(int, re.findall(r"\d+", n.get("bounds"))))) for n in ET.fromstring(x).iter("node")]
        except ET.ParseError: time.sleep(3)
    return []
def texts(): return [t for t, _ in nodes() if t]
def tap(part, wait=20):
    end = time.time() + wait
    while time.time() < end:
        for t, b in sorted(nodes(), key=lambda n: n[0] != part):  # the exact name first
            if part in t and b[2] > b[0] and b[3] > b[1]:
                sh("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2)); time.sleep(1.2); return True
        time.sleep(1)
    print("NOT FOUND", part, texts()[:40], flush=True); return False
def calm():
    """The virtual phone's own home screen hangs at times; that is not ours."""
    for t, b in nodes():
        if t == "Wait": sh("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2)); time.sleep(3)
def mine():
    l = sh("logcat", "-d", "-t", "4000")
    print("\n".join(x[:260] for x in l.splitlines() if P in x or "AndroidRuntime: FATAL" in x or "AndroidRuntime: \tat" in x or "chromium" in x or "lowmemorykiller" in x)[-7000:], flush=True)
def alive(where):
    if not sh("shell", "pidof", P).strip():
        mine()
        shot("crash"); log = sh("logcat", "-d", "-b", "crash"); open("shots/crash.txt", "w").write(log); print("CRASHED at", where, "\n", log[-6000:]); sys.exit(1)
fails = []
def check(name, ok):
    print("PASS" if ok else "FAIL", name, flush=True)
    if not ok: fails.append(name)

print(sh("install", "-g", "test-phone.apk", t=300))
sh("shell", "appops", "set", P, "MANAGE_EXTERNAL_STORAGE", "allow")
sh("shell", "mkdir", "-p", "/sdcard/Download")
print(sh("push", "m.gguf", "/sdcard/Download/gemma-4-E2B-it-Q4_K_M.gguf", t=600)[-200:])
sh("shell", "settings", "put", "global", "hide_error_dialogs", "1")
for k in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"): sh("shell", "settings", "put", "global", k, "0")  # still pictures: the reader of the screen waits for all motion to stop
time.sleep(25); calm(); sh("logcat", "-c")
sh("shell", "setprop", "log.tag.Qiu", "DEBUG")
for _ in range(3):
    print(sh("shell", "am", "start", "-W", "-n", P + "/.MainActivity"), flush=True); time.sleep(12); calm()
    if any("קיו" in t or "מודל" in t for t in texts()): break
alive("open"); print(texts()[:30], flush=True); shot("1-open")
check("first screen offers import", any("ייבוא" in t for t in texts()))
tap("ייבוא מודל"); time.sleep(4); shot("2-found"); alive("scan")
check("model found by itself", tap("ייבא"))
time.sleep(4); shot("3-importing")
for _ in range(60):
    t = texts()
    if t and not any("מייבא" in x for x in t): break
    time.sleep(3)
time.sleep(3); alive("import"); shot("4-ready")
check("import finished", any("מה לעשות" in t for t in texts()))
def talk(n, text, limit, want):
    for _ in range(12):
        if any("הודעה" == t for t in texts()): break
        time.sleep(2)
    else: print(texts(), flush=True); check(n + " (no message box)", False); return
    tap("הודעה", 8)
    sh("shell", "input", "text", text.replace(" ", "%s")); time.sleep(1); tap("שלח", 8)
    t0 = time.time(); time.sleep(4); shot(n + "-thinking")
    while time.time() - t0 < limit:
        alive(n)
        x = texts()
        if x and not any(t == "עצור" for t in x): break
        time.sleep(3)
    s = int(time.time() - t0); shot(n + "-answer"); tx = " | ".join(texts()); print(n, s, "s:", tx[:900], flush=True)
    print("\n".join("   LOG " + x[31:900] for x in sh("logcat", "-d", "-s", "Qiu:D").splitlines() if " Qiu" in x), flush=True); sh("logcat", "-c")
    check(f"{n} answered in {s}s", re.search(want, tx, re.S) is not None and "im_start" not in tx and "<|" not in tx)
    if any(t == "עצור" for t in texts()):
        print("TIMED OUT; stopping the task before the next UI check", flush=True)
        stopped = tap("עצור", 8)
        if stopped:
            for _ in range(120):
                if not any(t == "עצור" for t in texts()): break
                time.sleep(1)
        check(f"{n} stopped after timeout", stopped and not any(t == "עצור" for t in texts()))
        alive(n + " after timeout")
talk("5-hello", "hi who are you", 420, r"(?i)qiu|קיו")
talk("6-battery", "what is my battery level", 300, r"\d+ ?%")
talk("10-browse", "open example.com with browse and tell me the headline", 400, r"(?i)example domain|דוגמ")
talk("11-draw", "draw a big red circle on a white background", 400, r"פתח את התמונה")
talk("12-pdf", "make a pdf document named list with a shopping list of 5 items", 400, r"(?i)\.pdf")
talk("13-edit", "edit picture latest: text top white big HELLO", 400, r"התמונה|תמונה|picture")
talk("14-code", "use code to draw a blue square on a white canvas", 400, r"פתח את התמונה")
talk("16-game", "build me a snake game called Zigi", 500, r"called Zigi.*להפעיל")
talk("18-game3d", "build me a 3d race game called Turbo with a red car", 500, r"called Turbo.*להפעיל")
talk("17-check", "make a memory game called Pairs", 500, r"called Pairs.*להפעיל")
tap("רמת החשיבה" if any("רמת החשיבה" == t for t in texts()) else "אוטומטי", 6); shot("15-levels")
check("levels open", any("כמה לחשוב" in t for t in texts())); tap("גבוה", 6)
talk("15-high", "is 91 a prime number", 500, r"(?i)אינו|איננו|לא |not |7")
n_made = len(re.findall(r"\.jpg", sh("shell", "ls", "/sdcard/Pictures/Qiu"))); check(f"edited picture really exists ({n_made})", n_made >= 3)
for d in ("Pictures/Qiu", "Download"):
    for n in sh("shell", "ls", "/sdcard/" + d).split():
        if re.search(r"\.(jpg|pdf)$", n): sh("pull", f"/sdcard/{d}/{n}", "shots/made-" + n)
for i, t in enumerate(["עדכונים", "משימות", "הגדרות", "שיחה"]):
    if any(t == x for x in texts()): tap(t, 5); time.sleep(1); shot(f"7-tab-{i}"); alive(t)
# connections: up to the sign-in page, without an account
if any(t == "הגדרות" for t in texts()):
    tap("הגדרות", 5); tap("חיבורים", 8); shot("9-connections"); tap("Gmail", 8); shot("9-explain"); tap("להמשיך", 8)
    page = ""
    for _ in range(12):
        time.sleep(5); alive("connect")
        top = sh("shell", "dumpsys", "activity", "activities"); page = " | ".join(texts())
        if re.search(r"(topResumedActivity|mResumedActivity).*chrome", top) or "לא התחבר" in page: break
    time.sleep(12); shot("9-signin"); page = " | ".join(texts()); print("SIGN-IN", page[:1200], flush=True)
    for x in ("Use without an account", "Accept & continue", "No thanks"):
        if any(x in t for t in texts()): tap(x, 4); time.sleep(6)
    shot("9-signin-2"); page = " | ".join(texts()); print("SIGN-IN 2", page[:1500], flush=True)
    check("sign-in page opened", "composio" in page.lower())
sh("shell", "am", "force-stop", P); time.sleep(1); t0 = time.time()
sh("shell", "am", "start", "-W", "-n", P + "/.MainActivity"); time.sleep(5); alive("second open")
talk("8-again", "say hello", 300, r"(?i)hello|hi|שלום|היי")
mine(); open("shots/log.txt", "w").write(sh("logcat", "-d", "-t", "1500"))
print("FAILS", fails)
sys.exit(1 if fails else 0)
