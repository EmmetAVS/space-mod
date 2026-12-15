# PLAT-01 — Revalidate the platform target

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log` and `Outcomes & Retrospective` must be kept up to date as work proceeds. It follows `PLANS.md` at the repository root.

Roadmap node: PLAT-01 in `docs/roadmap.md` (node type `research`). The roadmap holds the node's status. The binding requirements are in `docs/tasks/PLAT-01-platform-target.md` (the task spec). Once the requester approves it, the copy on `main` is authoritative; this plan restates what it needs, and when they disagree the spec wins. The verification level is `review`: the requester reviews the decision record and there is no acceptance suite. The implementer must not edit the task spec. If the spec cannot be met, follow "Idempotence and Recovery".

The implementer records the contract revision here as its first action (see "Concrete Steps"), on a line of its own.

Contract revision: 82a8e1bd983d5c7878feae6e2739aef3728424f8


## Purpose / Big Picture

The mod will be built for one Minecraft version and the NeoForge mod loader. PLAT-02 (the mod skeleton and build boundaries) cannot start until that choice is confirmed, and through PLAT-02 nearly all game-facing work waits on it, including the space dimension (SPACE-01) and the vehicle prototype (VEH-01). The current working choice is Minecraft 1.21.1 with NeoForge, Java 21, Gradle and ModDevGradle. It came from an early review and has not been checked against current releases. A second Minecraft version is not needed for initial gameplay (the port experiment, PLAT-05, is deferred to roadmap phase 7), but this node still names a candidate for it as evidence for later.

After this work, anyone can open `docs/decisions/PLAT-01-platform-target.md` and see three things. First, which Minecraft version is the primary target and which is the secondary port candidate. Second, the dated, sourced evidence behind both choices: NeoForge releases, toolchain compatibility, resource interfaces, and which representative tech mods have builds. Third, a reproducible record that a minimal mod on the chosen target builds with this repository's Gradle wrapper and starts a dedicated server headlessly. `docs/architecture.md` will also state the confirmed target.

The work produces documents, not shipped code. The small prototype mod built along the way is thrown away and never committed.


## Progress

- [x] (2026-12-13) Planning: task spec drafted and committed on `node/PLAT-01-platform-target` (`f53446c`); toolchain preconditions in this sandbox checked (see Surprises & Discoveries); this ExecPlan drafted.
- [x] (2026-12-13) Requester approved the task spec and this ExecPlan.
- [x] (2026-12-14) Planning: task spec and this ExecPlan revised to match the roadmap, vision and architecture on `main` (commit `990e193`). The 2026-12-13 approval covered the previous text.
- [x] Requester approves the revised documents (roadmap "Workflow per node", step 2), which sets PLAT-01 to `planned`.
- [x] Requester starts the implementation session (the launcher records `in-progress`).
- [x] (2026-12-14) Implementation session started; `main` records PLAT-01 as `in-progress`, so the two approval items above have happened.
- [x] (2026-12-14) `main` (`590adfd`) merged into the node branch (`2a62d1c`; run by the requester, since the session cannot) and contract revision recorded.
- [x] (2026-12-14) Milestone 1: candidate inventory and shortlist.
- [x] (2026-12-14) Milestone 2: representative-mod and ecosystem survey.
- [x] (2026-12-14) Milestone 3: toolchain and resource-interface evidence per shortlisted candidate.
- [x] (2026-12-14) Milestone 4: smoke prototype on the provisional primary target.
- [x] (2026-12-14) Milestone 5: decision record written.
- [x] (2026-12-14) Milestone 6: `docs/architecture.md` updated; no roadmap change needed; prototype removed; `main` merged; handed to the requester.
- [ ] Requester records the acceptance-stage consistency check, reviews and accepts.


## Surprises & Discoveries

- Observation: in this Claude Code sandbox, `java` on the `PATH` (`/usr/bin/java`) is a macOS stub, and `/usr/libexec/java_home` cannot locate a JDK. Temurin 21 is installed, and it works when `JAVA_HOME` is set explicitly.
  Evidence:

      $ /Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home/bin/java -version
      openjdk version "21.0.13.1" 2026-11-17 LTS

- Observation: the default Gradle user home `~/.gradle` cannot be written from the sandbox, so the wrapper fails while installing its distribution. The repository already ignores `.gradle-home/`, so a repository-local Gradle user home is the intended workaround.
  Evidence: `java.io.RandomAccessFile.open0` failing under `org.gradle.wrapper.Install.createDist`.

- Observation: outgoing network traffic goes through an authenticating proxy given in the `HTTPS_PROXY` environment variable. curl honours it, but the JVM does not. Without JVM proxy properties the wrapper fails with `java.net.UnknownHostException: services.gradle.org`. With the properties shown in "Concrete Steps", `./gradlew --version` succeeds (Gradle 9.9.4, launcher JVM 21.0.13.1). Each host must also be allowed by the sandbox for each command (the list is in "Concrete Steps").

- Observation (2026-12-13, from `https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml`): NeoForge publishes builds for the version lines 21.1 to 21.11 and 26.1 to 26.4. NeoForge version `21.N.x` targets Minecraft `1.21.N`, and `26.N.x` targets Minecraft `26.N` (and its patch releases). The latest ModDevGradle plugin listed in `https://maven.neoforged.net/releases/net/neoforged/moddev/net.neoforged.moddev.gradle.plugin/maven-metadata.xml` is 2.0.150. Milestone 1 must confirm these facts with dates; they are recorded here only so the implementer knows the scale of the candidate set.

