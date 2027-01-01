"""The internet."""
import re
import urllib.request

from engine.model import ask_host, status


def search(words):
    """מחפש באינטרנט ומחזיר את מה שנמצא. לכל דבר שמשתנה: חדשות, מחירים, גרסאות, שעות."""
    status("מחפש באינטרנט")
    return ask_host("search", words)


def get(url, limit=200000):
    """הטקסט של עמוד. JSON חוזר שלם, אז json.loads עובד. להדפיס רק את מה שצריך."""
    status("קורא אתר")
    request = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    with urllib.request.urlopen(request, timeout=20) as r:
        text = r.read(3_000_000).decode("utf-8", "replace")
    if text.lstrip()[:1] not in "{[":
        text = re.sub(r"(?s)<(script|style)\b.*?</\1>", " ", text)
        text = re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", text)).strip()
    return text[:limit]


def open_page(url):
    """פותח אתר בדפדפן אמיתי שהמשתמש רואה, ומחזיר את הטקסט ואת מה שאפשר ללחוץ עליו."""
    status("פותח אתר")
    return ask_host("browse", {"do": "open", "to": url})


def click(words):
    """לוחץ בדף הפתוח על הקישור או הכפתור שאלה המילים שלו."""
    status("לוחץ בדף")
    return ask_host("browse", {"do": "click", "to": words})


def type_in(text, field=""):
    """כותב בשדה של הדף הפתוח. בלי field זה שדה החיפוש, והחיפוש נשלח."""
    status("כותב בדף")
    return ask_host("browse", {"do": "type", "to": field, "text": text})


def scroll(way="down"):
    """גולל את הדף הפתוח, "down" או "up"."""
    return ask_host("browse", {"do": "scroll", "to": way})
