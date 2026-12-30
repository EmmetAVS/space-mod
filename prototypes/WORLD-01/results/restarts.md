# Disconnects, stops, kills and a refused rider (spec R6)

Written by `tools/restarts.py`. Two linked craft 30 m apart, a simulated rider in each, seats 2 and 1.
A second server on the same world is looked at once both players are back. A case passes if each craft
exists exactly once, on the side its record was last saved on, with its fuel and link, 30 m apart to 1 cm, and
each rider sits in their old seat, in the same dimension, by the server's and their client's account.

**18 of 18 pass.**

| case | what happens | craft afterwards | up | down |
|---|---|---|---|---|
| stop-before | orderly stop in the tick of the crossing, before it | not across | pass | pass |
| stop-after | orderly stop in the tick of the crossing, after it | across | pass | pass |
| kill-before | killed before the crossing; everything last saved before it | not across | pass | pass |
| kill-after | killed after the crossing; everything last saved before it | not across | pass | pass |
| kill-universe | killed after the crossing with only the universe file written since | across | pass | pass |
| kill-players | killed after the crossing with only the players' files written since | not across | pass | pass |
| leave-before | rider A disconnects 2 s after the start, before the crossing; is back 2 s after it | across | pass | pass |
| leave-during | rider A disconnects in the tick of the crossing; is back 2 s after it | across | pass | pass |
| refuse | another mod refuses rider B the change of dimension | across | pass | pass |

An orderly stop 3 s into a flight at 250 m/s over terrain still being made: 4 of 4 servers came to an end.
