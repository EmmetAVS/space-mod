#!/bin/sh
# RMAP-5 planning studies. Run from the repository root (compiles core's sources itself):
#   prototypes/RMAP-5/run.sh Transfer | Ascent | Entry | Budget
# Throwaway evidence; changes no product source.
set -eu
: "${JAVA_HOME:=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home}"
main=$1; shift
root=$(pwd)
out=$(mktemp -d "${TMPDIR:-/tmp}/rmap5.XXXXXX")
trap 'rm -rf "$out"' EXIT
"$JAVA_HOME/bin/javac" -nowarn -d "$out" $(find "$root/core/src/main/java" -name '*.java') "$root"/prototypes/RMAP-5/*.java
"$JAVA_HOME/bin/java" -cp "$out" "$main" "$@"
