package region02;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import region02.math.Scenarios;
import spacemod.craft.CraftEntity;
import spacemod.craft.PilotInput;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;

/** One scenario under way: its craft, and its kicks and burns when they fall due. */
public final class ScenarioRun {
    private static final double TURN_DEGREES_PER_TICK = 2.25;

    /** What a craft's scripted pilot is doing: ticks of turning or burning still to send. */
    private static final class Pilot {
        int turnTicks;
        int burnTicks;
        double throttle;
        boolean burning;
        /** Steering was sent last tick: it holds until replaced, so it has to be let go. */
        boolean steering;
    }

    private final Scenarios.Scenario scenario;
    private final long start;
    /** Ticks the script waits, while players are brought to the craft. */
    private int wait;
    private final List<UUID> craft = new ArrayList<>();
    private final List<Pilot> pilots = new ArrayList<>();
    private int next;

    private ScenarioRun(Scenarios.Scenario scenario, long start) {
        this.scenario = scenario;
        this.start = start;
    }

    /**
     * Places new craft on the scenario's orbits, each in a region of its own unless it starts within
     * merging distance of one, and starts the script.
     */
    public static ScenarioRun start(RegionManager manager, String name) {
        return start(manager, name, 0);
    }

    /** The same, with the script's times counted from {@code waitSeconds} after the craft are placed. */
    public static ScenarioRun start(RegionManager manager, String name, double waitSeconds) {
        Scenarios.Scenario scenario;
        try {
            scenario = Scenarios.of(name);
        } catch (IllegalArgumentException unknown) {
            throw new Refused(unknown.getMessage());
        }
        long now = manager.now();
        ScenarioRun run = new ScenarioRun(scenario, now);
        run.wait = (int) Math.round(waitSeconds * 20);
        List<AstroState> states = Scenarios.states(scenario, Scenarios.reference(now));
        ServerLevel space = manager.space();
        List<CraftEntity> made = new ArrayList<>();
        for (int i = 0; i < states.size(); i++) {
            BlockPos at = new BlockPos(8 * i, 128, 0);
            made.add(CraftEntity.create(space, new CraftPose(new Vec(at.getX() + 0.5, at.getY(), 0.5),
                    Quat.ofYaw(scenario.craft().get(i).yaw()))));
        }
        // Each is put in its region before it is added, so that it is added where it belongs and no client
        // is ever told another place (see Transfer.relocate).
        for (int i = 0; i < states.size(); i++) {
            manager.orbit(made.get(i), states.get(i));
            if (!space.addFreshEntity(made.get(i))) {
                throw new Refused("a craft could not be added");
            }
            run.craft.add(made.get(i).craftId());
            run.pilots.add(new Pilot());
        }
        manager.scenario(run);
        manager.event(null, "scenario", "name=" + name + ";start_us=" + now + ";craft="
                + String.join("+", run.craft.stream().map(UUID::toString).toList()));
        return run;
    }

    public Scenarios.Scenario scenario() {
        return scenario;
    }

    public long startT() {
        return start;
    }

    public List<UUID> craft() {
        return craft;
    }

    /** Seconds of universe time since the script's start; negative while it waits. */
    public double elapsed(RegionManager manager) {
        return (manager.now() - start) / 1e6 - wait / 20.0;
    }

    /** @return false once nothing is left to do */
    boolean tick(RegionManager manager) {
        long ticks = Math.round((manager.now() - start) / 50_000.0) - wait;
        while (next < scenario.actions().size() && Math.round(scenario.actions().get(next).at() * 20) <= ticks) {
            Scenarios.Action action = scenario.actions().get(next++);
            if (action instanceof Scenarios.Kick kick) {
                CraftEntity entity = manager.entity(craft.get(kick.craft()));
                if (entity != null) {
                    manager.kickRelative(entity, start, kick.velocity());
                }
            } else if (action instanceof Scenarios.Turn turn) {
                pilots.get(turn.craft()).turnTicks = (int) Math.round(Math.abs(turn.degrees()) / TURN_DEGREES_PER_TICK);
            } else if (action instanceof Scenarios.Burn burn) {
                pilots.get(burn.craft()).burnTicks = (int) Math.round(burn.seconds() * 20);
                pilots.get(burn.craft()).throttle = burn.throttle();
            }
        }
        boolean busy = next < scenario.actions().size();
        for (int i = 0; i < pilots.size(); i++) {
            busy |= fly(manager, craft.get(i), pilots.get(i));
        }
        return busy;
    }

    /** Sends the flight controls' messages on behalf of whoever sits in the pilot's seat. */
    private boolean fly(RegionManager manager, UUID id, Pilot pilot) {
        if (pilot.turnTicks == 0 && pilot.burnTicks == 0 && !pilot.burning && !pilot.steering) {
            return false;
        }
        CraftEntity entity = manager.entity(id);
        UUID occupant = entity == null ? null : entity.occupant(0);
        ServerPlayer player = occupant == null ? null : manager.server().getPlayerList().getPlayer(occupant);
        if (player == null) {
            manager.event(null, "no-pilot", "craft=" + id);
            pilot.turnTicks = 0;
            pilot.burnTicks = 0;
            pilot.burning = false;
            pilot.steering = false;
            return false;
        }
        int steering = 0;
        int step = 0;
        boolean toggle = false;
        if (pilot.turnTicks > 0) {
            steering = PilotInput.YAW_LEFT;
            pilot.turnTicks--;
        }
        if (pilot.burnTicks > 0) {
            if (!pilot.burning) {
                double current = entity.flightTelemetry().map(f -> f.throttle()).orElse(0.0);
                step = current < pilot.throttle ? 1 : 0;
                toggle = true;
                pilot.burning = true;
            }
            pilot.burnTicks--;
        } else if (pilot.burning) {
            toggle = true;
            pilot.burning = false;
        }
        pilot.steering = steering != 0;
        new PilotInput(entity.getId(), steering, step, toggle).handle(player);
        return true;
    }
}
