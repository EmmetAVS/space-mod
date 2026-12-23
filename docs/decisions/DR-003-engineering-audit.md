# DR-003: Audit of requirements, constants and duplicated logic (2026-12-21)

Second part, covering most of "Not reviewed" below: [PLAT-06](PLAT-06-engineering-audit.md).

Not tied to one roadmap node. The requester asked for a search of done and in-progress nodes for quick fixes: requirements loosened to fit an implementation, special cases that describe a defect, constants fitted to samples, duplicated logic, and decisions later nodes would build on without good reason. The timing loss itself is in [DR-002](DR-002-exact-time-propagation.md).

"Confirmed" below means checked in code or by a probe in this session. "Read" means taken from a document.

## Findings

| # | Finding | Action |
| --- | --- | --- |
| 1 | The hop rule exists in both `mod` and `core` | Fix now, CORE-11 |
| 2 | CORE-07's `Jitter` constants are fitted to random sweeps | Fix now, CORE-07 after CORE-11 |
| 3 | CORE-07's farthest-distance bound is wrong for nearly circular orbits | Fix now, CORE-07 |
| 4 | "Accuracy lost" is dropped by every record in the mod | Schedule, PERSIST-01 |
| 5 | An unreadable clock file restarts universe time at zero | Schedule, PERSIST-01 |
| 6 | Nobody owned connecting craft to CORE-07's schedule | Decided: IMPACT-01 |
| 7 | The reason recorded for the Moon's period is wrong | Schedule, RMAP-5 |
| 8 | Instruments assume a single conic | Schedule, RMAP-5 |
| 9 | Region thresholds come from the default view distance | Schedule, REGION-03 |
| 10 | CORE-01's speed baseline was never set | Done: B = 345.9 ns |
| 11 | Orbit shape is computed in several places | Leave until a third consumer needs it |
| 12 | The mod has its own vector and quaternion types | Leave until REGION-04 |

**1. Hop rule in two places.** `mod/.../coast/CoastingOrbit.java` and CORE-07's `KeplerCoast` each implement "advance by whole 30-day hops", and CORE-07 R3.1 requires `core` to match the mod bit for bit. That makes a mod class the authority for a core contract, against the architecture's direction. FLY-01 gave a good reason at the time (CORE-06 was changing `core`); it has expired. *Better:* one implementation in `core`, the mod delegates. *Cost:* small now, since CORE-11 touches both; later every change needs two matching edits.

**2. Fitted constants in `Jitter`.** `error` uses a formula up to eccentricity 0.9 and the full cap above it, because sweeps gave 69ε below and 182ε above "and no limit is known". The cutoff is where samples looked quiet, not a property of the method. The 256ε has headroom but the same origin. *Better:* after CORE-11 the timing term disappears and one constant can cover all orbits, with CORE-11's case matrix as its evidence. *Later:* the constant sets the margin of every search, so changing it after IMPACT-01 and TIME-02 changes their results.

**3. Farthest distance near e = 0 (new defect).** `KeplerCoast.bound` computes `e = sqrt(1 - h²/(μa))`. For a nearly circular orbit the bracket is rounding noise, so `e` can come out 0 when it is 1e-8, and `a(1+e)` falls short of the true apoapsis by more than the `1e-9` widening. Reproducing the formula in a probe, with apoapsis inside the interval, the sampled distance exceeded the bound in 453 of 2,000 orbits at e = 1e-7 (worst 0.12 m), 788 at 3e-8 (0.54 m) and 1,247 at 3e-9 (0.05 m); none at 1e-6. This breaks requirement B1, and a search may rule out an interval that holds a crossing. The branch's class itself was not run. *Better:* take `e` from the eccentricity vector, as `Placement.shape` does; FLY-01 met and fixed the same trap. Circular placements are the commonest orbits in the game, so this must be fixed before acceptance.

**4. "Accuracy lost" is not kept (confirmed).** CORE-04 §3 says a record must keep it across every re-anchoring, because a continuation starts again at "guaranteed". `CraftEntity.burn` ignores the flag on the burn's result, `CoastingOrbit` has no place for it, and `OrbitTag` saves only body, time and state. Nothing reads it yet. TIME-02 will, to decide which craft may warp. The saved record also has no format version or trajectory model. *Better:* PERSIST-01 defines the record with all three. *Later:* saves made in between could not be told apart.

**5. Clock resets silently (read in PLAT-03, consistent with `WorldClock`).** If `spacemod_clock.dat` cannot be read, Minecraft logs an error and starts a new clock at zero, while craft keep anchors from the old time. Every craft and body then jumps, with nothing shown to players. PLAT-03 noted this for PERSIST-01, but the roadmap row did not carry it. *Better:* refuse or recover (for example from the newest saved epoch), never start at zero in a world that has craft.

**6. Schedule wiring has no owner.** CORE-04 §4 leaves switching craft to the core provider to "the first mod node that consumes events". CORE-11 removes most of that work. What remains is registering every craft with the schedule and letting it gate the clock. IMPACT-01 and TIME-02 both need it and neither depends on the other. DR-001 decision 8 says no craft passes through another or a planet during warp, yet TIME-02 could be finished without IMPACT-01. *Decision (requester, 2026-12-21):* IMPACT-01 owns the wiring and TIME-02 depends on IMPACT-01. The path to warp is longer for it.

