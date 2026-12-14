# PLAT-01 evidence: platform target

Roadmap node: PLAT-01 (status in docs/roadmap.md). Supporting data for [PLAT-01-platform-target.md](PLAT-01-platform-target.md). All access dates are 2026-12-14 (UTC). A release existing shows that it is available, not that it is compatible; nothing here was tested except where the smoke prototype section says so.

## 1. Candidate inventory (M1)

### Observed

Sources: NeoForge build list `https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml`; build dates are the `Last-Modified` header of each build's `.pom` under `https://maven.neoforged.net/releases/net/neoforged/neoforge/<version>/`; Java version is `javaVersion.majorVersion` in the per-version JSON linked from `https://piston-meta.mojang.com/mc/game/version_manifest_v2.json`. Accessed 2026-12-14. "Stable" means the NeoForge version has no `-beta` suffix.

| Minecraft | MC released | Java | NeoForge builds | Latest build (date) | Channel | Builds in last 90 days |
| --- | --- | --- | --- | --- | --- | --- |
| 1.21.1 | 2024-08-08 | 21 | 263 | 21.1.268 (2026-11-26) | stable | 16 |
| 1.21.2 | 2024-10-22 | 21 | 2 | 21.2.1-beta (2024-10-23) | beta only | 0 |
| 1.21.3 | 2024-10-23 | 21 | 99 | 21.3.100 (2026-10-15) | stable | 1 |
| 1.21.4 | 2024-12-03 | 21 | 158 | 21.4.161 (2026-10-15) | stable | 1 |
| 1.21.5 | 2025-03-25 | 21 | 99 | 21.5.101 (2026-10-15) | stable | 1 |
| 1.21.6 | 2025-06-17 | 21 | 21 | 21.6.20-beta (2025-06-26) | beta only | 0 |
| 1.21.7 | 2025-06-30 | 21 | 26 | 21.7.25-beta (2025-07-16) | beta only | 0 |
| 1.21.8 | 2025-07-17 | 21 | 56 | 21.8.57 (2026-10-15) | stable | 1 |
| 1.21.9 | 2025-09-30 | 21 | 17 | 21.9.16-beta (2025-10-07) | beta only | 0 |
| 1.21.10 | 2025-10-07 | 21 | 63 | 21.10.64 (2025-12-03) | stable | 0 |
| 1.21.11 | 2025-12-09 | 21 | 46 | 21.11.48 (2026-10-15) | stable | 1 |
| 26.1 | 2026-03-24 | 25 | 18 | 26.1.0.19-beta (2026-03-31) | beta only | 0 |
| 26.1.1 | 2026-04-01 | 25 | 14 | 26.1.1.15-beta (2026-04-08) | beta only | 0 |
| 26.1.2 | 2026-04-09 | 25 | 128 | 26.1.2.130 (2026-11-24) | stable | 19 |
| 26.2 | 2026-06-16 | 25 | 94 | 26.2.0.95 (2026-11-17) | stable | 5 |
| 26.3 | 2026-09-15 | 25 | 115 | 26.3.0.119 (2026-12-02) | stable | 115 |
| 26.4 | 2026-12-08 | 25 | 33 | 26.4.0.33-beta (2026-12-14) | beta only | 33 |

The NeoForge version lines for 1.21.3, 1.21.4, 1.21.5, 1.21.8 and 1.21.11 all have their latest build dated 2026-10-15.

### Shortlist

Shortlisted: **1.21.1, 26.1.2, 26.3, 26.4**. Exclusions rest on this table and on section 2.

