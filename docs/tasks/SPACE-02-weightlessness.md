# SPACE-02: Weightlessness in the space dimension

> **Superseded in part by [REGION-04](REGION-04-local-region-manager.md), in force once that node is `done`:** R3 and R8, for the change of a thing's Minecraft velocity when the origin it is measured from changes, and the known limitation "one that drifts beyond that stops until a player comes near".

Roadmap node: **SPACE-02** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for SPACE-02 and do not loosen it.

## Contract documents

None.

## Objective

In `spacemod:space` nothing but players is pulled down or slowed by air. Things that are set moving keep moving, things left alone stay put, and ordinary play there (throwing an item to someone, mining a block, dying) does not send items out of reach by accident.

## Terms

- **In space**: in the dimension `spacemod:space`.
- **Non-player entity**: any entity that is not a player.
- **Free**: not touching a block, fluid, rail or other entity.
- **Tick**: one game step, 1/20 second. Speeds are in blocks per tick.

## Requirements

### R1. No gravity

In space, gravity does not change the velocity of any non-player entity. This covers items, experience orbs, mobs, armour stands, arrows, tridents, thrown items (snowballs, eggs, ender pearls, potions, experience bottles), llama spit, fishing bobbers, primed TNT, falling-block entities, boats, minecarts, and any other mod's entity that gets its gravity through Minecraft's standard entity gravity. A free entity at rest stays at rest.

### R2. Blocks do not fall

In space, a block that would fall in another dimension (sand, red sand, gravel, concrete powder, anvils, suspicious sand and gravel, dragon eggs, pointed dripstone, unsupported scaffolding, and other mods' blocks that fall through Minecraft's standard falling-block mechanism) stays where it is, unchanged and with its stored data. No falling-block entity is created and no item is dropped, including when a neighbouring block changes.

### R3. Velocity is kept

In space, a free non-player entity with nothing acting on it keeps its velocity: there is no air drag. Over 100 ticks each velocity component changes by less than 0.001 for starting speeds from 0.02 to 0.4, for every kind listed in R1. This also holds for chickens, parrots, blazes and squid, which slow themselves in the air elsewhere.

"Acting on it" means collisions, contact with blocks or fluids, pushes from other entities, pistons, explosions, leads, rails, player interaction, and the propulsion in R4 and R5. Minecraft's existing speed limits stay: components of a mob's or orb's velocity below 0.003 may be set to zero, and a minecart off rails keeps its maximum speed.

### R4. Mobs cannot propel themselves

In space, a free mob does not change its own velocity by walking, steering, flying, swimming, jumping or leaping, whether it is driven by its own AI or ridden by a player. This includes flying mobs (for example bees, phantoms, vexes, bats, ghasts). Pushes and knockback still move it, and it still looks, targets and attacks. What a mob touching a block can do is not required by this node.

### R5. Things that propel themselves

These keep their own propulsion and are otherwise unchanged in how they accelerate: ghast and blaze fireballs, dragon fireballs, wither skulls, wind charges, firework rockets, shulker bullets, eyes of ender, and a returning Loyalty trident. The Ender Dragon and the Wither keep their normal flight.

An experience orb that a survival player within 6 blocks attracts, with no blocks in between, is collected by that player within 10 seconds if the player stays still.

A boat in space cannot be rowed or turned by paddling while it is free.

### R6. Thrown items

In space, an item a player throws (the drop key, or dragging it out of an inventory) leaves along the player's view direction at 0.3, within 0.01 in each component, with no added upward lift and no random spread. The player's own movement is not added. The thrower cannot pick it up again sooner than in vanilla; any other player can pick it up from 10 ticks after the throw. A player 3 to 8 blocks away, aimed at with a clear line, receives a thrown item within 3 seconds.

### R7. Released items and orbs drift slowly

In space, items released by breaking a block, by a container block breaking, by a mob's loot, or by a player's death, and experience orbs when they are created, start at a speed of at most 0.02. They are then weightless and keep that velocity (R1, R3).

Items ejected by dispensers and droppers, and entities created with a velocity given by a command, keep the velocity they are given.

### R8. Save and reload

R1 to R7 hold for entities and blocks that were saved in space and loaded again, including across a server restart. A saved and reloaded entity has the velocity it had. Nothing this node does is written to an entity's saved data: an entity that leaves space, by any route, has normal gravity and drag.

### R9. Nothing else changes

Outside space, all behaviour is as without this node. Players' own movement and gravity are unchanged, in space too (SPACE-01 R7 still applies). The mod adds no mandatory dependency, `core` is not changed, and a dedicated server starts.

### R10. Other mods and the compatibility list

No other mod needs code, data or any other change that refers to this mod for R1 to R9 to apply to it, within the known limitations below.

The mod's server configuration has a list of entity types to leave alone, empty by default. An entry is an entity type ID (`examplemod:drone`) or every type of one mod (`examplemod:*`). A listed entity behaves in space as it would without this node: R1, R3, R4, R6, R7 and the boat rule of R5 do not apply to it. An entry that matches nothing is ignored and does not stop the server. Clients use the server's list. A change takes effect no later than the next server start.

## Acceptance criteria

The level is V0: the candidate's development tests and evidence, plus the requester's review. There is no independent suite.

- R1 to R8 are covered by game tests in the mod's main source set that run in the space dimension, run by `./gradlew :mod:runGameTestServer`, which exits 0 with no failing test. R1 and R3 are tested for at least: an item, an experience orb, a pig, a chicken, a squid, an arrow, a snowball, primed TNT, a boat, a minecart and an armour stand. R2 is tested for at least sand, gravel, an anvil and scaffolding. R4 is tested for at least a pig, a bee and a phantom with their AI on.
- For R10, game tests show that a listed type, by ID and by `modid:*`, falls and slows in space while an unlisted one does not.
- For R9, game tests show that an item and a sand block in the overworld still fall, and all earlier game tests pass.
- `./gradlew :core:check` and `./gradlew build` pass, and `./gradlew :mod:runServer -PsmokeStop` exits 0.
- The requester checks with two players (`:mod:runClient` and `:mod:runClient2` on one local server) before accepting:
  - a thrown item flies straight and the other player picks it up;
  - placed sand stays; a mined block's item stays close;
  - a spawned mob drifts when pushed and does not walk or fly on its own;
  - items from a death stay near the death spot;
  - none of these look jittery or snap back on screen.

## Out of scope

- Players' own movement, momentum, thrusters and tethers (SPACE-03).
- Vacuum damage and suits.
- Fluids, fire, particles and redstone behaviour in space.

## Known limitations accepted by this spec

- Another mod's entity that computes its own gravity or drag, or a block that falls by its own code, is not covered. The list in R10 cannot fix this; it needs a change in this mod.
- A falling-block entity that is already in space (for example summoned by command) floats, and vanilla turns it into an item after 30 seconds.
- Dispensers and droppers keep their slight upward ejection.
- Entities only move while their chunk is being simulated; one that drifts beyond that stops until a player comes near. Vanilla item and orb despawn times still apply.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-23 | First version. | Planning. |
