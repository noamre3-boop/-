"""What the user wants kept from one talk to the next."""
import os

_NOTES = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))), "memory", "notes.txt")


def remember(text):
    """זוכר דבר שהמשתמש ביקש לזכור, גם לשיחות הבאות."""
    os.makedirs(os.path.dirname(_NOTES), exist_ok=True)
    with open(_NOTES, "a", encoding="utf-8") as f:
        f.write(" ".join(text.split()) + "\n")
    return "remembered"


def forget(words):
    """מוחק מהזיכרון כל שורה שהמילים האלה מופיעות בה."""
    with open(_NOTES, encoding="utf-8") as f:
        lines = f.readlines()
    left = [x for x in lines if words not in x]
    with open(_NOTES, "w", encoding="utf-8") as f:
        f.writelines(left)
    return f"{len(lines) - len(left)} removed"
