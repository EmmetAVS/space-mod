package spacemod.flight;

import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Integrates the powered equations of motion over one burn interval, from the interval's starting
 * state, with classical fourth-order Runge-Kutta.
 *
 * <p>The answer for an elapsed time depends only on the constructor arguments and that time, to
 * the bit. Steps are laid out forwards from the start, each sized from the state at its own start,
 * and never from the query or from the burn's end. A query is answered by one extra partial step
 * from the last grid node strictly before it, which is never fed back into the grid. The grid
 * node reached so far is kept, so ascending queries do not start over; an earlier query rebuilds
 * the same grid.
 *
 * <p>Not thread-safe; {@link FlightPath} serialises access.
 */
final class BurnIntegrator {
    /** Most grid steps spent on one interval; several times what the supported range needs. */
    static final long DEFAULT_MAX_STEPS = 5_000_000L;

    // Step-size divisors: fractions of the orbital time scale, of the distance crossed at the
    // current speed, of the distance crossed by thrust alone, of a radian turned, and of the time
    // in which the mass would reach zero at the current flow.
    private static final double PER_TIME_SCALE = 1024.0;
    private static final double PER_CROSSING = 256.0;
    private static final double PER_THRUST_CROSSING = 128.0;
    private static final double PER_RADIAN = 64.0;
    private static final double PER_MASS_TIME = 512.0;

    private final double mu;
    private final double dryMass;
    private final double force;
    private final double flowRate;
    private final double startPropellant;
    private final MassFlow flow;
    private final long maxSteps;
    private final double[] start;

    // Unit direction split about the rotation axis: u(θ) = along + across·cos θ + turned·sin θ.
    private final double turnRate;
    private final double alongX;
    private final double alongY;
    private final double alongZ;
    private final double acrossX;
    private final double acrossY;
    private final double acrossZ;
    private final double turnedX;
    private final double turnedY;
    private final double turnedZ;

    // The grid node reached so far: compensated time and state, and extremes over nodes 0..steps.
    private double time;
    private double timeLow;
    private long steps;
    private final double[] high = new double[6];
    private final double[] low = new double[6];
    private double minDistance;
    private double maxDistance;
    private double maxSpeed;
    private double nextStep;

    // Scratch for one Runge-Kutta step.
    private final double[] k1 = new double[6];
    private final double[] k2 = new double[6];
    private final double[] k3 = new double[6];
    private final double[] k4 = new double[6];
    private final double[] stage = new double[6];
    private final double[] increment = new double[6];

    BurnIntegrator(double mu, Propulsion propulsion, Burn burn, StateVector initial,
            double startPropellant, MassFlow flow, long maxSteps) {
        this.mu = mu;
        this.dryMass = propulsion.dryMass();
        this.force = burn.throttle() * propulsion.maxThrust();
        this.flowRate = force / propulsion.exhaustVelocity();
        this.startPropellant = startPropellant;
        this.flow = flow;
        this.maxSteps = maxSteps;
        Vector3 r = initial.position();
        Vector3 v = initial.velocity();
        this.start = new double[] {r.x(), r.y(), r.z(), v.x(), v.y(), v.z()};

        Vector3 d = burn.direction();
        double length = d.norm();
        Vector3 u = new Vector3(d.x() / length, d.y() / length, d.z() / length);
        Vector3 omega = burn.angularVelocity();
        this.turnRate = norm(omega.x(), omega.y(), omega.z());
        Vector3 along = u;
        Vector3 across = Vector3.ZERO;
        Vector3 turned = Vector3.ZERO;
        if (turnRate > 0.0) {
            // Scale by the largest component first, so a subnormal rate still gives a unit axis.
            double big = Math.max(Math.abs(omega.x()),
                    Math.max(Math.abs(omega.y()), Math.abs(omega.z())));
            Vector3 scaled = new Vector3(omega.x() / big, omega.y() / big, omega.z() / big);
            double n = scaled.norm();
            Vector3 axis = new Vector3(scaled.x() / n, scaled.y() / n, scaled.z() / n);
            along = axis.scale(axis.dot(u));
            across = u.minus(along);
            turned = axis.cross(u);
        }
        alongX = along.x();
        alongY = along.y();
        alongZ = along.z();
        acrossX = across.x();
        acrossY = across.y();
        acrossZ = across.z();
        turnedX = turned.x();
        turnedY = turned.y();
        turnedZ = turned.z();
        reset();
    }

