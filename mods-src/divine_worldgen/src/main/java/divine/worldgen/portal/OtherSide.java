package divine.worldgen.portal;

import divine.worldgen.DivineWorldgen;
import divine.worldgen.ModScope;
import divine.worldgen.Portals;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FluidState;

import java.util.Comparator;
import java.util.concurrent.CompletableFuture;

/**
 * The other side of one portal, got ready in the background while somebody stands in it (D-092), so the game never
 * stands still for it and nothing is built if they step out. In order:
 * <ol>
 * <li>the portal it leads to since the last trip, if there is one: its land is asked for, and that is all. One that was
 * broken is looked for around where it stood (moved a little, built anew in another size), and failing that a new one
 * goes there;</li>
 * <li>else the nearest dry land to the place that matches (DryLand, on a worker thread), its land made, and room for the
 * smallest portal looked for on it (Room). A place that turns out to have none sends the search on to the next;</li>
 * <li>with no dry land within reach, vanilla's answer to "no room": the matching place, in the air.</li>
 * </ol>
 * The land is asked for as the game itself does around a portal (a ticket that runs out), asked again while it is waited
 * for: vanilla's request is dropped after 15 seconds, and heavy terrain can take longer. The new portal is built only when
 * the trip happens ({@link #open}), in the same tick.
 * <p>
 * Server thread; the search runs elsewhere and is only looked at here. Held by Trips while it is used.
 */
final class OtherSide {
    /** Keeps the chunks around a place; runs out 15 seconds after it was last asked for. */
    private static final TicketType<ChunkPos> LAND = TicketType.create("divine_worldgen_portal", Comparator.comparingLong(ChunkPos::toLong), 300);
    private static final int ASK_AGAIN = 100;
    /** Places whose real land is looked at before the last of them has to do. */
    private static final int TRIES = 6;
    /** How far from where a broken portal stood another one still counts as the same (vanilla's own reach for a new one). */
    static final int NEAR = 16;
    /** Chunks on each side that hold the widest portal whose nearest block is that far away. */
    private static final int FURTHEST = 3;

    private final ServerLevel to;
    private final Portals.Kind kind;
    private final Direction.Axis axis;
    private final Partners partners;
    private final Partners.End here;
    private final BlockPos wanted;
    /** where its partner stands; null when it has none, or none that still stands */
    private BlockPos partner;

    /** Why a place is looked at: its partner stands there; dry land by the formula; the same, and it has to do; no dry land, so vanilla's place in the air. */
    private enum Why { PARTNER, LAND, LAST, AIR }

    private DryLand search;
    private CompletableFuture<BlockPos> looking;
    private int tried;
    /** where the search for dry land starts: the place that matches, or where a partner stood that is gone */
    private BlockPos from;
    /** the place whose land is asked for now, and why */
    private BlockPos at;
    private Why why;
    private int askedAt;
    /**
     * How many chunks on each side of it are asked for: the next ones, which hold any new portal and nearly every one that
     * stands; more only once the one that stands there turns out to reach further. Under heavy terrain each ring takes long.
     */
    private int around;

    /** ready: a portal that stands there, or room for a new one */
    private Opening stands;
    private Room.Spot room;

    /** the server's tick this was last used in */
    int usedAt;

    OtherSide(ServerLevel from, ServerLevel to, Portals.Kind kind, Opening opening, Partners partners) {
        this.to = to;
        this.kind = kind;
        this.axis = opening.axis();
        this.partners = partners;
        this.here = Partners.End.of(from.dimension(), opening.corner());
        double scale = DimensionType.getTeleportationScale(from.dimensionType(), to.dimensionType());
        this.wanted = to.getWorldBorder().clampToBounds(opening.corner().getX() * scale, opening.corner().getY(), opening.corner().getZ() * scale);
        this.from = wanted;
        this.partner = partnerPlace(from);
    }

    /** Where this portal led last time; or, for a new one, where the one it was built in place of led. */
    private BlockPos partnerPlace(ServerLevel from) {
        String there = to.dimension().location().toString();
        Partners.End known = partners.of(here);
        if (known != null) return known.dimension().equals(there) ? known.corner() : null;
        Partners.End old = partners.inPlaceOf(here, there, NEAR, e -> openingAt(from, e.corner()) != null);
        if (old == null) return null;
        Partners.End led = partners.of(old);
        partners.join(here, led);
        DivineWorldgen.LOG.debug("divine_worldgen: the portal at {} takes the place of the one at {}", here, old);
        return led.corner();
    }

    boolean ready() { return stands != null || room != null; }

