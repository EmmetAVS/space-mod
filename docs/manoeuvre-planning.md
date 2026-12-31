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

**Plans.** The *intended path* is the motion if every node acted at once. Each burn is one firing of the engine, as a rule at nearly full throttle, with a slowly turning thrust direction: six numbers (start, throttle, two direction angles, two turn rates) that are solved for by Newton's method so that the craft is on the intended path, in position and velocity, when the burn ends. Each burn starts from where the earlier ones really leave the craft, so errors do not add up and no correction burns are needed. A position error that is already well within the limit is left alone, because turning a short burn to remove millimetres would cost more propellant than the change itself. Where the error is too large for a short burn, the change is spread over a longer burn at low throttle, still centred on its node: a burn of a few tens of millimetres per second may then last seconds or minutes. Rounding the intended path to a `double` at each node would leave an error that grows with every coast, and on very elongated paths by thousands of times at each, so it is followed in as many digits as it needs (`spacemod.orbit.ExactState`), checked against a copy with fewer.

**Tiny nodes.** A node under 1e-9 m/s is ignored. A node under 0.001 m/s gets a burn where it can: the planner first looks for a plan with a burn for every node, and if there is none, it leaves out all nodes under 0.001 m/s. So `burns` may be shorter than the list of nodes: match them by `PlannedBurn.node`, not by index.

When a long coast follows, throttle and direction are corrected once more, so that the craft is on time at the next node; a burn therefore depends very slightly on the node after it. This moves the final velocity by no more than a few hundredths of a millimetre per second. Over long coasts the correction needed is finer than a `double` state can show, and the planner tries up to a hundred thousand burns that differ a little until one rounds well, which takes up to about half a second. There is no limit on the length of a coast as such, closed or open; if no burn rounds well enough, the plan fails with `NO_BURN_FOUND`. See the known gap below.

**Rendezvous.** For each part, a grid of departure and arrival instants is solved with Lambert's method for every number of whole turns, and the best points are improved by a simplex descent over the two instants. The target is read only through `Trajectory.at`, so it may burn, or be any future kind of trajectory.

## Limits

**Accuracy (R3).** At the end of every burn of a successful plan the craft is within `0.1 m + 4e-12 · |r|` and `2e-5 m/s + 4e-12 · |v|` of the intended path. The planner returns `NO_BURN_FOUND` rather than a plan outside this. The guarantee is about burn ends: over the coast that follows, a velocity error of this size grows.

**When a plan succeeds (R4).** Guaranteed if every node of at least 0.001 m/s meets all of these; outside them a plan may still succeed, or fail with a reason. Tiny nodes never make a plan fail that would succeed without them.

- Change of velocity from 0.01 m/s up to 1.6 times the exhaust velocity.
- Every coast of the intended path is supported (CORE-14 R3), with a period scale of at least 630 s throughout the burns.
- Speed just before and just after the node 0.2 to 2.5 times the local circular speed.
- The burn covers at most 0.5 rad of the orbit (7 minutes in a low Earth orbit) and lasts at most 5 h at full throttle. There are no split burns and no low-thrust spirals.
- Acceleration 0.001 to 150 m/s²; engine and masses inside CORE-06 R7's range, with 1 % to spare.
- At least 1.1 times the propellant the rocket equation asks for.
- Nodes leave room: the node is at least its full-throttle time and a second after the craft's state, and at least both full-throttle times plus a second after the previous node.
- The coast since the previous node is at most 40 of its own periods if it is an ellipse, otherwise at most the period scale at the previous node.
- Arrival sensitivity at most 100 m: how far the arrival at a node moves if the speed just after the previous node (of at least 0.001 m/s) changes by one part in 2⁵³, about one step of a `double`.

Each burn then uses at most the propellant for `1.03 |Δv| + 1e-4 m/s` and contains its node's instant, or starts or ends within 1 ms of it. `trajectory` claims `accuracyGuaranteed` unless the path has gone faster than 99 km/s or farther than 9.9e11 m from the body (6.6 au, inside Saturn's orbit): beyond 100 km/s and 1e12 m powered flight claims no accuracy (CORE-06 R7). The plan still meets the limits of R3 there.

**Arrival sensitivity.** The state after a burn is held in `double`, and on a very elongated path one step of a `double` there moves the arrival at the next node a long way. What matters is that distance, not the length of the coast: under a millimetre for flights to Mars, centimetres to Neptune or Pluto, metres once round a comet's orbit, kilometres once round an orbit of a century that dives close to the Sun. Beyond 100 m a plan may still succeed, and is then as accurate as any other, or fail with `NO_BURN_FOUND`; or a burn may use more propellant than R4 allows. Above 100 km many fail.

On such paths a burn of milliseconds may be replaced by one of minutes or hours at a small throttle, which contains its node: only a long burn can remove centimetres left over from the burn before.

**Rendezvous (R8).** Every transfer returned is correct whatever the request: it departs in its part, flies no longer than `longestFlight`, makes the turns it states in the craft's direction of motion, stays at least `lowestDistance` from the body's centre, and arrives.

How cheap it is, is promised only in this *search range*: the craft's and the target's paths over the request are supported coasts of eccentricity at most 0.75 that stay more than `lowestDistance` from the centre; `longestFlight` is at least half the shorter of their periods and at most 34 times it; `latest − earliest` is at most 34 times it; and each part is at least a tenth of it. Within it,

- each part's `cheapest` costs at most 5 % + 1 m/s more than any transfer that departs in that part, and is there if one costs less than twice the craft's speed;
- `best()` costs at most 1 % + 1 m/s more than any transfer in the whole request.

Both compare with transfers whose directions at departure and arrival are not within 2° of the same or opposite: there the plane of flight turns on small details, and an isolated cheap transfer may be missed. Outside the search range the call still ends, but transfers may be dearer or missing. Longer flights give cheaper transfers with more turns; `longestFlight` is how the caller trades time against propellant.

A rendezvous with offset zero ends inside the other craft. Ask for a distance.

**Not included:** more than two nodes per transfer, flybys, interception without matching velocity, transfers against the direction of motion, the atmosphere and drag (CORE-09), turning the craft to the burn direction, and executing a plan in the game (TIME-04).

## Cost

A node takes milliseconds to plan, and up to a second or two where a coast of many years follows it. A search takes from a fraction of a second to a few seconds for an ordinary request, and up to about two minutes at the far end of the range (34 periods of departures and flights between elongated orbits), so run it off the server thread. A search is as slow as the target's `at`: a target in the middle of a burn of 100 hours takes about 100 s.
