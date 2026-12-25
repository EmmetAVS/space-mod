#!/bin/zsh
# CORE-13 checks that need the development tests, which the verifier's session may not read.
# The requester runs it, from the evaluation worktree with the candidate checked out:
#
#   acceptance/core13/developer-checks.sh PATCH_DIR
#
# PATCH_DIR holds one patch per change of R4 to the candidate's core/src/main, written by the
# verifier. The script brings the development tests into the worktree, then runs
#   1. ./gradlew build                     (criterion 7)
#   2. :core:test once per patch           (criterion 4: each must fail through a guard case)
#   3. the envelope benchmark, twice       (R5; leave the machine idle)
# and puts the worktree back. Results: acceptance/build/reports/core13/developer/.
# DRY=1 leaves out the development tests and the benchmark, to check the script itself.
set -u
patches=${1:?usage: developer-checks.sh PATCH_DIR}
patches=${patches:A}
root=$(git rev-parse --show-toplevel) && cd "$root" || exit 1
out=$root/acceptance/build/reports/core13/developer
mkdir -p "$out"
if ! git diff --quiet HEAD -- core mod; then
  echo "core/ or mod/ has uncommitted changes; stopping." >&2
  exit 1
fi
git rev-parse HEAD | tee "$out/candidate.txt"
sparse=$(git rev-parse --git-path info/sparse-checkout)
saved=$out/sparse-checkout.saved
if ! cp "$sparse" "$saved" || [ ! -s "$saved" ]; then
  echo "cannot save the worktree's sparse checkout patterns; stopping." >&2
  exit 1
fi
applied=
restore() {
  [ -n "$applied" ] && git apply -R "$applied"
  applied=
  if [ -z "${DRY:-}" ]; then
    git sparse-checkout set --no-cone --stdin < "$saved"
  fi
}
trap restore EXIT
trap 'exit 130' INT TERM
if [ -z "${DRY:-}" ]; then
  # Drop the two patterns that leave the development tests out.
  grep -v -e '^!/core/src/test/$' -e '^!/mod/src/test/$' "$saved" | git sparse-checkout set --no-cone --stdin || exit 1
  if [ ! -d core/src/test ] || [ ! -d mod/src/test ]; then
    echo "the development tests did not appear; stopping." >&2
    exit 1
  fi
fi

keep() {   # keep NAME MODULE: the JUnit results of the last run
  rm -rf "$out/$1"; mkdir -p "$out/$1"
  [ -d "$2/build/test-results/test" ] && cp "$2"/build/test-results/test/*.xml "$out/$1/" 2>/dev/null
  return 0
}

./gradlew ${DRY:+--offline} build --rerun-tasks > "$out/build.log" 2>&1
echo "build: exit $?" | tee "$out/summary.txt"
keep build-core core
keep build-mod mod
for patch in "$patches"/*.patch(N); do
  name=${${patch:t}%.patch}
  if ! git apply "$patch"; then
    echo "$name: does not apply" | tee -a "$out/summary.txt"
    continue
  fi
  applied=$patch
  ./gradlew ${DRY:+--offline} :core:test > "$out/$name.log" 2>&1
  code=$?
  git apply -R "$patch" && applied=
  keep "$name" core
  echo "$name: exit $code, failing test cases:" | tee -a "$out/summary.txt"
  grep -h -B1 '<failure' "$out/$name"/*.xml(N) /dev/null | grep -o 'testcase name="[^"]*" classname="[^"]*"' \
    | sort | uniq -c | tee -a "$out/summary.txt"
done
if [ -z "${DRY:-}" ]; then
  java=${JAVA_HOME:-/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home}/bin/java
  ./gradlew :core:jmhJar > "$out/jmh-build.log" 2>&1
  jar=$(ls core/build/libs/*-jmh.jar | head -1)
  for run in 1 2; do
    [ $run = 2 ] && sleep 600
    "$java" -jar "$jar" PropagatorBenchmark.envelope -f 5 -wi 5 -i 10 -prof gc -bm avgt -tu ns \
      -rf text -rff "$out/jmh-$run.txt" > "$out/jmh-$run.log" 2>&1
    grep 'PropagatorBenchmark.envelope ' "$out/jmh-$run.txt" | tee -a "$out/summary.txt"
  done
fi
echo "Results are in $out"
