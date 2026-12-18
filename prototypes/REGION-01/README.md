# REGION-01 prototype: two craft sharing one moving region

Evidence for roadmap node REGION-01 ([spec](../../docs/tasks/REGION-01-initial-similar-orbit-system.md),
[plan](../../docs/exec-plans/active/REGION-01-initial-similar-orbit-system.md)). Not product code.
The root build does not include it.

## Build

From the repository root, with a Java 21 JDK:

    ./gradlew -p prototypes/REGION-01 build
    ./gradlew -p prototypes/REGION-01 runGameTestServer

The jar is the product mod (`core/` and `mod/` compiled from their own directories) plus the package
`region01`.

## Replaced product files

| File | Why |
| --- | --- |
| `spacemod/craft/CraftEntity.java` | Two additions, marked `REGION-01`: a hook that lets a region set a member's position inside the craft's own tick (so riders are placed right after it), and a client method that shifts a craft's drawn state for the coordinated jump. |
