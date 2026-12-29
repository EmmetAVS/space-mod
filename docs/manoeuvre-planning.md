# Manoeuvre planning (`core`)

Roadmap node: CORE-08 (status in `docs/roadmap.md`). Requirements are in `docs/tasks/CORE-08-manoeuvre-planning.md`, which is authoritative; this page describes the implementation and how to use it.

## Purpose

`spacemod.plan` is what a map view is built on: it turns "change my velocity by this much at this time" into engine burns with a predicted result, and it finds those changes for two common goals, raising or lowering an orbit and meeting a target. Everything is about one central body, the craft's, and every result names it. Transfers between bodies (to the Moon and back) are CORE-15.

## The four things

| | What it is |
| --- | --- |
| **Node** (`ManoeuvreNode`) | An instant and a change of velocity, as prograde (x), normal (y) and radial (z, away from the body) parts in m/s. It is meant as if the change happened at once. |
| **Plan** (`ManoeuvrePlan`) | The nodes turned into finite engine burns, with a `PoweredTrajectory` that flies them. For each burn: where the craft will be when it ends (`predicted`), where an instantaneous manoeuvre would have it (`intended`), and the propellant used and left. |
| **Transfer** (`Transfer`) | Two nodes, leaving and arriving, with the total change of velocity. Its nodes go straight into `plan`. |
| **Windows** (`DepartureWindows`) | A range of departure times cut into equal parts, with the cheapest transfer found in each. A launch window is a run of cheap parts. |

The planner, the transfer planner and all the results are immutable or stateless, safe to share between threads, and give the same answer bit for bit for the same arguments.

## Example

```java
var catalog = new BodyCatalog();
var engine = new Propulsion(1_000, 20_000, 3_000);           // dry kg, max thrust N, exhaust m/s
var orbit = new StateVector(new Vector3(6_771_000, 0, 0), new Vector3(0, 7_672.6, 0));
var craft = new Craft(BodyCatalog.EARTH, engine, new FlightState(0, orbit, 200));

// A station in the same orbit, 5 degrees ahead. Any Trajectory will do.
var there = new StateVector(new Vector3(6_745_229.9, 590_130.6, 0),
        new Vector3(-668.7, 7_643.4, 0));
Trajectory station = new PoweredTrajectory(catalog, BodyCatalog.EARTH, engine,
        new FlightState(0, there, 0), List.of(), false);

// Leave within six hours, in four parts; fly at most twelve; stay above 100 km; stop 200 m short.
long hour = 3_600_000_000L;
var request = new RendezvousRequest(hour / 60, 6 * hour, 4, 12 * hour, 6_471_000,
        new Vector3(-200, 0, 0));
DepartureWindows windows = new TransferPlanner(catalog).rendezvous(craft, station, request);

Transfer best = windows.best().orElseThrow();                // no transfer: nothing to plan
PlanResult result = new ManoeuvrePlanner(catalog).plan(craft, best.nodes());
switch (result) {
    case PlanResult.Success ok -> {
        for (PlannedBurn b : ok.plan().burns()) {
            System.out.printf("burn %d..%d µs, %.1f kg%n",
                    b.burn().start(), b.burn().end(), b.propellantUsed());
        }
        TrajectoryResult at = ok.plan().trajectory().at(best.arrival() + hour / 60);
    }
    case PlanResult.Failure f -> System.err.println(f.reason() + " at node " + f.node());
}
```

A Hohmann transfer is one call: `hohmann(craft, departure, radius)`. It changes to a circle of that radius in the plane of the present orbit, and from an elliptical orbit is cheapest when `departure` is at an apsis, which is the caller's choice.

`Lambert.solve` is the underlying two-point problem, public because other tools need it.

Nodes can also be written from a wanted velocity: `ManoeuvreNode.between(time, stateBefore, velocityAfter)`.

## How it works

**Plans.** The *intended path* is the motion if every node acted at once. Each burn is one firing of the engine, as a rule at nearly full throttle, with a slowly turning thrust direction: six numbers (start, throttle, two direction angles, two turn rates) that are solved for by Newton's method so that the craft is on the intended path, in position and velocity, when the burn ends. Each burn starts from where the earlier ones really leave the craft, so errors do not add up and no correction burns are needed. A position error that is already well within the limit is left alone, because turning a short burn to remove millimetres would cost more propellant than the change itself. Where the error is too large for a short burn, the change is spread over a longer burn at low throttle, still centred on its node: a burn of a few tens of millimetres per second may then last seconds or minutes. The intended path is held to about 31 digits (`spacemod.orbit.PreciseState`): rounding it to a `double` at each node would leave an error in the velocity that grows with every coast.