- Observation (2026-12-14): the implementer session cannot run `git merge main`. Its permissions make `docs/tasks/`, `docs/verification/` and `.claude/settings.json` read-only, and `main` changes files under all three.
  Evidence:

      $ git merge main --no-edit
      error: unable to create file .claude/settings.json: Operation not permitted
      error: unable to unlink old 'docs/tasks/001-orbital-simulator.md': Operation not permitted
      fatal: cannot create directory at 'docs/verification': Operation not permitted

  The merge left some files half-applied and no `MERGE_HEAD`. The implementer restored them to `HEAD` (`9e3b241`), so the requester can merge from a clean tree. The task spec on this branch is already identical to the one on `main`.

- Observation (2026-12-14): between 1.21.1 and 26.x, NeoForge replaced the three resource interfaces with a transactional Transfer API. 26.1.2 still ships the old ones, marked for removal; 26.3 and 26.4 do not have them.

- Observation (2026-12-14): CC: Tweaked has no release-type NeoForge build on Modrinth for any game version (39 alpha, 4 beta), so no candidate can cover all five mods with release builds.

- Observation (2026-12-14): in the sandbox, NeoForm Runtime cannot download through the proxy (its Java `HttpClient` has no proxy authenticator, HTTP 407), Java's default temporary directory is not writable, and `runServer` depends on a client asset download that fails the same way. The workarounds are listed in the evidence file, section 4; none changes what the prototype builds or runs.

- Observation (2026-12-14): Gradle's daemon logs record `JAVA_TOOL_OPTIONS`, so the proxy password this plan says must never reach a file was written to `.gradle-home/daemon/9.9.4/*.out.log` (ignored by Git, never committed). The logs were deleted, and the wrapper script now deletes them after every run. The command in "Concrete Steps" needs the same cleanup if reused.

- Observation (2026-12-14): no `eula.txt` was needed; the development server run started without one.


## Decision Log

- Decision: the smoke prototype lives in `prototypes/PLAT-01-smoke/` inside the node worktree. It stays untracked: it is never staged or committed on any branch. The decision record reproduces every file of it in full, as an appendix.
  Rationale: the task spec forbids merging the prototype. `CLAUDE.md` requires all work to stay inside the assigned worktree, so it cannot live in an outside scratch directory. The prototype is only a handful of small files, so copying them into the record makes it reproducible without keeping a throw-away branch.
  Date/Author: 2026-12-13, planning agent.

- Decision: the prototype proves "starts fully and stops cleanly" with one mod class. The class listens for NeoForge's server-started event, logs a marker line, and asks the server to stop when the JVM system property `plat01.smoke.autostop` is `true`.
  Rationale: Gradle run tasks do not reliably forward standard input, so typing `stop` into the console is not scriptable. The event fires only once the server has finished loading, so it proves full startup. A normal halt exercises the clean-shutdown path, and the exit code and log lines can be checked mechanically.
  Date/Author: 2026-12-13, planning agent.

- Decision: the prototype is built with the repository's own wrapper, run from the worktree root as `./gradlew -p prototypes/PLAT-01-smoke ...`. It is not built with a wrapper of its own.
  Rationale: the spec requires evidence about the repository's Gradle 9.9.4 wrapper specifically. Building with `-p` uses the root wrapper's Gradle version, while the prototype's own `settings.gradle` keeps it a separate build, so it never touches `core/`.
  Date/Author: 2026-12-13, planning agent.

