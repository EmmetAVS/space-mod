#!/bin/bash
# PERSIST-01 development check against a real dedicated server, driven through its console.
# Usage, from the worktree root:
#   tools/persist/restart-check.sh restart    restart, kill and damaged-file checks (new world)
#   tools/persist/restart-check.sh old-make   make a world (run this with an earlier build checked out)
#   tools/persist/restart-check.sh old-open   open that world with the current build
#   tools/persist/restart-check.sh far        CORE-14: 100 craft with the clock moved to its limit
# It uses the worlds persist-check, persist-old and persist-far under mod/run/ and deletes only those.
# The server's port must be free. Needs JAVA_HOME; extra Gradle arguments go in GRADLE_ARGS, and
# GRADLE names another Gradle than the wrapper. `far` needs python3.
set -u
cd "${ROOT:-$(dirname "$0")/../..}" || exit 1
WORK=$(mktemp -d "${TMPDIR:-/tmp}/persist.XXXXXX") || exit 1
LOG=$WORK/server.log
STATE=mod/run/persist-old.state
FAILED=0

say() { echo "== $*"; }
fail() { echo "FAIL: $*"; FAILED=1; }

world() {
    mkdir -p mod/run
    echo "eula=true" > mod/run/eula.txt
    touch mod/run/server.properties
    grep -v '^level-name=' mod/run/server.properties > "$WORK/props"
    { cat "$WORK/props"; echo "level-name=$1"; } > mod/run/server.properties
}

# The server's own Java command, so that $! is the server and can be killed outright.
prepare() {
    world persist-smoke
    ${GRADLE:-./gradlew} ${GRADLE_ARGS:-} --info :mod:runServer -PsmokeStop > "$WORK/info.log" 2>&1 || return 1
    SERVER=$(grep -m1 'Command: .*net\.neoforged\.devlaunch\.Main' "$WORK/info.log" | sed 's/.*Command: //')
    # Writes the run's arguments again, without the smoke run's stop.
    ${GRADLE:-./gradlew} ${GRADLE_ARGS:-} :mod:prepareServerRun > /dev/null 2>&1 && [ -n "$SERVER" ]
}

# Starts the server; returns 1 if it exits without becoming ready.
start() {
    rm -f "$WORK/in" "$LOG"
    mkfifo "$WORK/in"
    (cd mod/run && exec $SERVER) < "$WORK/in" > "$LOG" 2>&1 &
    PID=$!
    exec 3> "$WORK/in"
    for _ in $(seq 600); do
        grep -q 'Done (' "$LOG" && return 0
        kill -0 "$PID" 2>/dev/null || return 1
        sleep 0.5
    done
    return 1
}

send() { echo "$1" >&3; sleep "${2:-1}"; }
stop() { send stop 0; exec 3>&-; wait "$PID"; }

kill_server() {
    kill -9 "$PID" || fail "could not kill the server"
    exec 3>&-
    wait "$PID" 2>/dev/null
}

# The record of craft $1 as name=value lines.
record() {
    local from
    from=$(wc -l < "$LOG")
    send "spacemod craft record $1" 1.5
    tail -n +"$((from + 1))" "$LOG" | sed 's/^\[[^]]*\] \[[^]]*\] \[[^]]*\]: //' | grep -E '^[a-z_0-9]+='
}

value() { grep "^$2=" "$1" | cut -d= -f2-; }

same() { # file file label names...
    local a=$1 b=$2 label=$3 name
    shift 3
    for name in "$@"; do
        [ "$(value "$a" "$name")" = "$(value "$b" "$name")" ] \
            || fail "$label: $name was '$(value "$a" "$name")', now '$(value "$b" "$name")'"
    done
    # Attitude within 1e-12, as the spec has it; everything else exactly.
    if grep -q '^rotation=' "$a"; then
        echo "$(value "$a" rotation) $(value "$b" rotation)" | awk '{ for (i = 1; i <= 4; i++) {
            d = $i - $(i + 4); if (d > 1e-12 || d < -1e-12) exit 1 } }' || fail "$label: rotation changed"
    fi
    [ "$(value "$b" time)" -ge "$(value "$a" time)" ] || fail "$label: the clock went back"
}

spawn() { # position
    local from
    from=$(wc -l < "$LOG")
    send "execute in spacemod:space run spacemod craft spawn $1" 3
    tail -n +"$((from + 1))" "$LOG" | grep -o 'Spawned craft [0-9a-f]*' | awk '{print $3}'
}

KEPT="id position fuel_kg infinite_fuel trajectory body anchor_time anchor_state accuracy_lost"

