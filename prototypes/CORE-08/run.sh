#!/bin/sh
# CORE-08 probes. From the repository root: prototypes/CORE-08/run.sh <probe> [arguments]
# Compiles core/src/main with the prototype beside it, in a temporary directory.
set -eu
: "${JAVA_HOME:=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home}"
out=$(mktemp -d "${TMPDIR:-/tmp}/core08.XXXXXX")
trap 'rm -rf "$out"' EXIT
probe=$1
shift
"$JAVA_HOME/bin/javac" -nowarn -d "$out" $(find core/src/main/java -name '*.java') prototypes/CORE-08/*.java
"$JAVA_HOME/bin/java" -cp "$out" "proto.$probe" "$@"
