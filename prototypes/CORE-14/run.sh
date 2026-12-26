#!/bin/sh
# CORE-14 probes. From the repository root:
#   prototypes/CORE-14/run.sh <probe> [arguments]    a class of this directory
#   prototypes/CORE-14/run.sh search old|new         event searches with main's classes, or with search/
# Compiles the engine in core/src/main with the prototype beside it, in a temporary directory.
# THREADS limits the worker threads (default 7).
set -eu
: "${JAVA_HOME:=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home}"
here=prototypes/CORE-14
out=$(mktemp -d "${TMPDIR:-/tmp}/core14.XXXXXX")
trap 'rm -rf "$out"' EXIT
probe=$1
shift
main="spacemod.orbit.$probe"
skip=none
extra=
if [ "$probe" = search ]; then
    main=spacemod.events.Search
    extra=$here/search/Search.java
    if [ "$1" = new ]; then
        extra="$extra $here/search/KeplerCoast.java $here/search/Apsides.java"
        skip='/(KeplerCoast|Apsides)[.]java$'
    fi
    shift
fi
"$JAVA_HOME/bin/javac" -nowarn -d "$out" $(find core/src/main/java -name '*.java' | grep -vE "$skip") \
    $here/*.java $extra
"$JAVA_HOME/bin/java" -Djava.util.concurrent.ForkJoinPool.common.parallelism="${THREADS:-7}" \
    -cp "$out" "$main" "$@"
