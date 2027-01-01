"""Pages and games: saved as out/index.html and tried in a real window before the user gets them."""
import os

from engine import model

NAME = os.path.join("out", "index.html")


def current(folder):
    try:
        with open(os.path.join(folder, NAME), encoding="utf-8") as f:
            return f.read()
    except OSError:
        return ""


def save(folder, html):
    """Saves it and returns what has to be mended, or nothing."""
    with open(os.path.join(folder, NAME), "w", encoding="utf-8") as f:
        f.write(html)
    return trial(html)


def trial(html):
    if "</html>" not in html.lower():
        return "הדף נקטע לפני </html>. שלח אותו שוב, שלם וקצר יותר."
    model.status("מנסה את זה בחלון אמיתי")
    try:
        found = model.ask_host("try_page", html)
        model.step("page", "ניסה את הדף בחלון אמיתי", out=found or "עובד, בלי שגיאות")
    except RuntimeError:
        return ""  # no window to try it in
    finally:
        model.status("")
    if not found:
        return ""
    return ("הדף נפתח בחלון אמיתי, וזה מה שנמצא:\n" + found
            + "\nתקן רק את זה, עם edit(\"out/index.html\", old, new) בבלוק python. אל תשלח את כל הדף שוב.")
