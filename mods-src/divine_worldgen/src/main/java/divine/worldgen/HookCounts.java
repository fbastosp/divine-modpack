package divine.worldgen;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * What the hooks into other mods' code did (the folders in compat/, D-050). Such a hook is optional: when the other mod
 * changes, it stops applying without a word, so every hook counts what it did, by dimension, and the tests read the
 * counts (E-08). A survey resets them when it starts and writes them out; /divineworldgen cost shows them. Names no mod:
 * each folder names its own hooks.
 */
public final class HookCounts {
    private HookCounts() { }

    /** One hook: its counters by dimension, one per thing it can do (called, skipped, ...). */
    public static final class Hook {
        final String name;
        final String[] what;
        final Map<Object, LongAdder[]> byDimension = new ConcurrentHashMap<>();

        Hook(String name, String[] what) { this.name = name; this.what = what; }

        /** One more of the i-th thing this hook does, in this dimension (null: a hook that serves no one dimension). */
        public void count(ResourceKey<Level> dim, int i) { counters(dim)[i].increment(); }

        public void add(ResourceKey<Level> dim, int i, long n) { if (n != 0) counters(dim)[i].add(n); }

        private LongAdder[] counters(ResourceKey<Level> dim) {
            Object key = dim == null ? NO_DIMENSION : dim;
            LongAdder[] c = byDimension.get(key);
            if (c == null) c = byDimension.computeIfAbsent(key, k -> {
                LongAdder[] a = new LongAdder[what.length];
                for (int i = 0; i < a.length; i++) a[i] = new LongAdder();
                // once per hook and dimension: the log shows that it applied (E-08)
                DivineWorldgen.LOG.info("divine_worldgen: hook {} applies{}", name, dim == null ? "" : " in " + dim.location());
                return a;
            });
            return c;
        }
    }

    private static final Object NO_DIMENSION = new Object();
    private static final Map<String, Hook> HOOKS = new ConcurrentHashMap<>();

    /** The hook of this name (made on first use): its folder keeps it, and counts with it. */
    public static Hook hook(String name, String... what) {
        return HOOKS.computeIfAbsent(name, n -> new Hook(n, what.clone()));
    }

    static void reset() {
        for (Hook h : HOOKS.values()) for (LongAdder[] a : h.byDimension.values()) for (LongAdder x : a) x.reset();
    }

    /** hook -> dimension -> {what: count}, the hooks that did something only. */
    static JsonObject json() {
        JsonObject out = new JsonObject();
        Map<String, Hook> sorted = new TreeMap<>(HOOKS);
        sorted.forEach((name, h) -> {
            JsonObject byDim = new JsonObject();
            Map<String, LongAdder[]> dims = new TreeMap<>();
            h.byDimension.forEach((k, v) -> dims.put(k == NO_DIMENSION ? "any" : ((ResourceKey<?>) k).location().toString(), v));
            dims.forEach((dim, c) -> {
                long any = 0;
                for (LongAdder x : c) any += x.sum();
                if (any == 0) return;
                JsonObject o = new JsonObject();
                for (int i = 0; i < c.length; i++) o.addProperty(h.what[i], c[i].sum());
                byDim.add(dim, o);
            });
            if (byDim.size() > 0) out.add(name, byDim);
        });
        return out;
    }

    /** For /divineworldgen cost: each hook that did something, in a line. */
    static String summary() {
        JsonObject j = json();
        return j.size() == 0 ? "no hook into another mod's code has done anything since the counters were reset" : "hooks into other mods' code: " + j;
    }
}