**7. The Moon's gravity parameter.** BODY-01 propagates the Moon with Earth's `μ` alone and records that its 27.452-day period differs from the observed 27.32 "from the perturbations the model ignores". Most of the difference is instead the Moon's own mass: with `μ_Earth + μ_Moon` the same orbit takes 27.285 days. The spec says matching observation is not required, and Earth's `μ` alone has a merit: an object at the Moon's distance then keeps pace with it. So the model may be right but it was chosen for a wrong reason. *Better:* decide on purpose before CORE-05 and CORE-08 build transfers and reference cases on it. *Now:* one constant and its tests. *Later:* all of those reference cases.

**8. Single-conic instruments.** `NavigationReadout` and `info` show periapsis, apoapsis and period from the current state. Correct today; wrong once a path crosses between Earth's and the Moon's influence (CORE-05). CORE-04 noted it and no row did.

**9. Region thresholds.** REGION-02's starting values (merge at 192 m, split at 320 m, 128-block jumps) follow from the server's default view distance of 160 blocks, which servers change. Reasonable in a prototype. *Better:* REGION-03 states them as a rule in terms of view distance.

**10. Speed baseline.** CORE-01's regression limit is 1.5 × B, but R003 and R004 both say B was never established because the machine was not idle. The 2.5 µs ceiling is in force, so only slow drift goes unnoticed. *Done (2026-12-21):* the requester ran the standalone benchmark twice (`-f 5 -wi 5 -i 10 -prof gc`, propagator code last changed in `a4b01cd`). The `envelope` means were 345.857 ± 1.950 and 341.194 ± 0.601 ns, 1.4 % apart. P9 takes the larger, so **B = 345.9 ns and the regression limit 1.5 × B is 518.8 ns**, for this machine and these settings. Load and the time between the runs were not recorded. `docs/orbit-engine.md` still says that B is not set.

**11. Orbit shape.** `Placement.shape`, `KeplerCoast.bound` and CORE-07's `Apsides` each derive it. Finding 3 is the one harmful difference. CORE-07 may put a small helper in `core` while fixing it; a separate node is not justified.

**12. Vector types.** `SkyVector`, `Vec` and `Quat` in the mod overlap `Vector3` and `Rotation` in `core`. The reason (the mod did not contain `core`) ended with PLAT-03. They sit at rendering boundaries and cause no known error. REGION-04 will rewrite craft motion and is the time to merge them.

## Checked and found sound

- **CORE-01 changes P1 to P9 and F1.** Allowances come from the reference, not the result; each loosened limit was shown to be out of reach for a correctly rounded answer or for any method that must round its inputs; the 1e-9 tolerance band at the near-radial boundary was refused in favour of an exact test. One caution: the restart trigger (64) was tuned on a probe population. Independent evaluation and runtime checks guard accuracy; CORE-11 must check smoothness across it.
- **CORE-06 CR-1 and CR-2.** Both resolve real contradictions between approved rules, with evidence, and needed no code change.
- **CORE-06 step constants.** Chosen from measurements, but judged against an independent accuracy contract with large margins, and they cannot affect the determinism rules.
- **R3.3, bodies always `accuracyGuaranteed`.** Sound as a definition: a body is where the catalog computes it (CORE-04 §6). It is not a claim about the real sky. `BodyCatalog`'s 30-day note does not contradict it but reads as if it does; CORE-11 rewords it.
- **CORE-02**: integer microseconds, the tick-driven clock, body-relative states, the 30-day grid. DR-002 changes one line on durations, not the design.
- **CORE-03 R9**: per-operation bounds, with the order-of-operations trap at 1 au covered.
- **CORE-04**: the search margin, canonical instants and delivery rule each answer a demonstrated failure.
- **FLY-01, CTRL-01**: a query never moves the anchor; one burn per tick is stored as a new anchor.
- **REGION-01**: missed targets were reported as findings and not relaxed.
- **VEH-03, VEH-04**: causes confirmed before fixing. The rider culling exemption is a workaround, but a narrow one with a stated reason.
- **SPACE-01, PLAT-02, PLAT-03, BODY-02, REND-04, REND-07, REND-10, UI-02**: nothing found in their decision logs that later physics depends on. Visual constants there are matters of taste, reviewed by eye.

## Not reviewed

- Acceptance suites and held-out cases, by rule, and the suites' `suite.md` records.
- For most mod nodes, only decision logs and change histories were read: not every requirement of the VEH, REND, SPACE, PLAT, UI-02, CTRL-01 and FLY-01 specs, and not their code beyond the orbit, clock and flight classes named above.
- `KeplerPropagator`'s internal thresholds, line by line, and CORE-01's reports R001 to R004 in full.
- Prototype code, shaders, asset scripts and the harness.
- REGION-02 is running. Its log up to 2026-12-21 was read; the camera shake its session found may be a product fault (`CraftCameras` is unchanged in the prototype) and awaits its report.

**PLAT-06** covers the first three of these that rules allow. It gates nothing: a finding that matters gets its own node.
