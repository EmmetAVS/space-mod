#!/usr/bin/env bash
# The REGION-01 test session: a fresh server, the delay proxy and two clients that join by themselves.
# Usage: prototypes/REGION-01/tools/session.sh [--step N] [--no-clients]
# The session runs by itself once both clients have joined and ends by itself; Ctrl-C stops it early.
set -euo pipefail

step=1
clients=1
while (($#)); do
    case "$1" in
        --step) step="$2"; shift 2 ;;
        --no-clients) clients=0; shift ;;
        *) echo "usage: $0 [--step N] [--no-clients]" >&2; exit 2 ;;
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
PROPERTIES
# The players' offline identities, as operators: they may use /region01 if something needs doing by hand.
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
# No first-run screens between the client and the server, and no pause when its window is not in front.
for client in clientA clientB; do
    mkdir -p "$prototype/run/$client"
    options="$prototype/run/$client/options.txt"
    touch "$options"
    for setting in onboardAccessibility:false skipMultiplayerWarning:true tutorialStep:none \
            pauseOnLostFocus:false joinedFirstServer:true; do
        key="${setting%%:*}"
        { grep -v "^$key:" "$options" || true; echo "$setting"; } > "$options.new"
        mv "$options.new" "$options"
    done
done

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

if ((clients)); then
    echo "Starting the two clients..."
    for run in runClient runClient2; do
        "$gradle" -p "$prototype" "$run" -PautoJoin -PsessionDir="$session" > "$session/$run.log" 2>&1 &
        pids+=($!)
        sleep 5
    done
    echo "The session starts by itself when both players are in, and ends by itself."
    wait "$server" || true
    # The clients close themselves before the server stops.
    sleep 10
else
    # Nothing will join: show that the server and the proxy come up, then stop.
    python3 - <<'PY'
import socket
with socket.create_connection(("127.0.0.1", 25567), timeout=2) as control:
    control.sendall(b"delay 0 0\n")
    print("proxy control:", control.recv(16).decode().strip())
socket.create_connection(("127.0.0.1", 25566), timeout=2).close()
print("server and proxy are up")
PY
    sleep 2
fi

echo "Recordings are in $session"
if ((clients)); then
    python3 "$prototype/tools/analyze.py" "$session" || echo "Analysis failed; the recordings are kept." >&2
fi