- Decision: Modrinth's public API is the primary source for the mod survey and the ecosystem counts. CurseForge is checked through its public project web pages, for cross-checking and download figures.
  Rationale: the Modrinth API needs no key and returns machine-readable version, loader and date data. The CurseForge API needs an API key, which this project does not have. Every figure records which site it came from and when.
  Date/Author: 2026-12-13, planning agent.

- Decision: roadmap edits that come out of the decision (for example, retitling PLAT-01 if the target changes) are written in the decision record as a proposal, with their changelog entry. The requester applies them in a roadmap session. The implementer never edits `docs/roadmap.md`.
  Rationale: the roadmap is shared by every agent, and roadmap edits are made in a roadmap session or by the requester (roadmap "Version control"). Rule 6 of the roadmap requires a changelog entry.
  Date/Author: 2026-12-13, planning agent; revised 2026-12-14.

- Decision: the requester has accepted the Minecraft EULA for this project's development servers. The implementer may write `eula=true` into a dev server's `eula.txt` without asking again.
  Rationale: the requester confirmed this explicitly when approving the plan. Without it the dedicated server will not start, which would block Milestone 4.
  Date/Author: 2026-12-13, requester.

- Decision: revise the task spec and this plan for the 2026-12-14 product direction. The research question, evidence list, decision rules and smoke prototype are unchanged. What changed: PLAT-02 now precedes all game code; the moving-block survey is input to VEH-01 (MOVE-01 to MOVE-05 are superseded) and also notes aircraft mods; architecture section numbers moved (resource interfaces are now §11); architecture §2 records the second version as deferred; roadmap edits are proposed, not applied; the spec states its verification level.
  Rationale: the requester asked for both documents to match the updated roadmap. DR-001 (item 6 of its proposals) says PLAT-01 still names a secondary port candidate, so that requirement stays.
  Date/Author: 2026-12-14, planning agent, at the requester's request.

- Decision: PLAT-01 names a secondary port candidate as evidence only. No version is assumed for it; the earlier assumption of 26.1.2 is dropped.
  Rationale: the requester asked to follow the most up to date instruction. That is DR-001, proposal 6 (the candidate "remains useful evidence and is unchanged"), read with architecture §2 (second version deferred).
  Date/Author: 2026-12-14, planning agent, at the requester's request.


- Decision: the provisional primary target for the smoke prototype is Minecraft 1.21.1 with NeoForge 21.1.268 and ModDevGradle 2.0.150.
  Rationale: decision rule 1. 1.21.1 has release builds of Create, Mekanism, AE2 and Immersive Engineering and a beta of CC: Tweaked; 26.1.2, 26.3 and 26.4 have no release build of any of the five (`docs/decisions/PLAT-01-evidence.md`, section 2).
  Date/Author: 2026-12-14, implementation agent.

- Decision: 26.2 is left off the shortlist and 26.4 kept on it; CurseForge figures are not used.
  Rationale: 26.2 has the same mod coverage as 26.3 with far fewer recent NeoForge builds; 26.4 is the newest line, which the plan requires. CurseForge refused automated requests with HTTP 403, so the projects' Maven repositories and GitHub were used as the second source instead.
  Date/Author: 2026-12-14, implementation agent.


- Decision: the secondary port candidate is 26.3, not 26.1.2.
  Rationale: decision rule 4. 26.3 has removed the three resource interfaces, so a port must face that change; 26.1.2 still ships them.
  Date/Author: 2026-12-14, implementation agent.

- Decision: no roadmap change is proposed.
  Rationale: the target is confirmed, and no node's title, scope or dependencies depend on the outcome.
  Date/Author: 2026-12-14, implementation agent.


## Outcomes & Retrospective

Implementation finished on 2026-12-14. Minecraft 1.21.1 / NeoForge is confirmed as the primary target and 26.3 is named as the secondary port candidate (`docs/decisions/PLAT-01-platform-target.md`). `docs/architecture.md` §2 and §11 match.

