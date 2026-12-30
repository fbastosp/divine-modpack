package divine.scaling;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import divine.stage.StageNetwork;
import divine.stage.Stages;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * Divine Scaling (D-040, D-043; step 5): how strong mobs, items and the player are, from the design file and by stage.
 * docs/systems/scaling.md. Which stages are open, and in what order they opened, is divine_stage's.
 * <p>
 * Mobs: which lines name them and what each gets is worked out in Mobs, when the world loads and when a stage opens; a mob
 * gets it as it joins the world for the first time (Spawned); what it does afterwards goes by the numbers it carries (Deeds,
 * and Turn for what no code says whose it is). How old vanilla takes the world to be, for its mobs' gear:
 * WorldAge (D-109). Items' own stats, the same in every stage: Items. The player's own power, by stage: Players. Its settings: config/divine_scaling.json (ScalingConfig).
 * <p>
 * Admin commands (op level 2), under divine_stage's /divine: strength (what is in force and what it cost), strength mob
 * KIND [DIMENSION] (what one that spawns now gets, and from which line), strength of TARGETS (what these mobs carry),
 * strength item ITEM (what the design makes of it), strength told (whether a game told by this server answers the same).
 * They answer only whoever runs them (D-031).
 */
@Mod(DivineScaling.MOD_ID)
public final class DivineScaling {
    public static final String MOD_ID = "divine_scaling";
    public static final Logger LOG = LogUtils.getLogger();

    public DivineScaling() {
        MinecraftForge.EVENT_BUS.register(this);
        FMLJavaModLoadingContext.get().getModEventBus().addListener((FMLLoadCompleteEvent e) -> MinecraftForge.EVENT_BUS.register(new Last()));
        StageNetwork.addPart(MOD_ID, new StageNetwork.Part() { // a player's game elsewhere shows and counts items as this server does (C-13)
            @Override
            public byte[] write(ServerPlayer player, boolean full) { return full ? Items.tell() : null; }

            @Override
            public void read(byte[] data, boolean ownServer) { if (!ownServer && data != null) Items.hear(data); }
        });
        // /divine reload reads this mod's settings again too; items are worked out before players' games are told of them
        Stages.beforeTelling(change -> {
            if (change.stages()) return;
            LOG.info("divine_scaling: {}", ScalingConfig.load());
            Items.work(change.why());
        });
        Stages.onChange(change -> {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            WorldAge.follow(Stages.order());
            Players.follow(server, Stages.order());
            if (server != null) Mobs.follow(server, change.why());
        });
        Stages.onDatapackReload(server -> {
            Mobs.tagsChanged();
            Items.work("datapack reload");
            Mobs.follow(server, "datapack reload");
        });
    }

    /**
     * What must come after every other mod's say. Mods are made side by side on several threads, and among listeners of the
     * lowest priority the first to come is asked first: which mod that is would be chance, another at each start. So these
     * come in once all mods are there (C-07).
     */
    public static final class Last {
        /** Last among the listeners: what a mob's own mod and the others do to it as it joins comes before. */
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onJoin(EntityJoinLevelEvent e) {
            if (e.getLevel().isClientSide()) return;
            if (e.getEntity() instanceof LivingEntity mob) Spawned.joining(mob, e.loadedFromDisk());
            else if (!e.loadedFromDisk()) Deeds.brought(e.getEntity());
        }

        /** A creature is healed: last among the listeners too. Forge asks on both sides; only the server's counts. */
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onHeal(LivingHealEvent e) {
            if (e.getEntity().level().isClientSide) return;
            float now = Deeds.healed(e.getEntity(), e.getAmount());
            if (now != e.getAmount()) e.setAmount(now);
        }

        /** A hit lands: last among the listeners, so what other mods make of it comes before, and before armour. */
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onHurt(LivingHurtEvent e) {
            if (e.getEntity().level().isClientSide()) return;
            float now = Deeds.hit(e.getEntity(), e.getSource(), e.getAmount());
            if (now != e.getAmount()) e.setAmount(now);
        }
    }

    /** This mod's settings, before the world's stages are read (they make the first follow()). */
    @SubscribeEvent
    public void onServerAboutToStart(ServerAboutToStartEvent e) {
        LOG.info("divine_scaling: {}", ScalingConfig.load());
        Items.work("the world starts");
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent e) {
        Mobs.forget();
        Spawned.forget();
        WorldAge.forget();
        Items.forget();
        Players.forget();
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) { if (e.getEntity() instanceof ServerPlayer p) Players.give(p); }