| Excluded | Reason |
| --- | --- |
| 1.21.2 | Two beta NeoForge builds, none since 2024-10-23. No NeoForge build of any representative mod. |
| 1.21.3, 1.21.4, 1.21.5 | No NeoForge build of any representative mod. One NeoForge build each in the last 90 days. |
| 1.21.6, 1.21.9 | Beta-only NeoForge. No NeoForge build of any representative mod. |
| 1.21.7 | Beta-only NeoForge. Only CC: Tweaked, alpha. |
| 1.21.8, 1.21.11 | Only CC: Tweaked, alpha. |
| 1.21.10 | No NeoForge build of any representative mod. |
| 26.1, 26.1.1 | Patch releases superseded by 26.1.2. Beta-only NeoForge. No representative mod builds. |
| 26.2 | Same mod coverage as 26.3 (AE2 alpha, CC: Tweaked alpha), and 5 NeoForge builds in the last 90 days against 115. It has more Modrinth modpacks than 26.3 (65 against 35), which does not change its coverage. |

26.4 is kept although it is beta-only and has no representative mod, so that the newest line is compared.

## 2. Representative mods and ecosystem (M2)

### Observed

Source: Modrinth API, `https://api.modrinth.com/v2/project/<slug>/version?loaders=["neoforge"]`, filtered by game version, newest by publication date. Slugs `create`, `mekanism`, `ae2`, `immersiveengineering`, `cc-tweaked` resolved to Create, Mekanism, Applied Energistics 2, Immersive Engineering and CC: Tweaked. A "release" build is one with Modrinth `version_type` = release.

| Mod | Minecraft | Newest NeoForge build | Channel | Published | Source |
| --- | --- | --- | --- | --- | --- |
| Create | 1.21.1 | 6.0.10+mc1.21.1 | release | 2026-04-21 | <https://modrinth.com/mod/create/version/UjX6dr61> |
| Create | 26.1.2 | no NeoForge build found | — | — | <https://modrinth.com/mod/create/versions> |
| Create | 26.3 | no NeoForge build found | — | — | <https://modrinth.com/mod/create/versions> |
| Create | 26.4 | no NeoForge build found | — | — | <https://modrinth.com/mod/create/versions> |
| Mekanism | 1.21.1 | 10.7.19.85 | release | 2026-04-10 | <https://modrinth.com/mod/mekanism/version/5KzzycBT> |
| Mekanism | 26.1.2 | no NeoForge build found | — | — | <https://modrinth.com/mod/mekanism/versions> |
| Mekanism | 26.3 | no NeoForge build found | — | — | <https://modrinth.com/mod/mekanism/versions> |
| Mekanism | 26.4 | no NeoForge build found | — | — | <https://modrinth.com/mod/mekanism/versions> |
| Applied Energistics 2 | 1.21.1 | 19.2.20 | release | 2026-11-18 | <https://modrinth.com/mod/ae2/version/7Ac6mXbf> |
| Applied Energistics 2 | 26.1.2 | 26.1.15-beta | beta | 2026-12-08 | <https://modrinth.com/mod/ae2/version/tKmqRaSn> |
| Applied Energistics 2 | 26.3 | 26.3.3-alpha | alpha | 2026-12-08 | <https://modrinth.com/mod/ae2/version/xByGLM4z> |
| Applied Energistics 2 | 26.4 | no NeoForge build found | — | — | <https://modrinth.com/mod/ae2/versions> |
| Immersive Engineering | 1.21.1 | 12.4.2-194 | release | 2025-07-05 | <https://modrinth.com/mod/immersiveengineering/version/uNRARSH2> |
| Immersive Engineering | 26.1.2 | no NeoForge build found | — | — | <https://modrinth.com/mod/immersiveengineering/versions> |
| Immersive Engineering | 26.3 | no NeoForge build found | — | — | <https://modrinth.com/mod/immersiveengineering/versions> |
| Immersive Engineering | 26.4 | no NeoForge build found | — | — | <https://modrinth.com/mod/immersiveengineering/versions> |
| CC: Tweaked | 1.21.1 | 1.122.0 | beta | 2026-11-19 | <https://modrinth.com/mod/cc-tweaked/version/2jhB1Ii4> |
| CC: Tweaked | 26.1.2 | 1.120.0 | alpha | 2026-06-15 | <https://modrinth.com/mod/cc-tweaked/version/AX1iOJxi> |
| CC: Tweaked | 26.3 | 1.122.0 | beta | 2026-11-19 | <https://modrinth.com/mod/cc-tweaked/version/dNPuF2s9> |
| CC: Tweaked | 26.4 | no NeoForge build found | — | — | <https://modrinth.com/mod/cc-tweaked/versions> |

