# Interrupted operations (spec R6)

Written by tools/restarts.py. Each case is real dedicated servers in turn on one world: the first builds
a structure across four chunks, performs the operation and ends; the last recovers and is checked before
its first tick. `halt` ends the process just after the step; `chunksN` first writes N of the four changed
chunks; `recovery-STEP` ends a second server in the middle of recovering. Subjects: the vanilla fixture
with the test machine, the same laid on its side, the fixture with one mod's working setup, and a player's
item moved into a chest just before assembly, with and without players saved in SAVE (the second is
expected to duplicate it, and passes if it does).

Parts: once (wholly blocks or wholly a craft), contents (identical by R3), lost and gained (census),
drops (each exactly once), others (no other block changed), unfinished (no record or stamp left open),
wires (kept or cut as they should be), tank (a Mekanism multi-block tank's content, which is kept outside
its blocks, read once it has formed again). `data` counts block data lines a mod wrote anew on loading;
`stale` counts chunks still carrying a finished operation's mark, which nothing reads.

**42 of 42 cases pass.**

| operation | stopped after | how | subject | is | once | contents | lost | gained | drops | others | unfinished | wires | tank | data | stale |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| assemble | CHECK | halt | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | SAVE | halt | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | RECORD | halt | fixture | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | CHANGE | halt | fixture | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | CHANGE | chunks1 | fixture | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | CHANGE | chunks2 | fixture | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | CHANGE | chunks3 | fixture | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | STORE | halt | fixture | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | CLOSE | halt | fixture | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 5 |
| assemble | RECORD | halt, recovery-CHANGE | fixture | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | RECORD | halt, recovery-STORE | fixture | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | CHANGE | chunks2 | lying | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | CHANGE | chunks2 | mekanism | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | CHANGE | chunks2 | create | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | CHANGE | chunks2 | ae2 | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | CHANGE | chunks2 | immersiveengineering | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | CHECK | halt | fixture | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | SAVE | halt | fixture | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | RECORD | halt | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | CHANGE | halt | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | CHANGE | chunks1 | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | CHANGE | chunks2 | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | CHANGE | chunks3 | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | STORE | halt | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | DROP | halt | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | CLOSE | halt | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 5 |
| disassemble | RECORD | halt, recovery-CHANGE | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | RECORD | halt, recovery-STORE | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | CHANGE | chunks2 | lying | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | CHANGE | chunks2 | mekanism | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | CHANGE | chunks2 | create | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 9 | 0 |
| disassemble | CHANGE | chunks2 | ae2 | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| disassemble | CHANGE | chunks2 | immersiveengineering | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 1 | 0 |
| assemble | CHANGE | fresh | mekanism | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| assemble | CLOSE | fresh | mekanism | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 6 |
| assemble | DROP | halt | immersiveengineering | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| none | held | orderly | fixture | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| none | held | abrupt | fixture | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| none | disassembled | orderly | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 0 |
| none | disassembled | abrupt | fixture | blocks | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 5 |
| assemble | CLOSE | playerssaved | players | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 5 |
| assemble | CLOSE | playersnotsaved | players | craft | pass | pass | pass | pass | pass | pass | pass | pass | pass | 0 | 5 |

## Baseline: the game's ordinary world save

The same stops with the craft kept in the game's saved data and nothing written at once. These are not
expected to pass; they show that the cases above test something.

| operation | stopped after | how | is | the structure |
|---|---|---|---|---|
| assemble | CHECK | halt | blocks | intact |
| assemble | RECORD | halt | blocks | lost |
| assemble | CHANGE | halt | blocks | lost |
| assemble | CHANGE | chunks1 | neither | duplicated |
| assemble | CHANGE | chunks2 | neither | duplicated |
| assemble | CHANGE | chunks3 | neither | duplicated |
| disassemble | CHECK | halt | craft | intact |
| disassemble | RECORD | halt | craft | lost |
| disassemble | CHANGE | halt | craft | lost |
| disassemble | CHANGE | chunks1 | neither | lost and duplicated |
| disassemble | CHANGE | chunks2 | neither | lost and duplicated |
| disassemble | CHANGE | chunks3 | neither | lost and duplicated |
