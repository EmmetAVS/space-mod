package spacemod.frames;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

class BodyFramesTest {

    /** A tree from a child-to-parent map and fixed parent-relative states. */
    private record FakeTree(Map<String, String> parents, Map<String, StateVector> states)
            implements BodyTree {
        @Override
        public String parentOf(String body) {
            return parents.get(body);
        }

        @Override
        public StateVector stateInParent(String body, long t) {
            StateVector state = states.get(body);
            if (state == null) {
                throw new UnsupportedOperationException("no state for " + body);
            }
            return state;
        }
    }

    private static StateVector sv(double rx, double ry, double rz, double vx) {
        return new StateVector(new Vector3(rx, ry, rz), new Vector3(vx, 0, 0));
    }

    private static AstroState at(String body, StateVector state) {
        return new AstroState(body, 42, state);
    }

    @Test
    void siblingsDoNotGoThroughTheRoot() {
        // No state is supplied for the common parent, so asking for it would throw.
        FakeTree tree = new FakeTree(Map.of("planet", "star", "a", "planet", "b", "planet"),
                Map.of("a", sv(4e8 + 0.125, 1, 2, 5), "b", sv(4e8, -1, 7, 2)));
        AstroState result = BodyFrames.convert(tree, at("a", sv(10, 20, 30, 1)), "b");
        assertEquals(at("b", sv(10.125, 22, 25, 4)).body(), result.body());
        assertEquals(42, result.t());
        assertEquals(0, result.state().position().minus(new Vector3(10.125, 22, 25)).norm(), 1e-7);
        assertEquals(new Vector3(4, 0, 0), result.state().velocity());
    }

    @Test
    void upAndDown() {
        FakeTree tree = new FakeTree(Map.of("moon", "planet", "planet", "star"),
                Map.of("moon", sv(3, 0, 0, 1), "planet", sv(100, 0, 0, 10)));
        AstroState up = BodyFrames.convert(tree, at("moon", sv(1, 2, 3, 0)), "star");
        assertEquals(at("star", sv(104, 2, 3, 11)), up);
        assertEquals(new Vector3(1, 2, 3),
                BodyFrames.convert(tree, up, "moon").state().position());
    }

    @Test
    void sameBodyIsUnchanged() {
        AstroState state = at("x", sv(1, 2, 3, 4));
        assertSame(state, BodyFrames.convert(new FakeTree(Map.of(), Map.of()), state, "x"));
    }

    @Test
    void noCommonAncestor() {
        FakeTree tree = new FakeTree(Map.of(), Map.of());
        assertThrows(IllegalArgumentException.class,
                () -> BodyFrames.convert(tree, at("x", sv(1, 2, 3, 4)), "y"));
    }

    @Test
    void chainLengthLimit() {
        Map<String, String> parents = new HashMap<>();
        Map<String, StateVector> states = new HashMap<>();
        for (int n = 1; n < 65; n++) {
            parents.put("b" + n, "b" + (n - 1));
            states.put("b" + n, sv(1, 0, 0, 0));
        }
        FakeTree tree = new FakeTree(parents, states);
        BodyFrames.convert(tree, at("b63", sv(0, 0, 0, 0)), "b0");
        assertThrows(IllegalArgumentException.class,
                () -> BodyFrames.convert(tree, at("b64", sv(0, 0, 0, 0)), "b0"));
        FakeTree cycle = new FakeTree(Map.of("p", "q", "q", "p"), Map.of());
        assertThrows(IllegalArgumentException.class,
                () -> BodyFrames.convert(cycle, at("p", sv(0, 0, 0, 0)), "q"));
    }

    @Test
    void treeExceptionsPropagateAndNonFiniteResultsThrow() {
        FakeTree missing = new FakeTree(Map.of("a", "s"), Map.of());
        assertThrows(UnsupportedOperationException.class,
                () -> BodyFrames.convert(missing, at("a", sv(0, 0, 0, 0)), "s"));
        FakeTree nan = new FakeTree(Map.of("a", "s"), Map.of("a", sv(Double.NaN, 0, 0, 0)));
        assertThrows(ArithmeticException.class,
                () -> BodyFrames.convert(nan, at("a", sv(0, 0, 0, 0)), "s"));
    }

    @Test
    void catalogTree() {
        BodyCatalog catalog = new BodyCatalog();
        BodyTree tree = BodyTree.of(catalog);
        long t = 123_456_789_012L;
        StateVector expected = catalog.stateRelativeTo(BodyCatalog.MOON, BodyCatalog.SUN, t);
        AstroState actual = BodyFrames.convert(tree,
                new AstroState(BodyCatalog.MOON, t, new StateVector(Vector3.ZERO, Vector3.ZERO)),
                BodyCatalog.SUN);
        assertEquals(expected, actual.state());
        assertThrows(IllegalArgumentException.class, () -> tree.parentOf("spacemod:nowhere"));
        assertThrows(IllegalArgumentException.class, () -> tree.stateInParent("spacemod:nowhere", t));
        assertThrows(NullPointerException.class, () -> BodyTree.of(null));
    }
}
