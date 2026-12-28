package divine.worldgen.portal;

import divine.worldgen.Portals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.level.portal.PortalShape;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.function.Function;

/**
 * Trips through the copies' portals (D-092): who stands in one, for how long, and going through. The rules are the nether
 * portal's, so a player who knows one knows the other: 80 ticks in survival and one in creative, counted down four times
 * as fast once out of it, no way back before having stepped out, and nobody who rides or is ridden (the block sees to
 * that). While a player stands in it the other side is got ready (OtherSide); the trip happens once both are done, and
 * only in a tick in which the player is in the portal, so stepping out always stops it.
 * <p>
 * Everything else of the trip is the game's own: the travelling, its sound, its loading screen, the place kept inside the
 * opening (PortalShape's own arithmetic, which reads this portal's block as it reads vanilla's), the wait before going back
 * (the entity's portal cooldown, which the player's game is told). What isn't a player goes at once, but only through a
 * portal that already leads to another: in vanilla too only players have the other one made.
 * <p>
 * Server thread. What is kept belongs to a running world and is dropped when it stops (C-08); a trip ends with its
 * player's leaving, and the other side of a portal nobody uses any more after a few seconds (C-26).
 */
public final class Trips {
    /** Ticks in the portal before its other side is got ready: somebody walking past doesn't have land made. */
    private static final int BEGIN = 10;
    /** How fast the time counts down outside, as in vanilla. */
    private static final int COOLING = 4;

    private static final class Trip {
        final ServerLevel level;
        final Opening opening;
        final OtherSide side;
        int time, insideAt;

        Trip(ServerLevel level, Opening opening, OtherSide side) { this.level = level; this.opening = opening; this.side = side; }
    }

    private static final Map<UUID, Trip> TRIPS = new HashMap<>();
    /** by portal: players in the same one share its other side */
    private static final Map<Partners.End, OtherSide> SIDES = new HashMap<>();

    private Trips() { }

    /** Something touches a block of a copy's portal, in this tick. */
    static void inside(ServerLevel level, BlockPos pos, Direction.Axis axis, Entity entity) {
        if (entity.isRemoved()) return; // gone through already, at another block of the portal
        if (entity.isOnPortalCooldown()) { entity.setPortalCooldown(); return; } // just arrived, and still in it
        int now = level.getServer().getTickCount();
        if (!(entity instanceof ServerPlayer player)) { other(level, pos, axis, entity, now); return; }
        Trip t = TRIPS.get(player.getUUID());
        if (t == null || t.level != level || !t.opening.contains(pos)) {
            Opening o = opening(level, pos, axis);
            OtherSide side = o == null ? null : side(level, o, now);
            if (side == null) return;
            t = new Trip(level, o, side);
            TRIPS.put(player.getUUID(), t);
        }
        t.insideAt = now;
    }

    /** A player's tick is over: their trip goes on, ends, or happens. Costs a look into an empty map for everybody else. */
    public static void tick(ServerPlayer player) {
        if (TRIPS.isEmpty()) return;
        Trip t = TRIPS.get(player.getUUID());
        if (t == null) return;
        int now = player.server.getTickCount(), wait = player.getPortalWaitTime();
        if (t.level != player.level()) { TRIPS.remove(player.getUUID()); return; } // taken elsewhere meanwhile
        if (t.insideAt != now) {
            t.time -= COOLING;
            if (t.time <= 0) TRIPS.remove(player.getUUID());
            return;
        }
        if (t.time >= BEGIN || wait < BEGIN) t.side.advance(now, true);
        if (t.time < wait) t.time++;
        else if (t.side.ready() && go(player, t.opening, t.side)) TRIPS.remove(player.getUUID());
    }