    /** The turn rate {@code |Ω|} in rad/s. */
    double turnRate() {
        return turnRate;
    }

    /** The state after some elapsed time, with the extremes of the path up to it. */
    record Sample(StateVector state, double minDistance, double maxDistance, double maxSpeed) {}

    /** Thrown inside the package when no state can be given; carries the public reason. */
    static final class Stopped extends Exception {
        private static final long serialVersionUID = 1L;
        final FlightFailure reason;

        Stopped(FlightFailure reason, String message) {
            super(message, null, false, false);
            this.reason = reason;
        }
    }

    private void reset() {
        time = 0.0;
        timeLow = 0.0;
        steps = 0;
        System.arraycopy(start, 0, high, 0, 6);
        for (int i = 0; i < 6; i++) {
            low[i] = 0.0;
        }
        minDistance = norm(start[0], start[1], start[2]);
        maxDistance = minDistance;
        maxSpeed = norm(start[3], start[4], start[5]);
        nextStep = stepSize();
    }

    /**
     * The state {@code seconds + remainder} after the interval's start, with thrust on
     * throughout. {@code seconds >= 0} chooses the grid node; {@code remainder}, at most about a
     * unit in its last place, only lengthens the last partial step.
     */
    Sample at(double seconds, double remainder) throws Stopped {
        if (seconds == 0.0) {
            double r = norm(start[0], start[1], start[2]);
            return new Sample(vector(start), r, r, norm(start[3], start[4], start[5]));
        }
        if (seconds <= time) {
            reset();
        }
        while (true) {
            double h = nextStep;
            if (!(h > 0.0)) {
                throw new Stopped(FlightFailure.NUMERICAL_FAILURE,
                        "no usable integration step " + time + " s into the burn");
            }
            double corrected = h + timeLow;
            double next = time + corrected;
            if (!(next < seconds)) {
                break;
            }
            if (!(next > time)) {
                throw new Stopped(FlightFailure.NUMERICAL_FAILURE,
                        "integration step " + h + " s does not advance time " + time + " s");
            }
            if (steps >= maxSteps) {
                throw new Stopped(FlightFailure.WORK_LIMIT, "burn needs more than " + maxSteps
                        + " integration steps (reached " + time + " s)");
            }
            step(h);
            for (int i = 0; i < 6; i++) {
                if (!Double.isFinite(increment[i]) || !Double.isFinite(high[i] + increment[i])) {
                    throw new Stopped(FlightFailure.NUMERICAL_FAILURE,
                            "state is not finite " + next + " s into the burn");
                }
            }
            for (int i = 0; i < 6; i++) {
                double y = increment[i] + low[i];
                double sum = high[i] + y;
                low[i] = y - (sum - high[i]);
                high[i] = sum;
            }
            timeLow = corrected - (next - time);
            time = next;
            steps++;
            double r = norm(high[0], high[1], high[2]);
            minDistance = Math.min(minDistance, r);
            maxDistance = Math.max(maxDistance, r);
            maxSpeed = Math.max(maxSpeed, norm(high[3], high[4], high[5]));
            nextStep = stepSize();
        }
        step(((seconds - time) - timeLow) + remainder);
        double[] out = new double[6];
        for (int i = 0; i < 6; i++) {
            out[i] = high[i] + (increment[i] + low[i]);
            if (!Double.isFinite(out[i])) {
                throw new Stopped(FlightFailure.NUMERICAL_FAILURE,
                        "state is not finite " + seconds + " s into the burn");
            }
        }
        if (mu > 0.0 && out[0] == 0.0 && out[1] == 0.0 && out[2] == 0.0) {
            throw new Stopped(FlightFailure.NUMERICAL_FAILURE,
                    "craft is at the centre of the body " + seconds + " s into the burn");
        }
        double r = norm(out[0], out[1], out[2]);
        return new Sample(vector(out), Math.min(minDistance, r), Math.max(maxDistance, r),
                Math.max(maxSpeed, norm(out[3], out[4], out[5])));
    }

