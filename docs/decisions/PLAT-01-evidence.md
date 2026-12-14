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
