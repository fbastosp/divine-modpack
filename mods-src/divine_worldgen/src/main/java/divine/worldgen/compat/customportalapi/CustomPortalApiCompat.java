package divine.worldgen.compat.customportalapi;

import divine.worldgen.DivineWorldgen;
import divine.worldgen.HookCounts;
import divine.worldgen.Portals;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

import java.lang.reflect.Method;

/**
 * Custom Portal API Reforged (MIT, mod id cpapireforged): the library the overworld copies' portals are built on (D-023).
 * Everything divine_worldgen has for it is in this folder (D-050): its calls, by reflection so it stays optional. The
 * portals' settings (which copy, its frame block, its igniter item, its colour) and the igniter's click are general
 * (Portals); without this library, copies are reached with /divineworldgen tp. Declared when the library is installed.
 * Checked against 1.0.2.
 */
@Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CustomPortalApiCompat implements Portals.Library {
    static final String MOD = "cpapireforged";

    /** What it did: portals registered, portals lit by an igniter's click. */
    static final HookCounts.Hook PORTALS = HookCounts.hook("customportalapi|portals", "registered", "lit");

    private CustomPortalApiCompat() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        if (ModList.get().isLoaded(MOD)) Portals.setLibrary(new CustomPortalApiCompat());
    }

    @Override
    public String name() { return "Custom Portal API Reforged"; }

    @Override
    public String mod() { return MOD; }

    @Override
    public void register(ResourceLocation frame, Item igniter, ResourceLocation destination, int color) throws ReflectiveOperationException {
        Class<?> b = Class.forName("net.kyrptonaught.customportalapi.api.CustomPortalBuilder");
        Method begin = b.getMethod("beginPortal"), frameBlock = b.getMethod("frameBlock", ResourceLocation.class),
                light = b.getMethod("lightWithItem", Item.class), dest = b.getMethod("destDimID", ResourceLocation.class),
                tint = b.getMethod("tintColor", int.class), done = b.getMethod("registerPortal");
        Object portal = begin.invoke(null);
        frameBlock.invoke(portal, frame);
        light.invoke(portal, igniter);
        dest.invoke(portal, destination);
        tint.invoke(portal, color);
        done.invoke(portal);
        PORTALS.count(null, 0);
    }

    /**
     * The library itself only sees an igniter when the click isn't used up by the block (it listens for clicks in the
     * air), and most clicks on a frame are; this lights the portal in the space next to the clicked face directly.
     */
    @Override
    public boolean light(Level level, BlockPos inside, Item igniter) {
        try {
            Class<?> source = Class.forName("net.kyrptonaught.customportalapi.portal.PortalIgnitionSource");
            Object item = source.getMethod("ItemUseSource", Item.class).invoke(null, igniter);
            Class<?> placer = Class.forName("net.kyrptonaught.customportalapi.portal.PortalPlacer");
            boolean lit = (boolean) placer.getMethod("attemptPortalLight", Level.class, BlockPos.class, source).invoke(null, level, inside, item);
            if (lit) PORTALS.count(level.dimension(), 1);
            return lit;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            DivineWorldgen.LOG.error("divine_worldgen: could not light a portal with {}", igniter, ex);
            return false;
        }
    }
}
