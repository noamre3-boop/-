"""Ask, run, feed back, until there is an answer."""
import os
import re
import subprocess
import sys
import time

from engine import model, page, thinking

STEP = os.path.join(os.path.dirname(os.path.abspath(__file__)), "step.py")
BLOCK = re.compile(r"```(\w*)[ \t]*\n(.*?)(?:\n```|\Z)", re.S)


def run(folder, code, timeout=90):
    """One block of Python. Whatever happens comes back as text."""
    path = os.path.join(folder, "_step.py")
    with open(path, "w", encoding="utf-8") as f:
        f.write(code)
    try:
        p = subprocess.run([sys.executable, "-B", STEP, path], cwd=folder, capture_output=True, timeout=timeout)
        out = (p.stdout + p.stderr).decode("utf-8", "replace").strip()
    except subprocess.TimeoutExpired:
        out = f"ERROR: it was still running after {timeout} seconds"
    return out if len(out) <= 7000 else out[:3000] + "\n[...]\n" + out[-4000:] if out else "(אין פלט. להשתמש ב-print)"


def blocks(text):
    """The Python to run, and a page when a whole one was written."""
    code, html = [], ""
    for kind, body in BLOCK.findall(text):
        kind = kind.lower()
        if kind == "html" and re.search(r"<(!doctype|html|body|script)", body, re.I):
            html = body
        elif kind in ("python", "py") and body.strip():
            code.append(body)
    return code, html


def clean(text):
    """The words alone: what was run is not part of the answer, other code is."""
    text = re.sub(r"```(?:python|py|html)[ \t]*\n.*?(?:\n```|\Z)", "", text, flags=re.S | re.I)
    return re.sub(r"\n{3,}", "\n\n", text).strip()


def quick(folder, messages):
    """The short way. Empty when it takes more than that."""
    if not messages or thinking.chosen(folder) not in ("auto", "low"):
        return ""
    text = model.think(messages).strip()
    return "" if text.startswith("NEED") or "```python" in text else text


def title(code):
    """What a block does, in a few words: its first remark, or the tools it calls."""
    remark = re.search(r"^\s*#\s*(.+)", code, re.M)
    return remark.group(1)[:80] if remark else ", ".join(dict.fromkeys(re.findall(r"\b([a-z_]{3,})\(", code)))[:80] or "קוד"


def solve(folder, messages, build, steps=12, seconds=150):
    start, answer = time.time(), ""
    first, later, review = thinking.level(folder, messages[-1]["content"], build)
    seconds += (first + later * 4) / 20
    for step in range(steps):
        late = time.time() - start > seconds or step == steps - 1
        if late and not build:
            messages.append({"role": "user", "content": "הזמן נגמר. כתוב עכשיו את התשובה הסופית במילים, בלי קוד."})
        text = model.think(messages, thinking=later if step else first)
        code, html = blocks(text)
        messages.append({"role": "assistant", "content": text})
        if html:
            wrong = page.save(folder, html)
            answer = clean(text) or "זה מוכן, ואפשר לפתוח."
            if not wrong or late:
                return answer
            messages.append({"role": "user", "content": wrong})
            continue
        if not code or late:
            if review and clean(text) and not late:
                review = False
                model.status("בודק את התשובה שלו")
                messages.append({"role": "user", "content": thinking.REVIEW})
                continue
            return clean(text) or answer or "לא הצלחתי להשלים את זה."
        model.status("מריץ קוד")
        before = page.current(folder)
        outputs = []
        for c in code[:4]:
            outputs.append(run(folder, c))
            model.step("run", title(c), code=c[:6000], out=outputs[-1][:3000])
        results = "\n\n".join(outputs)
        model.status("")
        after = page.current(folder)
        if build and after and after != before:
            wrong = page.trial(after)
            if not wrong:
                return answer or clean(text) or "זה מוכן, ואפשר לפתוח."
            results += "\n\n" + wrong
        messages.append({"role": "user", "content": "תוצאה:\n" + results})
    return answer or "לא הצלחתי להשלים את זה."
