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
