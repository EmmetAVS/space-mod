package core03;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import core03.Exact.PV;
import core03.Exact.V;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFrames;
import spacemod.frames.BodyTree;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** R4: conversion between body-centred frames, its R9 row, and BodyTree.of. */
class BodyFramesTest {
    /** A tree with fixed states that only answers for one instant and never for a root. */
    private static final class TestTree implements BodyTree {
        final Map<String, String> parents = new HashMap<>();
        final Map<String, StateVector> states = new HashMap<>();
        final long t;

        TestTree(long t) {
            this.t = t;
        }

        void root(String body) {
            parents.put(body, null);
        }

        void child(String body, String parent, Vector3 r, Vector3 v) {
            parents.put(body, parent);
            states.put(body, new StateVector(r, v));
        }

        @Override
        public String parentOf(String body) {
            if (!parents.containsKey(body)) {
                throw new IllegalStateException("test tree: unknown body " + body);
            }
            return parents.get(body);
        }

        @Override
        public StateVector stateInParent(String body, long at) {
            if (at != t) {
                throw new AssertionError("stateInParent called at t=" + at + ", state is at t=" + t);
            }
            StateVector s = states.get(body);
            if (s == null) {
                throw new AssertionError("stateInParent called for a body without a parent: " + body);
            }
            return s;
        }

        List<String> chain(String body) {
            List<String> out = new ArrayList<>();
            for (String b = body; b != null; b = parents.get(b)) {
                out.add(b);
            }
            return out;
        }
    }

    /** Checks one conversion against the exact value and the R9 bound. */
    private static void check(Tally tally, int c, TestTree tree, AstroState state, String to) {
        List<String> up = tree.chain(state.body());
        List<String> down = tree.chain(to);
        int i = 0;
        while (!down.contains(up.get(i))) {
            i++;
        }
        int j = down.indexOf(up.get(i));
        V r = V.of(state.state().position());
        V v = V.of(state.state().velocity());
        BigDecimal rScale = r.norm();
        BigDecimal vScale = v.norm();
        List<Object> in = new ArrayList<>(List.of(state, "to", to, "from-chain", up.subList(0, i),
                "to-chain", down.subList(0, j), "ancestor", up.get(i)));
        for (int k = 0; k < i; k++) {
            StateVector b = tree.states.get(up.get(k));
            in.add(up.get(k) + "=" + b);
            r = r.plus(V.of(b.position()));
            v = v.plus(V.of(b.velocity()));
            rScale = Exact.add(rScale, V.of(b.position()).norm());
            vScale = Exact.add(vScale, V.of(b.velocity()).norm());
        }
        for (int k = 0; k < j; k++) {
            StateVector b = tree.states.get(down.get(k));
            in.add(down.get(k) + "=" + b);
            r = r.minus(V.of(b.position()));
            v = v.minus(V.of(b.velocity()));
            rScale = Exact.add(rScale, V.of(b.position()).norm());
            vScale = Exact.add(vScale, V.of(b.velocity()).norm());
        }
        int m = i + j;
        try {
            AstroState out = BodyFrames.convert(tree, state, to);
            assertEquals(to, out.body());
            assertEquals(state.t(), out.t());
            tally.state(c, in, new PV(r, v), out.state().position(), out.state().velocity(),
                    Exact.eps(m + 4, rScale), Exact.eps(m + 4, vScale));
        } catch (RuntimeException e) {
            tally.error(c, in, e);
        }
    }

