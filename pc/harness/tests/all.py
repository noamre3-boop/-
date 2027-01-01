"""Tests that need no model: python tests/all.py"""
import os
import sys
import tempfile

HOME = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, HOME)
from engine import loop, model, prompt


def test_tools_are_listed():
    for name in ("load(", "save(", "search(", "remember(", "change_myself("):
        assert "- " + name in prompt.tools(), name


def test_only_requests_build():
    assert prompt.is_build("תבנה לי משחק נחש") and prompt.is_build("Build a small 2D game")
    assert not prompt.is_build("מה עדיף, תה או קפה?") and not prompt.is_build("איזה משחק כדאי לקנות?")


def test_code_runs_with_tools():
    folder = model.open_task(tempfile.mkdtemp())
    assert "saved" in loop.run(folder, 'print(save("out/a.txt", "שלום"))')
    assert "שלום" in loop.run(folder, 'print(load("out/a.txt"))')
    assert "ZeroDivisionError" in loop.run(folder, "1/0")


def test_answer_is_words():
    code, page = loop.blocks("קודם\n```python\nprint(1)\n```\nאחר כך")
    assert code == ["print(1)"] and not page
    assert loop.clean("קודם\n```python\nprint(1)\n```\nאחר כך") == "קודם\n\nאחר כך"


if __name__ == "__main__":
    bad = 0
    for name, test in list(globals().items()):
        if name.startswith("test_"):
            try:
                test()
                print("ok  ", name)
            except Exception as e:
                bad += 1
                print("BAD ", name, repr(e))
    sys.exit(bad)
