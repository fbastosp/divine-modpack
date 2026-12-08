package divine.worldgen;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Which mods a dimension's rules leave out (D-025), for the mods whose folders (compat/, D-050) need to know it where
 * the game doesn't say the dimension: each such folder watches its mod when the mod is installed. The player's game is
 * told the watched mods its dimension leaves out (EraNetwork), for any mod, so code drawing on the client can follow
 * the same rules. Names no mod.
 */
public final class LeftOut {
    private static final List<String> WATCHED = new CopyOnWriteArrayList<>();

    /** Client side: the watched mods the player's dimension leaves out, as the server last said (empty until it says). */
    private static volatile Set<String> client = Set.of();

    private LeftOut() { }

    /** A folder: its mod (installed) is one whose absence from a dimension has to be known outside the generation hooks. */
    public static void watch(String mod) { if (!WATCHED.contains(mod)) WATCHED.add(mod); }

    /** Server side: the watched mods this dimension's rules leave out (none for null). */
    public static Set<String> of(ResourceKey<Level> dim) {
        if (dim == null || WATCHED.isEmpty() || !Rules.active()) return Set.of();
        Set<String> out = null;
        for (String mod : WATCHED) if (Rules.dimensionExcludes(dim, mod)) { if (out == null) out = new TreeSet<>(); out.add(mod); }
        return out == null ? Set.of() : Set.copyOf(out);
    }

    /** The same, in a fixed order: what the player's game is told. */
    static List<String> sorted(ResourceKey<Level> dim) { return new ArrayList<>(new TreeSet<>(of(dim))); }

    /** Client side: whether the player's dimension leaves this mod out, as the server last said. */
    public static boolean byPlayersDimension(String mod) { return client.contains(mod); }

    /** Client side: what the server said (EraNetwork), or nothing again when the player leaves the server. */
    static void told(List<String> mods) {
        Set<String> now = Set.copyOf(mods);
        if (!now.equals(client)) DivineWorldgen.LOG.info("divine_worldgen: the player's dimension leaves out {}", new TreeSet<>(now));
        client = now;
    }

    static void forgetClient() { client = Set.of(); }
}
