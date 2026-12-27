package core13;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs calls that may take far too long. A call is abandoned after {@link #SECONDS}, four times
 * R1's limit, and after {@link #MOST} of them the rest are not run: the test fails either way.
 */
final class Watch {
    static final int SECONDS = 2;
    private static final int MOST = 15;

    private static final ExecutorService POOL = Executors.newCachedThreadPool(r -> {
        var t = new Thread(r, "core13-call");
        t.setDaemon(true);
        return t;
    });

    private final AtomicInteger slow = new AtomicInteger();
    private final AtomicInteger skipped = new AtomicInteger();
    private final Cases.Failures bad;

    Watch(Cases.Failures bad) {
        this.bad = bad;
    }

    /** The call's result, or null if it was abandoned (which is recorded) or not run. */
    <T> T call(String what, Callable<T> call) {
        if (slow.get() >= MOST) {
            skipped.incrementAndGet();
            return null;
        }
        var future = POOL.submit(call);
        try {
            return future.get(SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            slow.incrementAndGet();
            bad.add("still running after " + SECONDS + " s (R1's limit is 0.5 s): " + what);
            return null;
        } catch (ExecutionException e) {
            bad.add("threw " + e.getCause() + ": " + what);
            return null;
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Records how many cases were left out. */
    void finish() {
        if (skipped.get() > 0) {
            bad.add(skipped + " cases not run after " + slow + " abandoned calls");
        }
    }
}