CC: Tweaked has no release-type NeoForge build for any game version in this query (39 alpha, 4 beta). On 1.21.1 it has 18 alpha and 2 beta builds.

Coverage with release builds: 1.21.1 has four of five (all but CC: Tweaked, which is beta). 26.1.2, 26.3 and 26.4 have none. Counting any channel: 1.21.1 five; 26.1.2 and 26.3 two (AE2, CC: Tweaked); 26.4 none.

**Cross-checks.** CurseForge project pages returned HTTP 403 to automated requests (`https://www.curseforge.com/minecraft/mc-mods/create/files` and `.../mekanism/files`), so no CurseForge figure is used. The projects' own Maven repositories were read instead:

| Mod | Repository metadata | Finding |
| --- | --- | --- |
| Create | `https://maven.createmod.net/com/simibubi/create/create-<mc>/maven-metadata.xml` | Present for 1.21.1; HTTP 404 for 1.21.4, 1.21.11, 26.1.2, 26.3. |
| Mekanism | `https://modmaven.dev/mekanism/Mekanism/maven-metadata.xml` | Newest is 1.21.1-10.7.19.85; nothing for a later game version. |
| Immersive Engineering | `https://maven.blamejared.com/blusunrize/immersiveengineering/ImmersiveEngineering/maven-metadata.xml` | Newest is 1.21.1-12.4.3-pre.15; nothing for a later game version. |
| AE2 | `https://repo1.maven.org/maven2/org/appliedenergistics/appliedenergistics2/maven-metadata.xml` | 19.2.x (1.21.1), 26.1.x, 26.2.1-alpha, 26.3.x-alpha. |
| CC: Tweaked | `https://maven.squiddev.cc/cc/tweaked/cc-tweaked-<mc>-forge/maven-metadata.xml` | 1.122.0 newest for 1.21.1 and 26.3; 1.120.0 for 26.1.2; 1.117.1 for 1.21.11. |

**Porting activity** (GitHub API, branch lists and branch head commit dates):

- `mekanism/Mekanism`: default branch `26.3`; branches `26.1` to `26.4`. Head commits: `26.3` and `26.4` on 2026-12-13, `1.21.x` on 2026-11-17.
- `Creators-of-Create/Create`: default branch `mc1.21.1/dev`, head 2026-12-13. No branch for a later game version.
- `BluSunrize/ImmersiveEngineering`: default branch `1.21.1`, head 2025-08-18. No branch for a later game version.
- `AppliedEnergistics/Applied-Energistics-2`: branches include `26.1` and `26.4`.
- `cc-tweaked/CC-Tweaked`: branches `mc-26.1`, `mc-26.2`, `mc-26.3`.

### Ecosystem signals

Modrinth search API, `https://api.modrinth.com/v2/search` with facets for project type, `categories:neoforge` and the game version; the figure is `total_hits`. These are indicators, not measurements: a project can list several versions, and Modrinth is only one distribution site.

| Minecraft | NeoForge modpacks | NeoForge mods |
| --- | --- | --- |
| 1.21.1 | 2364 | 23465 |
| 1.21.2 | 13 | 6244 |
| 1.21.3 | 34 | 6964 |
| 1.21.4 | 79 | 9953 |
| 1.21.5 | 63 | 8162 |
| 1.21.6 | 35 | 7192 |
| 1.21.7 | 36 | 7205 |
| 1.21.8 | 68 | 9725 |
| 1.21.9 | 11 | 7026 |
| 1.21.10 | 48 | 7855 |
| 1.21.11 | 86 | 8999 |
| 26.1 | 17 | 7006 |
| 26.1.1 | 19 | 6731 |
| 26.1.2 | 76 | 9542 |
| 26.2 | 65 | 7972 |
| 26.3 | 35 | 6970 |
| 26.4 | 10 | 2718 |

### Moving-block and aircraft mods (non-binding input to VEH-01)