    /** Whether it already leads to a portal: what isn't a player goes through only then, as in vanilla. */
    boolean known() { return partner != null || stands != null; }

    /**
     * One tick while somebody stands in the portal. `mayBuild`: a player does; for anything else only a portal that
     * stands is of use.
     */
    void advance(int now, boolean mayBuild) {
        usedAt = now;
        if (at == null && (ready() || !place(mayBuild))) return;
        ask(now); // also when all is ready: whoever stands there may wait on
        if (ready() || !landThere()) return;
        if (why == Why.PARTNER) {
            LandThere seen = new LandThere(to);
            Opening there = partnerNow(seen);
            if (seen.missed && around < FURTHEST) { // a portal here may reach into land not asked for yet: judged once it is there
                around++;
                askedAt = 0;
                return;
            }
            stands = there;
            if (stands != null || !mayBuild) return;
            from = partner; // broken for good: a new one goes where it stood, or as near as there is room
            partner = null;
            why = Why.LAND;
        }
        Room.Land land = Room.of(to, at.getY());
        room = Room.find(land, at.getX(), at.getZ(), axis, to.getChunkSource().getGenerator().getSeaLevel());
        if (room != null) return;
        switch (why) {
            case AIR -> room = Room.inTheAir(to, at, axis);
            case LAST -> {
                BlockPos ground = at.atY(land.surface(at.getX(), at.getZ()));
                // under a roof the column may have no floor at all: then as with no dry land
                room = to.dimensionType().hasCeiling() && ground.getY() <= to.getChunkSource().getGenerator().getSeaLevel() ? Room.inTheAir(to, at, axis) : new Room.Spot(ground, axis, true);
            }
            default -> at = null; // no room here after all: the search goes on from where it was
        }
        if (room != null) DivineWorldgen.LOG.info("divine_worldgen: a portal comes out {} at {} in {}: no {} within {} blocks of {}", why == Why.AIR ? "in the air" : "on cleared ground",
                room.corner().toShortString(), to.dimension().location(), why == Why.AIR ? "dry land" : "free ground", Portals.reach(), from.toShortString());
    }

    /** Settles which place to look at next. False while the search still runs. */
    private boolean place(boolean mayBuild) {
        askedAt = 0;
        if (partner != null) return look(partner, Why.PARTNER);
        if (!mayBuild) return false;
        if (looking == null) {
            if (search == null) search = new DryLand(DryLand.of(to, from.getY()), to.getChunkSource().getGenerator().getSeaLevel(), from, axis == Direction.Axis.X, Portals.reach());
            looking = CompletableFuture.supplyAsync(search::next, Util.backgroundExecutor());
        }
        if (!looking.isDone()) return false;
        BlockPos found = null;
        try {
            found = looking.join();
        } catch (RuntimeException ex) { // a terrain that can't be asked away from its land: said, and the matching place taken (C-31)
            DivineWorldgen.LOG.error("divine_worldgen: could not ask {} where its dry land is; the portal comes out at the matching place", to.dimension().location(), ex);
        }
        looking = null;
        return found == null ? look(from, Why.AIR) : look(found, ++tried < TRIES ? Why.LAND : Why.LAST);
    }

    private boolean look(BlockPos place, Why reason) {
        at = place;
        why = reason;
        around = 1;
        return true;
    }

    /** Asks for the land around the place, and again every few seconds. */
    private void ask(int now) {
        if (askedAt != 0 && now - askedAt < ASK_AGAIN) return;
        askedAt = Math.max(1, now);
        ChunkPos c = new ChunkPos(at);
        to.getChunkSource().addRegionTicket(LAND, c, around, c);
    }

    private boolean landThere() {
        int cx = at.getX() >> 4, cz = at.getZ() >> 4;
        for (int dx = -around; dx <= around; dx++) for (int dz = -around; dz <= around; dz++) if (to.getChunkSource().getChunkNow(cx + dx, cz + dz) == null) return false;
        return true;
    }

    /**
     * A level's land as far as it is there. Asking the level itself for a block of a chunk that isn't would have it made
     * while the server waits; here it reads as nothing, which closes no frame, and is noted.
     */
    private static final class LandThere implements BlockGetter {
        private final ServerLevel level;
        boolean missed;

        LandThere(ServerLevel level) { this.level = level; }

        @Override public BlockState getBlockState(BlockPos p) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
            missed |= chunk == null;
            return chunk == null ? Blocks.VOID_AIR.defaultBlockState() : chunk.getBlockState(p);
        }

