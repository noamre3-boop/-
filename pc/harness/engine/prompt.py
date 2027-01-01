"""What the model is told before a task."""
import ast
import os
import re

HOME = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BUILD = re.compile(r"(?:^|\s)[ולשת]?(?:תבנה|תבני|תיצור|תכין|תעשה|בנה|צור|לבנות|ליצור)\s[^.?!\n]{0,60}(?:משחק|אתר|אפליקצי|דף|עמוד|סימולצי|אנימצי)|\b(?:build|make|create|write)\b[^.?!\n]{0,60}\b(?:game|page|site|website|app|animation|simulation)\b", re.I)


def read(*path):
    try:
        with open(os.path.join(HOME, *path), encoding="utf-8") as f:
            return f.read().strip()
    except OSError:
        return ""


def is_build(task):
    """Only the last message counts: a game from earlier is not a request for another one."""
    return bool(BUILD.search(task.split("Now the user writes:")[-1]))


def tools():
    """Every tool in one line: its name, what it takes, and the first line of what it says about itself."""
    lines = []
    folder = os.path.join(HOME, "tools")
    for name in sorted(os.listdir(folder)):
        if not name.endswith(".py") or name.startswith("_"):
            continue
        try:
            tree = ast.parse(read("tools", name))
        except SyntaxError:
            continue
        for f in tree.body:
            if isinstance(f, ast.FunctionDef) and not f.name.startswith("_"):
                about = (ast.get_docstring(f) or "").split("\n")[0]
                lines.append(f"- {f.name}({ast.unparse(f.args)}): {about}")
    return "\n".join(lines)


def files(folder):
    hidden = {"ask", "out", "task.txt", "answer.txt", "status.txt"}
    return [n for n in sorted(os.listdir(folder)) if n not in hidden and not n.startswith("_")]


def messages(folder, task):
    parts = [read("rules", "talk.md"), "הכלים:\n" + tools()]
    if is_build(task):
        parts.append(read("rules", "build.md"))
    remembered = read("memory", "notes.txt")
    if remembered:
        parts.append("המשתמש ביקש שתזכור:\n" + "\n".join(remembered.split("\n")[-40:]))
    near = files(folder)
    if near:
        task += "\n\n(files next to this task: " + ", ".join(near) + ")"
    return [{"role": "system", "content": "\n\n".join(parts)}, {"role": "user", "content": task}]
