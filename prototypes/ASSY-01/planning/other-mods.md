# How other mods turn a moving structure back into blocks

Read from their public source on 2026-12-23, at the head of the branches named, to choose the behaviour in R12.
Nothing was copied.

| | Create contraptions (`mc1.21.1/dev`) | Valkyrien Skies 2 with Eureka (`1.20.1/main`) | Sable with Create Aeronautics (`main`, 1.21.1) |
| --- | --- | --- | --- |
| While moving | An entity holding the blocks | Real blocks in a far-off part of the world, drawn at an angle | As Valkyrien Skies |
| Allowed angles for turning back | Quarter turns about any axis | Meant for upright. Forced after a time even if not aligned | Upright only, facing one of four directions. The craft is pulled upright; if that fails in time: "could not align" |
| On its side | Turns blocks that can face that way; the rest keep their state | Positions are turned, block states are not | Not possible |
| Blocks that cannot stay | Drop as items; doors tipped on their side are broken and drop | No rule | Does not arise |
| World blocks in the way | Broken, with drops. An unbreakable one stays and the craft's block drops | Overwritten without a check | Overwritten without a check |
| Data | Saved, block placed, data loaded into it. Special cases per mod, and special handling of multi-block tanks | The same, with hooks for single mods | The same, with hooks for single mods |

Source files: Create `Contraption.addBlocksToWorld`, `StructureTransform`; Eureka `ShipAssembler.unfillShip`,
`EurekaShipControl`; Valkyrien Skies `RelocationUtil`; Sable `SubLevelAssemblyHelper.moveBlocks`; Aeronautics
`PhysicsAssemblerBlockEntity`.

What players report:

- [Eureka 364](https://github.com/ValkyrienSkies/Eureka/issues/364): a ship ended up sideways and could be neither
  aligned nor turned back. The player had to copy the chests' contents out with cheats.
- [Eureka 177](https://github.com/ValkyrienSkies/Eureka/issues/177): turned back without aligning, blocks end up in
  the wrong place, and fences and stairs change.
- [Aeronautics 185](https://github.com/Creators-of-Aeronautics/Simulated-Project/issues/185): blocks of the world
  are replaced without a check.
- [Aeronautics 618](https://github.com/Creators-of-Aeronautics/Simulated-Project/issues/618): parts end up in the
  wrong place when the craft faces another direction than when it was assembled.
- [Sable 1020](https://github.com/ryanhcode/sable/issues/1020): Create's display links break, since they store the
  position of their target.

What follows for this node:

- None of them puts items in a container. Create is the only one that handles a structure on its side, and it drops
  what cannot stay. R12 does the same.
- No comparable mod checks for blocks in the way. R2 and R12 do, and leave clearing to the player.
- Positions saved inside block data are the usual cause of trouble with other mods, not saving and loading as such.
  Create's own tank notices from `LastKnownPos` that it has moved and forms again.
