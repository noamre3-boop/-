# OpenGI

OpenGI is a Windows program in which a local model (Qwen4 35B, Ornith 9B for quick work) talks with the user, uses tools, and improves its own harness.
This file is about OpenGI only. The phone app in `app/` and the older program Qiu share some Java files with it and stay as they are.

Talk to the user in Hebrew: short, plain, the answer first. Comments in the code are English.

## Where things are

| Path | What it is |
|---|---|
| `pc/harness/` | What the model itself reads and rewrites: `agent.py`, `engine/` (loop, prompt, thinking levels), `skills/<name>/{tools.py,rules.md}`, `screen.html` (the talk), `tests/all.py`. Packed into the jar |
| `pc/Env.java` | Runs the harness in the closed room and answers what it asks for: model, search, browser, trying a page |
| `pc/Free.java` | The AGI loop: measure, find a weakness, change files, examine, keep or go back. History, scores, updates of his files |
| `pc/Tests.java` | 20 tests by area, and the tests the model invents (`make`, `solve`, `check`) |
| `pc/Eyes.java` | His browser: Edge without a window, an empty profile, every step gives a picture |
| `pc/Room.java`, `pc/room.cs` | The closed room his code runs in, and the check that its walls hold |
| `pc/Own.java`, `pc/Host.java` | The engine (llama.cpp): how it starts, how much memory it takes, what was measured |
| `pc/Gal.java` | Pictures and games, kept until the user deletes them |
| `pc/own.html`, `own.css`, `own.js` | The window: sidebar, AGI, versions, gallery, browser and code panel |
| `pc/glass.js` | Background and all glass, one WebGL pass |
| `pc/window.cs`, `pc/opengi.cs` | The window (WebView2, compiled on the user's computer) and `OpenGI.exe` |
| `app/src/main/java/com/noam/qwen4/` | Files shared with the phone app: `Llm`, `Web`, `Policy`, `Agent` and others |

## Build and check

```bash
bash pc/opengi.sh 3 out/OpenGI          # version 3: OpenGI.exe, opengi-3.jar, www/
(cd pc/harness && python3 -B tests/all.py)
node --check pc/own.js && node --check pc/glass.js
```

Java 21 is needed. A new Java file goes into the `javac` list in `pc/build.sh`, a new web file into its `cp` line.

An update on the user's computer is the new `opengi-N.jar` beside `OpenGI.exe`, plus the changed files of `www/`. The exe starts the highest N. `runtime/` and `data/` there are never touched.

On GitHub, `opengi.yml` opens the program on real Windows and prints `ALL GOOD`, and `room.yml` checks the walls of the room, the harness and the browser.

## How an update treats what the model changed

`Free.renew()` compares three copies: the files OpenGI came with, the new ones, and his. Files he never touched are renewed, as a version of their own. Files he changed stay his.
Raising `KIND` in `Free.java` throws away everything he built. Do not raise it.

## Rules that stay

- Work on the branch `qwen4-agent`. Never on `main`, no force push, no new branches.
- The repository is public: no keys, passwords, tokens, personal data or pairing codes in it, nor in the output of Actions.
- Code written by the model runs only in the closed room. If the check of the walls fails, the room stays shut.
- `Policy.java` is never loosened. Paying, sending, signing in and deleting outside the room wait for the user.
- What the model builds never replaces the program by itself.
- The engine writes at its own speed: what the window draws must not take memory or the graphics card from it.

## What the user wants of the design

- Glass like a real photo: clear, bent at the rim, iridescent. Light and dark, the dark one really dark. Flat coloured panels were refused.
- 60 pictures a second. Animate `transform` and `opacity`; everything that is drawn goes through `Scene.each`, the one clock.
- Every page fits one screen. Only the talk and the code scroll.
- Sidebar on the left, can be folded. The content comes almost up to it.
- He wants to see everything live: thoughts, code, the browser with its mouse, speed, tests, versions.
- No logos or close copies of other products.

## Speed on his computer

i5-12400, 16 GB at 2133, RTX 3050 8 GB. Measured with the engine alone: about 40 tokens a second. In real use 18 to 34, because the parts of the model that do not fit the card live in the computer's memory, which other programs share.

- Do not restart the engine around learning. What it has close at hand is lost, and the next answers are slow.
- `Host.java` tries a larger share of memory in real work and keeps it only if it is quicker. The result is in `data/qiu.log`.

## Next

1. One button that trains a LoRA from `data/examples.jsonl` and the tests that pass, first for Ornith 9B.
2. Read `data/qiu.log` and `data/work/free-versions/log.txt` after long runs, and mend what they show.
3. A comparison with the Strata engine, only after the user says yes to installing it.
