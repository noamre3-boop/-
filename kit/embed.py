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
# ready, tested starter programs (the model adapts them with small patches instead of writing from zero)
import json
st = {f.stem: f.read_text() for f in sorted((root / 'kit/starters').glob('*.html'))}
blob = json.dumps(st, ensure_ascii=False).replace('</', '<\\/').replace('<!--', '<\\u0021--')
if '<!--STARTERS-->' in s2:
    s2 = re.sub(r'<!--STARTERS-->.*?<!--/STARTERS-->', lambda m: '<!--STARTERS--><script type="application/json" id="gamistarters">' + blob + '</script><!--/STARTERS-->', s2, count=1, flags=re.S)
else:
    s2 = s2.replace('<!--/KIT-->', '<!--/KIT-->\n<!--STARTERS--><script type="application/json" id="gamistarters">' + blob + '</script><!--/STARTERS-->', 1)
p.write_text(s2)
print('kit embedded:', len(js), 'bytes;', len(st), 'starters', len(blob), 'bytes')
