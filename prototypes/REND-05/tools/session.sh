#!/usr/bin/env bash
# The REND-05 test session: a fresh server, the delay proxy and one client that joins by itself.
# Usage: prototypes/REND-05/tools/session.sh [--step N] [--headless]
# The session runs by itself once the game has joined and ends by itself; Ctrl-C stops it early.
# --step N: start at step N, after a session that was broken off.
# --headless: no window and no added delay; the server plays the viewer, as a check of every step.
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
gradle_flags=(${GRADLE_FLAGS:-})
session="$prototype/run/session-$(date +%Y%m%d-%H%M%S)"
cd "$repo"

mkdir -p "$session/server"
# The Minecraft EULA (https://aka.ms/MinecraftEULA), as for this project's other development servers.
echo "eula=true" > "$session/server/eula.txt"
cat > "$session/server/server.properties" <<'PROPERTIES'
online-mode=false
server-ip=127.0.0.1
server-port=25565
level-type=minecraft\:flat
gamemode=creative
allow-flight=true
view-distance=10
simulation-distance=10
spawn-protection=0
max-tick-time=-1
PROPERTIES
# The viewer's offline identity, as an operator: /rend05 is there if something needs doing by hand.
python3 -I - "$session/server/ops.json" <<'PY'
import hashlib, json, sys, uuid

digest = bytearray(hashlib.md5(b"OfflinePlayer:Viewer").digest())
digest[6] = digest[6] & 0x0F | 0x30
digest[8] = digest[8] & 0x3F | 0x80
with open(sys.argv[1], "w") as out:
    json.dump([{"uuid": str(uuid.UUID(bytes=bytes(digest))), "name": "Viewer", "level": 4,
                "bypassesPlayerLimit": False}], out)
PY
# No first-run screens between the client and the server, and no pause when its window is not in front.
# A fixed view: 70 degrees, no bobbing, and frames as fast as they come, so that their cost shows.
if ((!headless)); then
    mkdir -p "$prototype/run/client"
    options="$prototype/run/client/options.txt"
    touch "$options"
    for setting in onboardAccessibility:false skipMultiplayerWarning:true tutorialStep:none \
            pauseOnLostFocus:false joinedFirstServer:true fov:0.0 bobView:false enableVsync:false \
            maxFps:120 renderDistance:10; do
        key="${setting%%:*}"
        { grep -v "^$key:" "$options" || true; echo "$setting"; } > "$options.new"
        mv "$options.new" "$options"
    done
fi

echo "Session directory: $session"
echo "Building..."
"$gradle" ${gradle_flags[@]+"${gradle_flags[@]}"} -p "$prototype" classes processResources > "$session/build.log" 2>&1 \
    || { echo "The build failed: $session/build.log" >&2; exit 1; }

# The machine and the version the figures come from.
{
    echo "date: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
    echo "commit: $(git -C "$repo" rev-parse --short HEAD) $(git -C "$repo" status --porcelain | wc -l | tr -d ' ') uncommitted"
    echo "system: $(uname -sr) $(uname -m)"
    sysctl -n machdep.cpu.brand_string 2>/dev/null | sed 's/^/processor: /' || true
    sysctl -n hw.memsize 2>/dev/null | awk '{printf "memory: %.0f GB\n", $1 / 1073741824}' || true
} > "$session/machine.txt" 2>/dev/null || true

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
    python3 -I "$prototype/tools/delayproxy.py" --log "$session/proxy.csv" > "$session/proxy.log" 2>&1 &
    proxy=$!
    pids+=("$proxy")
    sleep 1
    kill -0 "$proxy" 2>/dev/null \
        || { echo "The delay proxy did not start (is port 25566 or 25567 in use?): $session/proxy.log" >&2; exit 1; }
fi

echo "Starting the server..."
"$gradle" ${gradle_flags[@]+"${gradle_flags[@]}"} -p "$prototype" runServer -PsessionDir="$session" \
    -PsessionStep="$step" ${fake[@]+"${fake[@]}"} < /dev/null > "$session/server-console.log" 2>&1 &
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
    echo "Starting the game..."
    "$gradle" ${gradle_flags[@]+"${gradle_flags[@]}"} -p "$prototype" runClient -PautoJoin -PsessionDir="$session" \
        > "$session/client.log" 2>&1 &
    client=$!
    pids+=("$client")
    echo "The session starts by itself when the game has joined, and ends by itself (about 25 minutes)."
    # If the game is closed or fails, say so rather than wait for a session that cannot go on.
    while kill -0 "$server" 2>/dev/null && kill -0 "$client" 2>/dev/null; do
        sleep 2
    done
    # At the session's end the game closes first and the server a few seconds after it.
    for _ in $(seq 60); do
        kill -0 "$server" 2>/dev/null || break
        sleep 1
    done
    if kill -0 "$server" 2>/dev/null; then
        echo "The game has closed before the session ended: $session/client.log" >&2
        echo "To go on, run this script again with --step and the number of the step you were on." >&2
        kill -TERM -- "-$server" 2>/dev/null || true
    fi
fi
wait "$server" || true
# The game closes itself before the server stops.
if ((!headless)); then
    sleep 5
fi

echo "Recordings are in $session"
python3 -I "$prototype/tools/analyze.py" "$session" || echo "Analysis failed; the recordings are kept." >&2