    @Test
    void accuracyOnRandomTrees() {
        Tally tally = new Tally("R9.convert");
        Gen g = new Gen(0xC0320L);
        int siblings = 0;
        int up = 0;
        int down = 0;
        int otherBranches = 0;
        int same = 0;
        int deepAncestor = 0;
        int done = 0;
        while (done < 6000) {
            TestTree tree = new TestTree(g.instant());
            tree.root("root");
            // A trunk of bodies with very large states above the interesting subtree: they must not
            // take part in a conversion whose common ancestor lies below them.
            String top = "root";
            int trunk = g.rnd.nextInt(100) < 40 ? 1 + g.rnd.nextInt(20) : 0;
            for (int k = 0; k < trunk; k++) {
                String b = "trunk" + k;
                tree.child(b, top, g.ofNorm(g.logUniform(13, 15.5)), g.ofNorm(g.logUniform(6, 8.5)));
                top = b;
            }
            List<String> bodies = new ArrayList<>(List.of(top));
            int size = 3 + g.rnd.nextInt(12);
            for (int k = 0; k < size; k++) {
                String b = "b" + k;
                tree.child(b, bodies.get(g.rnd.nextInt(bodies.size())), g.pos(), g.vel());
                bodies.add(b);
            }
            for (int pair = 0; pair < 12 && done < 6000; pair++) {
                String from = bodies.get(g.rnd.nextInt(bodies.size()));
                String to = bodies.get(g.rnd.nextInt(bodies.size()));
                List<String> cf = tree.chain(from);
                List<String> ct = tree.chain(to);
                int i = 0;
                while (!ct.contains(cf.get(i))) {
                    i++;
                }
                int j = ct.indexOf(cf.get(i));
                if (i + j > 8) {
                    continue;
                }
                if (i + j == 0) {
                    same++;
                } else if (i == 0) {
                    down++;
                } else if (j == 0) {
                    up++;
                } else if (i == 1 && j == 1) {
                    siblings++;
                } else {
                    otherBranches++;
                }
                if (trunk > 0 && i + j > 0) {
                    deepAncestor++;
                }
                Vector3 r = g.rnd.nextInt(100) < 30 && tree.states.containsKey(to) && !to.startsWith("trunk")
                        ? g.posNear(tree.states.get(to).position()) : g.pos();
                check(tally, done, tree, Gen.astro(from, tree.t, r, g.vel()), to);
                done++;
            }
        }
        assertTrue(siblings > 200 && up > 400 && down > 400 && otherBranches > 400 && same > 100
                && deepAncestor > 500, "generator coverage");
        tally.finish();
    }

    /** Acceptance criterion 3: siblings whose common parent is about 1.5e11 m from the root. */
    @Test
    void siblingsFarFromTheRoot() {
        Tally tally = new Tally("AC3.siblings-at-1au");
        Gen g = new Gen(0xC0321L);
        for (int c = 0; c < 2000; c++) {
            TestTree tree = new TestTree(g.instant());
            tree.root("sun");
            tree.child("planet", "sun", g.ofNorm(g.uniform(1.45e11, 1.55e11)), g.ofNorm(g.uniform(2.9e4, 3.1e4)));
            tree.child("moonA", "planet", g.ofNorm(g.logUniform(6, 9)), g.ofNorm(g.logUniform(1, 3.5)));
            tree.child("moonB", "planet", g.ofNorm(g.logUniform(6, 9)), g.ofNorm(g.logUniform(1, 3.5)));
            boolean forward = g.rnd.nextBoolean();
            check(tally, c, tree, Gen.astro(forward ? "moonA" : "moonB", tree.t, g.within(1e7), g.within(1e4)),
                    forward ? "moonB" : "moonA");
        }
        tally.finish();
    }

    @Test
    void sameBodyReturnsAnEqualState() {
        Gen g = new Gen(0xC0322L);
        TestTree tree = new TestTree(5);
        tree.root("root");
        tree.child("a", "root", g.pos(), g.vel());
        for (int c = 0; c < 2000; c++) {
            AstroState s = Gen.astro(c % 2 == 0 ? "a" : "root", 5, g.pos(), g.vel());
            assertEquals(s, BodyFrames.convert(tree, s, s.body()));
        }
    }

    @Test
    void noCommonAncestor() {
        TestTree tree = new TestTree(0);
        tree.root("one");
        tree.root("two");
        tree.child("a", "one", Vector3.ZERO, Vector3.ZERO);
        tree.child("b", "two", Vector3.ZERO, Vector3.ZERO);
        for (String[] pair : new String[][] {{"one", "two"}, {"two", "one"}, {"a", "b"}, {"a", "two"}, {"one", "b"}}) {
            assertThrows(IllegalArgumentException.class, () -> BodyFrames.convert(tree,
                    Gen.astro(pair[0], 0, Vector3.ZERO, Vector3.ZERO), pair[1]), pair[0] + " -> " + pair[1]);
        }
    }