Checks on `73cf66b` (with `main` at `21eceda` merged): `./gradlew :core:test` passed (the core has only a smoke test); `git diff main...HEAD -- docs/roadmap.md` is empty; the architecture diff touches only the four §2 rows and the §11 line; `check-invariants PLAT-01 --stage acceptance` passed M0 to M2 and the open-item part of M5, and failed one item, "Final consistency check is recorded", because `docs/verification/PLAT-01/consistency.md` does not exist on `main`. The implementer cannot write it. M4 and S1 to S3 are review items for the requester.

Not covered: no representative mod was run; CurseForge could not be read; the smoke test was not run on an unrestricted machine or on 26.3.

Model tier: standard (Sonnet 5.5). Requester interventions on this node: one manual merge of `main`, which the session's permissions block, and one stopped command that was resumed. The requester also had the launcher fixed (`21eceda`), outside this node.

Lesson: most of the smoke test's effort went into the sandbox (proxy authentication for Java tools, the temporary directory), which PLAT-02 will meet again as soon as it builds a mod.


## Context and Orientation

The repository is a Minecraft space-simulation mod in an early state. The only code is `core/`, a Java 21 library with no Minecraft dependency. On `main` it is still an empty project with one smoke test (the CORE-01 orbital propagator is being built on its own branch). It is built with Gradle through the wrapper at the repository root (`./gradlew`, Gradle 9.9.4, configured in `gradle/wrapper/gradle-wrapper.properties`). Read these files:

- `docs/roadmap.md`: the dependency graph of work. Each unit is a "node" with an ID such as PLAT-01, and this file is the only place a node's status is recorded. Its "Version control" and "Workflow per node" sections govern branches, commits and approval.
- `docs/tasks/PLAT-01-platform-target.md`: the binding requirements for this node.
- `docs/architecture.md`: §2 "Platform direction" lists the current working target, and §11 "Interoperability and standalone gameplay" names the standard resource interfaces. Both are updated at the end of this work.
- `docs/decisions/README.md`: the required format for decision records.
- `docs/decisions/DR-001-revised-product-direction.md`: the product decisions behind the 2026-12-14 revision.
- `docs/vision.md`, sections "Standalone and interoperable" and "Original, maintainable implementation": why compatibility with industrial mods and a long-lived modding target matter.
- `docs/verification/README.md`: how requirements change and how nodes are accepted.

Several of these were revised or added on `main` after this branch was created. Read them after the merge in "Concrete Steps".

Terms used in this plan:

- Minecraft version: the Java Edition release number. In 2026 Mojang moved from numbers like `1.21.1` to year-based numbers like `26.1` and `26.1.2`.
- NeoForge: the mod loader, the software that loads mods into Minecraft. Its versions encode the Minecraft version: `21.1.x` is for Minecraft 1.21.1, and `26.1.x` is for Minecraft 26.1.
- ModDevGradle (MDG): NeoForge's Gradle plugin, plugin ID `net.neoforged.moddev`. It downloads and prepares Minecraft and NeoForge for development, and defines tasks such as `runServer`.
- Dedicated server: the headless, multiplayer server form of Minecraft. It has no window, so it can run in this terminal sandbox.
- Resource interfaces (capabilities): NeoForge's standard Java interfaces through which mods exchange items, fluids and energy. On 1.21.1 they are `IItemHandler`, `IFluidHandler` and `IEnergyStorage`. Later versions may have replaced or changed them. Finding out how is part of Milestone 3.
- Representative mods: Create, Mekanism, Applied Energistics 2 (AE2), Immersive Engineering and CC: Tweaked. Their Modrinth project slugs are `create`, `mekanism`, `ae2`, `immersiveengineering` and `cc-tweaked`. Check each slug resolves to the right project before relying on it.
- Release channel: how a mod author labels a build: release (stable), beta or alpha.
- Worktree: a second working directory attached to the same Git repository. This node's worktree is `.claude/worktrees/PLAT-01-platform-target`, on branch `node/PLAT-01-platform-target`. All work for this node happens there.


## Plan of Work

The work is research. Its outputs are Markdown documents, plus one throw-away prototype that is never committed. Collect raw evidence in a working notes file, `docs/decisions/PLAT-01-evidence.md`. It is committed and may stay as the supporting file the spec allows. Then distil the evidence into the decision record.

Rules for every milestone. Each fact gets its source (a URL or Maven coordinates) and the date it was accessed. Keep observed facts, inferences and assumptions apart: use separate sub-headings, or prefix lines with "Observed:", "Inferred:" or "Assumed:". A release existing shows that it is available, not that it is compatible; never write that something is "supported" or "compatible" unless it was tested here.

