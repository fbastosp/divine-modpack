package divine.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Portals to the overworld copies (D-023): one nether-style portal per copy, a frame of the copy's own block lit with
 * its item, only in the overworld, tinted the copy's colour (light brown unless set). Built on Custom Portal API
 * Reforged (MIT, mod id cpapireforged), called by reflection so it stays optional: without it, copies are reached
 * with /divineworldgen tp. Registered at mod setup, on the server and on each client (both read the same config,
 * which ships with the pack). Portals are added or removed at restart.
 */
final class Portals {
    private static final String CPAPI = "cpapireforged";

    private Portals() { }

    static boolean available() { return ModList.get().isLoaded(CPAPI); }

    /** the items that light some copy's portal */
    private static final java.util.Set<Item> IGNITERS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    static boolean isIgniter(Item item) { return IGNITERS.contains(item); }

    /**
     * The igniter item is used on a block: tries to light a portal in the space next to the clicked face. The library
     * itself only sees an igniter when the click isn't used up by the block (it listens for clicks in the air), and
     * most clicks on a frame are; this makes the item itself the trigger, whatever it is. True if a portal was lit.
     */
    static boolean light(Level level, BlockPos inside, Item igniter) {
        if (!available()) return false;
        try {
            Class<?> source = Class.forName("net.kyrptonaught.customportalapi.portal.PortalIgnitionSource");
            Object item = source.getMethod("ItemUseSource", Item.class).invoke(null, igniter);
            Class<?> placer = Class.forName("net.kyrptonaught.customportalapi.portal.PortalPlacer");
            return (boolean) placer.getMethod("attemptPortalLight", Level.class, BlockPos.class, source).invoke(null, level, inside, item);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            DivineWorldgen.LOG.error("divine_worldgen: could not light a portal with {}", igniter, ex);
            return false;
        }
    }

    /** At mod setup: one portal per copy that has one in the config. */
    static void register() {
        List<Copies.Copy> withPortal = Copies.fromConfigFile().stream().filter(c -> c.portal() != null).toList();
        if (withPortal.isEmpty()) return;
        if (!available()) {
            DivineWorldgen.LOG.warn("divine_worldgen: {} cop{} have a portal set, but Custom Portal API Reforged isn't installed; use /divineworldgen tp",
                    withPortal.size(), withPortal.size() == 1 ? "y" : "ies");
            return;
        }
        try {
            Class<?> b = Class.forName("net.kyrptonaught.customportalapi.api.CustomPortalBuilder");
            Method begin = b.getMethod("beginPortal"), frame = b.getMethod("frameBlock", ResourceLocation.class),
                    light = b.getMethod("lightWithItem", Item.class), dest = b.getMethod("destDimID", ResourceLocation.class),
                    tint = b.getMethod("tintColor", int.class), onlyOverworld = b.getMethod("onlyLightInOverworld"),
                    done = b.getMethod("registerPortal");
            for (Copies.Copy c : withPortal) {
                Copies.Portal p = c.portal();
                Item igniter = ForgeRegistries.ITEMS.getValue(p.igniter());
                if (igniter == null || igniter == Items.AIR) { DivineWorldgen.LOG.error("divine_worldgen: copy '{}': no item {} to light its portal; no portal", c.id(), p.igniter()); continue; }
                if (!ForgeRegistries.BLOCKS.containsKey(p.frame())) { DivineWorldgen.LOG.error("divine_worldgen: copy '{}': no block {} for its portal frame; no portal", c.id(), p.frame()); continue; }
                Object portal = begin.invoke(null);
                frame.invoke(portal, p.frame());
                light.invoke(portal, igniter);
                IGNITERS.add(igniter);
                dest.invoke(portal, c.key().location());
                tint.invoke(portal, p.color());
                onlyOverworld.invoke(portal);
                done.invoke(portal);
                DivineWorldgen.LOG.info("divine_worldgen: portal to {}: frame {}, lit with {}, colour #{}", c.key().location(), p.frame(), p.igniter(), String.format("%06X", p.color()));
            }
        } catch (ReflectiveOperationException | RuntimeException ex) {
            DivineWorldgen.LOG.error("divine_worldgen: could not register the copies' portals with Custom Portal API Reforged", ex);
        }
    }

    /**
     * Test helper (/divineworldgen testportal): builds the copy's frame at pos (4 wide, 5 tall, along x) and lights it
     * the way the igniter would. Returns what happened, in words.
     */
    static String test(ServerLevel level, Copies.Copy copy, BlockPos pos) {
        if (copy.portal() == null) return "copy " + copy.id() + " has no portal set";
        if (!available()) return "Custom Portal API Reforged isn't installed";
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
