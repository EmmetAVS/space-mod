#!/bin/sh
# CORE-13 probes. Run from the repository root after ./gradlew :core:testClasses:
#   prototypes/CORE-13/run.sh [-DNAME=value ...] <main class> [arguments]
# By default it runs the prototype: core.patch applied to a temporary copy of the engine at f8611f6, the
# commit before CORE-13, in which the thresholds named below can be set with -DNAME=value.
# CORE=1 runs the engine in core/src as it is. Product code is not changed.
set -eu
: "${JAVA_HOME:=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home}"
root=$(pwd)
here=$root/prototypes/CORE-13
out=$(mktemp -d "${TMPDIR:-/tmp}/core13.XXXXXX")
trap 'rm -rf "$out"' EXIT
mkdir "$out/src" "$out/classes"
if [ -n "${CORE:-}" ]; then
    cp core/src/main/java/spacemod/orbit/*.java "$out/src"
else
    git archive f8611f6 core/src/main/java/spacemod/orbit | tar -x -C "$out"
    cp "$out"/core/src/main/java/spacemod/orbit/*.java "$out/src"
    patch -s -d "$out/src" -p1 < "$here/core.patch"
fi
[ -n "${CORE:-}" ] || python3 -I - "$out/src/KeplerPropagator.java" <<'P'
import re, sys
s = open(sys.argv[1]).read()
fields = []
def field(name, value):
    fields.append(f'    static double {name} = Double.parseDouble(System.getProperty("{name}", "{value}"));\n')
for name in ('RESTART_RATIO', 'restartCancellation', 'RESTART_CANCELLATION', 'LEG_LOSS', 'LATE_LOSS', 'PHASE_LOSS'):
    m = re.search(rf'[ \t]*(?:private )?static (?:final )?double {name} = ([^;]+);\n', s)
    if m:
        field(name, m[1])
        s = s[:m.start()] + s[m.end():]
for name, old, new, value in (
        ('ANOMALY_FORM_GAIN', '> 4.0 * kep.anomalyCancellation', '> ANOMALY_FORM_GAIN * kep.anomalyCancellation', '4.0'),
        ('REFINE_ULPS', '> 2.0 * Math.ulp(chi)', '> REFINE_ULPS * Math.ulp(chi)', '2.0')):
    if name == 'REFINE_ULPS' and old not in s:
        field(name, value)  # the change removes this threshold; the probes still name it
        continue
    assert s.count(old) == 1, old
    s = s.replace(old, new)
    field(name, value)
anchor = 'public final class KeplerPropagator {\n'
open(sys.argv[1], 'w').write(s.replace(anchor, anchor + ''.join(fields)))
P
probes=$(ls "$here"/*.java)
[ -z "${CORE:-}" ] || probes=$(grep -L "LEG_LOSS\|Guard\." $probes)
tests="$root/core/build/classes/java/test:$root/core/build/resources/test"
"$JAVA_HOME/bin/javac" -nowarn -cp "$tests" -d "$out/classes" "$out"/src/*.java $probes 2>&1 | grep -v '^Picked up' || true
"$JAVA_HOME/bin/java" -cp "$out/classes:$tests" "$@"
