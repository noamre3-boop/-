"""A bare chatbot. This is all there is: everything else is yours to build.

How it is called:   python agent.py <folder>
<folder>/task.txt   what the user wrote. Earlier turns come first, when there are any. Files that belong to the task lie next to it.
<folder>/answer.txt write the final answer here.
<folder>/out/       files for the user: pictures, tables, texts, or one complete page as out/index.html.
memory/             next to this file. What is written there stays from one task to the next.
"""
import json, os, sys, time

FOLDER = os.path.abspath(sys.argv[1])
COUNT = 0


def think(messages, max_tokens=0, thinking=0, heat=0.5):
    """Asks the model. messages: [{"role": "system"|"user"|"assistant", "content": "text"}].
    thinking: how many tokens it may think first. The answer is as long as it has to be. Returns the text."""
    global COUNT
    COUNT += 1
    name = os.path.join(FOLDER, "ask", str(COUNT))
    with open(name + ".tmp", "w", encoding="utf-8") as f:
        json.dump({"messages": messages, "max_tokens": max_tokens, "thinking": thinking, "heat": heat}, f)
    os.replace(name + ".tmp", name + ".json")
    while not os.path.exists(name + ".out"):
        time.sleep(0.02)
    with open(name + ".out", encoding="utf-8") as f:
        r = json.load(f)
    if r.get("error"):
        raise RuntimeError(r["error"])
    return r["text"]


def main():
    with open(os.path.join(FOLDER, "task.txt"), encoding="utf-8") as f:
        task = f.read()
    answer = think([{"role": "user", "content": task}])
    with open(os.path.join(FOLDER, "answer.txt"), "w", encoding="utf-8") as f:
        f.write(answer)


if __name__ == "__main__":
    main()
