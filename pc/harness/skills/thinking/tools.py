"""How deep to think."""
import json
import os

_FILE = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))), "memory", "thinking.json")


def set_thinking(level):
    """קובע מעכשיו את רמת החשיבה הרגילה שלך, כשהמשתמש מבקש: "auto", "low", "medium", "high" או "max"."""
    if level not in ("auto", "low", "medium", "high", "max"):
        raise ValueError("auto, low, medium, high or max")
    os.makedirs(os.path.dirname(_FILE), exist_ok=True)
    with open(_FILE, "w", encoding="utf-8") as f:
        json.dump({"level": level}, f)
    return "from now on: " + level