Milestone 1, candidate inventory. Build the full candidate set: every Minecraft version from 1.21.1 onward that has a NeoForge build. Use two sources: NeoForge's Maven metadata, and Mojang's version manifest at `https://piston-meta.mojang.com/mc/game/version_manifest_v2.json`. For each candidate, take the required Java version from the per-version JSON the manifest links to, in its `javaVersion.majorVersion` field. Record:

- the Minecraft version;
- the NeoForge version line and its latest build;
- whether NeoForge labels it stable or beta (beta builds carry a `-beta` suffix);
- the date of the latest build;
- a rough release frequency, such as the number of builds in the last 90 days, from the `Last-Modified` dates of the Maven directory listing or from NeoForge's announcements.

Then shortlist. Exclude a version only with stated evidence: for example, a superseded patch line with no NeoForge activity, or no NeoForge builds of the representative mods (which you learn in Milestone 2). 1.21.1 and at least the newest version line must stay on the shortlist so they can be compared. The end state is the inventory table and the shortlist with its reasons in `docs/decisions/PLAT-01-evidence.md`, committed as `PLAT-01: candidate inventory (M1)`.

Milestone 2, mod and ecosystem survey. For each representative mod on each candidate, query Modrinth:

    https://api.modrinth.com/v2/project/<slug>/version?loaders=["neoforge"]&game_versions=["<mc version>"]

URL-encode the brackets and quotes. From the newest result, record:

- the version number;
- `version_type` (release, beta or alpha);
- `date_published`;
- the version page URL.

If nothing is found, record "no NeoForge build found", together with the query used. Cross-check each mod once on its CurseForge page (`https://www.curseforge.com/minecraft/mc-mods/<slug>`) and note any disagreement.

For ecosystem signals, record the number of NeoForge modpacks per version from the Modrinth search API:

    https://api.modrinth.com/v2/search?facets=[["project_type:modpack"],["categories:neoforge"],["versions:<mc version>"]]&limit=1

Use the `total_hits` field. Optionally record CurseForge's modpack counts per version from its website filters. These are indicators, not measurements; say so in the notes.

Non-binding, for VEH-01: for each shortlisted version, record which moving-block and aircraft mods have NeoForge builds, using the same Modrinth query. Candidates include Valkyrien Skies, Create's contraption system (part of Create itself) and any others that a Modrinth search for "ships", "moving structures" or "aircraft" reveals. Note them only. They are never dependencies.

Use the results to finish the shortlist from Milestone 1. Commit as `PLAT-01: mod and ecosystem survey (M2)`.

Milestone 3, toolchain and interface evidence. For each shortlisted candidate, find the ModDevGradle version that supports it and the Gradle versions that MDG version requires. Sources are MDG's README and changelog in the `neoforged/ModDevGradle` GitHub repository, and its Maven metadata. Record whether it is documented to work with Gradle 9.9.4; the real test for the primary target comes in Milestone 4.

For the resource interfaces, read NeoForge's sources or javadoc for each shortlisted version line: the `net.neoforged:neoforge:<version>:sources` jar from `https://maven.neoforged.net/releases`, or NeoForge's documentation at `https://docs.neoforged.net`. Record whether `IItemHandler`, `IFluidHandler` and `IEnergyStorage` exist. If they have been replaced or deprecated, name the replacement and summarise how its meaning differs, especially simulate/commit (a dry-run mode before the real transfer) and transactions. Architecture §11 needs exactly this. Commit as `PLAT-01: toolchain and interface evidence (M3)`.

Before Milestone 4, apply the decision rules to the evidence so far to choose a provisional primary target. The spec's rules are:

1. Most of the five mods have stable NeoForge builds, and the toolchain works.
2. Ties, or near-ties, are broken on expected ecosystem lifetime and porting cost.
3. Any coverage gap is stated per mod, and the trade-off is justified. Beta builds count only if the record says so and explains why.
4. A secondary port candidate is named, chosen so the port experiment exposes real version differences. No version is assumed in advance, and naming one neither schedules the port nor claims support.
5. Rejected options are listed with the reasons.

Record the provisional choice in the Decision Log. If Milestone 4 fails on that target, choose again and repeat Milestone 4.

Milestone 4, smoke prototype. Create `prototypes/PLAT-01-smoke/` inside the worktree with the files described under "Interfaces and Dependencies". Then, using the root wrapper:

