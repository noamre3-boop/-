# The harness

    agent.py  ->  engine/prompt.py  ->  engine/loop.py  <->  the model
                                             |
                                        engine/step.py  (runs the model's Python, with the tools of every skill)

| where | what it does |
|---|---|
| `agent.py` | The door. `python agent.py <folder>` reads `task.txt`, writes `answer.txt`, files for the user go to `out/`. |
| `engine/talk.md` | How to answer. Sent every time, so every line costs time. |
| `engine/prompt.py` | Puts together what the model is told: talk, all tools in one line each, the rules of the skills that fit. |
| `engine/loop.py` | Ask, run the code, feed back the result, until there is an answer. |
| `engine/thinking.py` | How deep to think: low, medium, high, max (looks its answer over again), or auto. |
| `engine/model.py` | `think()` asks the model, `ask_host()` asks Qiu for a search or a real try of a page, `status()` shows a line to the user, `step()` a step with code, text or a picture. |
| `engine/step.py`, `engine/page.py` | Runs one block of Python. Saves a page or game and tries it in a real window. |
| `skills/<name>/` | One folder for each thing it can do: `numbers files documents pictures web thinking build memory self`. |
| `skills/<name>/tools.py` | Every function here whose name does not start with `_` is a tool. Its first docstring line tells the model when to use it. |
| `skills/<name>/rules.md` | First line `when: <regular expression>`: only a message that fits gets these rules. |
| `screen.html` | The window the user talks through. Its first comment tells how it speaks with the rest. |
| `memory/` | What the user asked to remember. |
| `tests/all.py` | Your own quick checks of the code, without the model. |

**A new ability is a new folder in `skills/`**, with `tools.py`, `rules.md` or both. Nothing else has to change.
Packages come with `python -m pip install <name>`; a tool may do that by itself the first time it is needed, as in `skills/pictures`.
A tool that fails raises an error. It never ends the answer.
