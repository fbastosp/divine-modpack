package divine.scaling;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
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
 * WorldAge (D-109). Its settings: config/divine_scaling.json (ScalingConfig).
 * <p>
 * Admin commands (op level 2), under divine_stage's /divine: strength (what is in force and what it cost), strength mob
 * KIND [DIMENSION] (what one that spawns now gets, and from which line), strength of TARGETS (what these mobs carry).
 * They answer only whoever runs them (D-031).
 */
@Mod(DivineScaling.MOD_ID)
public final class DivineScaling {
    public static final String MOD_ID = "divine_scaling";
    public static final Logger LOG = LogUtils.getLogger();

    public DivineScaling() {
        MinecraftForge.EVENT_BUS.register(this);
        Stages.onChange(change -> {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (!change.stages()) LOG.info("divine_scaling: {}", ScalingConfig.load()); // /divine reload reads this mod's settings again too
            WorldAge.follow(Stages.order());
            if (server != null) Mobs.follow(server, change.why());
        });
        Stages.onDatapackReload(server -> {
            Mobs.tagsChanged();
            Mobs.follow(server, "datapack reload");
        });
    }

    /** This mod's settings, before the world's stages are read (they make the first follow()). */
    @SubscribeEvent
    public void onServerAboutToStart(ServerAboutToStartEvent e) { LOG.info("divine_scaling: {}", ScalingConfig.load()); }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent e) {
        Mobs.forget();
        Spawned.forget();
        WorldAge.forget();
    }

    /** Last among the listeners: what a mob's own mod and the others do to it as it joins comes before. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide()) return;
        if (e.getEntity() instanceof LivingEntity mob) Spawned.joining(mob, e.loadedFromDisk());
        else if (!e.loadedFromDisk()) Deeds.brought(e.getEntity());
    }

    /** A hit lands: last among the listeners, so what other mods make of it comes before, and before armour. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onHurt(LivingHurtEvent e) {
        if (e.getEntity().level().isClientSide()) return;
        float now = Deeds.hit(e.getEntity(), e.getSource(), e.getAmount());
        if (now != e.getAmount()) e.setAmount(now);
    }

    // ------------------------------------------------------------------ the commands
    @SubscribeEvent
    public void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("divine").requires(s -> s.hasPermission(2)) // Brigadier joins it with the others'
                .then(Commands.literal("strength").executes(c -> say(c, "strength: " + Mobs.summary() + "; " + Spawned.summary() + "; " + WorldAge.summary()))
                        .then(Commands.literal("mob").then(Commands.argument("kind", ResourceArgument.resource(e.getBuildContext(), Registries.ENTITY_TYPE))
                                .executes(c -> kind(c, c.getSource().getLevel().dimension()))
                                .then(Commands.argument("dimension", DimensionArgument.dimension()).executes(c -> kind(c, DimensionArgument.getDimension(c, "dimension").dimension())))))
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