1. resolve dependencies and compile, with `./gradlew -p prototypes/PLAT-01-smoke build`;
2. run the dedicated server through MDG's `runServer` task with `-Dplat01.smoke.autostop=true`;
3. confirm the marker line `PLAT-01 smoke: server started` appears, then confirm the server halts and the Gradle command exits with code 0.

The requester has accepted the Minecraft EULA (see the Decision Log). If the server refuses to start because `eula.txt` is missing or says `eula=false`, write `eula=true` into `prototypes/PLAT-01-smoke/runs/server/eula.txt` (or the run directory the log names), rerun, and note this in the evidence.

Record in the evidence file:

- operating system, JDK, Gradle, MDG and NeoForge versions;
- the exact commands;
- a short excerpt of the log;
- every workaround needed.

The repository-local Gradle home and the JVM proxy settings count as workarounds: describe them, but never write the proxy credentials into any file. If a step fails, record the failure precisely; a failure is a finding. Optionally repeat the smoke test on the secondary candidate by copying the directory and changing the versions. Do not commit the prototype. Commit the evidence as `PLAT-01: smoke prototype results (M4)`.

Milestone 5, decision record. Write `docs/decisions/PLAT-01-platform-target.md`. It starts with the line `Roadmap node: PLAT-01 (status in docs/roadmap.md).` and has no status line. Follow `docs/decisions/README.md`, with these sections:

- Context;
- Options considered (the shortlist, and the excluded candidates with their reasons);
- Evidence (summary tables, linking to `PLAT-01-evidence.md`);
- Decision (primary target, secondary port candidate, JDK, Gradle and MDG versions);
- Rejected alternatives;
- Consequences (the exact edits to architecture §2 and §11, and any proposed roadmap changes);
- Appendix: the full contents of every prototype file and the commands to reproduce the smoke test.

Commit as `PLAT-01: decision record (M5)`.

Milestone 6, consequences and hand-off. Edit `docs/architecture.md`:

- In §2, update the "Game target", "Core language" (JDK) and "Build" rows to match the decision, and name the secondary port candidate in the "Second version, other loaders" row, which stays deferred. In the Status column, say that the target was confirmed or changed by PLAT-01, and link the record.
- In §11, under "Resource interfaces", name the interfaces of the chosen target in place of the note that PLAT-01 confirms them.

Do not change anything else in that file. Commit as `PLAT-01: update architecture for platform decision (M6)`.

If the decision changes the roadmap, for example the PLAT-01 title or a node's scope or dependencies, write the exact proposed edit and changelog entry in the record's Consequences section and tell the requester. Do not edit `docs/roadmap.md`.

Delete `prototypes/PLAT-01-smoke/`, after confirming that the record's appendix holds its files. Merge `main` into the node branch again and rerun the checks in "Validation and Acceptance". Update this ExecPlan (Progress, and Outcomes with the model tier used and the number of requester interventions), commit, and report to the requester for acceptance. The requester accepts, merges, moves this file to `docs/exec-plans/completed/` and sets PLAT-01 to `done`.


## Concrete Steps

Unless stated otherwise, every command runs in the worktree root:

    /Users/aarush/dev/space-mod/.claude/worktrees/PLAT-01-platform-target

Start of implementation (once only). By now the requester has approved the documents and the launcher has started this session and recorded `in-progress`; do not edit the roadmap. Bring `main` into the node branch, so that the current documents and the approved spec are present:

    git merge main

`main` holds the approved copy of the spec. If the merge reports a conflict in it, keep `main`'s version. If the sandbox refuses the merge (it protects some files under `.claude/`), stop and report the exact command and error to the requester. Then find the contract revision, record it near the top of this file as `Contract revision:` followed by the full commit hash, and commit:

    git log -1 --format=%H main -- docs/tasks/PLAT-01-platform-target.md

