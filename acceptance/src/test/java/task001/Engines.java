package task001;

import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.SolverSettings;

/** Selects the engine under test: the real one unless -Dacceptance.engine names a factory. */
public final class Engines {
    private Engines() {}

    /** The real engine, through its public constructors. */
    public static final class Real implements Engine.Factory {
        @Override
        public Engine defaults() {
            KeplerPropagator p = new KeplerPropagator();
            return p::propagate;
        }

        @Override
        public Engine with(SolverSettings settings) {
            KeplerPropagator p = new KeplerPropagator(settings);
            return p::propagate;
        }
    }

    public static final Engine.Factory FACTORY = load();

    private static Engine.Factory load() {
        String name = System.getProperty("acceptance.engine");
        if (name == null || name.isBlank() || name.equals("default")) {
            return new Real();
        }
        try {
            return (Engine.Factory) Class.forName(name).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot load engine factory " + name, e);
        }
    }

    public static Engine standard() {
        return FACTORY.defaults();
    }

    public static Engine with(SolverSettings settings) {
        return FACTORY.with(settings);
    }
}
