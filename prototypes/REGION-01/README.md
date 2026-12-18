# REGION-01 prototype: two craft sharing one moving region

Evidence for roadmap node REGION-01 ([spec](../../docs/tasks/REGION-01-initial-similar-orbit-system.md),
[plan](../../docs/exec-plans/active/REGION-01-initial-similar-orbit-system.md)). Not product code.
The root build does not include it.

## Build

From the repository root, with a Java 21 JDK:

    ./gradlew -p prototypes/REGION-01 build
    ./gradlew -p prototypes/REGION-01 runGameTestServer          # product tests and this prototype's
    ./gradlew -p prototypes/REGION-01 runGameTestServer -Ptall   # with a 4064-block space dimension
    ./gradlew -p prototypes/REGION-01 precisionStudy excursionTable   # tables in results/
    python3 -m unittest discover -s prototypes/REGION-01/tools

The jar is the product mod (`core/` and `mod/` compiled from their own directories) plus the package
`region01`.

## Replaced product files

| File | Why |
| --- | --- |
| `spacemod/craft/CraftEntity.java` | Two additions, marked `REGION-01`: a hook that lets a region set a member's position inside the craft's own tick (so riders are placed right after it), and a client method that shifts a craft's drawn state for the coordinated jump. |

## Test session and analysis

[TEST-SESSION.md](TEST-SESSION.md) is the requester's session. `tools/session.sh` starts it;
`tools/analyze.py <session directory>` turns its recordings into `analysis.md`.
`tools/delayproxy.py` is VEH-01's, with a control port added.

## By hand

On a server with the prototype (operator):

    /region01 create <region>                       an empty region anchored where you are
    /region01 scenario <name> <region> <craftA> <craftB>   pair, drift, cross, tilted, kick or far
    /region01 kick <craft> <vx> <vy> <vz>           m/s along the world's axes
    /region01 recentre <region> jump|coordinated|drift [..]   or shift <dx> <dy> <dz> [coordinated]
    /region01 auto <region> off|jump|drift|coordinated [horizontal vertical]
    /region01 origin <region> coasting | follow <craft>
    /region01 log start <label> | stop
    /region01 session start [step] | pause | repeat | skip | mark | stop
    /region01rec start <label> | stop               (client) records what is drawn
