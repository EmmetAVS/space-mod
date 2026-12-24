package rend05.session;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import region02.Refused;
import region02.RegionManager;
import rend05.server.StateTable;
import rend05.view.Coast;
import rend05.view.CraftRecord;
import rend05.view.Scenarios;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.space.SpaceDimension;
import spacemod.universe.Universe;

/**
 * One scenario under way: its craft placed on their orbits, and its kicks, turns, burns and destruction
 * when they fall due.
 */
public final class ScenarioPlay {
    /** The flight controls' 45°/s. */
    private static final double TURN_DEGREES_PER_TICK = 2.25;

    private static final class Pilot {
        int turnTicks;
        double turn;
        int burnTicks;
        double throttle;
        boolean held;
    }

    private final Scenarios.Scenario scenario;
    /** The universe time the scenario's times count from. */
    private final long start;
    private final List<UUID> craft = new ArrayList<>();
    private final List<Pilot> pilots = new ArrayList<>();
    private int next;

    private ScenarioPlay(Scenarios.Scenario scenario, long start) {
        this.scenario = scenario;
        this.start = start;
    }

    /**
     * Places new craft now, on the orbits that bring them to the scenario's starting places after
     * {@code waitSeconds}, which gives the viewer time to be seated.
     */
    public static ScenarioPlay start(MinecraftServer server, String name, double waitSeconds) {
        Scenarios.Scenario scenario = Scenarios.of(name);
        RegionManager regions = RegionManager.of(server);
        StateTable table = StateTable.of(server);
        ServerLevel space = server.getLevel(SpaceDimension.KEY);
        long now = regions.now();
        ScenarioPlay play = new ScenarioPlay(scenario, now + Math.round(waitSeconds * 20) * 50_000);
        List<AstroState> states = Scenarios.states(scenario, play.start);
        for (int i = 0; i < states.size(); i++) {
            Scenarios.Craft wanted = scenario.craft().get(i);
            AstroState state = Coast.at(states.get(i), now)
                    .orElseThrow(() -> new Refused("a craft of " + name + " has no state now"));
            Quat rotation = Quat.ofYaw(wanted.yaw());
            if (wanted.entity()) {
                BlockPos at = new BlockPos(8 * i, 128, 0);
                CraftEntity made = CraftEntity.create(space,
                        new CraftPose(new Vec(at.getX() + 0.5, at.getY(), 0.5), rotation));
                // Put in its region before it is added, so that no client is ever told another place.
                regions.orbit(made, state);
                if (!space.addFreshEntity(made)) {
                    throw new Refused("a craft could not be added");
                }
                play.craft.add(made.craftId());
            } else {
                UUID id = UUID.randomUUID();
                table.put(new CraftRecord(id, state, now, rotation, Vec.ZERO, 0, false, Vec.ZERO));
                play.craft.add(id);
            }
            play.pilots.add(new Pilot());
        }
        return play;
    }

    /** Every craft the world holds, saved or in the level, is destroyed. A discarded entity alone comes back. */
    public static void destroyAllCraft(MinecraftServer server) {
        Universe universe = Universe.of(server);
        List.copyOf(universe.crafts()).forEach(saved -> universe.destroy(saved.id()));
        server.getLevel(SpaceDimension.KEY).getEntities(CraftEntities.CRAFT.get(), c -> true)
                .forEach(CraftEntity::discard);
    }

    public Scenarios.Scenario scenario() {
        return scenario;
    }

    public List<UUID> craft() {
        return craft;
    }

    /** Seconds of universe time since the scenario's start; negative while the viewer is brought. */
    public double elapsed(long now) {
        return (now - start) / 1e6;
    }

    /** Called before each tick's work. */
    public void tick(MinecraftServer server) {
        if (!server.tickRateManager().runsNormally()) {
            return;
        }
        RegionManager regions = RegionManager.of(server);
        long now = regions.now();
        while (next < scenario.actions().size() && scenario.actions().get(next).at() <= elapsed(now) + 1e-9) {
            act(server, scenario.actions().get(next++), now);
        }
        for (int i = 0; i < pilots.size(); i++) {
            fly(regions, craft.get(i), pilots.get(i));
        }
    }

    private void act(MinecraftServer server, Scenarios.Action action, long now) {
        UUID id = craft.get(action.craft());
        CraftEntity entity = RegionManager.of(server).entity(id);
        switch (action) {
            case Scenarios.Kick kick -> {
                if (entity == null) {
                    throw new Refused("only a craft with an entity is kicked");
                }
                AstroState state = entity.astroState(now).orElseThrow(() -> new Refused("the craft is not orbiting"));
                entity.placeInOrbit(Scenarios.kicked(state, start, kick.velocity()));
            }
            case Scenarios.Turn turn -> {
                pilots.get(turn.craft()).turnTicks =
                        (int) Math.round(Math.abs(turn.degrees()) / TURN_DEGREES_PER_TICK);
                pilots.get(turn.craft()).turn = Math.signum(turn.degrees()) * Math.PI / 4;
            }
            case Scenarios.Burn burn -> {
                pilots.get(burn.craft()).burnTicks = (int) Math.round(burn.seconds() * 20);
                pilots.get(burn.craft()).throttle = burn.throttle();
            }
            case Scenarios.Destroy destroy -> {
                Universe.of(server).destroy(id);
                if (entity != null) {
                    entity.discard();
                }
                StateTable.of(server).remove(id, true);
            }
        }
    }

    private void fly(RegionManager regions, UUID id, Pilot pilot) {
        boolean turning = pilot.turnTicks > 0;
        boolean burning = pilot.burnTicks > 0;
        if (!turning && !burning && !pilot.held) {
            return;
        }
        CraftEntity entity = regions.entity(id);
        if (entity == null) {
            return;
        }
        // Steering about the craft's own up axis turns its nose left.
        entity.scriptControls(turning ? new Vec(0, pilot.turn, 0) : Vec.ZERO, burning ? pilot.throttle : 0, burning);
        pilot.turnTicks -= turning ? 1 : 0;
        pilot.burnTicks -= burning ? 1 : 0;
        // Controls hold until replaced, so they are let go a tick after they were last used.
        pilot.held = turning || burning;
    }
}
