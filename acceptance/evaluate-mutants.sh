#!/usr/bin/env bash
# Evaluates the acceptance suite itself: runs it against the engine as built ("baseline") and
# against deliberately incorrect engines (src/test/java/task001/mutants/Mutants.java). A
# mutant is DETECTED when at least one test case fails that does not fail on the baseline,
# so failures the baseline already has are never credited to a mutant.
# Usage (from anywhere):  acceptance/evaluate-mutants.sh [Name ...]
# Extra Gradle arguments (e.g. --offline) may be given in GRADLE_ARGS.
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(dirname "$HERE")"
PROJECT=":$(basename "$HERE")"
cd "$ROOT"
ALL=(PlanarOnly AbsDuration LooseTolerance WrongMu TimeScale TinyPhaseError VelocityScale PositionBias
     AcceptsInvalidMu InvalidForExtremeMagnitude RadialAccepted RadialByRounding ZeroBeforeRadial
     NoMinDistanceCheck MinDistanceAsNumerical MinDistanceWholeOrbit MinDistanceBand FractionIgnored
     NearParabolicFails WrongNonConvergenceReason ThrowsOnInvalid Nondeterministic ZeroDurationNudged
     NegativeZeroLost ElapsedAbs LyingDiagnostics AlwaysGuaranteed SettingsLie Rk4)
if [ "$#" -gt 0 ]; then MUTANTS=("$@"); else MUTANTS=("${ALL[@]}"); fi
OUT="$HERE/build/reports/acceptance-mutants.txt"
mkdir -p "$(dirname "$OUT")"

failing() {  # failing test cases of the last run, one "Class#name" per line
  python3 - "$HERE/build/test-results/test" <<'EOF'
import glob, hashlib, sys, xml.etree.ElementTree as ET
for f in sorted(glob.glob(sys.argv[1] + "/*.xml")):
    for tc in ET.parse(f).getroot().iter("testcase"):
        if tc.find("failure") is not None or tc.find("error") is not None:
            e = tc.find("failure") if tc.find("failure") is not None else tc.find("error")
            msg = (e.get("message") or "")[:4000]
            sig = hashlib.sha256(msg.encode()).hexdigest()[:12]
            print(tc.get("classname", "").replace("task001.", "") + "#" + tc.get("name", "") + "#" + sig)
EOF
}

run() {  # $1 = engine factory or "default"
  rm -rf "$HERE/build/test-results/test"
  ./gradlew -q ${GRADLE_ARGS:-} "$PROJECT:test" "-Pacceptance.engine=$1" > "$HERE/build/mutant-$2.log" 2>&1
}

run default baseline
failing > "$HERE/build/baseline-failures.txt"
printf "baseline (engine as built): %s failing test cases\n\n" "$(wc -l < "$HERE/build/baseline-failures.txt" | tr -d ' ')" | tee "$OUT"
printf "%-28s %-9s %8s  %s\n" "mutant" "verdict" "new" "test classes with new failures" | tee -a "$OUT"
for m in "${MUTANTS[@]}"; do
  run "task001.mutants.Mutants\$$m" "$m"
  failing | sort > "$HERE/build/mutant-$m-failures.txt"
  new=$(comm -23 "$HERE/build/mutant-$m-failures.txt" <(sort "$HERE/build/baseline-failures.txt"))
  count=$(printf "%s" "$new" | grep -c . || true)
  classes=$(printf "%s\n" "$new" | grep . | sed 's/#.*//' | sort -u | tr '\n' ' ')
  if [ "$count" -gt 0 ]; then verdict=DETECTED; else verdict=MISSED; fi
  printf "%-28s %-9s %8s  %s\n" "$m" "$verdict" "$count" "$classes" | tee -a "$OUT"
done
echo "Written to $OUT"
