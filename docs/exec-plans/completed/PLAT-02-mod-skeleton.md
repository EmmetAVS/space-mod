# Create the NeoForge mod project and keep the simulation core free of game code

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node PLAT-02 (`docs/roadmap.md`). The binding requirements are in `docs/tasks/PLAT-02-mod-skeleton.md`, cited here as R1 to R8. That file wins over this one. The implementer never edits it; a requirement that proves wrong or infeasible is recorded here as `CR-<n> (proposed)` with evidence, and dependent work stops.

Contract revision: `c0b51dd08d5ef6a19dde303bc8d00bca2847bc34`.

## Purpose / Big Picture

Today the repository holds only a plain Java library, `core`, for orbital mechanics. There is no Minecraft mod. After this work a developer can start a Minecraft client or a dedicated server with a mod called Space Mod loaded, run an automated in-game test from the command line, and rely on the build to refuse any change that makes `core` depend on Minecraft. The mod does nothing else yet. Every later gameplay node starts from this skeleton.

## Progress

- [x] (2026-12-14) Planning: task spec and this ExecPlan drafted.
- [x] (2026-12-14) Contract revision recorded.
- [x] (2026-12-14) Milestone 1: `mod` project builds and a dedicated server loads the mod.
- [x] (2026-12-14) Milestone 2: core boundary check, with both violations demonstrated.
- [x] (2026-12-14) Milestone 3: GameTest runs headlessly, with a failing test and a zero-test run demonstrated.
- [x] (2026-12-14) Milestone 4: full run, evidence, candidate C1.
- [ ] Requester: client check (R4).

## Surprises & Discoveries

With no GameTest registered, the GameTest server logs `java.lang.IllegalArgumentException: No test functions were given!` under `Failed to start the minecraft server`, then exits 0, and Gradle reports `BUILD SUCCESSFUL`.

Typed `stop` did not reach `runServer` as first written: the server was still running 75 seconds after the input was sent. With `standardInput` set, the same input ended it with `BUILD SUCCESSFUL`.

Facts inherited from PLAT-01's throw-away server test on this machine (`docs/decisions/PLAT-01-evidence.md` section 4) are in Context and Orientation.

## Decision Log

- Decision: the mod project is named `mod` and lives in `mod/`.
  Rationale: the architecture document calls this side of the boundary "mod". A loader-specific name would suggest a second loader project that is not planned.
  Date/Author: 2026-12-14, planning agent.

- Decision: `mod` does not depend on `core` yet.
  Rationale: embedding `core` in the shipped jar is PLAT-03's work, and `core` is still being built by CORE-01.
  Date/Author: 2026-12-14, planning agent.

- Decision: the boundary check is a Gradle task in its own script, `gradle/core-boundary.gradle.kts`, applied by one line at the end of `core/build.gradle.kts`. No bytecode analysis library.
  Rationale: CORE-01 is in progress and changes the middle of `core/build.gradle.kts`; a one-line addition at the end merges cleanly. The compiler already rejects game classes that are not on the classpath, so the check mainly guards the dependency list and gives a clear message.
  Date/Author: 2026-12-14, planning agent.

- Decision: the boundary check covers every source set and declared configuration, not only `main`, `test` and `jmh`, and also looks for game class files inside resolved non-project artifacts. The comment stripper skips string and character literals.
  Rationale: R3 says "any source set" and "the artifacts that provide them". A game jar added with `files(...)` or republished under other coordinates has no game group; a literal such as `"http://..."` would otherwise hide the rest of its line. References written with unicode escapes are not detected by the source scan.
  Date/Author: 2026-12-14, implementation agent.

- Decision: `runGameTestServer` deletes its log before launching and fails unless the new log reports at least one completed test. The GameTest server runs in its own directory, `mod/run/gametest`.
  Rationale: with no tests, NeoForge 21.1.268 exits 0 (see Surprises), which R6 forbids. The separate directory keeps other runs from writing the log that is checked.
  Date/Author: 2026-12-14, implementation agent.

