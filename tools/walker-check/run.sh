#!/bin/sh
set -e
r=$(cd "$(dirname "$0")/../.." && pwd)
w=$r/src/main/java/com/yourname/cbcautotarget/walker
g=${GSON:-/usr/share/java/gson.jar}
o=$(mktemp -d)
javac -encoding UTF-8 -cp "$g" -d "$o" $(find "$w/core" "$w/model" -name '*.java') "$w/scan/LegNames.java" "$w/scan/RigBuilder.java" "$w/scan/ScanReport.java" "$r/tools/walker-check/SelfCheck.java"
java -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -cp "$o:$g" SelfCheck "$r/tools/walker-check"
