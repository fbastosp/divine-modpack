package divine.worldgen.portal;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Which copy's portal leads to which, kept with the world (D-092): two and two, so going back always leads to the portal
 * used, however far the other side had to look for dry land. Vanilla keeps no such record (it takes the nearest portal
 * around the matching place), which can't work once an arrival may lie hundreds of blocks from it.
 * <p>
 * A portal is known by its dimension and the lowest corner of its opening. One that was moved a little or built anew in
 * another size is a new corner: it takes the place of the one that no longer stands beside it ({@link #inPlaceOf}).
 * <p>
 * Saved in the overworld's data. Server thread.
 */
public final class Partners extends SavedData {
    private static final String NAME = "divine_worldgen_portals";

    /** One portal: its dimension's id and the lowest corner of its opening. */
    public record End(String dimension, BlockPos corner) {
        static End of(ResourceKey<Level> dimension, BlockPos corner) { return new End(dimension.location().toString(), corner.immutable()); }

        @Override public String toString() { return dimension + " " + corner.toShortString(); }
    }

    private final Map<End, End> partner = new HashMap<>();

    /** This world's record. */
    public static Partners of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Partners::load, Partners::new, NAME);
    }

    /** The portal this one leads to, or null when nobody went through it yet. */
    End of(End here) { return partner.get(here); }

    /** The dimension this one's partner is in, or null when it has none or that dimension isn't in the world any more. */
    ServerLevel dimensionOf(End here, MinecraftServer server) {
        End b = partner.get(here);
        if (b == null) return null;
        for (ServerLevel l : server.getAllLevels()) if (l.dimension().location().toString().equals(b.dimension)) return l;
        return null;
    }

    /** Makes two portals lead to each other; what either led to before leads nowhere until it is used again. */
    void join(End a, End b) {
        part(a);
        part(b);
        partner.put(a, b);
        partner.put(b, a);
        setDirty();
    }

    private void part(End a) {
        End b = partner.remove(a);
        if (b != null && a.equals(partner.get(b))) partner.remove(b);
        if (b != null) setDirty();
    }

    /**
     * For a portal nobody went through yet: the nearest known one within this many blocks, leading to that dimension,
     * that no longer stands. The new one was built in its place, so it takes its partner over. Null when there is none.
     */
    End inPlaceOf(End here, String leadsTo, int within, Predicate<End> stands) {
        End best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Map.Entry<End, End> e : partner.entrySet()) {
            End old = e.getKey();
            if (old.equals(here) || !old.dimension.equals(here.dimension) || !e.getValue().dimension.equals(leadsTo)) continue;
            BlockPos a = old.corner, b = here.corner;
            if (Math.abs(a.getX() - b.getX()) > within || Math.abs(a.getY() - b.getY()) > within || Math.abs(a.getZ() - b.getZ()) > within) continue;
            double d = a.distSqr(b);
            if (d < bestDistance && !stands.test(old)) { best = old; bestDistance = d; }
        }
        return best;
    }

    /** Every pair once, for the command that lists them. */
    public String summary() {
        java.util.StringJoiner out = new java.util.StringJoiner("; ");
        partner.forEach((a, b) -> { if (a.toString().compareTo(b.toString()) < 0) out.add(a + " <-> " + b); });
        return partner.size() / 2 + " pair(s) of portals" + (partner.isEmpty() ? "" : ": " + out);
    }

    // ------------------------------------------------------------------ saved with the world
    static Partners load(CompoundTag tag) {
        Partners p = new Partners();
        for (Tag t : tag.getList("pairs", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            End a = new End(c.getString("dimA"), BlockPos.of(c.getLong("a"))), b = new End(c.getString("dimB"), BlockPos.of(c.getLong("b")));
            p.partner.put(a, b);
            p.partner.put(b, a);
        }
        return p;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        partner.forEach((a, b) -> {
            if (a.toString().compareTo(b.toString()) >= 0) return; // each pair is written once
            CompoundTag c = new CompoundTag();
            c.putString("dimA", a.dimension);
            c.putLong("a", a.corner.asLong());
            c.putString("dimB", b.dimension);
            c.putLong("b", b.corner.asLong());
            list.add(c);
        });
        tag.put("pairs", list);
        return tag;
    }
}