Environment for every Gradle command in this sandbox. Set it once per shell command; nothing persists between commands. The proxy values are derived at run time from `HTTPS_PROXY` and must never be written to a file. This snippet alone is not enough for Milestone 4, and Gradle's daemon log records these values: use the `gw.sh` script in the decision record's appendix, which also sets the Java temporary directory and deletes that log.

    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
    export GRADLE_USER_HOME="$PWD/.gradle-home"
    P="${HTTPS_PROXY#http://}"; CRED="${P%@*}"; HP="${P#*@}"
    export JAVA_TOOL_OPTIONS="-Djava.net.preferIPv4Stack=true \
      -Dhttps.proxyHost=${HP%:*} -Dhttps.proxyPort=${HP#*:} -Dhttp.proxyHost=${HP%:*} -Dhttp.proxyPort=${HP#*:} \
      -Dhttps.proxyUser=${CRED%%:*} -Dhttps.proxyPassword=${CRED#*:} -Dhttp.proxyUser=${CRED%%:*} -Dhttp.proxyPassword=${CRED#*:} \
      -Djdk.http.auth.tunneling.disabledSchemes= -Djdk.http.auth.proxying.disabledSchemes="

If a candidate needs a JDK newer than 21 (Milestone 1 tells you), check whether one is installed under `/Library/Java/JavaVirtualMachines/`. If none is, Gradle's toolchain resolver can download one (the root `settings.gradle.kts` uses the foojay resolver); allow `api.foojay.io` and the download host it reports. Otherwise ask the requester to install it. Record which route was used.

Network hosts. The sandbox allows outgoing connections per command, so list the hosts each command needs:

- Gradle wrapper: `services.gradle.org`, `downloads.gradle.org`, `github.com`, `*.githubusercontent.com`.
- MDG and NeoForge: `maven.neoforged.net`, `plugins.gradle.org`, `plugins-artifacts.gradle.org`, `repo.maven.apache.org`, `repo1.maven.org`.
- Minecraft itself: `piston-meta.mojang.com`, `piston-data.mojang.com`, `launchermeta.mojang.com`, `libraries.minecraft.net`, `resources.download.minecraft.net`.
- Survey: `api.modrinth.com`, `modrinth.com`, `www.curseforge.com`, `docs.neoforged.net`.

If a connection is still refused, the refusal names the host; add it and rerun.

Expected check of the environment:

    $ ./gradlew --version
    Gradle 9.9.4
    ...
    Launcher JVM:  21.0.13.1 (Eclipse Adoptium 21.0.13.1+2-LTS)

Example survey query (Milestone 2):

    curl -s -G 'https://api.modrinth.com/v2/project/mekanism/version' \
      --data-urlencode 'loaders=["neoforge"]' --data-urlencode 'game_versions=["1.21.1"]' \
      | python3 -c 'import json,sys; v=json.load(sys.stdin)[0]; print(v["version_number"], v["version_type"], v["date_published"])'

Smoke prototype (Milestone 4):

    ./gradlew -p prototypes/PLAT-01-smoke build
    ./gradlew -p prototypes/PLAT-01-smoke runServer
    echo "exit code: $?"

Expected, abridged:

    BUILD SUCCESSFUL
    ...
    [Server thread/INFO] ... Done (…s)! For help, type "help"
    [Server thread/INFO] [plat01smoke/]: PLAT-01 smoke: server started
    [Server thread/INFO] ... Stopping server
    BUILD SUCCESSFUL
    exit code: 0

The exact log format differs between versions. What matters is that the marker line appears after loading finishes, the server reports stopping, and the exit code is 0.

Checkpoint commits: stage only the named documents, for example `git add docs/decisions/PLAT-01-evidence.md`. Never stage `prototypes/`, `.gradle-home/` or `build/` output. Check with `git status --short` before each commit.


## Validation and Acceptance

There are no code tests for this node. The requester checks the task spec's acceptance criteria:

- `docs/decisions/PLAT-01-platform-target.md` exists and covers, for each shortlisted candidate:
  - NeoForge release state;
  - JDK;
  - MDG and Gradle compatibility;
  - the resource interfaces;
  - all five mods, each with version, channel, date and source;
  - the ecosystem signals.

  Any missing item is explained.
- Every excluded candidate has a reason. Every factual claim has a dated source.
- The primary target and the secondary port candidate are named, and the five decision rules are visibly applied.
- The smoke test can be reproduced: following the appendix on a clean checkout of the node branch (recreate the prototype files, then run the commands it lists) gives the marker line and exit code 0. In the sandbox this takes the extra steps in the appendix; the plain commands for an unrestricted machine have not been run.
- `docs/architecture.md` §2 and §11 match the decision, and nothing else in it changed. Check with `git diff main...HEAD -- docs/architecture.md`.
- Any roadmap change is written as a proposal in the record and has not been applied on the node branch. Check with `git diff main...HEAD -- docs/roadmap.md`, which should be empty.

