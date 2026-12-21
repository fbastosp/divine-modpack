package divine.tools.testkit;

import java.util.Map;
import java.util.TreeMap;

/**
 * /testkit threads PREFIX, for the finders test (tools\finders-test.ps1; docs/guides/test-tools.md): the live threads
 * whose name starts so (divine_patches-search: the threads our search fix runs other mods' searches on; asynclocator:
 * Async Locator's), how many of them are at work and how many wait for work, and for those at work the innermost
 * frame that isn't Java's own. A test asks it after a search was stopped (its compass let go, the player's own stop,
 * another search begun) to see that the search really ended, and not only that nothing more was written.
 * <p>
 * A thread of a thread pool waits for work inside ThreadPoolExecutor.getTask; any other state counts as at work. It
 * reads every thread's stack once, a few milliseconds: for a test's command, not for anything timed. The server thread.
 */
public final class ThreadChecks {
    private ThreadChecks() { }

    public static String named(String prefix) {
        Map<String, String> atWork = new TreeMap<>();
        int found = 0;
        for (Map.Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
            Thread thread = e.getKey();
            if (!thread.getName().startsWith(prefix) || !thread.isAlive()) continue;
            found++;
            boolean waiting = false;
            String inner = null;
            for (StackTraceElement frame : e.getValue()) {
                String type = frame.getClassName();
                if (type.equals("java.util.concurrent.ThreadPoolExecutor") && frame.getMethodName().equals("getTask")) waiting = true;
                if (inner == null && !type.startsWith("java.") && !type.startsWith("jdk.") && !type.startsWith("sun.")) inner = type + "." + frame.getMethodName();
            }
            if (!waiting) atWork.put(thread.getName(), inner == null ? "(Java's own code)" : inner);
        }
        return found + " thread(s) named " + prefix + "*: " + atWork.size() + " at work, " + (found - atWork.size()) + " waiting for work" + (atWork.isEmpty() ? "" : " " + atWork);
    }
}
