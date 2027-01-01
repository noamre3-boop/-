"""How deep to think. The user chooses, or asks for it in words; "auto" decides by the task."""
import json
import os
import re

HOME = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
# level: (tokens of thinking at the first step, at every later step, is the answer looked over again)
LEVELS = {"low": (0, 0, False), "medium": (400, 0, False), "high": (3000, 600, False), "max": (6000, 1200, True)}
HARD = re.compile(r"הוכח|תוכיח|חידה|תנתח|תכנן|אסטרטג|prove|riddle|puzzle|analy[sz]e", re.I)
SOME = re.compile(r"\d|files next to this task|http|למה|תסביר|תשווה|why|compare", re.I)
REVIEW = "קרא את התשובה שלך כמו מומחה שמחפש טעויות: מה לא נכון, מה חסר, מה לא נבדק? אחר כך כתוב רק את התשובה הסופית, המתוקנת, בלי לדבר על הבדיקה."


def chosen(folder):
    """What the user picked for this message, then what was set for good."""
    for path, get in ((os.path.join(folder, "think.txt"), str.strip), (os.path.join(HOME, "memory", "thinking.json"), lambda t: json.loads(t)["level"])):
        try:
            with open(path, encoding="utf-8") as f:
                level = get(f.read())
            if level in LEVELS:
                return level
        except (OSError, ValueError, KeyError):
            pass
    return "auto"


def level(folder, task, build):
    picked = chosen(folder)
    if picked != "auto":
        return LEVELS[picked]
    last = task.split("Now the user writes:")[-1]
    return LEVELS["low" if build else "high" if HARD.search(last) else "medium" if SOME.search(last) else "low"]
