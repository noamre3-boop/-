# The harness

One task goes through it like this:

    agent.py  ->  engine/prompt.py  ->  engine/loop.py  <->  the model
                                             |
                                        engine/step.py  (runs the model's Python, with everything in tools/)

| file | what it does |
|---|---|
| `agent.py` | The door. `python agent.py <folder>` reads `task.txt`, writes `answer.txt`, files for the user go to `out/`. |
| `engine/model.py` | `think()` asks the model, `ask_host()` asks Qiu for a search or for a real try of a page, `status()` shows a line to the user. |
| `engine/prompt.py` | Puts the instructions together: `rules/`, the list of tools, what is remembered. |
| `engine/loop.py` | Ask, run the code, feed back the result, until there is an answer. |
| `engine/step.py` | Runs one block of Python in a process of its own. Every function in `tools/` is there by name. |
| `engine/page.py` | Saves a page or a game, tries it in a real window, has mistakes mended. |
| `tools/*.py` | **A new ability is a new file here.** Every function whose name does not start with `_` becomes a tool. Its first docstring line tells the model when to use it. Nothing else has to change. |
| `rules/talk.md` | How to answer. Sent every time, so every line costs time. |
| `rules/build.md` | How to build games and pages. Sent only when one is asked for. |
| `screen.html` | The window the user talks through. Its first comment tells how it speaks with the rest. |
| `memory/` | What the user asked to remember. |
| `tests/` | Your own tests. `python tests/all.py` runs them without the model. |

Packages come with `python -m pip install <name>`; a tool may do that by itself the first time it is needed.
A tool that fails raises an error or returns a line with what went wrong. It never ends the answer.
