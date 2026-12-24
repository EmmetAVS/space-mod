#!/bin/sh
# Compiles core, the two or three game-free mod and REGION-02 classes the study uses, and runs it.
# Usage, from anywhere: prototypes/REGION-03/run.sh
set -eu
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../.." && pwd)
: "${JAVA_HOME:=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home}"
out=$(mktemp -d "${TMPDIR:-/tmp}/region03.XXXXXX")
trap 'rm -rf "$out"' EXIT
"$JAVA_HOME/bin/javac" -nowarn -d "$out" $(find "$root/core/src/main/java" -name '*.java') \
    "$root"/mod/src/main/java/spacemod/coast/*.java \
    "$root"/prototypes/REGION-02/src/main/java/region02/math/*.java \
    "$here/RegionRuleStudy.java"
"$JAVA_HOME/bin/java" -cp "$out" RegionRuleStudy
