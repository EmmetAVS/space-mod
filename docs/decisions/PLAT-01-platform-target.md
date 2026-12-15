Roadmap node: PLAT-01 (status in docs/roadmap.md).

# PLAT-01: Platform target

The primary target stays **Minecraft 1.21.1 with NeoForge**. The secondary port candidate is **Minecraft 26.3**, recorded as evidence for PLAT-05 only.

Evidence was gathered on 2026-12-14 (UTC). Sources, queries and full tables are in [PLAT-01-evidence.md](PLAT-01-evidence.md). "Observed" is what a source or a run showed; "Inferred" and "Assumed" are marked. A release existing shows that it is available, not that it is compatible. **No representative mod was run or tested.**

## Context

[Architecture §2](../architecture.md#2-platform-direction) worked from Minecraft 1.21.1, NeoForge, Java 21, Gradle and ModDevGradle, chosen before current releases were checked. PLAT-02 creates the mod project next, so the choice has to be confirmed or changed now. The aim is broad practical compatibility with mature industrial modpacks on a long-lived modding target with low porting cost, not support for every version.

## Options considered

The candidates are every Minecraft version from 1.21.1 with a NeoForge release: 1.21.1 to 1.21.11, 26.1, 26.1.1, 26.1.2, 26.2, 26.3 and 26.4 (evidence §1). Four were shortlisted: **1.21.1, 26.1.2, 26.3 and 26.4**.

| Excluded | Reason (evidence §1 and §2) |
| --- | --- |
| 1.21.2 | Two beta NeoForge builds, none since 2024-10-23; no representative mod. |
| 1.21.3, 1.21.4, 1.21.5, 1.21.10 | No NeoForge build of any representative mod. |
| 1.21.6, 1.21.9 | Beta-only NeoForge; no representative mod. |
| 1.21.7 | Beta-only NeoForge; only CC: Tweaked, alpha. |
| 1.21.8, 1.21.11 | Only CC: Tweaked, alpha. |
| 26.1, 26.1.1 | Superseded by 26.1.2; beta-only NeoForge; no representative mod. |
| 26.2 | Same coverage as 26.3 with far fewer recent NeoForge builds (5 against 115 in 90 days), although it has more Modrinth modpacks (65 against 35). |

## Evidence

### Observed: platform and toolchain

| | 1.21.1 | 26.1.2 | 26.3 | 26.4 |
| --- | --- | --- | --- | --- |
| NeoForge latest | 21.1.268 | 26.1.2.130 | 26.3.0.119 | 26.4.0.33-beta |
| Channel | stable | stable | stable | beta |
| Latest build date | 2026-11-26 | 2026-11-24 | 2026-12-02 | 2026-12-14 |
| Builds in last 90 days | 16 | 19 | 115 | 33 |
| Java | 21 | 25 | 25 | 25 |
| ModDevGradle (NeoForge MDK) | 2.0.150 | 2.0.150 | 2.0.150 | 2.0.150 |
| Gradle (NeoForge MDK) | 9.2.1 | 9.2.1 | 9.2.1 | 9.2.1 |
| Gradle 9.9.4 | ran here | not tested | not tested | not tested |
| `IItemHandler`, `IFluidHandler`, `IEnergyStorage` | present | deprecated for removal | removed | removed |
| Transfer API (`ResourceHandler`, `EnergyHandler`, `Transaction`) | absent | present | present | present |

ModDevGradle 2.0.150 publishes no range of supported Gradle versions that was found. Searched on 2026-12-14: its README, which states compatibility with Gradle 8.8 and does not name 9.9.4; its repository's own wrapper (8.14.5); and the NeoForge MDK templates (9.2.1) (evidence §3).

### Observed: representative mods

Newest NeoForge build per version, from Modrinth; links and dates are in evidence §2.

| Mod | 1.21.1 | 26.1.2 | 26.3 | 26.4 |
| --- | --- | --- | --- | --- |
| Create | 6.0.10 release (2026-04-21) | none | none | none |
| Mekanism | 10.7.19.85 release (2026-04-10) | none | none | none |
| Applied Energistics 2 | 19.2.20 release (2026-11-18) | 26.1.15-beta beta (2026-12-08) | 26.3.3-alpha alpha (2026-12-08) | none |
| Immersive Engineering | 12.4.2-194 release (2025-07-05) | none | none | none |
| CC: Tweaked | 1.122.0 beta (2026-11-19) | 1.120.0 alpha (2026-06-15) | 1.122.0 beta (2026-11-19) | none |
| **Release builds** | **4 of 5** | **0** | **0** | **0** |

The projects' own Maven repositories showed nothing newer than 1.21.1 for Create, Mekanism and Immersive Engineering. CurseForge refused automated requests (HTTP 403), so it was not used.

### Observed: ecosystem signals

Modrinth, NeoForge-tagged projects (indicators, not measurements):

| | 1.21.1 | 26.1.2 | 26.3 | 26.4 |
| --- | --- | --- | --- | --- |
| Modpacks | 2364 | 76 | 35 | 10 |
| Mods | 23465 | 9542 | 6970 | 2718 |

No other candidate has more than 86 modpacks. CurseForge counts and per-mod download shares were not collected.

### Observed: toolchain smoke test

On 1.21.1, a minimal ModDevGradle mod resolved its dependencies, compiled, started a dedicated server until fully loaded and stopped it cleanly, with exit code 0, using Gradle 9.9.4, Java 21, ModDevGradle 2.0.150 and NeoForge 21.1.268. It needed workarounds for the restricted environment it ran in (evidence §4).

## Decision

**Primary target.**

| Area | Choice |
| --- | --- |
| Minecraft | 1.21.1 |
| Loader | NeoForge 21.1.x (21.1.268 on the evidence date) |
| Java | 21 |
| Build | Repository Gradle wrapper 9.9.4, ModDevGradle 2.0.150 |
| Resource interfaces | `IItemHandler`, `IFluidHandler`, `IEnergyStorage` |

**Secondary port candidate: Minecraft 26.3** (NeoForge 26.3.0.119, Java 25). It is not scheduled and no support is claimed.

### How the decision rules apply

1. **Most release-channel mods plus a passing smoke test.** 1.21.1 has four of five; every other candidate has none. The smoke test passed.
2. **Ties.** There is no tie, so this rule does not decide. It does record the cost of the choice: see Consequences.
3. **Coverage gap.** No candidate has release builds of all five.
   - 1.21.1: CC: Tweaked is beta. **It is counted toward coverage**, because it has no release-type NeoForge build on Modrinth for any game version (39 alpha, 4 beta), so beta is as stable a label as it publishes there. It is also an optional integration. The ranking is the same if it is not counted.
   - 26.1.2 and 26.3: Create, Mekanism and Immersive Engineering have no build; AE2 and CC: Tweaked are alpha or beta.
   - 26.4: none of the five has a build.
4. **Secondary candidate.** 26.3 is chosen because a port to it has to deal with every large difference seen here: year-based versions, Java 25, and the removal of the three resource interfaces. 26.1.2 still ships those interfaces, so a port could postpone the change that matters most to this mod's platform boundary.
5. **Rejected options** are listed below.

On the open questions in the task spec: no weighting between lifetime and coverage was needed, because coverage differs by four mods to none; and beta builds count only for CC: Tweaked, for the reason above.

## Rejected alternatives

- **26.1.2 as primary.** The most used 26.x version, but no release build of any representative mod, and 76 modpacks against 2364.
- **26.3 as primary.** Newer and actively built, but the same coverage gap. Choosing it would give up the main reason for the project's target: working with mature industrial packs.
- **26.4 as primary.** Beta NeoForge and no representative mod.
- **Waiting for a newer version to mature.** No date can be inferred from the evidence, and PLAT-02 and the work behind it would stall.
- **26.1.2 as secondary candidate.** It would be the cheaper port, and would show less.
- The excluded versions above.

## Consequences

**Costs and risks (inferred).**

- 1.21.1 was released on 2024-08-08. Mods are moving on: Mekanism's default branch is 26.3 and AE2 publishes 26.x builds. Create and Immersive Engineering showed no branch beyond 1.21.1.
- Leaving 1.21.1 later means rewriting the resource boundary for the Transfer API. To keep that cheap, keep the interfaces confined to the platform boundary, and do not let internal resource operations assume that a simulated result still holds when applied (evidence §3).
- This choice should be rechecked when several representative mods have release builds on a 26.x version, and in any case when RMAP-2 rechecks supported mod versions.

**For VEH-01 (non-binding).** Create, Create Aeronautics and Sable have builds only on 1.21.1 among the shortlisted versions. Immersive Aircraft has 1.21.1 and 26.1.2 builds (evidence §2).

**Edits to `docs/architecture.md`, made with this record.**

- §2: "Game target", "Core language" and "Build" confirmed, linking here; "Second version, other loaders" names 26.3 as the port candidate and stays deferred.
- §11: the three interfaces are named as confirmed for 1.21.1.

**Roadmap.** No change is proposed. The PLAT-01 title, later nodes' scope and their dependencies all remain correct.

## Limitations

- Availability only: no representative mod was launched, alone or together.
- Figures come mainly from Modrinth; CurseForge could not be read.
- The smoke test ran in a restricted environment with workarounds. **The unrestricted commands below have not been run.** It was not run on 26.3.
- Build counts and dates come from file timestamps on the NeoForge Maven server.

## Appendix: reproducing the smoke test

Create these files under `prototypes/PLAT-01-smoke/` in a checkout of the repository. Do not commit them.

`settings.gradle`:

```groovy
pluginManagement { repositories { gradlePluginPortal(); maven { url = 'https://maven.neoforged.net/releases' } } }
rootProject.name = 'plat01-smoke'
```

`build.gradle`:

```groovy
plugins { id 'java'; id 'net.neoforged.moddev' version '2.0.150' }
java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }
neoForge {
    version = '21.1.268'
    runs { server { server(); programArgument '--nogui'; systemProperty 'plat01.smoke.autostop', 'true' } }
    mods { plat01smoke { sourceSet sourceSets.main } }
}
```

`src/main/resources/META-INF/neoforge.mods.toml`:

```toml
modLoader="javafml"
loaderVersion="[1,)"
license="All Rights Reserved"

[[mods]]
modId="plat01smoke"
version="0.0.1"
displayName="PLAT-01 smoke"
```

`src/main/java/plat01smoke/SmokeMod.java`:

```java
package plat01smoke;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

@Mod("plat01smoke")
public class SmokeMod {
    private static final Logger LOG = LogUtils.getLogger();

    public SmokeMod() {
        NeoForge.EVENT_BUS.addListener(SmokeMod::onServerStarted);
    }

    private static void onServerStarted(ServerStartedEvent event) {
        LOG.info("PLAT-01 smoke: server started");
        if (Boolean.getBoolean("plat01.smoke.autostop")) {
            event.getServer().halt(false);
        }
    }
}
```

### Commands on an unrestricted machine (not run)

From the repository root, with a Java 21 JDK:

```sh
export JAVA_HOME=<path to JDK 21>
./gradlew -p prototypes/PLAT-01-smoke build
./gradlew -p prototypes/PLAT-01-smoke runServer
echo "exit code: $?"
```

Expected: `PLAT-01 smoke: server started`, then `Stopping server`, and exit code 0.

### Commands as run, in the restricted environment

On 2026-12-14 the files and commands in this appendix were extracted from this record and run with no prototype directory and no `.gradle-home/`. The first `build` failed with HTTP 407 as noted, the later steps exited 0, and the marker line appeared.

`seed.py`, saved outside the repository:

```python
# Put Minecraft's own downloads in NeoForm Runtime's cache: its downloader cannot authenticate to a proxy.
import json,sys,subprocess,hashlib,os
version,cache=sys.argv[1],sys.argv[2]
def fetch(url,dest): subprocess.run(['curl','-fsS','-m','300','-o',dest,url],check=True)
os.makedirs(cache,exist_ok=True)
man=f'{cache}/minecraft_launcher_manifest.json'
fetch('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json',man)
entry=next(v for v in json.load(open(man))['versions'] if v['id']==version)
vj=f'{cache}/minecraft_{version}_version_manifest.json'
fetch(entry['url'],vj)
assert hashlib.sha1(open(vj,'rb').read()).hexdigest()==entry['sha1']
for name,d in json.load(open(vj))['downloads'].items():
    if name not in ('client','server','client_mappings','server_mappings'): continue
    dest=f"{cache}/minecraft_{version}_{name}.{d['url'].rsplit('.',1)[1]}"
    fetch(d['url'],dest)
    assert hashlib.sha1(open(dest,'rb').read()).hexdigest()==d['sha1'],dest
    print('ok',os.path.basename(dest),d['sha1'])
```

`gw.sh`, saved outside the repository. It reads the proxy from `HTTPS_PROXY` and writes the credentials to no file itself. Gradle's daemon log does record them, so the script deletes that log after each run:

```sh
# Run the worktree's Gradle wrapper with the sandbox's proxy; never print its credentials.
export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
export GRADLE_USER_HOME="$PWD/.gradle-home"
P="${HTTPS_PROXY#http://}"; CRED="${P%@*}"; HP="${P#*@}"
export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=${TMPDIR%/} -Djava.net.preferIPv4Stack=true -Dhttps.proxyHost=${HP%:*} -Dhttps.proxyPort=${HP#*:} -Dhttp.proxyHost=${HP%:*} -Dhttp.proxyPort=${HP#*:} -Dhttps.proxyUser=${CRED%%:*} -Dhttps.proxyPassword=${CRED#*:} -Dhttp.proxyUser=${CRED%%:*} -Dhttp.proxyPassword=${CRED#*:} -Djdk.http.auth.tunneling.disabledSchemes= -Djdk.http.auth.proxying.disabledSchemes="
set -o pipefail
./gradlew "$@" 2>&1 | sed -E 's/(proxy(User|Password)=)[^ ]*/\1<redacted>/g' | grep -v '^Picked up JAVA_TOOL_OPTIONS'
rc=$?
# Gradle's daemon log records JAVA_TOOL_OPTIONS, proxy password included.
./gradlew --stop >/dev/null 2>&1; rm -f "$GRADLE_USER_HOME"/daemon/*/*.out.log
exit $rc
```

From the repository root, with both scripts in `$SCRIPTS`:

```sh
P=prototypes/PLAT-01-smoke
bash "$SCRIPTS/gw.sh" -p $P build      # first run fails with HTTP 407 and creates the Gradle home
python3 -I "$SCRIPTS/seed.py" 1.21.1 "$PWD/.gradle-home/caches/neoformruntime/artifacts"
bash "$SCRIPTS/gw.sh" -p $P build
printf 'assets_root=%s/unused-assets\nasset_index=17\n' "$PWD/$P/build/moddev" > $P/build/moddev/minecraft_assets.properties
bash "$SCRIPTS/gw.sh" -p $P runServer -x downloadAssets
```