Same Modrinth version query, after searches for "ships", "moving structures", "aircraft", "airship contraption" and "valkyrien". None of these is a dependency and none affects the decision.

| Mod | 1.21.1 | 26.1.2 | 26.3 | 26.4 |
| --- | --- | --- | --- | --- |
| Create (contraptions) | 6.0.10 release | none | none | none |
| Create Aeronautics (`create-aeronautics`) | 1.3.3 release, 2026-11-20 | none | none | none |
| Sable (`sable`, moving sub-level library) | 2.0.6 release, 2026-10-03 | none | none | none |
| Immersive Aircraft (`immersive-aircraft`) | 1.7.0 release, 2026-10-17 | 1.7.0 release, 2026-10-18 | none | none |
| Man of Many Planes (`man-of-many-planes`) | 0.2.3 release, 2026-10-10 | 0.2.3 release, 2026-10-10 | none | none |
| Valkyrien Skies (`valkyrien-skies`) | none | none | none | none |

Sources: `https://modrinth.com/mod/<slug>/versions`. An unofficial Valkyrien Skies port (`valkyrien-skies-unnof-port`) appeared in the 1.21.1 search results.

## 3. Toolchain and resource interfaces (M3)

### Observed: toolchain

| Minecraft | NeoForge | Java | ModDevGradle in MDK | Gradle in MDK |
| --- | --- | --- | --- | --- |
| 1.21.1 | 21.1.268 | 21 | 2.0.150 | 9.2.1 |
| 26.1.2 | 26.1.2.130 | 25 | 2.0.150 | 9.2.1 |
| 26.3 | 26.3.0.119 | 25 | 2.0.150 | 9.2.1 |
| 26.4 | 26.4.0.25-beta | 25 | 2.0.150 | 9.2.1 |

Sources: `https://raw.githubusercontent.com/NeoForgeMDKs/MDK-<mc>-ModDevGradle/main/` (`build.gradle`, `gradle.properties`, `gradle/wrapper/gradle-wrapper.properties`). Accessed 2026-12-14.

- ModDevGradle 2.0.150 is the latest version in `https://maven.neoforged.net/releases/net/neoforged/moddev-gradle/`; its jar is dated 2026-12-08.
- Its README (`https://raw.githubusercontent.com/neoforged/ModDevGradle/main/README.md`) states compatibility with Gradle 8.8. It does not name Gradle 9.9.4 or give a supported range.
- ModDevGradle's own repository builds with Gradle 8.14.5 (`https://raw.githubusercontent.com/neoforged/ModDevGradle/main/gradle/wrapper/gradle-wrapper.properties`).

**Inferred:** the MDKs use the same plugin version for all four lines, so the choice of game version does not constrain the Gradle wrapper. Whether 9.9.4 works is tested in section 4.

### Observed: resource interfaces

Source: `neoforge-<version>-sources.jar` for 21.1.268, 26.1.2.130, 26.3.0.119 and 26.4.0.33-beta, from `https://maven.neoforged.net/releases/net/neoforged/neoforge/<version>/`. Accessed 2026-12-14.

| Minecraft | `IItemHandler`, `IFluidHandler`, `IEnergyStorage` | `ResourceHandler`, `EnergyHandler`, `Transaction` |
| --- | --- | --- |
| 1.21.1 | present | absent |
| 26.1.2 | present, `@Deprecated(since = "1.21.9", forRemoval = true)`; `IItemHandler.of(ResourceHandler)` adapts the new form to the old | present |
| 26.3 | absent | present |
| 26.4 | absent | present |

Differences in meaning, from the Javadoc in those jars:

