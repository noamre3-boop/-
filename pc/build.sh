#!/bin/bash
# Puts the computer version together: pc/build.sh <out folder> [folder with a Windows java runtime]
set -e
cd "$(dirname "$0")/.."; O=$1; J=app/src/main/java/com/noam/qwen4; A=app/src/main/assets; rm -rf $O; mkdir -p $O/www/fonts /tmp/pccls; rm -rf /tmp/pccls/*
javac --release 21 -nowarn -encoding UTF-8 -d /tmp/pccls pc/json/*.java $(for c in Llm Web Policy Specs Agent Team Fact Quick Research Finder Level Ideas Instant Shop Live Opening Light Gamer Patch Kit Shown Compose Mind Studio Recall Device Problems Road Link; do echo $J/$c.java; done) pc/Own.java pc/Host.java pc/Gal.java pc/Ext.java pc/Air.java pc/Learn.java pc/Room.java pc/Free.java pc/Env.java pc/Tests.java pc/Eyes.java pc/Win.java pc/Exam.java pc/Look.java pc/Tray.java pc/Lab.java pc/Pc.java 2>&1 | grep -v "Picked up\|^Note\|^warning\|^1 warning" || true
test -f /tmp/pccls/com/noam/qwen4/Pc.class; jar cfe $O/qiu.jar com.noam.qwen4.Pc -C /tmp/pccls . -C pc harness 2>/dev/null
cp -r $A/www/* $O/www/; cp $A/three.js $A/probe.js $A/play.js $A/stage.js $A/mend.js pc/shim.js pc/qr.js pc/desk.js pc/board.js pc/plus.js pc/kit.js pc/more.js pc/tools.js pc/palette.js pc/room.cs pc/own.html pc/own.css pc/own.js pc/opengi.ico pc/opengi.png pc/glass.js pc/wall.jpg pc/wall-dark.jpg pc/window.cs pc/labview.js pc/pc.css $O/www/
cp pc/bin/road.exe $O/
printf '@echo off\r\ncd /d "%%~dp0"\r\nif not exist runtime\\bin\\javaw.exe if exist ..\\Qiu-PC\\Qiu\\runtime\\bin\\javaw.exe xcopy /e /i /q /y ..\\Qiu-PC\\Qiu\\runtime runtime >nul\r\nstart "" runtime\\bin\\javaw.exe -XX:+IgnoreUnrecognizedVMOptions -Xmx480m -XX:+UseSerialGC -Dfile.encoding=UTF-8 -Dqiu.own=true -Dqiu.place=. -Dqiu.dir=. -jar opengi.jar\r\n' > $O/OpenGI.bat
printf '@echo off\r\ncd /d "%%~dp0"\r\nstart "" runtime\\bin\\javaw.exe -XX:+IgnoreUnrecognizedVMOptions -Xmx480m -XX:+UseSerialGC -Dfile.encoding=UTF-8 -Dqiu.own=true -Dqiu.dir=. -jar qiu.jar\r\n' > $O/Qwen4.bat
printf '@echo off\r\ncd /d "%%~dp0"\r\nstart "" runtime\\bin\\javaw.exe -XX:+IgnoreUnrecognizedVMOptions -Xmx480m -XX:+UseSerialGC -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=25 -Dfile.encoding=UTF-8 -Dqiu.dir=. -jar qiu.jar\r\n' > $O/Qiu.bat
printf '@echo off\r\ncd /d "%%~dp0"\r\nstart "" runtime\\bin\\javaw.exe -Xmx300m -Dfile.encoding=UTF-8 -Dqiu.only=true -Dqiu.dir=. -jar qiu.jar\r\n' > $O/Qiu-AI.bat
if [ -n "$2" ]; then cp -r "$2" $O/runtime; fi
