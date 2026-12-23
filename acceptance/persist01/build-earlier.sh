#!/bin/sh
# Builds the mod as it was on main when the PERSIST-01 spec was approved (R10, acceptance item 7)
# and prints the jar's path. Run from the repository root; GRADLE names the Gradle command.
set -eu
EARLIER=2f80b0f
GRADLE=${GRADLE:-./gradlew}
mkdir -p "$PWD/acceptance/build/persist01"
out=$(mktemp -d "$PWD/acceptance/build/persist01/earlier.XXXXXX")
# Without the development tests, which the jar does not need and a verifier may not read.
git archive "$EARLIER" -- settings.gradle.kts gradle.properties gradle core mod gradlew \
    ':(exclude)core/src/test' ':(exclude)mod/src/test' | tar -x -C "$out"
(cd "$out" && "$GRADLE" :mod:jar -q >&2)
echo "$out/mod/build/libs/mod.jar"
