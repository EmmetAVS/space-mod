#!/bin/zsh
# Planning spike: starts dedicated servers that end abruptly, then reads what the next start finds.
# Needs `./gradlew -p prototypes/ASSY-01 writeServerLaunch` first. The three cases run side by side.
cd "$(dirname "$0")" || exit 1
server() { # directory, mode
  (cd "$1" && python3 -I - "$2" "$OLDPWD/build/server-launch.json" <<'PY'
import json, subprocess, sys, tempfile
mode, launch = sys.argv[1], json.load(open(sys.argv[2]))
tmp = tempfile.gettempdir()
command = [launch["java"], "-Xmx1G", f"-Djava.io.tmpdir={tmp}", f"-Djna.tmpdir={tmp}", f"-Dassy01.spike={mode}"] + launch["jvm"]
command += ["-cp", launch["classpath"], launch["main"]] + launch["args"]
with open(mode + ".out", "w") as out:
    print(mode, "exit", subprocess.run(command, stdout=out, stderr=subprocess.STDOUT, timeout=170).returncode)
PY
  )
}
port=25810
for mode in stored unstored straddle; do
  dir=build/spike/$mode; rm -rf $dir; mkdir -p $dir
  echo eula=true > $dir/eula.txt
  print -l online-mode=false server-ip=127.0.0.1 server-port=$((port++)) 'level-type=minecraft\:flat' \
    generate-structures=false difficulty=peaceful max-tick-time=-1 view-distance=4 > $dir/server.properties
  { server $dir $mode; server $dir verify; echo "$mode:"; grep -h 'ASSY01' $dir/verify.out; } > $dir.txt 2>&1 &
done
wait
cat build/spike/*.txt
