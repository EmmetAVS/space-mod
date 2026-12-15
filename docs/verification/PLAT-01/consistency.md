# PLAT-01 consistency checks

Roadmap node: PLAT-01 (status in docs/roadmap.md). Format: [policy §3](../README.md#3-consistency-checks).

## 2026-12-14, acceptance review

Candidate: ef465e07827dfd7c54ab53c20ac4dd2142beaa7e
Contract revision: 82a8e1bd983d5c7878feae6e2739aef3728424f8
Reviewer: the requester's harness session (Opus 5.5), not launched with `space-agent` and so without the roadmap profile's restrictions; not the implementer and none of its sessions. It read the approved spec on `main` and the candidate through git only, and did not read `acceptance/` (PLAT-01 has none). The implementer's draft record was treated as evidence, not as a review.

S1: pass — the ExecPlan restates the binding requirements, decision rules 1–5, the consequences and the acceptance criteria in line with the spec at the contract revision. No Decision Log entry changes an observable requirement: excluding 26.2, dropping CurseForge after HTTP 403 (the spec asks what was searched when an item cannot be found) and the EULA permission are within the plan's discretion.
S2: pass — the decision record, the evidence file and the `docs/architecture.md` edits meet each acceptance criterion (basis below). Limitations are stated and are not inconsistencies.
S3: n/a (level `review`: no independent suite)

### Basis, per acceptance criterion

1. Required evidence per shortlisted candidate (1.21.1, 26.1.2, 26.3, 26.4). NeoForge version, channel, date and 90-day build count; JDK; ModDevGradle and Gradle versions (no documented Gradle range was found, and the record says what was searched); the three resource interfaces, plus the Transfer API that replaces them and its change in meaning; all five mods with version, channel, date and source; Modrinth ecosystem counts. CurseForge could not be read, and the record says so.
2. Every excluded candidate has a stated reason (record "Options considered"; evidence §1).
3. Dated sources. All access dates are 2026-12-14. Claims in the record trace to the evidence file. Inferences and assumptions are labelled.
4. Decision rules applied visibly. 1.21.1 has four of five mods with release builds and every other candidate has none. Counting CC: Tweaked's beta is justified (it has no release-type NeoForge build anywhere) and does not change the ranking. 26.3 is named as the secondary candidate, with reasons. The rejected alternatives are listed.
5. Reproducibility. The appendix gives the prototype files, the versions, and the exact restricted-environment commands, which the implementer re-ran from the appendix. The unrestricted commands are marked as not run.
6. `docs/architecture.md`: `git diff main...<candidate>` changes only the four §2 rows and the §11 resource-interface line, and they match the decision. No roadmap change is proposed. That is consistent with `main`: no node or document names a port version (PLAT-05 is "to be defined by RMAP-2").

Spot checks against live sources on 2026-12-14 all agreed with the evidence file:

| Claim | Source | Result |
| --- | --- | --- |
| Create 1.21.1 NeoForge 6.0.10+mc1.21.1, release, 2026-04-21 | Modrinth API | matches |
| AE2 26.3 26.3.3-alpha, alpha, 2026-12-08 | Modrinth API | matches |
| CC: Tweaked 1.21.1 1.122.0, beta, 2026-11-19 | Modrinth API | matches |
| Mekanism: no NeoForge build for 26.3 | Modrinth API | matches |
| NeoForge 21.1 latest 21.1.268 | NeoForge Maven metadata | matches |

Development tests (M4): the candidate changes only `docs/` relative to `main` (4 files), so the core build and tests are those of `main`. The implementer reports `./gradlew :core:test` passing with `main` merged. This review did not rerun it.

### Findings

None.

Non-blocking notes, which need no new candidate:

- The ExecPlan's last Progress item and its Outcomes describe the old workflow ("Requester records the acceptance-stage consistency check"). This is historical text in a plan that moves to `completed/` on acceptance.
- The evidence file describes the Milestone 4 run (caches kept), and the appendix describes a later clean re-run. Both are labelled, but a reader may take them for the same run.

### Recommendation

Accept candidate `ef465e07827dfd7c54ab53c20ac4dd2142beaa7e`.

- **Significant decisions.**
  - Primary target confirmed: Minecraft 1.21.1, NeoForge 21.1.x, Java 21, the Gradle 9.9.4 wrapper, ModDevGradle 2.0.150.
  - Secondary port candidate: 26.3, as evidence only. It is chosen because it removes `IItemHandler`, `IFluidHandler` and `IEnergyStorage` in favour of the transactional Transfer API.
  - CC: Tweaked's beta build is counted toward coverage.
  - No roadmap change.
- **Evidence.** Release-channel coverage is four of five mods on 1.21.1 and none on any 26.x candidate. On Modrinth, 1.21.1 has 2364 NeoForge modpacks; no other version has more than 86. The smoke test passed on 1.21.1 with exit code 0.
- **Limitations, accepted with the decision.**
  - Availability is not compatibility: no representative mod was run.
  - CurseForge was not read.
  - The smoke test ran only in the restricted sandbox, with workarounds. The plain commands are unverified, and PLAT-02 will exercise them first.
  - No smoke test was run on 26.3, which needs JDK 25.
  - 1.21.1 is ageing (released 2024-08-08), and Mekanism's default branch is already 26.3. Recheck the target when several representative mods ship 26.x release builds.
