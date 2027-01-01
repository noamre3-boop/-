"""The way to the model and to Qiu: small files in <folder>/ask, answered from outside the room."""
import json
import os
import time
import uuid

FOLDER = os.environ.get("QIU_TASK", "")


def open_task(folder):
    global FOLDER
    FOLDER = os.path.abspath(folder)
    os.environ["QIU_TASK"] = FOLDER  # steps and tools find the task through this
    for name in ("ask", "out"):
        os.makedirs(os.path.join(FOLDER, name), exist_ok=True)
    return FOLDER


def _send(request):
    name = os.path.join(FOLDER, "ask", uuid.uuid4().hex)
    with open(name + ".tmp", "w", encoding="utf-8") as f:
        json.dump(request, f)
    os.replace(name + ".tmp", name + ".json")
    while not os.path.exists(name + ".out"):
        time.sleep(0.01)
    with open(name + ".out", encoding="utf-8") as f:
        reply = json.load(f)
    if reply.get("error"):
        raise RuntimeError(reply["error"])
    return reply["text"]


def think(messages, thinking=0, heat=0.5):
    """Asks the model and returns its text. thinking: how many tokens it may think first."""
    return _send({"messages": messages, "thinking": thinking, "heat": heat})


def ask_host(what, value):
    """what: "search" (words), "read" (an address), "try_page" (a whole page; comes back with its mistakes, or empty)."""
    return _send({what: value})


def status(text):
    """One short line the user sees while waiting."""
    with open(os.path.join(FOLDER, "status.txt"), "w", encoding="utf-8") as f:
        f.write(text)


def step(kind, title, **more):
    """A step the user can open and look into. kind: run, file, picture, page, note. more: code="", out=""."""
    with open(os.path.join(FOLDER, "steps.jsonl"), "a", encoding="utf-8") as f:
        f.write(json.dumps({"kind": kind, "t": title, **more}, ensure_ascii=False) + "\n")
