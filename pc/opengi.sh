#!/bin/bash
# OpenGI as it goes to the user: pc/opengi.sh <version> <out folder>.  A newer opengi-N.jar beside the exe is an update.
set -e; export LC_ALL=C.UTF-8; V=$1; O=$2; cd "$(dirname "$0")/.."; T=$(mktemp -d)
bash pc/build.sh $T/b; rm -rf $O; mkdir -p $O; cp -r $T/b/www $O/www; cp $T/b/qiu.jar $O/opengi-$V.jar; cp pc/bin/OpenGI.exe $O/; rm -rf $T; du -sh $O; find $O -type f | wc -l
