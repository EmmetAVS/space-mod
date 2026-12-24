package spacemod.craft;

import static spacemod.craft.CraftCommands.craftArgument;
import static spacemod.craft.CraftCommands.execute;
import static spacemod.craft.CraftCommands.find;
import static spacemod.craft.CraftCommands.number;
import static spacemod.craft.CraftCommands.shortId;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.clock.WorldClock;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.coast.Placement;
import spacemod.craft.CraftCommands.Refused;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.universe.CraftRecord;

/** The {@code /spacemod craft orbit} commands (FLY-01 R1). */
final class OrbitCommands {
    static LiteralArgumentBuilder<CommandSourceStack> build() {
        RequiredArgumentBuilder<CommandSourceStack, String> craft = craftArgument();
        craft.then(Commands.literal("clear").executes(c -> execute(c, OrbitCommands::clear)));
        craft.then(Commands.literal("info").executes(c -> execute(c, OrbitCommands::info)));
        for (String id : new String[] {BodyCatalog.EARTH, BodyCatalog.MOON, BodyCatalog.SUN}) {
            craft.then(Commands.literal(name(id))
                    .then(Commands.literal("circular")
                            .then(Commands.argument("altitude-km", number())
                                    .executes(c -> execute(c, context -> circular(context, id, 0)))
                                    .then(Commands.argument("inclination-deg", number())
                                            .executes(c -> execute(c, context -> circular(context, id,
                                                    DoubleArgumentType.getDouble(context, "inclination-deg")))))))
                    .then(Commands.literal("state")
                            .then(Commands.argument("x", number()).then(Commands.argument("y", number())
                            .then(Commands.argument("z", number()).then(Commands.argument("vx", number())
                            .then(Commands.argument("vy", number()).then(Commands.argument("vz", number())
                                    .executes(c -> execute(c, context -> state(context, id)))))))))));
        }
        return Commands.literal("orbit").then(craft);
    }

    /** A catalog id without its namespace: the name the commands use. */
    static String name(String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    private static String circular(CommandContext<CommandSourceStack> context, String id, double inclination)
            throws Refused {
        CraftRecord craft = find(context);
        double altitude = DoubleArgumentType.getDouble(context, "altitude-km") * 1000;
        if (!Double.isFinite(altitude) || !Double.isFinite(inclination)) {
            throw new Refused("every number must be finite");
        }
        if (inclination < 0 || inclination > 180) {
            throw new Refused("the inclination must be from 0 to 180 degrees");
        }
        Body body = Bodies.CATALOG.body(id);
        if (!(body.radius() + altitude > 0)) {
            throw new Refused("the periapsis would be below the centre of the body");
        }
        return place(context, craft, body, Placement.circular(body, altitude, inclination));
    }

    private static String state(CommandContext<CommandSourceStack> context, String id) throws Refused {
        CraftRecord craft = find(context);
        StateVector state = new StateVector(
                new Vector3(get(context, "x"), get(context, "y"), get(context, "z")),
                new Vector3(get(context, "vx"), get(context, "vy"), get(context, "vz")));
        return place(context, craft, Bodies.CATALOG.body(id), state);
    }

    private static double get(CommandContext<CommandSourceStack> context, String argument) {
        return DoubleArgumentType.getDouble(context, argument);
    }

    private static String place(CommandContext<CommandSourceStack> context, CraftRecord craft, Body body,
            StateVector state) throws Refused {
        String refusal = Placement.refusal(body, state);
        if (refusal != null) {
            throw new Refused(refusal);
        }
        AstroState anchor = new AstroState(body.id(), now(context), state);
        CraftEntity loaded = CraftPresence.loaded(craft);
        if (loaded != null) {
            loaded.placeInOrbit(anchor);
        } else {
            craft.setOrbit(new CoastingOrbit(anchor, Bodies.CATALOG));
        }
        return "Craft " + shortId(craft) + " orbits " + name(body.id());
    }

    private static String clear(CommandContext<CommandSourceStack> context) throws Refused {
        CraftRecord craft = find(context);
        if (craft.orbit() == null) {
            throw new Refused(notOrbiting(craft));
        }
        CraftEntity loaded = CraftPresence.loaded(craft);
        if (loaded != null) {
            loaded.clearOrbit();
        } else {
            craft.setOrbit(null);
        }
        return "Craft " + shortId(craft) + " is no longer orbiting";
    }

    private static String info(CommandContext<CommandSourceStack> context) throws Refused {
        CraftRecord craft = find(context);
        CoastingOrbit orbit = craft.orbit();
        if (orbit == null) {
            throw new Refused(notOrbiting(craft));
        }
        long t = now(context);
        Body body = Bodies.CATALOG.body(orbit.anchor().body());
        String head = String.format(Locale.ROOT, "Craft %s orbits %s; universe time %.6f s",
                shortId(craft), name(body.id()), t / 1e6);
        CoastingOrbit.Result result = orbit.stateAt(t);
        if (result instanceof CoastingOrbit.Failed failed) {
            return head + "\nIts state cannot be computed: " + failed.reason() + ", " + failed.message();
        }
        StateVector state = ((CoastingOrbit.At) result).state().state();
        Vector3 r = state.position();
        Vector3 v = state.velocity();
        Placement.Shape shape = Placement.shape(body.mu(), state);
        String apoapsis = shape.closed() ? altitude(body, shape.apoapsis()) + " km" : "none";
        String period = shape.closed() ? String.format(Locale.ROOT, "%.1f s", shape.periodSeconds()) : "none";
        return head + String.format(Locale.ROOT,
                "%nposition %.3f %.3f %.3f m%nvelocity %.6f %.6f %.6f m/s"
                        + "%naltitude %s km, periapsis %s km, apoapsis %s, period %s",
                r.x(), r.y(), r.z(), v.x(), v.y(), v.z(),
                altitude(body, r.norm()), altitude(body, shape.periapsis()), apoapsis, period);
    }

    private static String altitude(Body body, double distance) {
        return String.format(Locale.ROOT, "%.3f", (distance - body.radius()) / 1000);
    }

    private static String notOrbiting(CraftRecord craft) {
        return "craft " + shortId(craft) + " is not orbiting";
    }

    private static long now(CommandContext<CommandSourceStack> context) {
        return WorldClock.of(context.getSource().getServer()).micros();
    }

    private OrbitCommands() {}
}