- Decision: `runServer` sets `standardInput = System.in`.
  Rationale: without it a typed `stop` never reaches the server, so a developer could only kill it, which does not give the exit code 0 that R5 requires. The `-PsmokeStop` switch stays for unattended runs.
  Date/Author: 2026-12-14, implementation agent.

- Decision: the server smoke run stops itself when the Java system property `spacemod.smoke.autostop` is `true`, set only by passing `-PsmokeStop` to Gradle.
  Rationale: Gradle does not forward typed input to the server by default, so an agent cannot type `stop`. PLAT-01 used the same method.
  Date/Author: 2026-12-14, planning agent.

- Decision: the GameTest lives in the mod's main source set.
  Rationale: it is one tiny test, and a separate source set adds build configuration for no present benefit. Revisit when tests grow.
  Date/Author: 2026-12-14, planning agent.

- Decision: mod ID `spacemod`, temporary; license "All Rights Reserved".
  Rationale: chosen by the requester during planning. The requester will rename the ID later.
  Date/Author: 2026-12-14, requester via planning agent.

## Outcomes & Retrospective

Candidate C1 (2026-12-14) meets R1 to R3 and R5 to R8 as far as the implementer can show; R4 waits for the requester's client check. Model tier: standard. Candidates: 1. Requester interventions during implementation: none. Lessons: a successful exit code did not mean that tests ran, and a documented way of stopping the server had never been tried.

## Context and Orientation

All paths are relative to the repository root, which for this work is the node's Git worktree (a separate working copy on branch `node/PLAT-02-mod-skeleton`).

`settings.gradle.kts` lists the Gradle projects. It currently applies the foojay toolchain resolver (a plugin that can download a JDK), includes `core`, and includes `acceptance` only if `acceptance/build.gradle.kts` exists. Never read or edit `acceptance/`. `core/build.gradle.kts` is a Java 21 library build with JUnit tests and the JMH benchmark plugin, compiling with `-Werror`. `gradle/libs.versions.toml` is the version catalog, the one file that names dependency versions. There is no root `build.gradle.kts` and no `gradle.properties`.

Terms used below. NeoForge is the mod loader, the layer that lets a mod run inside Minecraft. ModDevGradle (MDG) is NeoForge's Gradle plugin; it downloads and prepares Minecraft and adds tasks that launch it. A run configuration is one such launch setup: client (the game window), dedicated server (headless multiplayer server), or GameTest server. A GameTest is Minecraft's own automated test: the game places a small saved block structure (the structure template) in a test world and runs a Java method against it. The GameTest server is a server that runs all registered GameTests, then exits with the number of failed required tests as its exit code.

The platform is Minecraft 1.21.1, NeoForge 21.1.268, Java 21, Gradle wrapper 9.9.4 and ModDevGradle 2.0.150. PLAT-01 ran a minimal server on exactly these versions here and it worked. It also found the following about agent sandboxes. `java` on the `PATH` is a macOS stub, so set `JAVA_HOME` to `/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home`. `~/.gradle` is not writable, so use `GRADLE_USER_HOME="$PWD/.gradle-home"`, which Git ignores. Network traffic goes through an authenticating proxy that Java does not pick up by itself. MDG's downloader (NeoForm Runtime) cannot authenticate to that proxy at all, so Minecraft's own files must be fetched with `curl` into its cache. Gradle's daemon log records the proxy password, so it must be deleted after every run. These are environment workarounds and are never committed.

## Plan of Work

