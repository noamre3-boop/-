#!/usr/bin/env python3
"""Minify kit/gami.src.js to ONE line and embed it in app/src/main/assets/index.html (between <!--KIT--> markers).
One line matters: the kit is inlined on the user's first line, so error line numbers still match the user's file."""
import subprocess, re, pathlib, sys
root = pathlib.Path(__file__).resolve().parent.parent
js = subprocess.run(['npx', '--yes', 'esbuild@0.24', str(root / 'kit/gami.src.js'), '--minify', '--target=es2017', '--legal-comments=none'],
                    capture_output=True, text=True, check=True).stdout.replace('\n', '')
assert '</script' not in js
p = root / 'app/src/main/assets/index.html'
s = p.read_text()
s2 = re.sub(r'<!--KIT-->.*?<!--/KIT-->', lambda m: '<!--KIT--><script type="text/plain" id="gamikit">' + js + '</script><!--/KIT-->', s, count=1, flags=re.S)
assert s2 != s or js in s
# no ready-made starters any more: the model composes games from the kit's building blocks
s2 = re.sub(r'\n?<!--STARTERS-->.*?<!--/STARTERS-->', '', s2, count=1, flags=re.S)
p.write_text(s2)
print('kit embedded:', len(js), 'bytes')
