"""Files of the task. What belongs to the user goes to out/."""
import os


def load(name):
    """הטקסט של קובץ."""
    with open(name, encoding="utf-8-sig") as f:
        return f.read()


def save(name, text, mode="w"):
    """שומר קובץ טקסט. קובץ בשביל המשתמש: save("out/list.txt", text)."""
    os.makedirs(os.path.dirname(name) or ".", exist_ok=True)
    with open(name, mode, encoding="utf-8") as f:
        f.write(text)
    return f"saved {name}, {os.path.getsize(name)} bytes"


def edit(name, old, new):
    """מחליף קטע אחד בקובץ. old הוא הקטע כמו שהוא עכשיו, בדיוק."""
    text = load(name)
    if text.count(old) != 1:
        raise ValueError(f"old appears {text.count(old)} times in {name}; it has to appear once")
    return save(name, text.replace(old, new))


def ls(folder="."):
    """שמות הקבצים והגודל שלהם."""
    return [(n, os.path.getsize(os.path.join(folder, n))) for n in sorted(os.listdir(folder)) if n not in ("ask", "_step.py", "task.txt", "status.txt")]


def find(words, folder="."):
    """מחפש מילים בתוך קבצים ומחזיר רק את השורות שבהן הן מופיעות. בקובץ גדול מתחילים מזה ולא קוראים את כולו."""
    found = []
    for top, folders, names in os.walk(folder):
        folders[:] = [d for d in folders if d not in ("ask", "node_modules", "__pycache__")]
        for name in names:
            path = os.path.join(top, name)
            if name.startswith("_step") or name == "task.txt" or os.path.getsize(path) > 50_000_000:
                continue
            with open(path, "rb") as f:
                if b"\0" in f.read(2000):
                    continue
            with open(path, encoding="utf-8", errors="ignore") as f:
                for number, line in enumerate(f, 1):
                    if words.lower() in line.lower():
                        found.append(f"{os.path.relpath(path, folder)}:{number}: {line.strip()[:300]}")
                        if len(found) >= 60:
                            return "\n".join(found) + "\n[...]"
    return "\n".join(found) or "nothing found"
