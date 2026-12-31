# CORE-08 verifier handoff, 2026-12-31

A note for the next verification session, correct when committed. It is not a report: [R008](R008.md) is the latest
verdict, and the roadmap is the record of node status.

**CORE-08's verification is done: C10 passes.** It waits on the requester's `space-agent CORE-08 accept`, before
`tools/harness/full-run main` or after CORE-18 is accepted (R008, "Summary").

A new session is needed only if acceptance fails or something changes:

| If | Then |
| --- | --- |
| A new candidate appears | Check it as usual |
| The contract changes on `main` | Update the suite and freeze it as `v6` before evaluating |
| `full-run main` records a failure that becomes needed here | Run `tools/harness/full-run CORE-08` once it is repaired |