First, the build. In `gradle/libs.versions.toml` add versions `moddev = "2.0.150"` and `neoforge = "21.1.268"`, and a plugin entry `moddev = { id = "net.neoforged.moddev", version.ref = "moddev" }`. At the very top of `settings.gradle.kts` (Gradle requires this block first) add a `pluginManagement` block whose repositories are `gradlePluginPortal()` and `maven("https://maven.neoforged.net/releases")`, and after `include("core")` add `include("mod")`. Create a root `gradle.properties` with `mod_id=spacemod`, `mod_name=Space Mod` and `mod_version=0.1.0`. Add `mod/run/` to `.gitignore`.

Create `mod/build.gradle.kts`:

    plugins {
        `java-library`
        alias(libs.plugins.moddev)
    }

    java {
        toolchain { languageVersion = JavaLanguageVersion.of(21) }
    }

    val modId = providers.gradleProperty("mod_id").get()

    neoForge {
        version = libs.versions.neoforge.get()
        runs {
            create("client") { client() }
            create("server") {
                server()
                programArgument("--nogui")
                if (providers.gradleProperty("smokeStop").isPresent) {
                    systemProperty("spacemod.smoke.autostop", "true")
                }
            }
            create("gameTestServer") {
                type = "gameTestServer"
                systemProperty("neoforge.enabledGameTestNamespaces", modId)
            }
        }
        mods {
            create(modId) { sourceSet(sourceSets.main.get()) }
        }
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
    }

    tasks.processResources {
        val values = listOf("mod_id", "mod_name", "mod_version")
            .associateWith { providers.gradleProperty(it).get() }
        inputs.properties(values)
        filesMatching("META-INF/neoforge.mods.toml") { expand(values) }
    }

Create `mod/src/main/resources/META-INF/neoforge.mods.toml`. The `${...}` placeholders are filled by `processResources`. It declares only Minecraft and NeoForge as required dependencies (R7).

    modLoader="javafml"
    loaderVersion="[4,)"
    license="All Rights Reserved"

    [[mods]]
    modId="${mod_id}"
    version="${mod_version}"
    displayName="${mod_name}"

    [[dependencies.${mod_id}]]
    modId="neoforge"
    type="required"
    versionRange="[21.1.268,)"
    ordering="NONE"
    side="BOTH"

    [[dependencies.${mod_id}]]
    modId="minecraft"
    type="required"
    versionRange="[1.21.1,1.21.2)"
    ordering="NONE"
    side="BOTH"

Create `mod/src/main/java/spacemod/SpaceMod.java`:

    package spacemod;

    import com.mojang.logging.LogUtils;
    import net.neoforged.fml.common.Mod;
    import net.neoforged.neoforge.common.NeoForge;
    import net.neoforged.neoforge.event.server.ServerStartedEvent;
    import org.slf4j.Logger;

    @Mod(SpaceMod.MOD_ID)
    public final class SpaceMod {
        /** Temporary ID; also in gradle.properties and the data/ folder name. */
        public static final String MOD_ID = "spacemod";
        private static final Logger LOG = LogUtils.getLogger();

        public SpaceMod() {
            LOG.info("Space Mod loaded");
            if (Boolean.getBoolean("spacemod.smoke.autostop")) {
                NeoForge.EVENT_BUS.addListener(
                        (ServerStartedEvent event) -> event.getServer().halt(false));
            }
        }
    }

Second, the boundary check. Create `gradle/core-boundary.gradle.kts` registering a task `checkCoreBoundary` (group `verification`) on the project it is applied to. It does three things and fails with one `GradleException` listing every problem. For each source set (`main`, `test`, `jmh`, obtained from the `SourceSetContainer` extension, since an applied script has no `sourceSets` shortcut), it looks at the declared dependencies (`allDependencies`) of that set's compile and runtime classpath configurations and reports any whose group is or starts with `net.minecraft`, `net.neoforged` or `com.mojang`, and any project dependency whose path is `:mod`. It then resolves the same configurations and applies the same two tests to every resolved component, which catches a game library pulled in indirectly. Finally it reads every `.java` file of every source set, blanks block and line comments while keeping line breaks, and reports `file:line` for every match of `\b(net\s*\.\s*(minecraft|neoforged)|com\s*\.\s*mojang)\b`. Declared problems must be reported before anything is resolved, so that an unresolvable game dependency still produces this message. Make `check` and every `JavaCompile` task of the project depend on the new task. Then append to the end of `core/build.gradle.kts`:

    apply(from = rootProject.file("gradle/core-boundary.gradle.kts"))

