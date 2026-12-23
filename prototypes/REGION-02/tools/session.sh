#!/usr/bin/env bash
# The REGION-02 test session: a fresh server, the delay proxy and two clients that join by themselves.
# Usage: prototypes/REGION-02/tools/session.sh [--step N] [--headless] [--baseline]
# The session runs by itself once both clients have joined and ends by itself; Ctrl-C stops it early.
# Two of its steps end the server on purpose; this script starts it again on the same world.
# --baseline: the same session with the region code that moves things switched off (a control for what a
#   player sees from a seat); the steps' expectations then do not hold.
# --headless: no windows and no proxy delay; the server plays both players, as a check of every step.
set -euo pipefail

step=1
headless=0
baseline=()
while (($#)); do
    case "$1" in
        --step) step="$2"; shift 2 ;;
        --headless) headless=1; shift ;;
        --baseline) baseline=(-Pbaseline); shift ;;
        *) echo "usage: $0 [--step N] [--headless] [--baseline]" >&2; exit 2 ;;
    esac
done

prototype="$(cd "$(dirname "$0")/.." && pwd)"
repo="$(cd "$prototype/../.." && pwd)"
gradle="${GRADLE:-$repo/gradlew}"
session="$prototype/run/session-$(date +%Y%m%d-%H%M%S)"
cd "$repo"

mkdir -p "$session/server"
# The Minecraft EULA (https://aka.ms/MinecraftEULA), as for this project's other development servers.
echo "eula=true" > "$session/server/eula.txt"
cat > "$session/server/server.properties" <<'PROPERTIES'
online-mode=false
server-port=25565
level-type=minecraft\:flat
gamemode=creative
allow-flight=true
view-distance=10
simulation-distance=10
spawn-protection=0
max-tick-time=-1
PROPERTIES
# The players' offline identities, as operators: they may use /region02 if something needs doing by hand.
python3 - "$session/server/ops.json" <<'PY'
import hashlib, json, sys, uuid

def offline(name):
    digest = bytearray(hashlib.md5(("OfflinePlayer:" + name).encode()).digest())
    digest[6] = digest[6] & 0x0F | 0x30
    digest[8] = digest[8] & 0x3F | 0x80
    return str(uuid.UUID(bytes=bytes(digest)))

with open(sys.argv[1], "w") as out:
    json.dump([{"uuid": offline(n), "name": n, "level": 4, "bypassesPlayerLimit": False}
               for n in ("PlayerA", "PlayerB")], out)
PY
# No first-run screens between the client and the server, no pause when its window is not in front, and
# turning on the arrow keys (the usual keys are on a number pad).
if ((!headless)); then
    for client in clientA clientB; do
        mkdir -p "$prototype/run/$client"
        options="$prototype/run/$client/options.txt"
        touch "$options"
        for setting in onboardAccessibility:false skipMultiplayerWarning:true tutorialStep:none \
                pauseOnLostFocus:false joinedFirstServer:true \
                key_key.spacemod.yaw_left:key.keyboard.left key_key.spacemod.yaw_right:key.keyboard.right \
                key_key.spacemod.pitch_up:key.keyboard.down key_key.spacemod.pitch_down:key.keyboard.up; do
            key="${setting%%:*}"
            { grep -v "^$key:" "$options" || true; echo "$setting"; } > "$options.new"
            mv "$options.new" "$options"
        done
    done
fi

echo "Session directory: $session"
echo "Building..."
"$gradle" -p "$prototype" classes processResources > "$session/build.log" 2>&1 \
    || { echo "The build failed: $session/build.log" >&2; exit 1; }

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

fake=()
if ((headless)); then
    fake=(-PfakePlayers)
else
    python3 "$prototype/tools/delayproxy.py" --log "$session/proxy.csv" > "$session/proxy.log" 2>&1 &
    proxy=$!
    pids+=("$proxy")
    sleep 1
    kill -0 "$proxy" 2>/dev/null || { echo "The delay proxy did not start (is port 25566 or 25567 in use?): $session/proxy.log" >&2; exit 1; }
fi

echo "Starting the server..."
# Started again each time the session asks for it; an abrupt stop makes Gradle report a failure.
(
    while true; do
        "$gradle" -p "$prototype" runServer -PsessionDir="$session" -PsessionStep="$step" ${fake[@]+"${fake[@]}"} ${baseline[@]+"${baseline[@]}"} \
            < /dev/null >> "$session/server-console.log" 2>&1 || true
        [[ -f "$session/restart-requested" ]] || break
        rm "$session/restart-requested"
        echo "The server ended as planned; starting it again..."
    done
) &
server=$!
pids+=("$server")
until grep -q 'Done (' "$session/server-console.log" 2>/dev/null; do
    if ! kill -0 "$server" 2>/dev/null; then
        echo "The server did not start: $session/server-console.log" >&2
        exit 1
    fi
    sleep 1
done

if ((!headless)); then
    echo "Starting the two clients..."
    for run in runClient runClient2; do
        "$gradle" -p "$prototype" "$run" -PautoJoin -PsessionDir="$session" > "$session/$run.log" 2>&1 &
        pids+=($!)
        sleep 5
    done
    echo "The session starts by itself when both players are in, and ends by itself (about an hour)."
fi
wait "$server" || true
# The clients close themselves before the server stops.
if ((!headless)); then
    sleep 10
fi

echo "Recordings are in $session"
python3 "$prototype/tools/analyze.py" "$session" || echo "Analysis failed; the recordings are kept." >&2
