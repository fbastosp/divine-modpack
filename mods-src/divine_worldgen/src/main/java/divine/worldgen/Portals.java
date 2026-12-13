package divine.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * Portals to the overworld copies (D-023): one nether-style portal per copy, a frame of the copy's own block lit with
 * its item, in any dimension, tinted the copy's colour (light brown unless set). The settings are the copies' (Copies);
 * the portals themselves are built on a portal library, whose folder (compat/) sets itself here when that library is
 * installed (D-050): without one, copies are reached with /divineworldgen tp. Registered at mod setup, on the server and
 * on each client (both read the same config, which ships with the pack). Portals are added or removed at restart. This
 * class names no mod.
 */
public final class Portals {
    /** The library the portals are built on. */
    public interface Library {
        /** The mod id its own blocks carry: what a portal is made of belongs in every dimension a portal can lead to, whatever that dimension's rules leave out. */
        String mod();

        /** Its name, for the log. */
        String name();

        /** Registers a portal: a frame of this block, lit with this item, leading to this dimension, tinted this colour. */
        void register(ResourceLocation frame, Item igniter, ResourceLocation destination, int color) throws Exception;

        /** Lights a portal in the space next to a clicked block, as its igniter would: true if one was lit. */
        boolean light(Level level, BlockPos inside, Item igniter);
    }

    private static volatile Library library;

    private Portals() { }

    /** A portal library's folder, when that library is installed. */
    public static void setLibrary(Library l) { library = l; }

    static boolean available() { return library != null; }

    /**
     * True for a block or creature of the portals' library: never kept out of a dimension by its rules. A copy lists the
     * mods that may generate there, and the library its own portal is made of isn't one of them: on 2026-12-13 a player
     * arrived in a copy at a frame the rules had emptied of its portal blocks.
     */
    static boolean isLibrarys(String namespace) {
        Library l = library;
        return l != null && l.mod().equals(namespace);
    }

    /** the items that light some copy's portal */
    private static final java.util.Set<Item> IGNITERS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    static boolean isIgniter(Item item) { return IGNITERS.contains(item); }

    /**
     * The igniter item is used on a block: tries to light a portal in the space next to the clicked face. True if a
     * portal was lit (the click ends there).
     */
    static boolean light(Level level, BlockPos inside, Item igniter) {
        Library l = library;
        return l != null && l.light(level, inside, igniter);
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

    /** At mod setup: one portal per copy that has one in the config. */
    static void register() {
        List<Copies.Copy> withPortal = Copies.fromConfigFile().stream().filter(c -> c.portal() != null).toList();
        if (withPortal.isEmpty()) return;
        Library l = library;
        if (l == null) {
            DivineWorldgen.LOG.warn("divine_worldgen: {} cop{} have a portal set, but no portal library is installed; use /divineworldgen tp",
                    withPortal.size(), withPortal.size() == 1 ? "y" : "ies");
            return;
        }
        for (Copies.Copy c : withPortal) {
            Copies.Portal p = c.portal();
            Item igniter = ForgeRegistries.ITEMS.getValue(p.igniter());
            if (igniter == null || igniter == Items.AIR) { DivineWorldgen.LOG.error("divine_worldgen: copy '{}': no item {} to light its portal; no portal", c.id(), p.igniter()); continue; }
            if (!ForgeRegistries.BLOCKS.containsKey(p.frame())) { DivineWorldgen.LOG.error("divine_worldgen: copy '{}': no block {} for its portal frame; no portal", c.id(), p.frame()); continue; }
            try {
                l.register(p.frame(), igniter, c.key().location(), p.color());
            } catch (Exception ex) {
                DivineWorldgen.LOG.error("divine_worldgen: could not register the portal to {} with {}", c.key().location(), l.name(), ex);
                continue;
            }
            IGNITERS.add(igniter);
            DivineWorldgen.LOG.info("divine_worldgen: portal to {}: frame {}, lit with {}, colour #{} ({})", c.key().location(), p.frame(), p.igniter(), String.format("%06X", p.color()), l.name());
        }
    }

    /**
     * Test helper (/divineworldgen testportal): builds the copy's frame at pos (4 wide, 5 tall, along x) and lights it
     * the way the igniter would. Returns what happened, in words.
     */
    static String test(ServerLevel level, Copies.Copy copy, BlockPos pos) {
        if (copy.portal() == null) return "copy " + copy.id() + " has no portal set";
        if (!available()) return "no portal library is installed";
        level.getChunk(pos.getX() >> 4, pos.getZ() >> 4); // load (or generate) it: a copy has nothing loaded until someone goes there
        BlockState frame = ForgeRegistries.BLOCKS.getValue(copy.portal().frame()).defaultBlockState();
        for (int dx = 0; dx < 4; dx++) for (int dy = 0; dy < 5; dy++) {
            boolean edge = dx == 0 || dx == 3 || dy == 0 || dy == 4;
            level.setBlockAndUpdate(pos.offset(dx, dy, 0), edge ? frame : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        BlockPos inside = pos.offset(1, 1, 0);
        boolean lit = light(level, inside, ForgeRegistries.ITEMS.getValue(copy.portal().igniter()));
        ResourceLocation now = ForgeRegistries.BLOCKS.getKey(level.getBlockState(inside).getBlock());
        return (lit ? "lit" : "not lit") + " in " + level.dimension().location() + " at " + pos.toShortString() + "; inside the frame now: " + now;
    }
}
