set -e
cd /home/claude/build
npx esbuild src/worker.js --bundle --format=iife --minify --outfile=src/gen/worker.wjs --log-level=warning
npx esbuild src/app.js --bundle --format=iife --minify --target=es2020 --loader:.wjs=text --outfile=www/app.js --log-level=warning
node --check www/app.js && echo BUILD_OK $(du -k www/app.js | cut -f1)KB
