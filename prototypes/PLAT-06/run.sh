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
fields = []
def field(name, value):
    fields.append(f'    static double {name} = Double.parseDouble(System.getProperty("{name}", "{value}"));\n')
def sub(pattern, replacement):
    global s
    s, n = re.subn(pattern, replacement, s)
    assert n == 1, (pattern, n)
# Named thresholds become package-visible, assignable fields that a system property can preset.
for name in ('N', 'LAGRANGE_GUARD', 'INCREMENT_FORM_LIMIT', 'RESTART_RATIO', 'restartCancellation',
             'TIMING_SENSITIVITY', 'ANOMALY_MARGIN', 'CHECK_FACTOR'):
    m = re.search(rf'[ \t]*(?:private )?(?:static )(?:final )?double {name} = ([^;]+);\n', s)
    field(name, m[1])
    s = s[:m.start()] + s[m.end():]
# Thresholds written as bare numbers in the code.
for name, pattern, replacement, value in (
        ('NUDGE_ULPS', r'<= 4\.0 \* Math\.ulp\(chi\)', '<= NUDGE_ULPS * Math.ulp(chi)', '4.0'),
        ('ANOMALY_FORM_GAIN', r'> 4\.0 \* kep\.anomalyCancellation', '> ANOMALY_FORM_GAIN * kep.anomalyCancellation', '4.0'),
        ('REFINE_ULPS', r'> 2\.0 \* Math\.ulp\(chi\)', '> REFINE_ULPS * Math.ulp(chi)', '2.0'),
        ('TIMING_ULPS', r'\* 8\.0 \* Math\.ulp\(tp\)', '* TIMING_ULPS * Math.ulp(tp)', '8.0')):
    sub(pattern, replacement)
    field(name, value)
anchor = 'public final class KeplerPropagator {\n'
s = s.replace(anchor, anchor + ''.join(fields))
open(sys.argv[2], 'w').write(s)
P
deps=
case ${main##*.} in Neighbours) deps=$root/$here/Seams.java ;; esac
# NearRadialClassifier with its refusal bound for a bracket near half a period made tunable.
python3 -I - core/src/main/java/spacemod/orbit/NearRadialClassifier.java "$out/NearRadialClassifier.java" <<'N'
import sys
s = open(sys.argv[1]).read()
assert s.count('zb.magnitude() >= 9.8)') == 1
s = s.replace('zb.magnitude() >= 9.8)',
              'zb.magnitude() >= Double.parseDouble(System.getProperty("HALF_PERIOD_BOUND", "9.8")))')
open(sys.argv[2], 'w').write(s)
N
"$JAVA_HOME/bin/javac" -nowarn -cp "$cp" -d "$out" "$out/KeplerPropagator.java" "$out/NearRadialClassifier.java" "$here/${main##*.}.java" $deps
cd "$out" # so that nothing a probe logs lands in the repository
"$JAVA_HOME/bin/java" "$@" -cp "$out:$cp" "$main"