The implementer runs these checks before handing off. Also run `git status --short`: it must show no untracked `prototypes/` directory at hand-off. Run `./gradlew :core:test` to confirm that the node changed nothing in the core build. Run `tools/harness/check-invariants PLAT-01 --stage acceptance` and report its findings; items it marks for review are for the requester and are not passes.


## Idempotence and Recovery

The survey queries only read, so they can be rerun at any time; a rerun on a later day must update the accessed dates. The prototype directory can be deleted and recreated from the appendix. `./gradlew -p prototypes/PLAT-01-smoke clean` removes its build output, and deleting `.gradle-home/` clears the local Gradle cache (both are ignored by Git). A failed server run leaves files only under `prototypes/PLAT-01-smoke/runs/`, which can be deleted.

If the spec cannot be met, for example because no candidate's toolchain works or the evidence cannot be obtained, record the evidence in Surprises & Discoveries and add a change request to the Decision Log, headed `CR-<n> (proposed)`, with the affected spec section, the problem, the evidence, the proposed wording and the affected artifacts (`docs/verification/README.md` §2). Commit it on the node branch. Then stop and ask the requester to mark PLAT-01 `blocked` with that request as the reason; a session in a node worktree does not commit to `main`.


## Artifacts and Notes

The node will produce, all on branch `node/PLAT-01-platform-target`:

- `docs/decisions/PLAT-01-evidence.md`: raw dated evidence (committed).
- `docs/decisions/PLAT-01-platform-target.md`: the decision record (committed).
- Edits to `docs/architecture.md` §2 and §11 (committed).
- This ExecPlan, kept current (committed).
- `prototypes/PLAT-01-smoke/`: throw-away, never committed, deleted at hand-off.


## Interfaces and Dependencies

No production code or dependency is added to the repository. The prototype uses only NeoForge (through ModDevGradle) and has no third-party mods.

The prototype's files, all under `prototypes/PLAT-01-smoke/`, are the following. Versions in angle brackets come from Milestones 1 and 3.

`settings.gradle`:

    pluginManagement { repositories { gradlePluginPortal(); maven { url = 'https://maven.neoforged.net/releases' } } }
    rootProject.name = 'plat01-smoke'

`build.gradle`:

    plugins { id 'java'; id 'net.neoforged.moddev' version '<MDG version>' }
    java { toolchain { languageVersion = JavaLanguageVersion.of(<required JDK>) } }
    neoForge {
        version = '<NeoForge version>'
        runs { server { server(); programArgument '--nogui'; systemProperty 'plat01.smoke.autostop', 'true' } }
        mods { plat01smoke { sourceSet sourceSets.main } }
    }

`src/main/resources/META-INF/neoforge.mods.toml`: the minimum mod metadata for mod ID `plat01smoke`. That means `modLoader="javafml"`, a `loaderVersion` range, `license="All Rights Reserved"`, and a `[[mods]]` entry with `modId`, `version="0.0.1"` and `displayName`. Check the required fields against the template in NeoForge's MDK for the chosen version, and record any that differ.

`src/main/java/plat01smoke/SmokeMod.java`: one class annotated `@Mod("plat01smoke")`. Its constructor registers a listener on `NeoForge.EVENT_BUS` for `net.neoforged.neoforge.event.server.ServerStartedEvent`, or that event's equivalent on the chosen version (record the name used). The listener logs `PLAT-01 smoke: server started` and, if `Boolean.getBoolean("plat01.smoke.autostop")` is true, calls `event.getServer().halt(false)`. If `halt` does not exist or does not exit cleanly on the chosen version, use the nearest public stop method and record it.

The ModDevGradle DSL above follows its README for 2.x. If the version you use names things differently (for example `runs`, `server()` or `mods`), follow its README and record the difference.


---

Revision note (2026-12-14, planning agent): updated to match the roadmap, vision, architecture and verification policy revised on `main`, at the requester's request. Purpose, Progress, Context, Milestones 2, 3, 5 and 6, Concrete Steps, Validation, Recovery, Artifacts and the Decision Log changed; the reasons are in the Decision Log entry dated 2026-12-14. The smoke prototype design and the sandbox environment notes are unchanged.

Revision note (2026-12-14, planning agent): decision rule 4 and the Decision Log now state that no secondary port version is assumed and that naming one is evidence only, matching the spec.