**Tiny nodes.** A node under 1e-9 m/s is ignored. A node under 0.001 m/s gets a burn where it can: the planner first looks for a plan with a burn for every node, and if there is none, it leaves out all nodes under 0.001 m/s. So `burns` may be shorter than the list of nodes: match them by `PlannedBurn.node`, not by index.

When a long coast follows, throttle and direction are corrected once more, so that the craft is on time at the next node; a burn therefore depends very slightly on the node after it. This moves the final velocity by no more than a few hundredths of a millimetre per second. Over coasts of centuries the correction needed is finer than a `double` state can show, and the planner tries burns that differ in their last digits until one rounds well. There is no limit on the length of a coast as such, closed or open; if no burn rounds well enough, the plan fails with `NO_BURN_FOUND`. See the known gaps below.

**Rendezvous.** For each part, a grid of departure and arrival instants is solved with Lambert's method for every number of whole turns, and the best points are improved by a simplex descent over the two instants. The target is read only through `Trajectory.at`, so it may burn, or be any future kind of trajectory.

## Limits

**Accuracy (R3).** At the end of every burn of a successful plan the craft is within `0.1 m + 4e-12 · |r|` and `2e-5 m/s + 4e-12 · |v|` of the intended path. The planner returns `NO_BURN_FOUND` rather than a plan outside this. The guarantee is about burn ends: over the coast that follows, a velocity error of this size grows.

**When a plan succeeds (R4).** Guaranteed inside all of these; outside them a plan may still succeed, or fail with a reason.

- Nodes from 0.01 m/s up to 1.6 times the exhaust velocity. (The other conditions below are for nodes of at least 0.001 m/s; tiny ones never make a plan fail that would succeed without them.)
- The burn covers at most 0.5 rad of the orbit (7 minutes in a low Earth orbit) and lasts at most 5 h at full throttle. There are no split burns and no low-thrust spirals.
- Acceleration 0.001 to 150 m/s²; speed 0.2 to 2.5 times the local circular speed; period scale of at least 630 s.
- At least 1.1 times the propellant the rocket equation asks for.
- Nodes leave each other room: at least both full-throttle times plus a second apart, and at most 40 periods of coasting between them.
- Where the path has gone faster than 100 km/s, or farther than 1e12 m from the body (6.7 au, inside Saturn's orbit), `trajectory` does not claim `accuracyGuaranteed`, because powered flight guarantees it no further (CORE-06 R7); R4 promises the flag up to 99 km/s and 9.9e11 m. The plan still meets the limits above.

**Known gaps.** Both need paths of eccentricity near 1 and coasts of years, and are recorded in the ExecPlan under "Open defects".

- After coasts of decades or more on such a path, a plan inside R4's ranges can fail with `NO_BURN_FOUND`, or a burn use more propellant than R4 allows.
- With several nodes each many revolutions and centuries apart on such a path, the intended path itself is not held precisely enough, and a burn of a successful plan can be outside the accuracy limits above.

**Rendezvous (R8).** Its transfers are always correct (they arrive, make the turns they state and stay above `lowestDistance`). They are also close to the cheapest when both paths are coasts of eccentricity at most 0.75 that stay above `lowestDistance`, flights and the range of departures are at most 34 of the shorter period, the longest flight is at least half that period, and each part is at least a tenth of it. Outside this, transfers may be dearer or missing. Transfers whose two directions are within 2° of the same or opposite may be missed. Longer flights give cheaper transfers with more turns; `longestFlight` is how the caller trades time against propellant.

A rendezvous with offset zero ends inside the other craft. Ask for a distance.

**Not included:** more than two nodes per transfer, flybys, interception without matching velocity, transfers against the direction of motion, the atmosphere and drag (CORE-09), turning the craft to the burn direction, and executing a plan in the game (TIME-04).

## Cost

A node takes milliseconds to plan, and up to a second or two where a coast of many years follows it. A search takes from a fraction of a second to a few seconds for an ordinary request, and up to about two minutes at the far end of the range (34 periods of departures and flights between elongated orbits), so run it off the server thread. A search is as slow as the target's `at`: a target in the middle of a burn of 100 hours takes about 100 s.
