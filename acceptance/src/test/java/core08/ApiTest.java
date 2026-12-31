package core08;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import spacemod.plan.Craft;
import spacemod.plan.DepartureWindows;
import spacemod.plan.Lambert;
import spacemod.plan.ManoeuvreNode;
import spacemod.plan.ManoeuvrePlan;
import spacemod.plan.ManoeuvrePlanner;
import spacemod.plan.PlanFailure;
import spacemod.plan.PlanResult;
import spacemod.plan.PlannedBurn;
import spacemod.plan.RendezvousRequest;
import spacemod.plan.Transfer;
import spacemod.plan.TransferPlanner;

/** The public API of the spec. */
class ApiTest {
    private static void record(Class<?> type, String components) {
        assertTrue(type.isRecord() && Modifier.isPublic(type.getModifiers()), type + " is a public record");
        assertEquals(components, Arrays.stream(type.getRecordComponents()).map(ApiTest::show)
            .collect(Collectors.joining(", ")), type.toString());
        assertTrue(Arrays.stream(type.getConstructors()).anyMatch(c -> Arrays.equals(c.getParameterTypes(),
            Arrays.stream(type.getRecordComponents()).map(RecordComponent::getType).toArray())), type + ": constructor");
    }

    private static String show(RecordComponent c) {
        return c.getGenericType().getTypeName().replaceAll("[a-z.]+\\.(?=[A-Z])", "") + " " + c.getName();
    }

    private static void method(Class<?> type, String name, Class<?> result, String generic, boolean still,
                               Class<?>... parameters) throws NoSuchMethodException {
        var m = type.getMethod(name, parameters);
        assertEquals(result, m.getReturnType(), m.toString());
        assertEquals(generic, m.getGenericReturnType().getTypeName().replaceAll("[a-z.]+\\.(?=[A-Z])", ""), m.toString());
        assertEquals(still, Modifier.isStatic(m.getModifiers()), m.toString());
    }

    @Test
    void records() {
        record(Craft.class, "String body, Propulsion propulsion, FlightState state");
        record(ManoeuvreNode.class, "long time, Vector3 deltaV");
        record(PlanResult.Success.class, "ManoeuvrePlan plan");
        record(PlanResult.Failure.class, "String body, PlanFailure reason, int node, String message");
        record(ManoeuvrePlan.class, "Craft craft, List<PlannedBurn> burns, PoweredTrajectory trajectory");
        record(PlannedBurn.class, "ManoeuvreNode node, Burn burn, AstroState intended, AstroState predicted, "
            + "double propellantUsed, double propellantLeft");
        record(Lambert.Arc.class, "Vector3 departureVelocity, Vector3 arrivalVelocity");
        record(Transfer.class, "String body, long departure, long arrival, int revolutions, "
            + "List<ManoeuvreNode> nodes, double totalDeltaV");
        record(RendezvousRequest.class, "long earliest, long latest, int parts, long longestFlight, "
            + "double lowestDistance, Vector3 offset");
        assertEquals(List.of("body", "parts"), Arrays.stream(DepartureWindows.class.getRecordComponents())
            .map(RecordComponent::getName).toList());
        assertEquals(List.class, DepartureWindows.class.getRecordComponents()[1].getType());
        record(DepartureWindows.Part.class, "long from, long to, Optional<Transfer> cheapest");
    }

    @Test
    void methods() throws NoSuchMethodException {
        Class<?> node = ManoeuvreNode.class;
        Class<?> state = spacemod.orbit.StateVector.class;
        Class<?> vector = spacemod.orbit.Vector3.class;
        Class<?> optional = java.util.Optional.class;
        method(node, "between", node, "ManoeuvreNode", true, long.class, state, vector);
        method(node, "inertial", vector, "Vector3", false, state);
        method(ManoeuvrePlanner.class, "plan", PlanResult.class, "PlanResult", false, Craft.class, List.class);
        method(PlanResult.class, "body", String.class, "String", false);
        method(ManoeuvrePlan.class, "body", String.class, "String", false);
        method(TransferPlanner.class, "hohmann", optional, "Optional<Transfer>", false, Craft.class, long.class, double.class);
        method(TransferPlanner.class, "rendezvous", DepartureWindows.class, "DepartureWindows", false, Craft.class,
            spacemod.trajectory.Trajectory.class, RendezvousRequest.class);
        method(DepartureWindows.class, "best", optional, "Optional<Transfer>", false);
        assertEquals(List.class, Lambert.class.getMethod("solve", double.class, vector, vector, long.class, vector,
            int.class).getReturnType());
        assertTrue(Modifier.isStatic(Lambert.class.getMethod("solve", double.class, vector, vector, long.class, vector,
            int.class).getModifiers()));
    }

    @ParameterizedTest
    @CsvSource({"spacemod.plan.ManoeuvrePlanner", "spacemod.plan.TransferPlanner", "spacemod.plan.Lambert"})
    void classes(String name) throws ReflectiveOperationException {
        Class<?> type = Class.forName(name);
        assertTrue(Modifier.isPublic(type.getModifiers()) && Modifier.isFinal(type.getModifiers()), name);
        if (!type.equals(Lambert.class)) {
            type.getConstructor(spacemod.bodies.BodyCatalog.class);
        }
    }

    @Test
    void failuresAndResults() {
        assertArrayEquals(new String[] {"NO_STATE", "INSUFFICIENT_PROPELLANT", "NO_TIME", "NO_BURN_FOUND"},
            Arrays.stream(PlanFailure.values()).map(Enum::name).toArray());
        assertTrue(PlanResult.class.isSealed());
        assertEquals(2, PlanResult.class.getPermittedSubclasses().length);
    }
}
