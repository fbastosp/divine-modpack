package divine.worldgen;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Set;

/**
 * Which dimension this thread works for, and doing what. Vanilla answers some questions without knowing the dimension
 * ("how cold is it at this block"), so the general hooks record it while a level ticks, a chunk is decorated, a
 * structure is placed, or one of our commands looks at a dimension; code that needs the dimension there reads it here
 * (a folder in compat/, D-050). On a thread doing none of these (the client drawing rain or snow), the player's own
 * dimension is what the server last told the player's game (LeftOut). Names no mod.
 */
public final class WorkingFor {
    public enum Doing { TICK, DECORATION, PLACING, COMMAND }

    /** One thing a thread is doing for a dimension. */
    public static final class Entry {
        private ResourceKey<Level> dim;
        private Doing doing;
        private Set<String> leftOut;

        /** The dimension (null when the game didn't say). */
        public ResourceKey<Level> dimension() { return dim; }

        public Doing doing() { return doing; }

        /** Whether this dimension leaves this mod out (a mod some folder watches, LeftOut), worked out once per entry. */
        public boolean leavesOut(String mod) {
            Set<String> s = leftOut;
            if (s == null) leftOut = s = LeftOut.of(dim);
            return s.contains(mod);
        }
    }

    private static final int MAX = 8;

    private static final class Stack {
        int depth;
        /** the deepest this thread's stack has been (for /divineworldgen pairs) */
        int deepest;
        final Entry[] entries = new Entry[MAX];

        Stack() { for (int i = 0; i < MAX; i++) entries[i] = new Entry(); }
    }

    /** Every thread's stack, by thread (weak: a thread that ended takes its stack with it), for /divineworldgen pairs. */
    private static final java.util.Map<Thread, Stack> ALL = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final ThreadLocal<Stack> STACK = ThreadLocal.withInitial(() -> {
        Stack s = new Stack();
        ALL.put(Thread.currentThread(), s);
        return s;
    });
    /** placements found still on top when the next one began: each is an end that never ran */
    private static final java.util.concurrent.atomic.LongAdder REPLACED = new java.util.concurrent.atomic.LongAdder();

    private WorkingFor() { }

    /** This thread now works for this dimension (null when unknown), doing this, until exit. */
    public static void enter(ResourceKey<Level> dim, Doing doing) {
        Stack s = STACK.get();
        // a structure is never placed inside another one's placement: a placement still on top was left there by one
        // whose end never ran (another mod cancelled it after it began), so it is replaced, not stacked
        if (doing == Doing.PLACING && s.depth > 0 && s.depth <= MAX && s.entries[s.depth - 1].doing == Doing.PLACING) {
            s.depth--;
            REPLACED.increment();
        }
        if (s.depth < MAX) {
            Entry e = s.entries[s.depth];
            e.dim = dim;
            e.doing = doing;
            e.leftOut = null;
        }
        s.depth++;
        if (s.depth > s.deepest) s.deepest = s.depth;
    }

    public static void exit() {
        Stack s = STACK.get();
        if (s.depth > 0) s.depth--;
    }

    /** The innermost thing this thread is doing among these, or null when it does none of them. */
    public static Entry current(Set<Doing> among) {
        Stack s = STACK.get();
        for (int i = Math.min(s.depth, MAX) - 1; i >= 0; i--) {
            Entry e = s.entries[i];
            if (among.contains(e.doing)) return e;
        }
        return null;
    }

    /**
     * For /divineworldgen pairs: each thread's stack. Read from another thread without a lock, so it is exact only
     * while nothing generates; an entry still there then is an end that never ran.
     */
    static String stacksSummary() {
        int threads = 0, deepest = 0, left = 0;
        java.util.StringJoiner where = new java.util.StringJoiner(", ");
        synchronized (ALL) {
            for (java.util.Map.Entry<Thread, Stack> e : ALL.entrySet()) {
                Stack s = e.getValue();
                threads++;
                deepest = Math.max(deepest, s.deepest);
                int depth = s.depth;
                if (depth > 0) { left += depth; where.add(e.getKey().getName() + " " + depth); }
            }
        }
        return "working-for notes: " + threads + " threads, deepest " + deepest + " of " + MAX + ", left open now " + left
                + (left > 0 ? " (" + where + ")" : "") + ", placements found left behind " + REPLACED.sum();
    }
}