    /** The size of the step that starts at the current node. */
    private double stepSize() {
        double mass = massAt(time);
        double h = mass / (PER_MASS_TIME * flowRate);
        if (turnRate > 0.0) {
            h = Math.min(h, 1.0 / (PER_RADIAN * turnRate));
        }
        if (mu > 0.0) {
            double r = norm(high[0], high[1], high[2]);
            h = Math.min(h, r * Math.sqrt(r / mu) / PER_TIME_SCALE);
            double speed = norm(high[3], high[4], high[5]);
            if (speed > 0.0) {
                h = Math.min(h, r / (PER_CROSSING * speed));
            }
            // From rest the speed says nothing yet about how far thrust will carry the craft.
            double thrust = force / mass;
            if (thrust > 0.0) {
                h = Math.min(h, Math.sqrt(r / (PER_THRUST_CROSSING * thrust)));
            }
        }
        return h;
    }

    private double massAt(double seconds) {
        return dryMass + (seconds == 0.0 ? startPropellant : flow.propellantAt(seconds));
    }

    /** Leaves in {@code increment} the change of state over a step of {@code h} from the node. */
    private void step(double h) {
        double half = 0.5 * h;
        derivative(time, high, k1);
        for (int i = 0; i < 6; i++) {
            stage[i] = high[i] + half * k1[i];
        }
        derivative(time + half, stage, k2);
        for (int i = 0; i < 6; i++) {
            stage[i] = high[i] + half * k2[i];
        }
        derivative(time + half, stage, k3);
        for (int i = 0; i < 6; i++) {
            stage[i] = high[i] + h * k3[i];
        }
        derivative(time + h, stage, k4);
        double sixth = h / 6.0;
        for (int i = 0; i < 6; i++) {
            increment[i] = sixth * (k1[i] + 2.0 * (k2[i] + k3[i]) + k4[i]);
        }
    }

    private void derivative(double seconds, double[] y, double[] out) {
        double thrust = force / massAt(seconds);
        double ux = alongX;
        double uy = alongY;
        double uz = alongZ;
        if (turnRate > 0.0) {
            double angle = turnRate * seconds;
            double cos = StrictMath.cos(angle);
            double sin = StrictMath.sin(angle);
            ux += acrossX * cos + turnedX * sin;
            uy += acrossY * cos + turnedY * sin;
            uz += acrossZ * cos + turnedZ * sin;
        }
        double ax = thrust * ux;
        double ay = thrust * uy;
        double az = thrust * uz;
        if (mu > 0.0) {
            double r = norm(y[0], y[1], y[2]);
            double g = mu / r / r;
            ax -= g * (y[0] / r);
            ay -= g * (y[1] / r);
            az -= g * (y[2] / r);
        }
        out[0] = y[3];
        out[1] = y[4];
        out[2] = y[5];
        out[3] = ax;
        out[4] = ay;
        out[5] = az;
    }

    private static StateVector vector(double[] y) {
        return new StateVector(new Vector3(y[0], y[1], y[2]), new Vector3(y[3], y[4], y[5]));
    }

    /** Euclidean norm that neither overflows nor underflows in the squares. */
    static double norm(double x, double y, double z) {
        double squares = x * x + y * y + z * z;
        if (squares > 0x1p-960 && squares < 0x1p960) {
            return Math.sqrt(squares);
        }
        return StrictMath.hypot(StrictMath.hypot(x, y), z);
    }
}
