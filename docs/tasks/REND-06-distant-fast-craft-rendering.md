# REND-06: Distant and fast craft

Roadmap node: **REND-06** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for REND-06 and do not loosen it.

## Contract documents

- `docs/decisions/REND-05-distant-craft-rendering.md`: "Recommendation" and "What the server sends / How the client draws it".
- `docs/decisions/REGION-03-local-regions.md`: §3 (what other players see) and §11 (REND-06).
- `docs/tasks/REGION-04-local-region-manager.md`
- `docs/tasks/FLY-01-craft-in-orbit.md`
- `docs/tasks/CTRL-01-basic-flight-controls.md`
- `docs/tasks/VEH-02-placeholder-spacecraft.md`

This node builds on REGION-04. Its implementation starts from a `main` that contains REGION-04.

## Objective

A player in space sees every orbiting craft near them, in another region or in their own, at its true place as it moves, however fast. A craft that comes near or leaves changes between being only a picture and being something one can touch, without a jump, a gap or a second copy.

## Terms

- **Orbiting craft**, **region**, **floating player**: as in REGION-04.
- **Viewer:** a connected player in `spacemod:space` who is aboard an orbiting craft or is floating with a state. Their **own craft** is the one they are aboard.
- **Drawn:** shown on the viewer's client, as a hull or as a point.
- **Display time:** the one universe time at which a frame shows the sky and the craft.
- **True relative position:** for a seated viewer, the difference between the craft's state and the own craft's state at the display time, in Minecraft's axes, added to where the own craft is drawn. For a floating viewer, the position that the craft's state at the display time has in the viewer's region, seen from where the viewer is drawn.
- **Hand-over:** any change between a client having and not having a craft's entity, and any change of region, anchor or origin of the viewer or the craft.
- **Pixel:** one pixel of a picture 1080 high at a 70° vertical field of view.

## Requirements

### R1. Which craft are drawn

- Every orbiting craft within 100 km of a viewer is drawn, whether or not anything of it is loaded, whether or not it has a region, and whichever body it orbits. It stays drawn until it is more than 110 km away.
- A craft whose line of sight from the viewer passes through the body that the viewer orbits is not drawn.
- A destroyed craft is not drawn at display times after its destruction, and is drawn until then.
- A craft that is not orbiting, and every craft for a player who is not a viewer, looks as it did before this node.

### R2. Where and how

- A drawn craft's centre and the ends of its hull are within 0.1 m or half a pixel, whichever is larger, of their true relative position and attitude. This holds coasting and under thrust, at relative speeds up to 16 km/s.
- The craft, their exhaust and the sky of one frame are of one display time. On a local connection the display time is no more than 0.2 s behind the server's clock in the median.
- A state-drawn craft shows the main exhaust and attitude jets that its server state has at the display time.
- A craft beyond the game's far drawing distance is still seen, at the direction and apparent size of its true position, with nearer craft in front of farther ones.
- A hull that would be shorter than 4 logical pixels on the viewer's screen (framebuffer pixels divided by the window's content scale) blends into a point, and is a point alone below 2. The point is at least 2 logical pixels on a side. It dims with distance to no less than 60 % of its brightness near by.

### R3. Hand-over

- In every frame, each craft that R1 expects is drawn exactly once: never twice and never not at all.
- At a hand-over a craft does not step: what is drawn moves from one frame to the next by no more than its relative motion in that time plus the tolerance of R2.
- This holds for a craft that gains or loses its entity, joins or leaves the viewer's region, for merging, splitting and recentring regions, for a viewer who sits down or gets up, and at view distances 2, 10 and 32.

### R4. Touching what is drawn

- Where the client has a craft's entity, clicking a free seat of the craft as drawn boards it, and the riders of that craft are drawn in it. On a local connection this works at least up to a relative speed of 5 m/s.
- Keeping pace (REGION-04 R5) and the pilot's controls work as before.

### R5. Server and traffic

- The server only reads. Nothing about a craft, a region or the universe file changes because of this node, and nothing new is saved.
- A coasting craft whose motion does not change costs a viewer no more than 1 kB when it comes into range and nothing afterwards, apart from what Minecraft sends for its entity. A craft under thrust within 2 km costs no more than 2 kB/s.
- With 200 orbiting craft and 4 viewers, what this node adds to a server tick is at most 2 ms in the median on the requester's machine (Apple M5 Pro).
- No third-party mod is needed, `core` is not changed, and a dedicated server starts and runs without client classes.

## Acceptance criteria

V0: development tests, game tests and the requester's checks. The candidate commit records the commands and their results.

1. **Hand-over game test (R1, R3).** A GameTest runs the server through: spawning a craft, loading and unloading it, joining and leaving a region, a merge, a split, a recentring, crossing 100 and 110 km, clearing an orbit and destroying a craft. It records what a viewer is sent and which craft entities that viewer has, and replays them into the client's own choice of what to draw, with random delays and frame times. Every expected craft is drawn exactly once in every frame, without a step beyond R3. The same replay with a deliberately broken client (ends ignored, or history discarded at a hand-over) fails.
2. **Accuracy (R2)** by unit tests against states computed with `core`, for coasting and thrusting craft at relative speeds from 5 m/s to 16 km/s.
3. **Traffic and time (R5)** by a game test and a measurement.
4. `./gradlew build`, `./gradlew :mod:runGameTestServer` and `./gradlew :mod:runServer -PsmokeStop` exit 0 with no failing test.

A game test has no client, so criterion 1 does not show the picture. The requester checks, with a dedicated server and two clients (exact commands in the candidate's message), before accepting:

1. Two craft pass each other at about 300 m/s and at about 3 km/s. Each rider sees the other come, pass and go, without a jump, flicker or double.
2. A craft approaches at walking to car speed from 1 km, stops beside the viewer's, and leaves. No moment of change can be seen. While it is beside them, A boards it by clicking a seat.
3. A craft 1.5 km away turns and burns; its attitude and exhaust follow. At 20 km it is a visible point.
4. A floats beside their craft while another craft arrives and a region change happens; nothing flashes, jumps or doubles.

## Out of scope

- Structures beyond loaded chunks (REND-13); riders, items and floating players of craft whose entities the client does not have.
- Contacts and collisions (IMPACT-01); predicting encounters or preparing regions (TIME-03).
- Labels, markers, a target list or zoom; lighting or shading of distant craft that differs from the near ones.
- Craft in other dimensions.

## Known limitations accepted by this spec

- Floating players, items and other entities are still drawn by Minecraft's own blending, so beside a craft moving fast relative to them they can appear up to about 0.2 s of that motion off it.
- Boarding by click above 5 m/s relative speed, or on a slow network, may be refused. A click is judged by the server where the craft is by then.
- A craft whose entity is not loaded does not turn (PERSIST-01 R2), and is drawn so.
- Time warp does not exist yet and is not covered.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-25 | First version. | Planning. |
