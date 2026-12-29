#!/usr/bin/env bash
# REGION-04's requester checks as a session that runs itself: a fresh server and two clients that join by
# themselves, then the frame-rate steps again on main's code from before this node.
# Usage: prototypes/REGION-04/session/session.sh [--step N] [--last N] [--no-baseline | --baseline-only] [--headless]
# Ctrl-C stops everything. --headless: no windows; the server plays both players, as a check of the session.
set -euo pipefail

first=1
last=10
headless=0
parts=(candidate baseline)
port=${PORT:-25570}
while (($#)); do
    case "$1" in
        --step) first="$2"; shift 2 ;;
        --last) last="$2"; shift 2 ;;
        --no-baseline) parts=(candidate); shift ;;
        --baseline-only) parts=(baseline); shift ;;
        --headless) headless=1; shift ;;
        *) sed -n '2,6p' "$0" >&2; exit 2 ;;
    esac
done

here="$(cd "$(dirname "$0")" && pwd)"
repo="$(cd "$here/../../.." && pwd)"
gradle="${GRADLE:-$repo/gradlew}"
if [[ -z "${JAVA_HOME:-}" && -z "${GRADLE:-}" ]]; then
    JAVA_HOME="$(/usr/libexec/java_home -v 21 2>/dev/null \
        || ls -d /Library/Java/JavaVirtualMachines/*21*/Contents/Home 2>/dev/null | head -1)"
    [[ -x "$JAVA_HOME/bin/java" ]] || { echo "A Java 21 JDK is needed; set JAVA_HOME." >&2; exit 1; }
    export JAVA_HOME
fi
session="$here/run/session-$(date +%Y%m%d-%H%M%S)-$port"
cd "$repo"
mkdir -p "$session"
echo "$(git rev-parse --short HEAD) $(git log -1 --format=%s)$(git diff --quiet HEAD -- core mod || echo ' (with changes)')" > "$session/version.txt"

pids=()
# Each program gets its own process group, so that stopping it stops what Gradle started too.
set -m
stop_all() {
    for pid in ${pids[@]+"${pids[@]}"}; do
        kill -TERM -- "-$pid" 2>/dev/null || true
    done
    pids=()
}
trap 'trap - EXIT; stop_all' EXIT
trap 'exit 130' INT TERM

prepare_client() {
    # No first-run screens, no pause when a window is not in front.
    mkdir -p "$here/run/$1"
    local options="$here/run/$1/options.txt"
    touch "$options"
    for setting in onboardAccessibility:false skipMultiplayerWarning:true tutorialStep:none \
            pauseOnLostFocus:false joinedFirstServer:true enableVsync:false; do
        { grep -v "^${setting%%:*}:" "$options" || true; echo "$setting"; } > "$options.new"
        mv "$options.new" "$options"
    done
}

run_part() {
    local part="$1" from="$2" to="$3"
    local out="$session/$part"
    local options=(-PsessionDir="$out" -Psession.first="$from" -Psession.last="$to")
    ((headless)) && options+=(-Psession.fake=true -Psession.rate="${RATE:-20}" -Psession.keys="${KEYS:-}")
    if [[ $part == baseline ]]; then
        # The product as it was where this branch left main: what is in git, not what is checked out.
        local product="$here/build/main-source"
        rm -rf "$product"
        mkdir -p "$product"
        git archive "$(git merge-base HEAD main)" core mod | tar -x -C "$product"
        options+=(-Pproduct="$product")
    fi
    mkdir -p "$out/server"
    # The Minecraft EULA (https://aka.ms/MinecraftEULA), as for this project's other development servers.
    echo "eula=true" > "$out/server/eula.txt"
    printf '%s\n' online-mode=false server-ip=127.0.0.1 "server-port=$port" 'level-type=minecraft\:flat' \
        gamemode=creative allow-flight=true view-distance=5 simulation-distance=10 spawn-protection=0 \
        generate-structures=false spawn-monsters=false max-tick-time=-1 > "$out/server/server.properties"
    echo "Building ($part)..."
    "$gradle" -p "$here" classes "${options[@]}" > "$out/build.log" 2>&1 \
        || { echo "The build failed: $out/build.log" >&2; exit 1; }
    echo "Starting the server..."
    # Started again when the session asks for it; Gradle reports the kill as a failure.
    (
        while true; do
            "$gradle" -p "$here" runServer "${options[@]}" < /dev/null >> "$out/server.log" 2>&1 || true
            [[ -f "$out/restart-requested" ]] || break
            rm "$out/restart-requested"
            echo "The server was killed as planned; starting it again..."
        done
    ) &
    local server=$!
    pids+=("$server")
    until grep -q 'Done (' "$out/server.log" 2>/dev/null; do
        kill -0 "$server" 2>/dev/null || { echo "The server did not start: $out/server.log" >&2; exit 1; }
        sleep 1
    done
    if ((!headless)); then
        prepare_client clientA
        prepare_client clientB
        echo "Starting the two clients..."
        for run in runClient runClient2; do
            "$gradle" -p "$here" "$run" -PautoJoin="127.0.0.1:$port" "${options[@]}" > "$out/$run.log" 2>&1 &
            pids+=($!)
            sleep 5
        done
        echo "It starts when both players are in, and ends by itself."
    fi
    wait "$server" || true
    ((headless)) || sleep 5
    stop_all
}

echo "Session: $session"
for part in "${parts[@]}"; do
    if [[ $part == candidate ]]; then
        run_part candidate "$first" "$last"
    else
        run_part baseline 9 10
    fi
done
python3 "$here/analyze.py" "$session"
