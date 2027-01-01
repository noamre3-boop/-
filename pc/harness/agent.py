"""The door: python agent.py <folder>. Reads task.txt there, writes answer.txt, files for the user go to out/."""
import os
import sys

from engine import loop, model, prompt


def main():
    folder = model.open_task(sys.argv[1])
    with open(os.path.join(folder, "task.txt"), encoding="utf-8") as f:
        task = f.read()
    answer = loop.quick(folder, prompt.quick(folder, task)) or loop.solve(folder, prompt.messages(folder, task), prompt.is_build(task))
    with open(os.path.join(folder, "answer.txt"), "w", encoding="utf-8") as f:
        f.write(answer.strip() + "\n")


if __name__ == "__main__":
    main()
