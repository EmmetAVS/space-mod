#!/bin/sh
# PLAT-06 probes. Run from the repository root after:
#   ./gradlew :core:testClasses :mod:classes
#   prototypes/PLAT-06/run.sh Probe          (also PlacedCircles, SyncSize)
#   prototypes/PLAT-06/run.sh spacemod.orbit.Thresholds [-DNAME=value ...]
# The second form runs against a copy of KeplerPropagator whose thresholds are read from system
# properties. Product sources are never changed; output goes to a temporary directory.
set -eu
: "${JAVA_HOME:=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home}"
main=$1; shift
root=$(pwd)
here=prototypes/PLAT-06
out=$(mktemp -d "${TMPDIR:-/tmp}/plat06.XXXXXX")
trap 'rm -rf "$out"' EXIT
cp="$root/core/build/classes/java/main:$root/core/build/classes/java/test:$root/core/build/resources/test:$root/mod/build/classes/java/main"
if [ "$main" = SyncSize ]; then # the one probe that needs the game's classes
    cp="$cp:$root/mod/build/moddev/artifacts/neoforge-21.1.268-merged.jar:$(tr '\n' ':' < mod/build/moddev/gameTestServerLegacyClasspath.txt)"
fi
python3 -I - core/src/main/java/spacemod/orbit/KeplerPropagator.java "$out/KeplerPropagator.java" <<'P'
import re, sys
s = open(sys.argv[1]).read()
def tunable(name, value):
    return f'Double.parseDouble(System.getProperty("{name}", "{value}"))'
def sub(pattern, replacement):
    global s
    s, n = re.subn(pattern, replacement, s)
    assert n == 1, (pattern, n)
for name in ('N', 'LAGRANGE_GUARD', 'INCREMENT_FORM_LIMIT', 'RESTART_RATIO', 'restartCancellation',
             'TIMING_SENSITIVITY', 'ANOMALY_MARGIN', 'CHECK_FACTOR'):
    sub(rf'(static (?:final )?double {name} = )([^;]+);', lambda m: m[1] + tunable(name, m[2]) + ';')
# Thresholds written as bare numbers in the code.
sub(r'<= 4\.0 \* Math\.ulp\(chi\)', '<= ' + tunable('NUDGE_ULPS', '4.0') + ' * Math.ulp(chi)')
sub(r'> 4\.0 \* kep\.anomalyCancellation', '> ' + tunable('ANOMALY_FORM_GAIN', '4.0') + ' * kep.anomalyCancellation')
sub(r'> 2\.0 \* Math\.ulp\(chi\)', '> ' + tunable('REFINE_ULPS', '2.0') + ' * Math.ulp(chi)')
sub(r'\* 8\.0 \* Math\.ulp\(tp\)', '* ' + tunable('TIMING_ULPS', '8.0') + ' * Math.ulp(tp)')
open(sys.argv[2], 'w').write(s)
P
# NearRadialClassifier with its refusal bound for a bracket near half a period made tunable.
python3 -I - core/src/main/java/spacemod/orbit/NearRadialClassifier.java "$out/NearRadialClassifier.java" <<'N'
import sys
s = open(sys.argv[1]).read()
assert s.count('zb.magnitude() >= 9.8)') == 1
s = s.replace('zb.magnitude() >= 9.8)',
              'zb.magnitude() >= Double.parseDouble(System.getProperty("HALF_PERIOD_BOUND", "9.8")))')
open(sys.argv[2], 'w').write(s)
N
"$JAVA_HOME/bin/javac" -nowarn -cp "$cp" -d "$out" "$out/KeplerPropagator.java" "$out/NearRadialClassifier.java" "$here/${main##*.}.java"
cd "$out" # so that nothing a probe logs lands in the repository
"$JAVA_HOME/bin/java" "$@" -cp "$out:$cp" "$main"
