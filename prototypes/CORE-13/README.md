# CORE-13 planning prototype

Evidence for the CORE-13 task spec and ExecPlan. Nothing here is product code or part of the Gradle build.

`core.patch` is the whole change, as a patch against `core/src/main/java/spacemod/orbit/`. `run.sh` applies it to a temporary copy and runs a probe against that copy. With `OLD=1` it runs the engine in `core/src` unchanged. Thresholds named in `run.sh` can be set with `-DNAME=value`.

Build once with `./gradlew :core:testClasses`, then from the repository root:

    prototypes/CORE-13/run.sh [-DNAME=value ...] spacemod.orbit.<probe> [arguments]

| Probe | What it shows | Time |
| --- | --- | --- |
| `Sweep` | Share of random spans over the accuracy limit, by population | 30 s at the default count |
| `Climb` | Worst error a targeted search can reach. Finds peaks that `Sweep` misses | 15 s at the default size |
| `Fractions <file>` | Near-radial rule against the 80-digit answers of `near_one.py` | seconds; `OLD=1` stops after 50 s |
| `Bits` | Hashes of results about the Sun, Earth and Moon; compare with `OLD=1` | 10 s |
| `Diff` | Which results change, where, and by how much | 5 s |
| `Guard`, `Cases <files>` | Effect of each degraded threshold; choice of the guard cases | 15 s |
| `Fixtures` | Committed fixtures and a rough cost | 5 s |
| `Score <file>` | Error divided by limit for each row of a file | seconds |

`guard_cases.csv` holds the chosen guard cases: the threshold each one guards, the inputs, and the loss with the shipped and the degraded threshold.

`Ref.java` is the reference: 31-digit arithmetic with the same universal-variable equation as the engine, but its own code. It agreed with the project's 80-digit classical-anomaly reference (`tools/reference/generate_reference.py`) within 1e-14 on 204 ratios, and on all the cases quoted in the task spec. Position and velocity errors are divided by CORE-01's limits, including the allowance of 8 kappa.
