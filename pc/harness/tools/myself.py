"""The way to change this program itself."""
import os


def change_myself(request):
    """כשהמשתמש מבקש יכולת קבועה שאין לך, או שינוי באיך שאתה נראה או עובד. מעביר את הבקשה לבנייה, והיא נכנסת לקוד שלך."""
    with open(os.path.join(os.environ["QIU_TASK"], "change.txt"), "w", encoding="utf-8") as f:
        f.write(request.strip())
    return "The request went to the builder. Tell the user in one sentence that you are starting to build it into yourself."
