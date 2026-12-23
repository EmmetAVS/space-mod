# CORE-04: Trajectory prediction and event architecture

Roadmap node: **CORE-04** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `design`.

Verification level: review

Requirements in this document are binding. They tighten the roadmap's "Done when" for CORE-04 and do not loosen it. They say what the decision record must settle, not which design it chooses; the design is proposed in the ExecPlan and reviewed by the requester.

## Contract documents

None.

## Objective

Navigation displays, manoeuvre planning, autopilot, time warp, collision detection, rendezvous and region preparation all need to know where objects will be and when something happens to them. They must get those answers from one predictor that uses the same physics as actual flight, and must not assume that every path has Keplerian elements, so that later physics models can be added without rewriting them. This node records that architecture in `docs/decisions/CORE-04-trajectory-events-prediction.md`, so that CORE-07 (event detection) and the warp, collision, planning and region nodes can be specified against it.

## Terms

- **Trajectory:** what an object's motion is predicted to be, as a function of universe time (CORE-02 §2).
- **Provider:** the physics model that computes a trajectory over some span, such as CORE-01's coast or CORE-06's powered flight.
- **Event:** an instant at which something happens to one object, or between two objects or an object and a body, that a consumer must know about.
- **Predictable:** an object whose future states over an interval are known now well enough for time warp to skip over that interval.

## Requirements

### R1. Trajectory contract

The record defines what a trajectory supplies to its consumers, and its failure and accuracy semantics. The contract is based on the state at a requested instant together with information about where that state is valid and predictable. It does not require Keplerian elements, conic parameters or any other model-specific quantity. It defines whatever, beyond states at instants, interval searches need to work without sampling. Times are CORE-02 universe instants and states are CORE-02 §3 body-centred states. It is precise enough that CORE-07 can implement it without choosing a semantics. Java signatures may be given as illustration; CORE-07's task spec fixes the final API.

### R2. Determinism

The record states the properties every provider must have so that the state at an instant does not depend on which other instants were evaluated, or in which order, or with what step. It also states which record changes keep earlier predictions valid. It shows how these properties make a warped interval end in the same state as the same interval at normal rate.

### R3. Current providers

The record shows how CORE-01's analytical coast, CORE-06's powered flight and BODY-01's bodies on rails each meet R1 and R2. Where one does not yet meet them, the record names the gap and the node that closes it. It changes none of their approved requirements.

### R4. Event types

The record lists the event types needed by the consumers named in the Objective and by CORE-07's "Done when". For each type it gives the defining condition, the objects involved, any parameters a consumer supplies, and whether the definition is general or model-specific. It defines what an event report contains, including enough to identify the event so that it is resolved once (DR-001 decision 8).

### R5. Detection over intervals

The record states how events are found over an interval of any length, and what "no event is skipped however large the step" guarantees exactly. This includes the time resolution, how an event's instant is fixed, the tolerance below which a grazing event may be missed, how searches treat segment boundaries and different central bodies, and how the cost grows with the length of the span, the number of events and the number of objects.

### R6. Predictability and time warp

The record defines when an object counts as predictable over an interval, and classifies at least these cases: coasting, manual piloting, executing a committed plan of burns, in contact with or attached to another object, an object moved by Minecraft rather than by the core, unloaded, deployed, and a celestial body. It states the role of the accuracy guarantee, how a provider becomes eligible for warp, and the invariants that every advance of the clock (normal or warped) must respect so that no state-changing event is skipped or resolved twice. It states how changed trajectories and new objects invalidate predictions without disturbing unrelated ones. It leaves consent, warp rates and stop policy to TIME-02 to TIME-04.

### R7. Consumers and ownership

The record explains how each consumer named in the Objective uses the contract, including predictions that are not committed (plans under consideration). It assigns each part of the architecture to the roadmap node that builds it. Where no existing node owns a needed part, it says so and does not edit the roadmap.

### R8. Path for later providers

The record states what a later provider (for example patched conics, drag, restricted three-body or numerical integration) must supply to join the architecture, with patched conics and one numerical model worked through. It requires no framework, registry, plugin interface or new dependency now, and no implementation of those models.

### R9. Evidence and hypotheses

Claims about feasibility, cost or correctness of the detection method are backed by a prototype that can be re-run from the repository, with its results stated, or are marked unverified. Statements that later nodes must confirm are marked as hypotheses and name the node that tests them and an observation that would refute them. Numeric examples can be recomputed from the record or the prototype.

### R10. Consistency, size and links

The record is consistent with the approved contracts of CORE-01, CORE-02 and CORE-06, [DR-001](../decisions/DR-001-revised-product-direction.md) and [architecture.md](../architecture.md) §4, §8 and §15, and changes none of their requirements. It records the options considered and the rejected alternatives. It is short (about 300 lines at most). `docs/architecture.md` points to it from §8 and from the CORE-04 entry in §14.

## Acceptance criteria

The level is `review`: the requester reviews the record and the candidate's summary. There is no independent suite. R1 to R10 are the checklist, and the candidate's message says where the record meets each.

## Out of scope

- Production code in `core` or `mod`. A prototype under `prototypes/CORE-04/` is allowed as evidence.
- Numerical tolerances for event location and the acceptance cases (CORE-07).
- Warp consent, rates and stop policy (TIME-02 to TIME-04); region interaction criteria and ranges (REGION-03); impact confirmation and resolution (IMPACT-01); manoeuvre and transfer algorithms (CORE-08); the persistence schema (PERSIST-01).
- Implementing patched conics, drag, restricted three-body or numerical providers (CORE-05, CORE-09, SOL-06).

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-20 | First version. | Planning. |
