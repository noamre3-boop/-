"""What the model is told before a task: how to talk, every tool in one line, and the rules of the skills this task needs."""
import ast
import os
import re

HOME = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SKILLS = os.path.join(HOME, "skills")
BUILD = re.compile(r"(?:^|\s)[ולשת]?(?:תבנה|תבני|תיצור|תכין|תעשה|בנה|צור|לבנות|ליצור)\s[^.?!\n]{0,60}(?:משחק|אתר|אפליקצי|דף|עמוד|סימולצי|אנימצי)|\b(?:build|make|create|write)\b[^.?!\n]{0,60}\b(?:game|page|site|website|app|animation|simulation)\b", re.I)
HIDDEN = {"ask", "out", "task.txt", "answer.txt", "status.txt", "think.txt", "change.txt", "steps.jsonl"}
QUICK = "אתה OpenGI, עוזר על המחשב של המשתמש. ענה מיד, בעברית טבעית או בשפה שבה כתבו לך, קצר וישיר. אם בשביל תשובה נכונה צריך חישוב, קוד, קובץ, תמונה, אינטרנט, מידע עדכני, זיכרון או שינוי בך עצמך, כתוב רק את המילה NEED."


def read(*path):
    try:
        with open(os.path.join(HOME, *path), encoding="utf-8") as f:
            return f.read().strip()
    except OSError:
        return ""


def last(task):
    return task.split("Now the user writes:")[-1]


def is_build(task):
    """Only the last message counts: a game from earlier is not a request for another one."""
    return bool(BUILD.search(last(task)))


def skills():
    return sorted(n for n in os.listdir(SKILLS) if os.path.isdir(os.path.join(SKILLS, n)) and not n.startswith("_"))


def tools():
    """Every tool in one line: its name, what it takes, and the first line of what it says about itself."""
    lines = []
    for name in skills():
        try:
            tree = ast.parse(read("skills", name, "tools.py"))
        except SyntaxError:
            continue
        for f in tree.body:
            if isinstance(f, ast.FunctionDef) and not f.name.startswith("_"):
                lines.append(f"- {f.name}({ast.unparse(f.args)}): {(ast.get_docstring(f) or '').splitlines()[0] if ast.get_docstring(f) else ''}")
    return "\n".join(lines)


def rules(task):
    """The rules of every skill whose first line, when: <pattern>, fits the task."""
    parts = []
    for name in skills():
        head, _, body = read("skills", name, "rules.md").partition("\n")
        pattern = head.removeprefix("when:").strip()
        try:
            fits = is_build(task) if pattern == "build" else bool(pattern and re.search(pattern, last(task), re.I))
        except re.error:
            fits = False
        if fits and not (is_build(task) and name in ("numbers", "thinking")):
            parts.append(body.strip())
    return "\n\n".join(parts)


def files(folder):
    return [n for n in sorted(os.listdir(folder)) if n not in HIDDEN and not n.startswith("_")]


def quick(folder, task):
    """An easy question needs no tools and no rules: a few words of instructions are read at once. None: it is not that easy."""
    now = last(task).strip()
    if len(now) > 300 or files(folder) or is_build(task) or rules(task):
        return None
    remembered = read("memory", "notes.txt")
    return [{"role": "system", "content": QUICK + ("\nזכור: " + remembered[-1500:] if remembered else "")}, {"role": "user", "content": task}]


def messages(folder, task):
    near = files(folder)
    if near:
        task += "\n\n(files next to this task: " + ", ".join(near) + ")"
    remembered = read("memory", "notes.txt")
    parts = [read("engine", "talk.md"), "הכלים, מוכנים בתוך כל בלוק python:\n" + tools(), rules(task)]
    if remembered:
        parts.append("המשתמש ביקש שתזכור:\n" + "\n".join(remembered.split("\n")[-40:]))
    return [{"role": "system", "content": "\n\n".join(p for p in parts if p)}, {"role": "user", "content": task}]
