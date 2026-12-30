#!/usr/bin/env bash
# The WORLD-01 test session: a server, the delay proxy and two clients that join by themselves.
# Usage: prototypes/WORLD-01/tools/session.sh [--step N] [--headless]
# It runs by itself once both clients have joined, and ends by itself; Ctrl-C stops it early.
# --step N: goes on from step N.
# --headless: no windows; every step with simulated players on several servers, as a check.
# After REND-05's and REGION-02's.
set -euo pipefail

step=1
headless=0
while (($#)); do
    case "$1" in
        --step) step="$2"; shift 2 ;;
        --headless) headless=1; shift ;;
        *) echo "usage: $0 [--step N] [--headless]" >&2; exit 2 ;;
    esac
done

prototype="$(cd "$(dirname "$0")/.." && pwd)"
repo="$(cd "$prototype/../.." && pwd)"
gradle="${GRADLE:-$repo/gradlew}"
session="$prototype/run/session-$(date +%Y%m%d-%H%M%S)"
cd "$repo"
mkdir -p "$session/server"

echo "Building..."
"$gradle" -p "$prototype" classes processResources writeServerLaunch > "$session/build.log" 2>&1 \
    || { echo "The build failed: $session/build.log" >&2; exit 1; }

if ((headless)); then
    exec python3 "$prototype/tools/headless.py" run
fi

# On battery the computer is slower and may sleep: a session like that would have to be repeated.
if command -v pmset > /dev/null; then
    pmset -g batt | grep -q "'AC Power'" || { echo "Connect the computer to mains power first." >&2; exit 1; }
    caffeinate -di -w $$ &
fi

python3 "$prototype/tools/headless.py" world "$session/server/world"
# The Minecraft EULA (https://aka.ms/MinecraftEULA), as for this project's other development servers.
echo "eula=true" > "$session/server/eula.txt"
cat > "$session/server/server.properties" <<'PROPERTIES'
online-mode=false
server-port=25565
level-seed=1
gamemode=creative
allow-flight=true
view-distance=10
simulation-distance=10
spawn-protection=0
max-tick-time=-1
PROPERTIES
# No first-run screens between the client and the server, no pause when its window is not in front, and the same
# render distance and frame rate for every session.
for client in clientA clientB; do
    mkdir -p "$prototype/run/$client"
    options="$prototype/run/$client/options.txt"
    touch "$options"
    for setting in onboardAccessibility:false skipMultiplayerWarning:true tutorialStep:none \
            pauseOnLostFocus:false joinedFirstServer:true renderDistance:10 simulationDistance:10 \
            maxFps:120 enableVsync:false; do
        key="${setting%%:*}"
        { grep -v "^$key:" "$options" || true; echo "$setting"; } > "$options.new"
        mv "$options.new" "$options"
    done
done

echo "Session directory: $session"
pids=()
# Each program gets its own process group, so that stopping it stops what Gradle started too.
set -m
cleanup() {
    trap - EXIT INT TERM
    for pid in ${pids[@]+"${pids[@]}"}; do
        kill -TERM -- "-$pid" 2>/dev/null || true
    done
}
trap cleanup EXIT INT TERM

python3 "$prototype/tools/delayproxy.py" --log "$session/proxy.csv" > "$session/proxy.log" 2>&1 &
proxy=$!
pids+=("$proxy")
sleep 1
kill -0 "$proxy" 2>/dev/null || { echo "The delay proxy did not start (is port 25566 or 25567 in use?): $session/proxy.log" >&2; exit 1; }

echo "Starting the server..."
"$gradle" -p "$prototype" runServer -PsessionDir="$session" -PsessionStep="$step" \
    < /dev/null > "$session/server-console.log" 2>&1 &
server=$!
pids+=("$server")
until grep -q 'Done (' "$session/server-console.log" 2>/dev/null; do
    if ! kill -0 "$server" 2>/dev/null; then
        echo "The server did not start: $session/server-console.log" >&2
        exit 1
    fi
    sleep 1
done

echo "Starting the two clients..."
for run in runClient runClient2; do
    "$gradle" -p "$prototype" "$run" -PautoJoin -PsessionDir="$session" > "$session/$run.log" 2>&1 &
    pids+=($!)
    sleep 5
done
echo "The session starts by itself when both players are in, and ends by itself (about half an hour)."
wait "$server" || true
# The clients close themselves before the server stops.
sleep 10

echo "Recordings are in $session"
python3 "$prototype/tools/analyze.py" "$session" || echo "Analysis failed; the recordings are kept." >&2
