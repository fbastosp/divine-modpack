package divine.worldgen.client;

import com.mojang.blaze3d.systems.RenderSystem;
import divine.worldgen.DivineWorldgen;
import divine.worldgen.Portals;
import divine.worldgen.portal.CopyPortalBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * What a player sees of a copy's portal (D-092; client only: loaded on a client alone, C-01): the block in its copy's
 * colour, its specks, and the swirl.
 * <p>
 * The swirl is the game's own. Standing in the portal tells the player's own game "inside a portal", in the words the
 * nether portal's block uses, and vanilla then does all of it: the view that bends, how it grows and fades, its sound, a
 * screen in the way closed. Only the colour laid over the view is ours, drawn in place of the purple one while the
 * player's last portal was a copy's, through Forge's event for that layer; a nether portal stays vanilla's.
 * <p>
 * Client thread, but for the block's colour, which the game's drawing threads ask too: it only reads.
 */
@Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class PortalClient {
    private static final int LIGHT_BROWN = 0xC4A484;
    private static final int NONE = -1;

    /** the colour of the swirl on the screen: the copy's portal the player is or was last in, until it has faded */
    private static int swirl = NONE;
    /** the player is in a copy's portal in this tick */
    private static boolean inside;

    private PortalClient() { }

    /** At start-up, on the mod's own bus: the blocks' colours, and with them the rest of the client's part. */
    @SubscribeEvent
    public static void onBlockColours(RegisterColorHandlersEvent.Block e) {
        // the level itself is asked, not the piece of it the renderer hands over: that one ends a few blocks beyond the
        // part being drawn, short of a wide portal's frame, and a renderer that replaces the game's has another kind
        e.register((state, piece, pos, tint) -> colourAt(Minecraft.getInstance().level, pos), CopyPortalBlock.BLOCK.get());
        CopyPortalBlock.onClient(new InTheWorld());
        MinecraftForge.EVENT_BUS.addListener(PortalClient::onTick);
        MinecraftForge.EVENT_BUS.addListener(PortalClient::onOverlay);
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut out) -> swirl = NONE);
    }

    /** The colour of the copy whose portal this is, by its frame; light brown when that can't be told. */
    private static int colourAt(BlockGetter level, BlockPos pos) {
        if (level == null || pos == null) return LIGHT_BROWN;
        BlockState s = level.getBlockState(pos);
        Portals.Kind kind = s.getBlock() instanceof CopyPortalBlock ? Portals.around(level, pos, s.getValue(CopyPortalBlock.AXIS)) : null;
        return kind == null ? LIGHT_BROWN : kind.color();
    }

    private static float red(int colour) { return (colour >> 16 & 255) / 255F; }

    private static float green(int colour) { return (colour >> 8 & 255) / 255F; }

    private static float blue(int colour) { return (colour & 255) / 255F; }

    private static final class InTheWorld implements CopyPortalBlock.OnClient {
        @Override
        public void inside(Entity entity, BlockPos pos) {
            LocalPlayer me = Minecraft.getInstance().player;
            if (entity != me || me == null) return;
            me.handleInsidePortal(pos);
            swirl = colourAt(me.level(), pos);
            inside = true;
        }

        /** The nether portal's speck in the portal's colour, as many and as far as the game's settings allow. */
        @Override
        public void speck(Level level, BlockPos pos, double x, double y, double z, double dx, double dy, double dz) {
            Minecraft mc = Minecraft.getInstance();
            ParticleStatus amount = mc.options.particles().get();
            if (amount == ParticleStatus.MINIMAL || amount == ParticleStatus.DECREASED && level.random.nextInt(3) == 0) return;
            if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(x, y, z) > 1024) return;
            Particle speck = mc.particleEngine.createParticle(ParticleTypes.PORTAL, x, y, z, dx, dy, dz);
            if (speck == null) return;
            int colour = colourAt(level, pos);
            float shade = 0.4F + level.random.nextFloat() * 0.6F; // vanilla's own spread of lighter and darker ones
            speck.setColor(shade * red(colour), shade * green(colour), shade * blue(colour));
        }
    }

    /** Forgets the colour once the swirl has faded, or as soon as the player stands in a nether portal instead. */
    private static void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || swirl == NONE) return;
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null) return; // between two worlds
        boolean faded = me.spinningEffectIntensity <= 0 && me.oSpinningEffectIntensity <= 0;
        if (!inside && (faded || me.level().getBlockStates(me.getBoundingBox()).anyMatch(s -> s.is(Blocks.NETHER_PORTAL)))) swirl = NONE;
        inside = false;
    }

    /** The layer over the view, in the portal's colour: vanilla's own drawing (Gui.renderPortalOverlay) with another picture and colour. */
    private static void onOverlay(RenderGuiOverlayEvent.Pre e) {
        if (swirl == NONE || !e.getOverlay().id().equals(VanillaGuiOverlay.PORTAL.id())) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        if (me == null || me.hasEffect(MobEffects.CONFUSION)) return; // vanilla draws nothing then
        e.setCanceled(true);
        float strength = Mth.lerp(e.getPartialTick(), me.oSpinningEffectIntensity, me.spinningEffectIntensity);
        if (strength <= 0) return;
        if (strength < 1) {
            strength *= strength;
            strength *= strength;
            strength = strength * 0.8F + 0.2F;
        }
        GuiGraphics g = e.getGuiGraphics();
        TextureAtlasSprite picture = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(CopyPortalBlock.BLOCK.get().defaultBlockState());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        g.setColor(red(swirl), green(swirl), blue(swirl), strength);
        g.blit(0, 0, -90, g.guiWidth(), g.guiHeight(), picture);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        g.setColor(1, 1, 1, 1);
    }
}