    /** A mob, an item, an empty boat: at once, once the portal leads to one that stands there. */
    private static void other(ServerLevel level, BlockPos pos, Direction.Axis axis, Entity entity, int now) {
        Opening o = opening(level, pos, axis);
        OtherSide side = o == null ? null : side(level, o, now);
        if (side == null || !side.known()) return;
        side.advance(now, false);
        if (side.ready()) go(entity, o, side);
    }

    private static Opening opening(ServerLevel level, BlockPos pos, Direction.Axis axis) {
        Portals.Kind kind = Portals.around(level, pos, axis);
        return kind == null ? null : Opening.at(level, pos, axis, kind.frame());
    }

    /** The other side of this portal, begun if nobody uses it now; null when it leads nowhere (its copy isn't in this world). */
    private static OtherSide side(ServerLevel level, Opening o, int now) {
        Partners.End here = Partners.End.of(level.dimension(), o.corner());
        OtherSide side = SIDES.get(here);
        if (side == null) {
            Portals.Kind kind = Portals.of(level.getBlockState(o.corner().below()).getBlock());
            if (kind == null) return null;
            Partners partners = Partners.of(level.getServer());
            // back to where it was used from, which may be another dimension than the overworld (one lit in the Nether)
            ServerLevel to = partners.dimensionOf(here, level.getServer());
            if (to == null) to = level.getServer().getLevel(kind.leadsTo(level.dimension()));
            if (to == null) return null;
            side = new OtherSide(level, to, kind, o, partners);
            SIDES.put(here, side);
        }
        side.usedAt = now;
        return side;
    }

    /** Through the portal. False when the other side turned out not to be ready after all: the wait goes on. */
    private static boolean go(Entity entity, Opening from, OtherSide side) {
        Opening there = side.open();
        if (there == null) return false;
        Vec3 inOpening = PortalShape.getRelativePosition(from.rectangle(), from.axis(), entity.position(), entity.getDimensions(entity.getPose()));
        if (entity instanceof LivingEntity) inOpening = LivingEntity.resetForwardDirectionOfRelativePortalPosition(inOpening); // in the middle of its depth, as in vanilla
        PortalInfo place = PortalShape.createPortalInfo(side.to(), there.rectangle(), from.axis(), inOpening, entity, entity.getDeltaMovement(), entity.getYRot(), entity.getXRot());
        entity.setPortalCooldown(); // before the trip: the player's game is told it on the way
        // the game remembers the block a player stands on through the trip, and right after it looks it up at the old
        // coordinates in the new dimension: far from the arrival, so land would be made for it while the server waits (1 to 2
        // seconds on vanilla's terrain, up to 20 with heavy terrain mods). A flaw of the game's own, which the nether portal's
        // trip has too (docs/backlog.md, P2)
        entity.mainSupportingBlockPos = Optional.empty();
        entity.changeDimension(side.to(), new Through(place));
        return true;
    }

    /** The game's trip to a place already settled. */
    private record Through(PortalInfo place) implements ITeleporter {
        @Override
        public PortalInfo getPortalInfo(Entity entity, ServerLevel to, Function<ServerLevel, PortalInfo> usual) { return place; }
    }

    /** A server tick is over: the other sides nobody uses any more go. */
    public static void serverTick(MinecraftServer server) {
        if (SIDES.isEmpty()) return;
        int now = server.getTickCount();
        SIDES.values().removeIf(s -> { if (!s.idle(now)) return false; s.drop(); return true; });
    }

    /** A player left. */
    public static void forget(UUID player) { TRIPS.remove(player); }

    /** The world is closing. */
    public static void forgetAll() {
        SIDES.values().forEach(OtherSide::drop);
        SIDES.clear();
        TRIPS.clear();
    }

    /** What the portals of this world are doing, for the command. */
    public static String summary(MinecraftServer server) {
        StringJoiner out = new StringJoiner("; ");
        out.add(Partners.of(server).summary());
        out.add(TRIPS.size() + " player(s) in a portal");
        SIDES.values().forEach(s -> out.add(s.toString()));
        return out.toString();
    }
}
