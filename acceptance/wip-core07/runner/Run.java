import java.io.PrintWriter;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.*;
import org.junit.platform.launcher.core.*;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.engine.TestExecutionResult;

public class Run {
    static final java.util.TreeMap<String, Integer> counts = new java.util.TreeMap<>();
    static volatile String current; static volatile long since;
    public static void main(String[] args) {
        var req = LauncherDiscoveryRequestBuilder.request();
        var sel = new java.util.ArrayList<org.junit.platform.engine.DiscoverySelector>();
        for (String a : args) sel.add(a.contains(".") ? DiscoverySelectors.selectClass(a) : DiscoverySelectors.selectPackage(a));
        req.selectors(sel);
        Thread main = Thread.currentThread();
        Thread watch = new Thread(() -> { while (true) { try { Thread.sleep(2000); } catch (InterruptedException e) { return; }
            if (current != null && System.nanoTime() - since > Long.getLong("limit", 90) * 1_000_000_000L) {
                System.out.println("HUNG " + current); int n = 0;
                for (var f : main.getStackTrace()) if (n++ < 40) System.out.println("      at " + f);
                System.out.flush(); System.exit(3); } } });
        watch.setDaemon(true); watch.start();
        var launcher = LauncherFactory.create();
        var summary = new SummaryGeneratingListener();
        launcher.execute(req.build(), summary, new TestExecutionListener() {
            final java.util.Map<String, Long> start = new java.util.HashMap<>();
            public void executionStarted(TestIdentifier id) { start.put(id.getUniqueId(), System.nanoTime());
                if (id.isTest()) { current = id.getUniqueId(); since = System.nanoTime(); } }
            public void executionFinished(TestIdentifier id, TestExecutionResult r) {
                long ms = (System.nanoTime() - start.get(id.getUniqueId())) / 1_000_000;
                String parent = id.getUniqueId().replaceAll(".*\\[class:core07\\.(\\w+)\\].*", "$1");
                if (id.isTest()) counts.merge(parent, 1, Integer::sum);
                if (r.getStatus() != TestExecutionResult.Status.SUCCESSFUL) {
                    System.out.println("FAIL " + parent + " " + id.getDisplayName() + " (" + ms + " ms): " + r.getThrowable().map(t -> {
                        var sb = new StringBuilder(String.valueOf(t).replace('\n', ' '));
                        if (sb.length() > 400) sb.setLength(400);
                        for (var f : t.getStackTrace()) if (f.getClassName().startsWith("core07") || f.getClassName().startsWith("spacemod")) sb.append("\n      at ").append(f);
                        return sb.toString(); }).orElse(""));
                } else if (ms > 3000 && id.isTest()) System.out.println("slow " + parent + " " + id.getDisplayName() + " " + ms + " ms");
                System.out.flush();
            }
        });
        counts.forEach((k, v) -> System.out.println("count " + k + " " + v));
        var s = summary.getSummary();
        System.out.println("found=" + s.getTestsFoundCount() + " ok=" + s.getTestsSucceededCount() + " failed=" + s.getTestsFailedCount()
            + " skipped=" + s.getTestsSkippedCount() + " aborted=" + s.getTestsAbortedCount() + " containersFailed=" + s.getContainersFailedCount());
    }
}