    /** A player comes back to life, or from the End: the game makes a new one. */
    @SubscribeEvent
    public void onAgain(PlayerEvent.Clone e) { if (e.getEntity() instanceof ServerPlayer p && e.getOriginal() instanceof ServerPlayer was) Players.again(p, was, e.isWasDeath()); }

    // ------------------------------------------------------------------ the commands
    @SubscribeEvent
    public void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("divine").requires(s -> s.hasPermission(2)) // Brigadier joins it with the others'
                .then(Commands.literal("strength").executes(c -> say(c, "strength: " + Mobs.summary() + "; " + Spawned.summary() + "; " + WorldAge.summary() + "; " + Items.summary() + "; " + Players.summary()))
                        .then(Commands.literal("mob").then(Commands.argument("kind", ResourceArgument.resource(e.getBuildContext(), Registries.ENTITY_TYPE))
                                .executes(c -> kind(c, c.getSource().getLevel().dimension()))
                                .then(Commands.argument("dimension", DimensionArgument.dimension()).executes(c -> kind(c, DimensionArgument.getDimension(c, "dimension").dimension())))))
                        .then(Commands.literal("item").then(Commands.argument("item", ResourceArgument.resource(e.getBuildContext(), Registries.ITEM)).executes(DivineScaling::item)))
                        .then(Commands.literal("told").executes(c -> say(c, Items.compareTold())))
                        .then(Commands.literal("of").then(Commands.argument("targets", EntityArgument.entities()).executes(DivineScaling::carried)))));
    }

    private static int kind(CommandContext<CommandSourceStack> c, ResourceKey<Level> dim) throws CommandSyntaxException {
        EntityType<?> type = ResourceArgument.getEntityType(c, "kind").value();
        Mobs.Strength s = Mobs.of(type, dim);
        String what = EntityType.getKey(type) + " in " + dim.location() + ": ";
        if (s == null) return say(c, what + "no line of the design names it; as its mod made it");
        List<String> parts = new ArrayList<>();
        s.from().forEach((stat, n) -> parts.add(stat + " " + n.change() + " (from " + n.from().from() + ": \"" + n.rule().text() + "\")"));
        return say(c, what + (parts.isEmpty() ? "nothing now" : String.join(", ", parts)));
    }

    /** What the design makes of an item, and from which line. */
    private static int item(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Item item = ResourceArgument.getResource(c, "item", Registries.ITEM).value();
        Items.Strength s = Items.of(item);
        String what = ForgeRegistries.ITEMS.getKey(item) + ": ";
        if (s == null) return say(c, what + "no line of the design names it; as its mod made it");
        List<String> parts = new ArrayList<>();
        s.from().forEach((stat, n) -> parts.add(stat + " " + n.change() + " (\"" + n.rule().text() + "\")"));
        return say(c, what + String.join(", ", parts));
    }

    /** What the targets carry from the design, and what each stat would be without it. The first ten. */
    private static int carried(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        List<String> out = new ArrayList<>();
        for (Entity e : EntityArgument.getEntities(c, "targets")) {
            if (!(e instanceof LivingEntity mob)) continue;
            if (out.size() == 10) { out.add("..."); break; }
            List<String> parts = new ArrayList<>();
            for (Attribute a : ForgeRegistries.ATTRIBUTES) {
                AttributeInstance stat = mob.getAttributes().hasAttribute(a) ? mob.getAttribute(a) : null;
                AttributeModifier ours = stat == null ? null : stat.getModifier(Change.MARK);
                if (ours == null) continue;
                List<AttributeModifier> others = new ArrayList<>(stat.getModifiers());
                others.remove(ours);
                parts.add(ForgeRegistries.ATTRIBUTES.getKey(a) + " " + Change.plain(stat.getValue()) + " (" + Change.plain(a.sanitizeValue(Spawned.withoutLimit(stat.getBaseValue(), others))) + " without the design)");
            }
            for (String deed : new java.util.TreeSet<>(Strengths.DEEDS)) if (Deeds.carried(mob, deed) != null) parts.add(deed + " " + Deeds.carried(mob, deed));
            out.add(EntityType.getKey(mob.getType()) + ", health " + Change.plain(mob.getHealth()) + " of " + Change.plain(mob.getMaxHealth()) + ": "
                    + (parts.isEmpty() ? mob.getPersistentData().contains(Spawned.MARK) ? "had its strength as it spawned: nothing changed" : "carries nothing of the design" : String.join(", ", parts)));
        }
        return say(c, out.isEmpty() ? "no living creature among the targets" : String.join(" | ", out));
    }

    private static int say(CommandContext<CommandSourceStack> c, String msg) {
        c.getSource().sendSuccess(() -> Component.literal("divine: " + msg), false);
        return 1;
    }
}
