# PLAT-06: Engineering audit, second part (2026-12-23)

This report covers what [DR-003](DR-003-engineering-audit.md) listed as not reviewed and agents may read: the thirteen mod nodes that shipped code (their specs against their code), the internal thresholds of `KeplerPropagator`, and CORE-01's verification reports R001 to R004. It changes no code, spec or roadmap row.

Line references are to commit `8069775`. `main` has since moved to `6e6a024` (CTRL-02 integrated, CORE-12 added); each finding was checked against that and still holds. By `e3b351f` the roadmap and specs had taken up findings 1 to 5, 7 and 8 (PERSIST-01's CR-1, CORE-13, SPACE-02, REND-08; SPACE-02 covers 7 in place of the DEPLOY-01 criterion proposed below); `core` and `mod` there are the same as at `6e6a024`, so those defects remain until implemented. "Confirmed" means shown by a probe or by code that allows no other reading. "Read" means taken from a document or from code that was not run. Probes are listed under [Reproducing](#reproducing).

**Actions.** *Fix now*: before the named work is accepted or built on. *Schedule*: give it to a named later node. *Leave*: no change unless the stated condition arises. "New core node" is a proposed small `impl` node on CORE-01's propagator; it would hold findings 2, 4 and 5 and needs the requester's change requests.

## Findings

| # | Finding | Action |
| --- | --- | --- |
| 1 | PERSIST-01's candidate would lose CTRL-02's infinite-fuel flag | Fix now, PERSIST-01 before acceptance |
| 2 | The near-radial rule reports success for spans it must refuse, when the minimum-distance fraction is close to 1 | Schedule, new core node |
| 3 | A saved orbit with an extreme time throws or stalls the server | Schedule, PERSIST-01 |
| 4 | Accuracy targets are exceeded in one corner of the supported range | Schedule, new core node |
| 5 | Three solver numbers have little room, and no accuracy test notices a change | Leave until the new core node adds fixtures |
| 6 | CORE-01's speed baseline does not reproduce | Requester: measure again |
| 7 | Only players are weightless in space | Schedule, DEPLOY-01 |
| 8 | The tested engine-effect mapping is not the one that is drawn | Schedule, REND-08 |
| 9 | Instrument tolerances are stated without a range | Leave |

**1. Infinite fuel and the universe file (read).** CTRL-02 R4 requires that a reload restores the infinite-fuel flag. PERSIST-01 moves craft state into its own file, whose approved key list (R9) has no such flag, and its candidate C1 (`fc50be0`) was made before CTRL-02 was integrated. C1's message says so itself: "its infinite-fuel flag must move into the record or it is lost when a craft unloads". It is here so that the sentence is not missed at acceptance. PERSIST-01's branch was not otherwise audited. *Better:* a change request adding the key to R2, R4 and R9, then candidate C2 on current `main` with a test that unloads a craft with infinite fuel on. *Now:* one key and one test. *Later:* saves made meanwhile have lost the flag, and a required key added after a release needs a new format number.

**2. Success where the near-radial rule requires failure (confirmed).** CORE-01's contract says a span that passes inside `f × |r₀|` "must fail with this reason, never with a numerical reason, and never succeed", for any configured `f` in `[1e-6, 1)`. `NearRadialClassifier.java:451` refuses to bracket an anomaly once `αΔ² ≥ 9.8`, a little below π² = 9.8696. When the distance `f × |r₀|` lies within about `a·e·6·10⁻⁵` of apoapsis, the root is in that gap. All seven precisions, up to 3200 digits, then refuse, the result is `OUTSIDE_UNDECIDED` (line 86), and that is treated as outside. From apoapsis with `e = 0.5` and `f = 1 − 10⁻⁵`, a span that reaches `0.333 |r₀|` returns `Success`, reports a minimum distance of `0.99999 |r₀|`, and takes about 12 s. With `e = 0.01` the same happens from about `1 − f = 6·10⁻⁷`. Raising the bound to π² alone gave the right answer in all 28 probe calls, in under 10 ms. The game uses only the default `f = 10⁻⁶`, where this cannot happen; the public `SolverSettings` and the command line's `--min-distance-fraction` reach it. *Better:* let the bracket reach half a period, with a test at `f` near 1. *Now:* a few lines, a test, and a change request: CORE-11 R4 requires bit-identical results for spans ending at `0.3 |r₀|` or more, and these results must change. *Later:* the same, but a node that sets a large fraction would first meet a wrong `Success` and a 12-second tick.

**3. Extreme saved times (confirmed by probe; the entity's tick read, not run).** `HopCoast.java:26` calls `Math.subtractExact(t, anchor.t())`. An anchor time of `Long.MIN_VALUE` throws `ArithmeticException`, which neither `CoastingOrbit`, `CraftEntity.tick` (line 366) nor the client's sky catches; FLY-01 R2 says the server keeps running when core cannot produce a state. A time of `−9·10¹⁸` does not throw but takes more than a second of 30-day hops on every evaluation. Only a damaged or edited save holds such a value. PERSIST-01 R9 counts any `long` as a valid `Time`, and its C1 reads it without a range check (read). *Better:* treat a trajectory time outside `0 … Clock` as damaged data, which R8 already knows how to handle. Catching the exception alone would leave the stall. *Now:* one check in the reader, with a change request to R9; cheapest if finding 1 already causes a C2. *Later:* the same check, but worlds may by then depend on whatever a bad file does.

**4. Over the limit inside the supported range (confirmed).** The contract requires the accuracy targets for `μ` to 2·10²⁰, `|r₀|` from 10 m, eccentricity to 10 and 30 days, "includ[ing] near-radial spans that stay outside the minimum distance". About very heavy bodies, starting 10 m to 1 km out, some near-radial hyperbolas with eccentricity just over 1 miss the accuracy targets while reporting `accuracyGuaranteed` and passing every success check. In 30,000 random near-radial spans with `μ ≥ 10¹⁸` and `|r₀| ≤ 1 km`, 17 were over, the worst at 1.70 times the limit (34 m where 20 m is allowed, at 1.4·10¹⁵ m from the body; the same at 80 and 160 digits). Single cases were also seen down to `μ = 4.8·10¹⁵`. The cases seen move at between 7·10⁷ m/s (a quarter of the speed of light) and 5·10⁹ m/s, and no body in the catalog has a surface that near its centre: only a craft inside a body, moving that fast, could be there. *Better:* by change request, allow up to twice the target in this corner (very large `μ` with very small `|r₀|`), with the factor and boundary confirmed by the node that does it, instead of buying precision for impossible states. Withdrawing the guarantee there would cost more: 162 committed accuracy cases have `μ > 10¹⁵` and `|r₀| < 1 km` and meet the targets, and they would lose it. A speed limit at that of light would not do either, since some of the failing cases are slower. A lower restart trigger (16 instead of 64) is not a cure: on the same 30,000 spans, 8 were still over, the worst still 1.70. *Now:* a change request and the limit in the tests that compute it. *Later:* an independent suite that samples this corner fails a candidate that changed nothing there.

**5. Thresholds with little room (confirmed).** The anomaly-form switch (4), the restart trigger (64) and the refinement stop (2 ulp) were set from samples ([appendix A](#appendix-a-the-propagators-thresholds)). Near the corner of finding 4 and among near-radial hyperbolas, doubling the first puts results over the limit (2.0 times) and doubling the second brings them to 0.99 of it and the third to 1.1, while every committed fixture still passes. `DeterminismTest` notices any change bit for bit, but a deliberate change records a new fingerprint, as CORE-11 did, and then only accuracy tests judge it. *Better:* commit those inputs as reference fixtures when the propagator is next opened, and make `restartCancellation` final: it is a writable static "for tuning probes" in a class documented as immutable, and nothing writes it. *Now:* a few fixture rows. *Later:* a re-tuning could lose accuracy unseen.

**6. Speed baseline (read).** The baseline is 345.9 ns and the regression limit 518.8 ns (`docs/orbit-engine.md`). CORE-11's plan records about 470 ns "both" before and after its change, "leaving little room". Since the measured commit (`a4b01cd`) the only change to the propagator's source is CORE-11's, which its own comparison puts at 0.6 %; `PLAT-02` and `PLAT-03` changed how `core` is built. An agent cannot tell whether the machine was idle. *Better:* on an idle machine, run P9 (`-f 5 -wi 5 -i 10 -prof gc`, two runs) on `a4b01cd` and on `main` the same day. If the old commit still reads about 346 ns, something since is slower and should be found; if both read about 470 ns, the environment changed and the requester should record a new baseline. *Now:* half an hour of machine time. *Later:* the limit trips on a node that did nothing, or hides one that did.

**7. Weightlessness (read).** `SpaceEnvironment.java:27` changes gravity for `ServerPlayer` only, which is what SPACE-01 R7 asks. Dropped items (including a dead player's), falling blocks and mobs keep their gravity and fall out of the dimension. Nothing is wrong today with an empty dimension. DEPLOY-01 and ASSY nodes build machines and inventories there. *Proposed criterion for DEPLOY-01:* "The report states what is weightless in a deployed region (dropped items, falling blocks, other entities) and what happens to items dropped outside one." *Now:* one sentence in a row. *Later:* lost inventories found by playing.

**8. Engine-effect placement (confirmed).** REND-07 R8 asks for tests of the pose transformation. `CraftEffects.transform(EffectEmitter, CraftPose)` (`CraftEffects.java:97`) is called only by `CraftEffectsTest`; the renderer builds its own matrix (`CraftDrawing.java:113`). The two agree today, so nothing is drawn wrong, but a change to the drawn one passes every test. *Proposed criterion for REND-08,* which moves the effects to the craft's real engines: "the tested emitter placement is the code the renderer draws with". *Now:* none. *Later:* effects could drift from the craft unnoticed.

**9. Tolerances without a range (confirmed).** UI-02 R2 asks for apoapsis within 1 m and period within 0.01 s for any orbit. FLY-01 allows an apoapsis up to 10¹² m (`coast/Placement.java:15`), where neighbouring `double` speeds differ by 299 m of apoapsis and 50 s of period (0.03 m and 0.0005 s at 10¹⁰ m). The panel shows the core's value, so nothing on screen is wrong; no test can hold the number out there. Before CTRL-02 such orbits needed an operator's placement; with infinite fuel they can also be flown to. *Leave.* A later spec that copies these numbers (UI-03, ORB-01) should state the orbits they apply to.

## Checked and found sound

- **One burn per tick.** 599 committed ticks against one 29.95 s burn differ by under 10⁻⁸ m and 2·10⁻¹⁰ m/s, turning or not.
- **Chained steps.** R004 measured 1.5 m to 23 m of drift over 30 days of chained 1/20 s coasts. Nothing in the product chains coasts: an anchor is replaced only by a burn, an operator's command and once per 30-day hop.
- **Placed orbits** keep FLY-01 R2's 1 m and 0.001 m/s over 30 days at every altitude the command accepts about Earth, Moon and Sun.
- **Cost of the orbit record** sent to watching clients during a burn: 228 bytes a tick, about 4.6 kB/s. **Near-radial calls** for a craft falling towards Earth: 0.5 ms at most.
- **Duplicated constants** (placeholder radii, the ecliptic tilt, the tick length, axis mapping): none can drift with a visible effect today.
- **Untrusted input.** Seat and pilot requests are validated on the server; command inputs refuse non-finite and extreme values; saved orbit, fuel and rotation tags tolerate bad values except the time (finding 3).
- **Already owned elsewhere:** DR-003's findings 4 and 5 and duplicate craft after `/summon` or a dimension change (PERSIST-01); warp resetting controls (TIME-02's row stops warp for such actions); the tank's 200 kg appearing in several places (CRAFT-03 must change it, with PERSIST-01's format); a deorbit burn passing through the Earth (IMPACT-01); the failing CORE-01 performance test reported by R003 and R004 (CORE-12).
- **The success checks** are far looser than their rounding bounds need and still reject a radial error of a few micrometres in low orbit ([appendix A](#appendix-a-the-propagators-thresholds)). CORE-11 widened their margin.
- **R001's five defects** are fixed at their causes ([appendix C](#appendix-c-core-01s-reports)).
- **PLAT-02's boundary**: the core check runs, the mod requires only Minecraft and NeoForge, and the jar carries `core`.

## Not reviewed

- Acceptance suites, held-out cases and `suite.md` files, by rule.
- Everything that needs a game window or a second player: listed per requirement in [appendix B](#appendix-b-coverage-of-the-mod-specs). A production (non-development) install of the built jar has never been tried.
- CTRL-02 (accepted during this audit) and PERSIST-01 (in progress), beyond findings 1 and 3.
- Prototype code, shaders, asset scripts and the harness.
- `NearRadialClassifier` beyond its constants: its interval arithmetic was not checked line by line.
- Cross-platform bit-identity of the propagator: one machine only.
- The accuracy sampling here is random, not exhaustive, and leaves out spans beyond 30 days and states outside the supported range.

## Appendix A: the propagator's thresholds

*Derived*: follows from an argument. *Safe*: either side of the switch gives an acceptable answer, so the exact value hardly matters. *Fitted*: results depend on the value and the evidence is a sample.

The sample is 600,000 random in-range states (general, near-circular or parabolic, near-radial), run with each switch at half and double its value and forced each way. For results that moved by more than a tenth of the limit, the furthest-moving were scored against the 80-digit reference of `tools/reference/`, with the contract's conditioning allowance. "Worst" is error over limit; 1 is the limit. Nearly all large moves are ill-conditioned spans where both sides are within it.

| Threshold | Decides; origin | Either side, halved, doubled, off | Verdict |
| --- | --- | --- | --- |
| Laguerre order `N` = 5 | Step of the solver; D3 (Conway's usual choice) | 2 or 10: results move within the bracketed solve; worst 1.37 in the finding 4 corner against 1.08 at 5 | Safe |
| 64 iterations | When to give up; `SolverSettings.DEFAULT` | 32: 8 of 600,000 fail to converge; 48: 2 fail; 64: none in 12 million. The room is about 1.3 times | Safe |
| Tolerance 2⁻⁵¹ | Convergence: \|δ\| ≤ 4u\|χ\|; contract | Looser values are a diagnostic mode without guarantees | Derived |
| Bisection: step over half of two ago | Falls back from Laguerre; D20 | Changes speed only; the bracket keeps the root | Derived |
| 4 ulp first-order correction | Nudge or re-evaluate; D20 | The default tolerance allows 2 to 4 ulp, so the nudge is always taken there | Derived |
| Anomaly form if 4× better conditioned | Hyperbolas through periapsis; D21 | ½: worst 0.76. 2×: 2.0. Off: 14.7, and 2 envelope fixtures fail | **Fitted** (finding 5) |
| Refinement: 2 ulp stop, 4 steps | Accuracy of χ in the anomaly form; D21 | ½: 0.78. 2×: 1.1 | **Fitted** (finding 5) |
| `LAGRANGE_GUARD` = 10⁻⁶ | Gross-error guard, relative to `f·ġ` or `ḟ·g`; D2 | Never fired. Not varied. The absolute residual reaches 25 on successes, where `f·ġ` is huge | Safe (guard only) |
| `INCREMENT_FORM_LIMIT` = 0.5 | State as start plus increment; D23 (chained steps) | ½ or 2×: moves ≤ 0.04 of the limit. Always on: a few near-parabolic spans fail | Safe |
| `RESTART_RATIO` = 0.25 | Restart from periapsis on a deep end; D24, moved by CORE-11 | ½, 2×, off: all within (≤ 0.39). Smoothness, not accuracy, sets it | Safe for accuracy |
| `restartCancellation` = 64 | Restart after a deep flyby; D31, tuned on a probe population | ½: ≤ 0.03. 2× or off: 0.99. Off: 7 of 360 fixture flybys fail their checks | **Fitted** (finding 5) |
| `TIMING_SENSITIVITY` = 10⁻⁶ m/s, 8 ulp | Time periapsis in high precision; D36 | ½, 2×: within. Off: within on the random sample, but 1,107 of 1,905 spans beside R001's D3 cases are over (1.8) | Derived (a tenth of the velocity target) |
| `CHECK_FACTOR` = 16 | Energy and momentum checks; requester, P7 | Largest ratios 2·10⁻⁴ and 10⁻³ of failing. It lets through a drift 16 times the limit; none seen | Safe |
| `ANOMALY_MARGIN` = 1024, 4× in the Kepler residual | Consistency checks; D32 | Largest ratio 4.2·10⁻³, so the comment's "at least 16 times" holds (over 200). With the pre-CORE-11 restart it was 2.6·10⁻² (38 times). Rejects radial errors from 5·10⁻¹³ relative (4 µm in low orbit; 4 cm for a 30-day hyperbola) | Safe |
| Operating range and `RANGE_MARGIN` = 10⁻¹² | `accuracyGuaranteed`; P1 | Margin far above the rounding of `\|r₀\|` and `e`; a state exactly on a limit reports false | Derived (but see finding 4 on the range itself) |
| Scaling window 2^±480 | Norms without overflow; D28 | Squares stay representable | Derived |
| `asinh` switch at 2²⁸ | Large-argument form | `x² + 1` rounds to `x²` above 2²⁷ | Derived |
| 2100 doublings; argument limit 700 | Bracketing; `cosh` overflow | Cover the exponent range | Derived |
| Stumpff series below \|z\| = 1, 12 terms | Series or closed form; D2, D18 | Error at most 3 ulp below the switch, 7 just above; truncation under 10⁻²⁰ | Safe |
| Classifier: one-ulp widening, 50 to 3200 digits, Newton seeds and steps, 40 digits for the passage | Exact near-radial decision; D30 | Intervals are certified, so a poor seed or width only costs time | Derived |
| Classifier: refusal at `αΔ² ≥ 9.8` | Keeps a bracket within half a period | **Wrong near π²** (finding 2) | Defect |
| Classifier: more than 8 passages is undecided | Guard | At most 5 can occur there | Derived |

A success check detects a radial error. It cannot detect a small displacement along the orbit, which energy, momentum and the radius relations allow; finding 4's results pass every check.

**What can still change.** CORE-11 R4 and the tests that pin the bits mean that changing `N`, the anomaly switch, the refinement, the increment limit, `restartCancellation`, the timing test or the series switch needs a change request: each changes results for spans ending at `0.3 |r₀|` or more. `RESTART_RATIO` can move below 0.3 without one. A check margin can tighten only while no outcome changes.

## Appendix B: coverage of the mod specs

*Sound*: the code was read against the requirement, with the named test or probe where there is one. *Window*: needs a game window or a second player, not checked.

| Spec | Requirements | Sound | Finding or note | Window, not reviewed |
| --- | --- | --- | --- | --- |
| FLY-01 | R1 to R7 | R1 commands, R2 coasting (placed-circle probe; `OrbitGameTests`, `CoastingOrbitTest`), R3 region, R4 identity and saving, R5 sky mapping, R6, R7 | R2 and R4: finding 3. PERSIST-01 replaces parts of R1 and R4 | R5 timing over a real network |
| CTRL-01 | R1 to R4 | R1 to R4 (`FlightControlsGameTests`, `PoweredStepTest`, burn probe) | CTRL-02 extends R3 | Key handling in a client |
| PLAT-03 | R1 to R8 | R1 to R8 (`ClockGameTests`, boundary check) | DR-003 finding 5 covers R5's silent restart | — |
| VEH-02 | R1 to R8 | R2, R3, R5, R7 (server paths; `CraftGameTests`, `SeatRayTest`, `CraftMotionTest`), R8 | PERSIST-01 replaces parts of R2 and R7 | R1 and R4 appearance and views; R6 on two clients |
| UI-02 | R1 to R5 | R1 to R5 logic (`NavigationPanelTest`, `NavigationReadoutTest`, `NavigationTextTest`, `NavigationGameTests`) | R2: finding 9 | R1 and R2 as drawn |
| BODY-02 | R1 to R4 | R1 to R4 (`BodyRotationTest`, `CraftSkyTest`, `skyMapsTurnWithTheServerClock`) | The Moon's spin and orbit both derive from Earth's `μ`: if DR-003 finding 7 changes one, change both | Appearance |
| SPACE-01 | R1 to R10 | R1, R2, R4, R5, R6, R8, R9, R10 (`SpaceGameTests`); R7 for players | R7: finding 7 | R3 as seen |
| PLAT-02 | R1 to R8 | R1 to R3, R5 to R8 (build, server smoke run, boundary check, jar contents) | — | R4 development client |
| REND-04 | R1 to R9 | R1, R2, R4 (model), R6 (data), R7, R8, R9 (`SkySceneTest`, `StarCatalogTest`, `StarFieldTest`, `SphereMeshTest`) | BODY-02 replaces its fixed orientation in craft scenes | R3 drawn outline, R5 appearance, R8 in a client |
| REND-10 | R1 to R4 | R1 and R4 logic (`CelestialLightingTest`) | — | R2 and R3 appearance and shaders |
| REND-07 | R1 to R8 | R1 to R4, R6, R7 logic (`CraftEffectsTest`, server run) | R8: finding 8 | R5 appearance; R6 live |
| VEH-03 | R1 to R3 | R1, R2 (`cullingBoxCoversBothEndsOfATick`) | — | R3 seated view |
| VEH-04 | R1 to R4 | R1 to R3 (`seatedRidersAreNotFrustumCulled`) | — | R4 third-person view |

Also considered and dropped: weak maps keyed by entity can give a new entity an old one's entry only if its network number is reused before collection, with at most a few seconds of stray glow; the 128-block craft association range is moot once a craft is no longer loaded; the default sky shown when core cannot place a craft is what FLY-01 R5 prescribes and needs a core failure.

## Appendix C: CORE-01's reports

| Item | Cause and fix | Guard | Neighbouring inputs probed | Outcome |
| --- | --- | --- | --- | --- |
| R001 D1: negative `revolutionsSkipped` | Signed count; absolute value | `revolutionsSkippedIsACount` | (fix is one expression) | Fixed |
| R001 D2: tiny durations fail | Residual bound had no floor at subnormal χ; added | `negligibleDurationsSucceed` | 100,000 states, \|Δt\| 4.9·10⁻³²⁴ to 10⁻⁶: no numerical failure | Fixed |
| R001 D3: velocity on near-radial hyperbolas | Rounding of the periapsis time; 40-digit time when it matters | `nearRadialSpansEndingJustBeforePeriapsisMeetTheVelocityTarget` | 1,905 spans within 1 % of the six durations: worst 0.17 of the limit | Fixed |
| R001 D4: subnormal angular momentum fails | Unscaled plane normal; scaled | `subnormalAngularMomentumPropagates`, `nearlyRadialInRangeStatesDoNotFailNumerically` | 100,000 parallel states: success or the near-radial rule only | Fixed |
| R001 D5: throws on a finite input | `BigDecimal` of infinity; now `NUMERICAL_FAILURE` | `enormousInputFailsWithoutThrowing`, `unusualFiniteInputsNeverThrow` | 2,000 extreme inputs: nothing thrown; slowest call 7 s (documented) | Fixed |
| R001, R002: suite required a finite minimum distance | Suite defect | — | — | Done: suite v2 passes (R003) |
| R003 observation 1: calls up to 24 ms | Exact classification at the boundary | — | — | Documented; harmless for the game's cases |
| R003 observation 2: stale performance figures | — | — | — | Baseline now recorded; the table below it is still marked superseded. Harmless |
| R003 observation 3: documented command | — | — | — | Done |
| R003, R004: performance test fails | Suite applies the envelope ceiling to another mix | — | — | CORE-12 |
| R004: baseline B not set | — | — | — | Set on 2026-12-21; finding 6 |
| R004: 30 days of chained steps drift | Rounding accumulates | `ChainedStepTest` (one day) | — | Nothing chains coasts |

## Reproducing

Build once with `./gradlew :core:testClasses :mod:classes`, then from the repository root `prototypes/PLAT-06/run.sh <probe>`. The probes are throwaway evidence outside the Gradle build. All but the first three run against a generated copy of the propagator with assignable thresholds.

| Probe | Evidence for |
| --- | --- |
| `Probe` | Findings 3 and 9; burns per tick; near-radial cost |
| `PlacedCircles`, `SyncSize` | Placed orbits; size of the orbit record |
| `FractionNearOne` (add `-DHALF_PERIOD_BOUND=9.8696044` for the cure) | Finding 2 |
| `spacemod.orbit.Seams -Dfile=seams.csv -Dcount=200000`, then `reference.py seams.csv` | Appendix A, finding 5 |
| `spacemod.orbit.Seams -Dpopulations=near-radial -DmuLo=1e18 -Dr0Hi=1000 -DnoVariants=true -Dcount=30000 -Dsamples=30000 -Dfile=corner.csv`, then `reference.py corner.csv` (about 10 minutes) | Finding 4 |
| `spacemod.orbit.Thresholds [-DNAME=value]` | What the fixtures notice |
| `spacemod.orbit.Margins` | Series switch; smallest rejected radial error |
| `spacemod.orbit.Neighbours -Dfile=d3.csv`, then `reference.py d3.csv` | Appendix C |

`reference.py` needs the Python packages of `tools/reference/requirements.txt`, run as its docstring shows.