    @Test
    void cyclesAreRejected() {
        TestTree tree = new TestTree(0);
        tree.root("root");
        tree.child("a", "b", Vector3.ZERO, Vector3.ZERO);
        tree.child("b", "a", Vector3.ZERO, Vector3.ZERO);
        tree.child("self", "self", Vector3.ZERO, Vector3.ZERO);
        for (String[] pair : new String[][] {{"a", "root"}, {"root", "a"}, {"self", "root"}, {"root", "self"},
                {"a", "self"}}) {
            assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
                assertThrows(IllegalArgumentException.class, () -> BodyFrames.convert(tree,
                        Gen.astro(pair[0], 0, Vector3.ZERO, Vector3.ZERO), pair[1]), pair[0] + " -> " + pair[1]);
            });
        }
    }

    private static TestTree line(int bodies) {
        TestTree tree = new TestTree(0);
        tree.root("n0");
        for (int k = 1; k < bodies; k++) {
            tree.child("n" + k, "n" + (k - 1), new Vector3(1, 2, 3), new Vector3(-1, 0.5, 0.25));
        }
        return tree;
    }

    @Test
    void chainOf64BodiesIsAccepted() {
        TestTree tree = line(64);
        AstroState s = Gen.astro("n63", 0, new Vector3(10, 20, 30), new Vector3(1, 1, 1));
        AstroState up = BodyFrames.convert(tree, s, "n62");
        assertEquals(new StateVector(new Vector3(11, 22, 33), new Vector3(0, 1.5, 1.25)), up.state());
        AstroState down = BodyFrames.convert(tree, Gen.astro("n62", 0, new Vector3(11, 22, 33),
                new Vector3(0, 1.5, 1.25)), "n63");
        assertEquals(s, down);
    }

    @Test
    void chainLongerThan64BodiesIsRejected() {
        for (int bodies : new int[] {66, 70, 200}) {
            TestTree tree = line(bodies);
            String leaf = "n" + (bodies - 1);
            assertThrows(IllegalArgumentException.class, () -> BodyFrames.convert(tree,
                    Gen.astro(leaf, 0, Vector3.ZERO, Vector3.ZERO), "n0"), "from a chain of " + bodies);
            assertThrows(IllegalArgumentException.class, () -> BodyFrames.convert(tree,
                    Gen.astro("n0", 0, Vector3.ZERO, Vector3.ZERO), leaf), "to a chain of " + bodies);
        }
    }

    private static final class TreeFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    @Test
    void exceptionFromParentOfPropagates() {
        TreeFailure failure = new TreeFailure();
        BodyTree tree = new BodyTree() {
            @Override
            public String parentOf(String body) {
                throw failure;
            }

            @Override
            public StateVector stateInParent(String body, long t) {
                throw new AssertionError("not reached");
            }
        };
        assertSame(failure, assertThrows(TreeFailure.class, () -> BodyFrames.convert(tree,
                Gen.astro("a", 0, Vector3.ZERO, Vector3.ZERO), "b")));
    }

    @Test
    void exceptionFromStateInParentPropagates() {
        TreeFailure failure = new TreeFailure();
        BodyTree tree = new BodyTree() {
            @Override
            public String parentOf(String body) {
                return body.equals("root") ? null : "root";
            }

            @Override
            public StateVector stateInParent(String body, long t) {
                throw failure;
            }
        };
        assertSame(failure, assertThrows(TreeFailure.class, () -> BodyFrames.convert(tree,
                Gen.astro("a", 0, Vector3.ZERO, Vector3.ZERO), "b")));
    }

    @Test
    void catalogTreeHasTheCatalogsParents() {
        BodyTree tree = BodyTree.of(new BodyCatalog());
        assertNull(tree.parentOf(BodyCatalog.SUN));
        assertEquals(BodyCatalog.SUN, tree.parentOf(BodyCatalog.EARTH));
        assertEquals(BodyCatalog.EARTH, tree.parentOf(BodyCatalog.MOON));
    }

    @Test
    void catalogTreeHasTheCatalogsStates() {
        BodyCatalog catalog = new BodyCatalog();
        BodyTree tree = BodyTree.of(catalog);
        for (long day = -30; day <= 30; day++) {
            long t = day * 86_400_000_000L + 123_457L;
            assertEquals(catalog.state(BodyCatalog.EARTH, t), tree.stateInParent(BodyCatalog.EARTH, t));
            assertEquals(catalog.state(BodyCatalog.MOON, t), tree.stateInParent(BodyCatalog.MOON, t));
        }
    }

    @Test
    void catalogTreeRejectsUnknownBodies() {
        BodyTree tree = BodyTree.of(new BodyCatalog());
        for (String body : new String[] {"spacemod:pluto", "", "not a body"}) {
            assertThrows(IllegalArgumentException.class, () -> tree.parentOf(body));
            assertThrows(IllegalArgumentException.class, () -> tree.stateInParent(body, 0));
            assertThrows(IllegalArgumentException.class, () -> BodyFrames.convert(tree,
                    Gen.astro(body, 0, Vector3.ZERO, Vector3.ZERO), BodyCatalog.SUN));
        }
    }
}