Third, the GameTest. Create `mod/src/main/java/spacemod/gametest/SmokeGameTests.java`:

    package spacemod.gametest;

    import net.minecraft.gametest.framework.GameTest;
    import net.minecraft.gametest.framework.GameTestHelper;
    import net.neoforged.fml.ModList;
    import net.neoforged.neoforge.gametest.GameTestHolder;
    import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
    import spacemod.SpaceMod;

    @GameTestHolder(SpaceMod.MOD_ID)
    @PrefixGameTestTemplate(false)
    public final class SmokeGameTests {
        @GameTest(template = "empty")
        public static void modIsLoaded(GameTestHelper helper) {
            if (!ModList.get().isLoaded(SpaceMod.MOD_ID)) {
                helper.fail("Space Mod is not loaded");
            }
            helper.succeed();
        }
    }

The template is the binary file `mod/src/main/resources/data/spacemod/structure/empty.nbt`, a 1×1×1 volume of air in Minecraft's compressed tag format. Generate it once with this script, saved outside the repository as `$TMPDIR/make_template.py`, and commit only the `.nbt` file. 3955 is the data version of Minecraft 1.21.1.

    import gzip, struct, sys

    def text(v):
        b = v.encode()
        return struct.pack('>H', len(b)) + b

    def tag(kind, name, payload):
        return bytes([kind]) + text(name) + payload

    def num(v):
        return struct.pack('>i', v)

    def items(kind, values):
        return bytes([kind]) + num(len(values)) + b''.join(values)

    air = tag(8, 'Name', text('minecraft:air')) + b'\0'
    body = (tag(3, 'DataVersion', num(3955))
            + tag(9, 'size', items(3, [num(1), num(1), num(1)]))
            + tag(9, 'palette', items(10, [air]))
            + tag(9, 'blocks', items(10, []))
            + tag(9, 'entities', items(10, [])))
    data = bytes([10]) + text('') + body + b'\0'
    open(sys.argv[1], 'wb').write(gzip.compress(data, mtime=0))

R6 also requires that a run with no tests does not report success. What NeoForge 21.1.268 does with zero tests has not been checked. Find out in Milestone 3. If it already fails, record the output and change nothing. If it exits 0, make `runGameTestServer` fail when the server log does not report at least one test run, and record the method in the Decision Log.

## Concrete Steps

At the start of implementation, bring in the approved spec and record its revision near the top of this file, then commit:

    git merge main
    git log -1 --format=%H main -- docs/tasks/PLAT-02-mod-skeleton.md