        @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
        @Override public BlockEntity getBlockEntity(BlockPos p) { return null; }
        @Override public int getHeight() { return level.getHeight(); }
        @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
    }

    /** The portal's opening at this place in a level: lit or not, in either direction; null when its frame doesn't stand. */
    private Opening openingAt(BlockGetter level, BlockPos corner) {
        BlockState s = level.getBlockState(corner);
        Direction.Axis first = s.getBlock() instanceof CopyPortalBlock ? s.getValue(CopyPortalBlock.AXIS) : axis;
        Opening o = Opening.at(level, corner, first, kind.frame());
        return o != null ? o : Opening.at(level, corner, first == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X, kind.frame());
    }

    /** The partner as it stands now; or the nearest lit portal of this copy around it that leads nowhere yet, which then takes its place. */
    private Opening partnerNow(LandThere land) {
        Opening o = openingAt(land, partner);
        if (o != null) return o;
        Opening best = null;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            LevelChunk chunk = to.getChunkSource().getChunkNow((partner.getX() >> 4) + dx, (partner.getZ() >> 4) + dz);
            if (chunk == null) continue;
            for (int i = 0; i < chunk.getSections().length; i++) {
                LevelChunkSection section = chunk.getSections()[i];
                if (!section.maybeHas(s -> s.getBlock() instanceof CopyPortalBlock)) continue;
                int bottom = chunk.getSectionYFromSectionIndex(i) << 4;
                for (int n = 0; n < 4096; n++) {
                    BlockState s = section.getBlockState(n & 15, n >> 8, n >> 4 & 15);
                    if (!(s.getBlock() instanceof CopyPortalBlock)) continue;
                    BlockPos p = new BlockPos(chunk.getPos().getMinBlockX() + (n & 15), bottom + (n >> 8), chunk.getPos().getMinBlockZ() + (n >> 4 & 15));
                    if (!near(p) || best != null && best.contains(p)) continue;
                    Opening other = Opening.at(land, p, s.getValue(CopyPortalBlock.AXIS), kind.frame());
                    if (other == null || partners.of(Partners.End.of(to.dimension(), other.corner())) != null) continue;
                    if (best == null || other.corner().distSqr(partner) < best.corner().distSqr(partner)) best = other;
                }
            }
        }
        return best;
    }

    private boolean near(BlockPos p) {
        return Math.abs(p.getX() - partner.getX()) <= NEAR && Math.abs(p.getY() - partner.getY()) <= NEAR && Math.abs(p.getZ() - partner.getZ()) <= NEAR;
    }

    /**
     * The opening the trip comes out of, built or lit now if it has to be, and remembered as this portal's partner. Null
     * when what was ready is gone since (somebody broke it, or built on the spot): it is then looked for again.
     */
    Opening open() {
        Opening there;
        if (stands != null) {
            there = openingAt(to, stands.corner());
            if (there != null && !there.whole()) byHand(there);
        } else {
            there = room != null && Room.still(to, room) ? byHand(room) : null;
        }
        if (there == null) {
            stands = null;
            room = null;
            return null;
        }
        stands = there;
        room = null;
        partner = there.corner();
        why = Why.PARTNER;
        Partners.End end = Partners.End.of(to.dimension(), there.corner());
        if (!end.equals(partners.of(here))) partners.join(here, end);
        return there;
    }

    /** Lights a portal that stands unlit. A trip is a player's doing: the rules that keep a left-out mod's blocks out of a copy leave it alone. */
    private void byHand(Opening o) {
        ModScope.enterByHand();
        try { o.light(to); } finally { ModScope.exitByHand(); }
    }

    /** Builds a new one, likewise: a copy's frame may be made of a block of a mod the copy leaves out. */
    private Opening byHand(Room.Spot spot) {
        ModScope.enterByHand();
        try { return Room.build(to, spot, kind.frame()); } finally { ModScope.exitByHand(); }
    }

    /** Nobody stands in the portal any more: the search needn't go on. */
    void drop() { if (search != null) search.stop(); }

    ServerLevel to() { return to; }

    /** For the command that lists them. */
    @Override
    public String toString() {
        String how = stands != null ? "ready: the portal at " + stands.corner().toShortString() : room != null ? "ready: room at " + room.corner().toShortString()
                : at != null ? "waiting for the land at " + at.toShortString() : "looking for dry land around " + wanted.toShortString();
        return here + " to " + to.dimension().location() + ", " + how;
    }

    /** Not used for a while: whether it can go. */
    boolean idle(int now) { return Mth.abs(now - usedAt) > ASK_AGAIN; }
}
