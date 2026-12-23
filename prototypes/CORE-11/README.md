# CORE-11 planning prototype

Throwaway probes behind the figures in the CORE-11 ExecPlan. Not product code, not a test suite, and
not part of the Gradle build. All readings are in units of `2^-53 × distance`; CORE-07's cap is 4096.

`run.sh` takes the `core` sources from the planning base commit, applies `core.patch` (the prototype
of the change) and `Exact.java`, compiles the probes and runs one. From the repository root:

    prototypes/CORE-11/run.sh Cases        # the three reference cases, before and after
    prototypes/CORE-11/run.sh Return       # ordinary far-anchored orbits
    prototypes/CORE-11/run.sh Fall         # any periapsis, instants at least R/2 out
    prototypes/CORE-11/run.sh Probe        # coasts by body, eccentricity and periapsis
    prototypes/CORE-11/run.sh Infall       # far anchors by periapsis and distance ratio
    prototypes/CORE-11/run.sh Switch       # dense scan where the restart begins
    prototypes/CORE-11/run.sh Rest         # bodies, hop switches, burns, relative positions
    prototypes/CORE-11/run.sh LongBurn     # burns of 6 h to 30 days
    prototypes/CORE-11/run.sh Boundaries   # every microsecond round burn starts and ends
    prototypes/CORE-11/run.sh Diff core/src/test/resources/reference/envelope.csv
    prototypes/CORE-11/run.sh Diff2        # how far results move about the Earth and Moon

`-Dratio=1e-3` restores the old restart trigger (default here 0.25). `Probe`, `Return`, `Rest` and
`LongBurn` take any argument (such as `off`) to drop the microsecond remainder.