In an agent sandbox, every Gradle command goes through a wrapper script. Save this as `$TMPDIR/gw.sh`; it reads the proxy settings from the environment and writes them to no file itself.

    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
    export GRADLE_USER_HOME="$PWD/.gradle-home"
    P="${HTTPS_PROXY#http://}"; CRED="${P%@*}"; HP="${P#*@}"
    export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=${TMPDIR%/} -Djava.net.preferIPv4Stack=true -Dhttps.proxyHost=${HP%:*} -Dhttps.proxyPort=${HP#*:} -Dhttp.proxyHost=${HP%:*} -Dhttp.proxyPort=${HP#*:} -Dhttps.proxyUser=${CRED%%:*} -Dhttps.proxyPassword=${CRED#*:} -Dhttp.proxyUser=${CRED%%:*} -Dhttp.proxyPassword=${CRED#*:} -Djdk.http.auth.tunneling.disabledSchemes= -Djdk.http.auth.proxying.disabledSchemes="
    set -o pipefail
    ./gradlew "$@" 2>&1 | sed -E 's/(proxy(User|Password)=)[^ ]*/\1<redacted>/g' | grep -v '^Picked up JAVA_TOOL_OPTIONS'
    rc=$?
    ./gradlew --stop >/dev/null 2>&1; rm -f "$GRADLE_USER_HOME"/daemon/*/*.out.log
    exit $rc

Save this as `$TMPDIR/seed.py`; it places Minecraft's downloads in NeoForm Runtime's cache, checking each file's published hash.

    import json, sys, subprocess, hashlib, os
    version, cache = sys.argv[1], sys.argv[2]
    def fetch(url, dest): subprocess.run(['curl', '-fsS', '-m', '300', '-o', dest, url], check=True)
    os.makedirs(cache, exist_ok=True)
    man = f'{cache}/minecraft_launcher_manifest.json'
    fetch('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json', man)
    entry = next(v for v in json.load(open(man))['versions'] if v['id'] == version)
    vj = f'{cache}/minecraft_{version}_version_manifest.json'
    fetch(entry['url'], vj)
    assert hashlib.sha1(open(vj, 'rb').read()).hexdigest() == entry['sha1']
    for name, d in json.load(open(vj))['downloads'].items():
        if name not in ('client', 'server', 'client_mappings', 'server_mappings'): continue
        dest = f"{cache}/minecraft_{version}_{name}.{d['url'].rsplit('.', 1)[1]}"
        fetch(d['url'], dest)
        assert hashlib.sha1(open(dest, 'rb').read()).hexdigest() == d['sha1'], dest
        print('ok', os.path.basename(dest))

Commands that use the network need these hosts allowed: `services.gradle.org`, `downloads.gradle.org`, `github.com`, `*.githubusercontent.com`, `plugins.gradle.org`, `plugins-artifacts.gradle.org`, `repo.maven.apache.org`, `repo1.maven.org`, `maven.neoforged.net`, `piston-meta.mojang.com`, `piston-data.mojang.com`, `launchermeta.mojang.com`, `libraries.minecraft.net`, `resources.download.minecraft.net`. A refusal names any missing host.

The order for the first build, from the worktree root:

    bash "$TMPDIR/gw.sh" :mod:build      # may fail with HTTP 407; it creates the Gradle home
    python3 -I "$TMPDIR/seed.py" 1.21.1 "$PWD/.gradle-home/caches/neoformruntime/artifacts"
    bash "$TMPDIR/gw.sh" :mod:build

Launch tasks also try to download game assets (sounds and textures) through the same downloader. A server needs none, so skip that task and give MDG a placeholder (repeat after any `clean`):

    printf 'assets_root=%s/unused-assets\nasset_index=17\n' "$PWD/mod/build/moddev" > mod/build/moddev/minecraft_assets.properties
    bash "$TMPDIR/gw.sh" :mod:runServer -PsmokeStop -x downloadAssets
    bash "$TMPDIR/gw.sh" :mod:runGameTestServer -x downloadAssets

On an unrestricted machine none of this is needed: set a Java 21 `JAVA_HOME` and run the plain `./gradlew` commands.

## Milestones

Milestone 1 produces a mod that a server can load. Add the build changes, `mod/build.gradle.kts`, the metadata file and `SpaceMod.java`. Run the build, then the server with `-PsmokeStop`. Success is `BUILD SUCCESSFUL`, a log line `Space Mod loaded`, a later line `Done (…s)!`, then `Stopping server`, and exit code 0. Also run `bash "$TMPDIR/gw.sh" :core:build --console=plain` and confirm the output lists no `:mod:` task (R3). Run `:core:tasks` before and after to confirm `test`, `slowTest`, `comparisonTest` and `jmh` are still there (R8). Commit as `PLAT-02: mod project (M1)`.

Milestone 2 makes the boundary enforced. Add the script and the one-line apply, and run `:core:check`: it passes. Then make each violation in turn, run the check, save the output, and undo it. For the source violation add `import net.minecraft.core.BlockPos;` to `core/src/test/java/spacemod/orbit/SmokeTest.java`; `:core:check` must fail naming that file and line. For the dependency violation add `implementation("net.neoforged:neoforge:21.1.268")` to the dependencies of `core/build.gradle.kts`; `:core:check` must fail naming it. Also add a comment mentioning `net.minecraft` and confirm the check still passes. Finish with `git diff --stat` showing no leftover change to `core` beyond the apply line, then commit as `PLAT-02: core boundary check (M2)`.

Milestone 3 adds the in-game test. Add the test class and the generated template and run the GameTest server. Success is a log reporting one test run and all required tests passed, with exit code 0. Then replace `helper.succeed()` with `helper.fail("deliberate")`, rerun, confirm a failing Gradle result, and restore. Then remove the `@GameTest` annotation, rerun to see the zero-test behaviour, apply the guard described in Plan of Work if needed, and restore. Commit as `PLAT-02: headless GameTest (M3)`.

Milestone 4 checks the whole. Run `./gradlew clean build` through the wrapper (recreate the assets placeholder afterwards), then the server and GameTest runs again. Update this plan's living sections and commit. Then create the candidate with an empty commit whose subject is `PLAT-02: candidate C1` and whose message states the contract revision, each command with its result, the outputs of the deliberate violations, the workarounds used, and that R4 was not run by the agent.

## Validation and Acceptance

With plain commands on an unrestricted machine: `./gradlew build` succeeds; `./gradlew :mod:runServer` loads and logs `Space Mod loaded`, and typing `stop` or passing `-PsmokeStop` ends it with exit code 0; `./gradlew :mod:runGameTestServer` reports one passing test and exits 0.

The requester additionally runs `./gradlew :mod:runClient` in this worktree with a Java 21 `JAVA_HOME`, waits for the title screen, opens the Mods list and finds Space Mod with ID `spacemod`, then quits (R4).

## Idempotence and Recovery

Every command can be repeated. `./gradlew clean` removes build output, and `mod/run/` (the server's world and logs) and `.gradle-home/` can be deleted; all are ignored by Git. If a run is interrupted, a server process may hold port 25565; stop only the process the session started. After any interrupted wrapper run, delete `.gradle-home/daemon/*/*.out.log`, which may contain the proxy password. Before each commit run `git status --short` and stage files by name.

## Artifacts and Notes

The shape of a successful server run, from PLAT-01's test on the same versions:

    [Server thread/INFO] Starting minecraft server version 1.21.1
    [Server thread/INFO] Done (2.661s)! For help, type "help"
    [Server thread/INFO] Stopping server
    [Server thread/INFO] ThreadedAnvilChunkStorage: All dimensions are saved

No `eula.txt` was needed for a development run.

## Interfaces and Dependencies

At the end these exist: the Gradle project `:mod` with tasks `runClient`, `runServer` and `runGameTestServer`; the task `:core:checkCoreBoundary`, part of `:core:check`; the class `spacemod.SpaceMod` with `public static final String MOD_ID = "spacemod"`; and the GameTest class `spacemod.gametest.SmokeGameTests`. The only new build dependency is the ModDevGradle plugin, which brings NeoForge and Minecraft into `mod` alone.

A later rename of the mod ID touches `mod_id` in `gradle.properties`, `SpaceMod.MOD_ID`, the folder `mod/src/main/resources/data/spacemod/`, and the `spacemod` package and property names.

Revision note (2026-12-14, implementation agent): recorded progress, the contract revision, three implementation decisions and two discoveries (GameTest exit code with no tests, typed input not forwarded). Where Plan of Work differs from the files, the Decision Log and the files are current: the boundary script covers more than it describes, the GameTest server has its own run directory and a log check, and `runServer` forwards typed input.