| | 1.21.1 | Transfer API (26.x) |
| --- | --- | --- |
| Dry run | A `simulate` flag (items, energy) or `FluidAction.SIMULATE` on each call. | No flag. Changes happen inside a `Transaction`; closing it without `commit()` rolls them back. |
| Atomicity | None across calls. A simulated result is not a reservation. | A root transaction commits or reverts every change in it; transactions nest, and are bound to one thread. |
| What is transferred | `ItemStack`, `FluidStack`, or an `int` of energy. Item insert returns the remainder; fluid fill and energy return the amount accepted. | An immutable resource (`ItemResource`, `FluidResource`) plus an amount. `insert` and `extract` return the amount moved. Amounts can be read as `long`. |
| Implementer duty | Honour the flag. | State must be transaction-aware, for example by subclassing `SnapshotJournal`. |
| Capabilities | `Capabilities.ItemHandler`, `FluidHandler`, `EnergyStorage` | `Capabilities.Item`, `Fluid`, `Energy` |

**Inferred:** the transaction model can express the 1.21.1 operations (a simulation is a transaction that is not committed), but the reverse is not true. An internal resource operation that separates "propose" from "apply", and does not assume a simulated result still holds later, translates to both.

## 4. Toolchain smoke prototype (M4)

Run on 2026-12-14 on the provisional primary target, 1.21.1. The prototype's files and the commands are in the appendix of [the decision record](PLAT-01-platform-target.md).

| Item | Version |
| --- | --- |
| Operating system | macOS 26.6.2 (25G83), arm64 |
| JDK | Eclipse Temurin 21.0.13.1+2 |
| Gradle | 9.9.4 (the repository wrapper) |
| ModDevGradle | 2.0.150 |
| NeoForge | 21.1.268 (FML 4.0.45) |

### Observed

Run from removed `build/` and `run/` directories of the prototype; the Gradle and NeoForm Runtime caches in `.gradle-home/` were kept.

1. `build`: exit 0 (dependencies resolved, mod class compiled).
2. `runServer -x downloadAssets`: exit 0. The server loaded, the marker line was logged, and the server stopped and saved:

        [main/INFO] ModLauncher running: args [--launchTarget, forgeserverdev, ..., --fml.mcVersion, 1.21.1, --fml.neoForgeVersion, 21.1.268, ...]
        [Server thread/INFO] Starting minecraft server version 1.21.1
        [Server thread/INFO] Starting Minecraft server on *:25565
        [Server thread/INFO] Done (2.661s)! For help, type "help"
        [Server thread/INFO] PLAT-01 smoke: server started
        [Server thread/INFO] Stopping server
        [Server thread/INFO] ThreadedAnvilChunkStorage: All dimensions are saved

No `eula.txt` was needed or written: the development run started without one.

Gradle 9.9.4 worked although the NeoForge MDK templates ship 9.2.1.

### Workarounds

All of these come from the restricted environment the test ran in (outgoing traffic through an authenticating proxy; writes and some system calls blocked). **Assumed, not tested:** none is needed on an unrestricted machine.

| Symptom | Workaround |
| --- | --- |
| `java` on `PATH` is a macOS stub | Set `JAVA_HOME`. |
| `~/.gradle` is not writable | `GRADLE_USER_HOME=<worktree>/.gradle-home`. |
| The JVM ignores `HTTPS_PROXY` | Proxy host, port and credentials in `JAVA_TOOL_OPTIONS`, derived from the environment at run time. |
| Java temporary directory not writable (`transformSources`: `FileSystemException: Operation not permitted`) | `-Djava.io.tmpdir=$TMPDIR`. |
| NeoForm Runtime 2.0.31 downloads with a Java `HttpClient` that has no proxy authenticator (`HTTP Status Code 407`) | Download the Minecraft version manifests, jars and mappings with `curl` into its cache, verifying SHA-1. |
| `downloadAssets`, a dependency of `runServer`, fails the same way | `-x downloadAssets`, and a placeholder `build/moddev/minecraft_assets.properties`, which `prepareServerRun` requires. A dedicated server does not use client assets. |
| Gradle daemon logs record `JAVA_TOOL_OPTIONS`, proxy password included | Stop the daemon and delete the logs after each run. |

Harmless messages seen: Gradle could not start file watching (FSEvents), the LAN broadcast was refused, and the request for Mojang's public keys failed (`UnknownHostException`).

The smoke test was not run on the secondary port candidate. It needs JDK 25, which is not installed here.