restart_check() {
    rm -rf mod/run/persist-check
    world persist-check
    local data=mod/run/persist-check/data
    start || { fail "no start"; return; }
    send "execute in spacemod:space run forceload add 0 0"
    send "execute in spacemod:space run forceload add 4000 4000" 3
    A=$(spawn "8 100 8 33")
    send "spacemod craft orbit $A earth circular 400"
    B=$(spawn "4008 100 4008")
    send "spacemod craft orbit $B moon circular 100"
    send "execute in spacemod:space run forceload remove 4000 4000" 8
    # CTRL-02's commands on an unloaded craft.
    send "spacemod craft set $B fuel 0"
    send "spacemod craft set $B infinite-fuel on"
    C=$(spawn "20 100 20")
    send "tick freeze"
    send "save-all flush" 2
    for id in $A $B $C; do record "$id" > "$WORK/$id.before"; done
    send "spacemod craft list"
    grep -E "$A|$B|$C" "$LOG" | tail -3
    [ "$(value "$WORK/$B.before" loaded)" = false ] || fail "craft B is still loaded"
    # REGION-04: in orbit with no player near, a craft is nowhere in Minecraft.
    for id in $A $B; do
        [ "$(value "$WORK/$id.before" position) $(value "$WORK/$id.before" region)" = "none none" ] \
            || fail "orbiting craft $id has a position or a region"
    done
    [ "$(value "$WORK/$C.before" position)" != none ] || fail "parked craft C has no position"
    [ "$(value "$WORK/$B.before" infinite_fuel) $(value "$WORK/$B.before" fuel_kg)" = "true 200.0" ] \
        || fail "craft B was not set while unloaded"
    stop

    say "restart"
    start || { fail "no start after a stop"; return; }
    for id in $A $B $C; do
        record "$id" > "$WORK/$id.after"
        same "$WORK/$id.before" "$WORK/$id.after" "restart of $id" $KEPT
    done
    [ "$(value "$WORK/$B.after" state)" != "" ] || fail "no state"

    say "kill"
    send "tick freeze"
    send "save-all flush" 2
    for id in $A $B $C; do record "$id" > "$WORK/$id.before"; done
    kill_server
    start || { fail "no start after a kill"; return; }
    for id in $A $B $C; do
        record "$id" > "$WORK/$id.after"
        same "$WORK/$id.before" "$WORK/$id.after" "kill, $id" $KEPT
    done
    stop

    say "damaged universe file, good previous copy"
    echo junk > $data/spacemod_universe.dat
    start || fail "did not fall back to the previous copy"
    grep -E 'is not valid' "$LOG" | head -1 || fail "no warning"
    ls $data | grep -q '^spacemod_universe.dat_corrupted_' || fail "damaged bytes not kept"
    record "$A" > "$WORK/$A.after"
    [ "$(value "$WORK/$A.after" id)" != "" ] || fail "craft lost in the fallback"
    stop

    say "both damaged"
    echo junk > $data/spacemod_universe.dat
    echo other > $data/spacemod_universe.dat_old
    shasum $data/spacemod_universe.dat $data/spacemod_universe.dat_old > "$WORK/sums"
    if start; then
        fail "started with no usable file"
        stop
    else
        exec 3>&-
        wait "$PID" 2>/dev/null
    fi
    grep -E 'Not starting' "$LOG" | head -1 || fail "no error naming the files"
    shasum -c "$WORK/sums" || fail "a damaged file changed"
}

old_make() {
    rm -rf mod/run/persist-old
    world persist-old
    start || { fail "no start"; return; }
    send "execute in spacemod:space run forceload add 0 0" 3
    A=$(spawn "8 100 8 33")
    send "spacemod craft orbit $A earth circular 400"
    send "spacemod craft set $A infinite-fuel on"
    # This build saves them in the chunk.
    send "execute in spacemod:space run summon minecraft:item 3 100 3 {Item:{id:\"minecraft:diamond\",count:5},Age:-32768s}"
    send "execute in spacemod:space run summon minecraft:cow 5 100 5 {NoAI:1b,Passengers:[{id:\"minecraft:chicken\",NoAI:1b}]}"
    send "spacemod clock"
    CLOCK=$(grep -o 'Universe time: [0-9]*' "$LOG" | tail -1 | awk '{print $3}')
    stop
    echo "$A $CLOCK" > $STATE
    say "made craft $A at clock $CLOCK"
}

# Each thing of the old world exactly once, the chunk being kept loaded by the old world's forceload.
things() {
    local from type
    for type in item cow chicken; do
        from=$(wc -l < "$LOG")
        send "execute in spacemod:space positioned 0 100 0 if entity @e[type=$type,distance=..50]"
        tail -n +"$((from + 1))" "$LOG" | grep -q 'Test passed. Count: 1$\|Test passed, count: 1$' \
            || fail "$1: not one $type: $(tail -n 1 "$LOG")"
    done
}

