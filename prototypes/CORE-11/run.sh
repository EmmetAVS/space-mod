#!/bin/sh
# Usage: prototypes/CORE-11/run.sh [-Dratio=1e-3] CLASS [args]
set -eu
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../.." && pwd)
work=$(mktemp -d "${TMPDIR:-/tmp}/core11.XXXXXX")
# The core sources the prototype was written against.
git -C "$root" archive 495c796 core/src/main/java | tar -x -C "$work"
(cd "$work/core/src/main/java" && patch -p1 -s < "$here/core.patch")
cp "$here/Exact.java" "$here/Toggle.java" "$work/core/src/main/java/spacemod/orbit/"
javac -nowarn -d "$work/out" $(find "$work/core/src/main/java" -name '*.java') "$here"/probe/*.java
cd "$root"
java -cp "$work/out" "$@"
rm -rf "$work"
