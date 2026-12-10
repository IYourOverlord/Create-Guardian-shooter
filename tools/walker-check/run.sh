#!/bin/sh
set -e
r=$(cd "$(dirname "$0")/../.." && pwd)
o=$(mktemp -d)
javac -d "$o" $(find "$r/src/main/java/com/yourname/cbcautotarget/walker/core" -name '*.java')
java -cp "$o" com.yourname.cbcautotarget.walker.core.SelfCheck
