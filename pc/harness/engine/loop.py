"""Ask, run, feed back, until there is an answer."""
import json
import os
import re
import subprocess
import sys
import time

from engine import model, page, thinking

STEP = os.path.join(os.path.dirname(os.path.abspath(__file__)), "step.py")
CALL = re.compile(r"<function=(.*?)(?=</function>|</tool_call>|<function=|\Z)", re.S)
VALUE = re.compile(r"<parameter=(\w+)>\n?(.*?)\n?(?=</parameter>|<parameter=|\Z)", re.S)
JSON_CALL = re.compile(r"<tool_call>\s*(\{.*?\})\s*(?:</tool_call>|\Z)", re.S)
SHELL = ("command", "cmd", "shell", "bash")
SAME = {"read_file": "load", "open_file": "load", "write_file": "save", "save_file": "save", "web_search": "search", "browse": "open_page", "open_url": "open_page"}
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


def called(text):
    """The model sometimes calls a tool in the form it was trained on, and not in Python. It is the same wish, so it becomes Python."""
    code = []
    for body in CALL.findall(text.replace("\r\n", "\n")):
        name = re.match(r"([A-Za-z_][\w.]*)>", body)
        if name:
            code.append(as_python(name.group(1), {k: v.strip("\n") for k, v in VALUE.findall(body)}))
        else:  # the code itself stands where the name should be
            code.append(body.split("</parameter>")[0].strip())
    for body in JSON_CALL.findall(text):
        try:
            c = json.loads(body)
            code.append(as_python(c["name"], dict(c.get("arguments") or c.get("parameters") or {})))
        except (ValueError, KeyError, TypeError):
            pass
    return [c for c in code if c]


def as_python(name, values):
    """One call as a line of Python: code is run as it is, a command of the system goes to the system, and a tool is called."""
    if len(values) == 1:
        key, value = next(iter(values.items()))
        if key in SHELL:
            return f"import subprocess\np = subprocess.run({value!r}, shell=True, capture_output=True)\nprint((p.stdout + p.stderr).decode('utf-8', 'replace'))"
        if key in ("code", "script", "source", "python") or name in ("python", "run_python", "exec", "execute", "code_interpreter"):
            return str(value)
    if name in SAME:
        return "print(" + SAME[name] + "(" + ", ".join(repr(v) for v in values.values()) + "))"
    return "print(" + name + "(" + ", ".join(f"{k}={simple(v)!r}" for k, v in values.items()) + "))" if name.isidentifier() else ""


def simple(value):
    """A number or a yes/no that came as text."""
    if isinstance(value, str) and re.fullmatch(r"-?\d{1,15}|-?\d+\.\d+|true|false|True|False", value.strip()):
        return json.loads(value.strip().lower())
    return value


def blocks(text):
    """The Python to run, and a page when a whole one was written."""
    code, html = [], ""
    for kind, body in BLOCK.findall(text):
        kind = kind.lower()
        if kind == "html" and re.search(r"<(!doctype|html|body|script)", body, re.I):
            html = body
        elif kind in ("python", "py") and body.strip():
            code.append(body)
    return code or called(text), html


def clean(text):
    """The words alone: what was run is not part of the answer, other code is."""
    text = re.sub(r"```(?:python|py|html)[ \t]*\n.*?(?:\n```|\Z)", "", text, flags=re.S | re.I)
    text = re.sub(r"<tool_call>.*?(?:</tool_call>|\Z)|<function=.*?(?:</function>|\Z)", "", text, flags=re.S)
    return re.sub(r"\n{3,}", "\n\n", text).strip()


def quick(folder, messages):
    """The short way. Empty when it takes more than that."""
    if not messages or thinking.chosen(folder) not in ("auto", "low"):
        return ""
    text = model.think(messages).strip()
    return "" if text.startswith("NEED") or "```python" in text or called(text) else text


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
