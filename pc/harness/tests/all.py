"""Tests that need no model: python tests/all.py"""
import os
import sys
import tempfile

HOME = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, HOME)
from engine import loop, model, prompt, thinking


def test_tools_are_listed():
    for name in ("load(", "save(", "search(", "find(", "change_picture(", "read_document(", "set_thinking(", "remember(", "change_myself("):
        assert "- " + name in prompt.tools(), name


def test_only_requests_build():
    assert prompt.is_build("תבנה לי משחק נחש") and prompt.is_build("Build a small 2D game")
    assert not prompt.is_build("מה עדיף, תה או קפה?") and not prompt.is_build("איזה משחק כדאי לקנות?")


def test_code_runs_with_tools():
    folder = model.open_task(tempfile.mkdtemp())
    assert "saved" in loop.run(folder, 'print(save("out/a.txt", "שלום"))')
    assert "שלום" in loop.run(folder, 'print(load("out/a.txt"))')
    assert "ZeroDivisionError" in loop.run(folder, "1/0")


def test_rules_come_only_when_needed():
    assert "שחור לבן" not in prompt.rules("מה שלומך?") and not prompt.rules("מה שלומך?")
    assert "change_picture" in prompt.rules("תקטין את התמונה") and "requestAnimationFrame" in prompt.rules("תבנה לי משחק")


def test_thinking_levels():
    folder = tempfile.mkdtemp()
    assert thinking.level(folder, "מה שלומך?", False) == thinking.LEVELS["low"]
    with open(os.path.join(folder, "think.txt"), "w", encoding="utf-8") as f:
        f.write("max")
    assert thinking.level(folder, "מה שלומך?", False) == thinking.LEVELS["max"]


def test_answer_is_words():
    code, page = loop.blocks("קודם\n```python\nprint(1)\n```\nאחר כך")
    assert code == ["print(1)"] and not page
    assert loop.clean("קודם\n```python\nprint(1)\n```\nאחר כך") == "קודם\n\nאחר כך"


def test_a_call_in_another_form_is_run_too():
    wild = "<tool_call>\r\n<function=open_page>\r\n<parameter=url>\r\nhttps://he.wikipedia.org/wiki/x\r\n</parameter>\r\n</function>\r\n</tool_call>"
    assert loop.blocks(wild)[0] == ["print(open_page(url='https://he.wikipedia.org/wiki/x'))"], loop.blocks(wild)
    assert loop.blocks('<tool_call>\n{"name": "scroll", "arguments": {"way": "up"}}\n</tool_call>')[0] == ["print(scroll(way='up'))"]
    assert loop.blocks('<tool_call>\n<function=print(load("users.json")[:2000])\n</parameter>\n</function>\n</tool_call>')[0] == ['print(load("users.json")[:2000])']
    assert loop.blocks("<tool_call>\n<function=python>\n<parameter=code>\nx = 5\nprint(x)\n</parameter>\n</function>\n</tool_call>")[0] == ["x = 5\nprint(x)"]
    folder = model.open_task(tempfile.mkdtemp())
    assert "42" in loop.run(folder, loop.blocks("<tool_call>\n<function=exec>\n<parameter=command>\necho 42\n</parameter>\n</function>\n</tool_call>")[0][0])
    assert loop.clean("בודק\n" + wild) == "בודק"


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