old_open() {
    world persist-old
    read -r A CLOCK < $STATE
    local data=mod/run/persist-old/data
    start || { fail "no start"; return; }
    sleep 3
    record "$A" > "$WORK/a"
    cat "$WORK/a"
    [ "$(value "$WORK/a" id | cut -c1-8)" = "$A" ] || fail "the craft was not adopted"
    [ "$(value "$WORK/a" time)" -ge "$CLOCK" ] || fail "the clock restarted"
    [ "$(value "$WORK/a" infinite_fuel)" = true ] || fail "infinite fuel was not carried over"
    # Only a world from before PERSIST-01 has one.
    [ ! -f $data/spacemod_clock.dat ] || fail "old clock not renamed"
    things "opened"
    say "kill just after adoption"
    kill_server
    start || { fail "no start after a kill"; return; }
    sleep 3
    send "spacemod craft list"
    [ "$(grep 'in spacemod:space' "$LOG" | grep -c "$A")" = 1 ] || fail "not exactly one craft $A"
    things "killed and opened"
    stop
    say "stopped and opened again"
    start || { fail "no start after a stop"; return; }
    sleep 3
    things "stopped and opened"
    stop
}

# Sets every value of the long named $2 in the compressed NBT file $1.
set_long() {
    python3 - "$1" "$2" "$3" <<'PY'
import gzip, re, struct, sys
path, name, value = sys.argv[1], sys.argv[2].encode(), int(sys.argv[3])
head = b"\x04" + struct.pack(">H", len(name)) + name
data, count = re.subn(re.escape(head) + b".{8}", lambda m: head + struct.pack(">q", value),
                      gzip.open(path).read(), flags=re.S)
gzip.open(path, "wb").write(data)
print(f"set {count} x {name.decode()} to {value}")
PY
}

far_check() {
    rm -rf mod/run/persist-far
    world persist-far
    local file=mod/run/persist-far/data/spacemod_universe.dat limit=4611686018427387904 x z id
    start || { fail "no start"; return; }
    send "execute in spacemod:space run forceload add 0 0 127 127" 3
    for x in 0 1 2 3 4 5 6 7 8 9; do
        for z in 0 1 2 3 4 5 6 7 8 9; do
            send "execute in spacemod:space run spacemod craft spawn $((4 + 12 * x)) 100 $((4 + 12 * z))" 0.05
        done
    done
    sleep 2
    CRAFT=$(grep -o 'Spawned craft [0-9a-f]*' "$LOG" | awk '{print $3}')
    [ "$(echo "$CRAFT" | wc -l | tr -d ' ')" = 100 ] || fail "not 100 craft"
    for id in $CRAFT; do send "spacemod craft orbit $id earth circular 400" 0.05; done
    sleep 1
    A=$(echo "$CRAFT" | head -1)
    record "$A" > "$WORK/placed"
    stop

    # 30 s before the limit, so that the clock reaches it while the server runs.
    set_long "$file" Clock $((limit - 30000000))
    set_long "$file" Time 0
    for run in first second; do
        say "$run start near the clock limit"
        start || { fail "no start near the clock limit"; return; }
        grep -o 'Done ([^)]*)' "$LOG"
        record "$A" > "$WORK/far"
        grep -E '^(time|anchor_time|anchor_state|state|state_guaranteed|accuracy_lost)=' "$WORK/far"
        same "$WORK/placed" "$WORK/far" "$run start" id trajectory body anchor_state accuracy_lost
        [ "$(value "$WORK/far" anchor_time) $(value "$WORK/far" state_guaranteed)" = "0 true" ] \
            || fail "$run start: anchor moved or accuracy not guaranteed"
        [ $run = first ] && sleep 32
        send "tick query" 1
        grep -A3 'Target tick rate' "$LOG" | tail -4
        send "spacemod clock"
        grep -o 'Universe time: .*' "$LOG" | tail -1
        grep -q "Universe time: $limit" "$LOG" || fail "the clock did not stop at its limit"
        stop
    done
}

case "${1:-}" in
    restart | old-make | old-open | far)
        mkdir -p mod/run
        # Put the developer's server settings back afterwards.
        if [ -f mod/run/server.properties ]; then
            cp mod/run/server.properties "$WORK/server.properties.orig"
            trap 'cp "$WORK/server.properties.orig" mod/run/server.properties' EXIT
        else
            trap 'rm -f mod/run/server.properties' EXIT
        fi
        prepare || { echo "could not build the server: $WORK/info.log"; exit 1; } ;;
esac
case "${1:-}" in
    restart) restart_check ;;
    old-make) old_make ;;
    old-open) old_open ;;
    far) far_check ;;
    *) sed -n 2,11p "$0"; exit 2 ;;
esac
[ $FAILED = 0 ] && say "passed" || say "FAILED (server log: $LOG)"
exit $FAILED
