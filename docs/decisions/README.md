# Design documents, decision records and research reports

Outputs of `design` and `research` nodes in [the roadmap](../roadmap.md), and any other significant architectural decision.

- Name each file with its roadmap node ID and a short slug, e.g. `MOVE-05-spacecraft-representation.md`. A node may produce several files. Decisions not tied to a node use `DR-NNN-slug.md`.
- Start each file with its node ID. Do not add a status line: node status lives only in the roadmap.
- A decision record states the context, the options considered, the evidence, the decision, the rejected alternatives and the consequences. Once accepted, it is not rewritten. A later record supersedes it, and each record links to the other.
- Update `docs/architecture.md` when a decision changes a boundary or resolves one of its open decisions.
