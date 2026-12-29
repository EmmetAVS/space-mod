#!/bin/sh
# Builds the mod as it was on main when REGION-04 was approved (acceptance item 7)
# and prints the jar's path. Run from the repository root; GRADLE names the Gradle command.
set -eu
EARLIER=07acada
GRADLE=${GRADLE:-./gradlew}
mkdir -p "$PWD/acceptance/build/region04"
out=$(mktemp -d "$PWD/acceptance/build/region04/earlier.XXXXXX")
# Without the development tests, which the jar does not need and a verifier may not read.
git archive "$EARLIER" -- settings.gradle.kts gradle.properties gradle core mod gradlew \
    ':(exclude)core/src/test' ':(exclude)mod/src/test' | tar -x -C "$out"
(cd "$out" && "$GRADLE" :mod:jar -q >&2)
echo "$out/mod/build/libs/mod.jar"
