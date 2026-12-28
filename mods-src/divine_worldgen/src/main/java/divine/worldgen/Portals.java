package divine.worldgen;

import divine.worldgen.portal.CopyPortalBlock;
import divine.worldgen.portal.Opening;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Portals to the overworld copies (D-023, D-092): one nether-style portal per copy, a frame of the copy's own block lit
 * with its item, in any dimension, filled in the copy's colour (light brown unless set). This class holds which portals
 * there are (the copies' settings, read at mod setup on the server and on each client: both ship the same file) and the
 * igniter's click; what a portal is and does is in portal/ (its block, its opening, the trip and its other side), what a
 * player's game draws in client/. Portals are added or removed at restart.
 */
public final class Portals {
    /** One copy's portal: the block its frame is made of, the item that lights it, the copy it leads to, its colour. */
    public record Kind(Block frame, Item igniter, ResourceKey<Level> copy, int color) {
        /** Where it leads from this dimension: into its copy, and from inside the copy back to the overworld. */
        public ResourceKey<Level> leadsTo(ResourceKey<Level> from) { return from.equals(copy) ? Level.OVERWORLD : copy; }
    }

    /** every portal by its frame's block; replaced in one write at mod setup, read on any thread (C-04) */
    private static volatile Map<Block, Kind> byFrame = Map.of();
    private static final int DEFAULT_REACH = 6000;
    /** how far from the matching place a portal looks for dry land, in blocks (D-092); read with the rules */
    private static volatile int reach = DEFAULT_REACH;

    private Portals() { }

    /** The portal whose frame is made of this block, or null. Any thread. */
    public static Kind of(Block frame) { return byFrame.get(frame); }

    /** How far a portal looks for dry land, in blocks. */
    public static int reach() { return reach; }

    /**
     * The portal a portal block belongs to, by the frame it stands in: the first block that isn't portal below it, or
     * failing that above it or to its sides (its frame is being broken). Null when none of them is a frame's. Any thread
     * that may read the level.
     */
    public static Kind around(BlockGetter level, BlockPos pos, Direction.Axis axis) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Direction d : new Direction[] { Direction.DOWN, Direction.UP, Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE), Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE) }) {
            at.set(pos);
            for (int i = 0; i < 22; i++) {
                BlockState s = level.getBlockState(at.move(d));
                if (s.getBlock() instanceof CopyPortalBlock) continue;
                Kind kind = of(s.getBlock());
                if (kind != null) return kind;
                break;
            }
        }
        return null;
    }

    /** True for a block of this mod's: never kept out of a dimension by its rules (a copy lists the mods that may generate there, and this one isn't among them). */
    static boolean isOurs(String namespace) { return DivineWorldgen.MOD_ID.equals(namespace); }

    static boolean isIgniter(Item item) {
        for (Kind k : byFrame.values()) if (k.igniter() == item) return true;
        return false;
    }

    /**
     * The igniter item is used on a block: lights the portal around the place next to the clicked face, if it lies in the
     * whole and unlit frame of a portal this item lights. True if a portal was lit (the click ends there). Server thread.
     */
    static boolean light(Level level, BlockPos inside, Item igniter) {
        for (Direction d : Direction.values()) {
            Kind kind = of(level.getBlockState(inside.relative(d)).getBlock());
            if (kind == null || kind.igniter() != igniter) continue;
            for (Direction.Axis axis : new Direction.Axis[] { Direction.Axis.X, Direction.Axis.Z }) { // vanilla's order
                Opening o = Opening.at(level, inside, axis, kind.frame());
                if (o == null || o.lit() != 0) continue;
                o.light(level);
                return true;
            }
        }
        return false;
    }

    /** Reads what this mod's file says of the portals beside the copies' own settings: "portal_reach". With the rules, server thread. */
    static String load(com.google.gson.JsonObject root) {
        int r = root.has("portal_reach") ? root.get("portal_reach").getAsInt() : DEFAULT_REACH;
        if (r < 0 || r > 20000) throw new IllegalArgumentException("portal_reach is " + r + ": it must be from 0 to 20000 blocks");
        reach = r;
        return "portals look for dry land " + r + " blocks around";
    }

    /**
     * The portal settings this game reads from its file, one line per copy with a portal ("copy frame igniter colour"),
     * sorted. Portals are registered at start-up, before any connection, so the server and each client read their own
     * copy of the file; the server tells a joining client its lines and a difference is logged (C-13). Any thread.
     */
    static List<String> settings() {
        List<String> out = new java.util.ArrayList<>();
        for (Copies.Copy c : Copies.fromConfigFile())
            if (c.portal() != null) out.add(c.id() + " " + c.portal().frame() + " " + c.portal().igniter() + " #" + String.format("%06X", c.portal().color()));
        java.util.Collections.sort(out);
        return out;
    }

    /**
     * What to say when the server's portal settings aren't this game's; null when they are the same. Pure (unit tested).
     */
    static String difference(List<String> here, List<String> server) {
        if (here.equals(server)) return null;
        List<String> onlyHere = new java.util.ArrayList<>(here), onlyServer = new java.util.ArrayList<>(server);
        onlyHere.removeAll(server);
        onlyServer.removeAll(here);
        return "the copies' portal settings of this game differ from the server's (here only: " + onlyHere + "; on the server only: " + onlyServer
                + "): portals to copies may be missing, look different or not light here until config/divine_worldgen.json is the same on both";
    }

    /** Client: the server said its portal settings (when joining). Client thread. */
    static void told(List<String> server) {
        String difference = difference(settings(), server);
        if (difference != null) DivineWorldgen.LOG.warn("divine_worldgen: {}", difference);
    }

    /** At mod setup, on the game's own thread: one portal per copy that has one in the config. */
    static void register() {
        Map<Block, Kind> portals = new IdentityHashMap<>();
        for (Copies.Copy c : Copies.fromConfigFile()) {
            Copies.Portal p = c.portal();
            if (p == null) continue;
            Item igniter = ForgeRegistries.ITEMS.getValue(p.igniter());
            Block frame = ForgeRegistries.BLOCKS.getValue(p.frame());
            if (igniter == null || igniter == Items.AIR) { DivineWorldgen.LOG.error("divine_worldgen: copy '{}': no item {} to light its portal; no portal", c.id(), p.igniter()); continue; }
            if (frame == null || frame == Blocks.AIR) { DivineWorldgen.LOG.error("divine_worldgen: copy '{}': no block {} for its portal frame; no portal", c.id(), p.frame()); continue; }
            if (frame == Blocks.OBSIDIAN) { DivineWorldgen.LOG.error("divine_worldgen: copy '{}': an obsidian frame is the nether portal's; no portal", c.id()); continue; }
            Kind taken = portals.get(frame);
            if (taken != null) { DivineWorldgen.LOG.error("divine_worldgen: copy '{}': the portal to {} already has a frame of {}, and portals are told apart by it; no portal", c.id(), taken.copy().location(), p.frame()); continue; }
            portals.put(frame, new Kind(frame, igniter, c.key(), p.color()));
            DivineWorldgen.LOG.info("divine_worldgen: portal to {}: frame {}, lit with {}, colour #{}", c.key().location(), p.frame(), p.igniter(), String.format("%06X", p.color()));
        }
        byFrame = java.util.Collections.unmodifiableMap(portals);
    }

    /**
     * Test helper (/divineworldgen testportal): builds the copy's frame at pos (4 wide, 5 tall, along x) and lights it
     * the way the igniter would. Returns what happened, in words.
     */
    static String test(ServerLevel level, Copies.Copy copy, BlockPos pos) {
        if (copy.portal() == null) return "copy " + copy.id() + " has no portal set";
        level.getChunk(pos.getX() >> 4, pos.getZ() >> 4); // load (or generate) it: a copy has nothing loaded until someone goes there
        BlockState frame = ForgeRegistries.BLOCKS.getValue(copy.portal().frame()).defaultBlockState();
        for (int dx = 0; dx < 4; dx++) for (int dy = 0; dy < 5; dy++) {
            boolean edge = dx == 0 || dx == 3 || dy == 0 || dy == 4;
            level.setBlockAndUpdate(pos.offset(dx, dy, 0), edge ? frame : Blocks.AIR.defaultBlockState());
        }
        BlockPos inside = pos.offset(1, 1, 0);
        boolean lit = light(level, inside, ForgeRegistries.ITEMS.getValue(copy.portal().igniter()));
        ResourceLocation now = ForgeRegistries.BLOCKS.getKey(level.getBlockState(inside).getBlock());
        return (lit ? "lit" : "not lit") + " in " + level.dimension().location() + " at " + pos.toShortString() + "; inside the frame now: " + now;
    }
}
