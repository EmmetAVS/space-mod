# REND-04: Basic celestial rendering in the space dimension

Roadmap node: **REND-04** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for REND-04 ("bodies appear at the correct direction and angular size for given positions (fixed positions until FLY-01 supplies real ones), without precision artifacts at astronomical distances") and do not loosen it.

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`

Only its §1 (units and view angles), §3 (astronomical axes), §4 (body-fixed axes) and §5 (the rotation `M` from astronomical to native axes) bear on this node.

## Objective

In `spacemod:space` ([SPACE-01](SPACE-01-initial-space-dimension.md) made it a plain black sky), draw the Sun, the Earth, the Moon and a star background as seen from a stated astronomical position. Until FLY-01 supplies real positions, the positions are fixed values chosen by this spec, with a debug command to look from elsewhere.

## Terms

- **Scene:** the positions and radii of the three bodies and the position of the **viewer** (the astronomical point the sky is seen from), all in one frame: Earth-centred, with CORE-02's astronomical axes, in metres.
- **Angular radius** of a body of radius `R` whose centre is at distance `d`: `asin(R / d)`. Angular diameter is twice that.

## Requirements

### R1. Where it applies

The sky described here is drawn in `spacemod:space` only. Every other dimension is unchanged.

### R2. The default scene

| Body | Centre (m) | Radius (m) |
| --- | --- | --- |
| `spacemod:earth` | (0, 0, 0) | 6 371 000 |
| `spacemod:sun` | (149 597 870 700, 0, 0) | 695 700 000 |
| `spacemod:moon` | (0, −384 400 000, 0) | 1 737 400 |

| Viewer preset | Position (m) | Looking at it from here |
| --- | --- | --- |
| `leo` (default) | (0, 0, 6 771 000) | Earth fills the sky below, its limb 19.8° below the horizontal. |
| `two-radii` | (0, 0, 12 742 000) | Earth is 60° across, straight down. |
| `moon` | (0, −382 562 600, 0) | 100 km above the Moon; the Earth is 1.9° across. |

These are placeholder values, not a celestial model. BODY-01 and FLY-01 replace them. Every player sees the sky from the same viewer position whatever the player's block coordinates are; the viewer does not move on its own.

Each body with a surface map also has a fixed orientation, in CORE-02 §4's terms (`k` is the spin axis and `i0` points from the centre to 0° latitude, 0° longitude; east longitude turns by the right-hand rule about `k`):

| Body | `k` | `i0` |
| --- | --- | --- |
| Earth | (0, sin ε, cos ε), with ε = 23.439291111° | (1, 0, 0) |
| Moon | (0, 0, 1) | (0, 1, 0) |

The bodies do not rotate. These orientations are placeholders like the positions: the Moon's points its near side at the Earth of the default scene.

### R3. Direction, size and precision

- A body appears in the direction `M (r_body − r_viewer)` (CORE-02 §5) with angular radius `asin(R / d)`.
- For any viewer at least 1 km above every body's surface and at most 10¹³ m from Earth's centre, the computed direction is within 10⁻⁶ rad and the computed angular radius within a relative 10⁻⁶ of the exact values.
- The drawn outline of each body matches that angular radius within 0.5 %.
- Because the directions depend only on the scene and the camera's rotation, moving in block coordinates (including millions of blocks from the origin), view bobbing and render distance do not shift, shake or resize the bodies or stars, and no body is clipped by a near or far drawing limit.

### R4. Occlusion

A nearer body hides a farther one. Bodies hide the stars behind them, on their night sides too. Blocks, entities and the player's hand are drawn over the whole sky.

### R5. Appearance

- The Sun is a bright disc that is not shaded. A faint glow around it is allowed if the disc's edge stays distinct.
- The Earth and the Moon are lit from the Sun's direction, so they show day and night sides and phases. The night side is dark but opaque.
- The Earth and the Moon show their real surfaces, from the maps of R9, placed by R2's orientations: a point of the map appears within 0.5° of latitude and longitude of its true place on the body, with east and west not mirrored. Each map is bundled at 2048 × 1024 pixels or more.
- A body only a few pixels across does not sparkle or shimmer as the camera turns.

### R6. Stars

- The sky shows every star of the R9 catalogue with apparent visual magnitude 6.5 or brighter, the Sun excluded, at its catalogued position (J2000 equatorial), converted to CORE-02's axes by turning about +X through ε = 23.439291111°. Proper motion is ignored.
- A star of smaller magnitude looks no fainter than one of larger magnitude. Star colour follows the catalogue's B−V colour index; a star without one is white.
- A star's drawn direction is within 0.01° of the catalogued one. Stars do not move when the viewer's position changes.

### R7. Debug command

A client command, permission level 2:

- `/spacemodsky viewer leo`, `two-radii` or `moon` selects a preset.
- `/spacemodsky viewer at <x> <y> <z>` sets the viewer position in **kilometres** in the scene's frame.
- `/spacemodsky report` prints, for each body: the yaw and pitch (degrees, as Minecraft's F3 screen shows them) to look at its centre, its angular diameter in degrees and its distance in kilometres.

A position that is not finite, is less than 1 km above any body's surface (including inside it) or is more than 10¹⁰ km from Earth's centre is rejected with a message, and the viewer does not change. The choice affects only that player's client, is not saved, and returns to `leo` when the player leaves the world.

### R8. Conditions and boundaries

- The sky (bodies and stars) is not drawn while vanilla would hide its own sky: under blindness or darkness, or with the camera in lava or powder snow.
- A dedicated server starts and runs as before; this node adds no server behaviour and no network messages.
- No new mandatory dependency. `core` is not changed.

### R9. Data sources, licences and provenance

| Data | Source | Terms |
| --- | --- | --- |
| Stars | HYG database v4.4 (`codeberg.org/astronexus/hyg`), which combines the Hipparcos, Yale Bright Star and Gliese catalogues | CC BY-SA 4.0 |
| Earth map | NASA Blue Marble: Next Generation, August 2004, with topography and bathymetry | NASA media usage guidelines; credit NASA Earth Observatory |
| Moon map | NASA CGI Moon Kit (SVS 4720), `lroc_color_2k.jpg` | NASA media usage guidelines; credit NASA's Scientific Visualization Studio |

- The mod ships only what it needs, derived from these files. No data is downloaded when the game is built or run.
- The repository holds the script that derives the shipped files, with each source's URL and SHA-256.
- A notice file inside the mod jar names each source, its terms and credit line, and what was changed. The derived star file is distributed under CC BY-SA 4.0 and says so; this licence applies to that file, not to the mod's code.
- No NASA logo or insignia is used, and nothing states or implies endorsement by any of the sources.



## Acceptance criteria

The level is V0: the candidate's development tests and evidence, plus the requester's review. There is no independent suite.

Automated, run by `./gradlew build` on the candidate:

- Unit tests of the scene calculations: for each preset and for viewers near the limits of R3, directions and angular radii agree with independently written expected values within R3's tolerances; the mapping uses `M` (checked on all three axes); invalid viewer positions are rejected; the yaw and pitch of the report, turned back into a view direction by CORE-02 §1's formula, give the body's direction.
- Unit tests of the geometry and data: the body mesh is closed and its outline error is within R3's 0.5 %; the mesh's map coordinates and orientation place reference points (the poles, 0° and 90° east on each equator) as R2 and R5 require; the bundled star file holds exactly the catalogue's stars of magnitude 6.5 or brighter (8 920), and the directions of Sirius, Polaris, Vega and Betelgeuse agree with independently published coordinates within 0.05°; the bundled maps are at least 2048 × 1024; the notice file is in the jar.

Also on the candidate:

- `./gradlew :mod:runGameTestServer` and `./gradlew :mod:runServer -PsmokeStop` still succeed.
- The candidate's message states what of R1, R3 (outline, stability), R4, R5, R7 and R8 was checked and how, and what was not (an agent session cannot open a game window).

Requester checks in `./gradlew :mod:runClient`, in `spacemod:space`, before accepting:

1. `/spacemodsky report` with `leo` gives: Sun yaw −90.0, pitch 0.0, 0.53° across; Earth pitch 90.0, 140.4° across; Moon yaw 0.0, pitch 1.0, 0.52° across. Looking there shows each body under the crosshair.
2. With `two-radii`, FOV set to 90 and looking straight down, the Earth disc's height is about 58 % of the window's height. Hudson Bay is near the centre, with Greenland and western Europe on the day side toward +x (east), not mirrored.
3. With `moon`, the Moon fills the sky toward yaw 0 and a half-lit Earth is at yaw 180, pitch 0.
4. With `viewer at 0 12742 0`, looking toward yaw 0, pitch 0 shows the Earth and no Moon (the Earth hides it).
5. Walking, jumping with view bobbing on, turning, and `/tp ~1000000 ~ ~` do not make the bodies or stars shake or shift relative to each other.
6. A placed block covers the sky behind it, and the overworld sky is unchanged.
7. With `two-radii`, looking toward yaw 180 shows Orion, with reddish Betelgeuse at yaw −178.8, pitch 16.0, and toward yaw 165.9, pitch 39.6 is Sirius, the brightest star.

## Out of scope

- Real ephemerides, orbital motion, body rotation and time dependence (BODY-01, PLAT-03).
- The sky following a craft or a player's position (FLY-01), and server synchronization.
- Sunlight on blocks and entities, shadows, eclipse darkening, atmosphere, glare and exposure.
- Other planets and the Milky Way's diffuse glow.
- Clouds, city lights, raised terrain, seasonal maps and proper motion of stars.
- Craft seen at a distance (REND-05, REND-06).
- Compatibility with shader mods.

## Known limitations accepted by this spec

- The Sun and Moon are about half a degree across, a few pixels at normal settings. That is their true size.
- Every viewer in the space dimension sees the same sky, whatever their block coordinates.
- The Earth map is cloudless and shows one month. The Moon map's colours are NASA's rendering choice, and its polar areas are partly filled from other data.
- HYG draws on Hipparcos data, which ESA publishes under a non-commercial licence; this spec relies on the HYG publisher's CC BY-SA 4.0 licence.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-14 | First version. | Planning. |
| 2026-12-14 | Real star catalogue and real Earth and Moon maps replace the generated ones (R2 orientations, R5, R6, R9, acceptance and scope). | Requester's decision on the first draft, before approval. |
