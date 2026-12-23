# Interrupted transfers (spec R6)

Written by tools/restarts.py. Two dedicated servers per case on one world; two seated players and one
floating, all simulated. `orderly` is a stop, `abrupt` ends the process with nothing saved since just
before the transfer, `abrupt-flushed` saves everything first; `records-behind` also leaves the
region records a step old; `destination-only` and `source-only` put only those chunks' entities on disk.

Parts: once (each craft once, in one region), states (as persisted), mapping (within 1 mm),
ids (regions, anchors, origins), seats (same seat after rejoining), floating (where they left, within
1 cm), count (no extra craft). Recovery: transfers rolled forward / copies removed / craft made again.

**140 of 140 cases pass.**

| procedure | transfer | stopped after | how | once | states | mapping | ids | seats | floating | count | recovery |
|---|---|---|---|---|---|---|---|---|---|---|---|
| distant | merge | NONE | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | merge | NONE | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | merge | JOURNAL | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | JOURNAL | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | JOURNAL | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | JOURNAL | records-behind | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | merge | LOAD | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | LOAD | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | LOAD | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | NOTIFY | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | NOTIFY | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | NOTIFY | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | MOVE | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | MOVE | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | MOVE | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | MOVE | destination-only | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | MOVE | source-only | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 1 |
| distant | merge | COMMIT | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | merge | COMMIT | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | merge | COMMIT | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | merge | COMMIT | records-behind | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | merge | COMMIT | destination-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | merge | COMMIT | source-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 1 |
| distant | merge | RELEASE | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | merge | RELEASE | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | merge | RELEASE | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | merge | RELEASE | destination-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | merge | RELEASE | source-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 1 |
| distant | split | NONE | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | split | NONE | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | split | JOURNAL | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | JOURNAL | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | JOURNAL | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | JOURNAL | records-behind | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | split | LOAD | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | LOAD | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | LOAD | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | NOTIFY | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | NOTIFY | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | NOTIFY | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | MOVE | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | MOVE | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | MOVE | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | MOVE | destination-only | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | MOVE | source-only | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 1 |
| distant | split | COMMIT | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | split | COMMIT | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | split | COMMIT | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | split | COMMIT | records-behind | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| distant | split | COMMIT | destination-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | split | COMMIT | source-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 1 |
| distant | split | RELEASE | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | split | RELEASE | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | split | RELEASE | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | split | RELEASE | destination-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| distant | split | RELEASE | source-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 1 |
| near | merge | NONE | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | merge | NONE | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | merge | JOURNAL | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | JOURNAL | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | JOURNAL | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | JOURNAL | records-behind | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | merge | LOAD | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | LOAD | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | LOAD | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | NOTIFY | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | NOTIFY | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | NOTIFY | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | MOVE | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | MOVE | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | MOVE | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | MOVE | destination-only | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | MOVE | source-only | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 1 |
| near | merge | COMMIT | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | merge | COMMIT | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | merge | COMMIT | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | merge | COMMIT | records-behind | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | merge | COMMIT | destination-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | merge | COMMIT | source-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 1 |
| near | merge | RELEASE | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | merge | RELEASE | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | merge | RELEASE | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | merge | RELEASE | destination-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | merge | RELEASE | source-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 1 |
| near | split | NONE | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | split | NONE | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | split | JOURNAL | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | JOURNAL | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | JOURNAL | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | JOURNAL | records-behind | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | split | LOAD | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | LOAD | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | LOAD | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | NOTIFY | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | NOTIFY | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | NOTIFY | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | MOVE | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | MOVE | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | MOVE | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | MOVE | destination-only | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | MOVE | source-only | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | COMMIT | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | split | COMMIT | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | split | COMMIT | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | split | COMMIT | records-behind | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | split | COMMIT | destination-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | split | COMMIT | source-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | split | RELEASE | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | split | RELEASE | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | split | RELEASE | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | split | RELEASE | destination-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | split | RELEASE | source-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | hop | NONE | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | hop | NONE | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | hop | JOURNAL | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | JOURNAL | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | JOURNAL | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | JOURNAL | records-behind | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | hop | LOAD | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | LOAD | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | LOAD | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | NOTIFY | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | NOTIFY | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | NOTIFY | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | MOVE | orderly | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | MOVE | abrupt | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | MOVE | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | MOVE | destination-only | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | MOVE | source-only | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 1 |
| near | hop | COMMIT | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | hop | COMMIT | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | hop | COMMIT | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | hop | COMMIT | records-behind | pass | pass | pass | pass | pass | pass | pass | 1 / 0 / 0 |
| near | hop | COMMIT | destination-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | hop | COMMIT | source-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 1 |
| near | hop | RELEASE | orderly | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | hop | RELEASE | abrupt | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | hop | RELEASE | abrupt-flushed | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | hop | RELEASE | destination-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 0 |
| near | hop | RELEASE | source-only | pass | pass | pass | pass | pass | pass | pass | 0 / 0 / 1 |
