package divine.stage;

import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.KilledTrigger;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * What opens a stage (step 2). A stage's trigger fires when any player earns its hidden advancement, or one of the
 * existing advancements the design names. A fired stage opens at once if the stages it requires are open; otherwise
 * the firing is remembered and it opens as soon as they are. Opening runs the stage's commands, once, silently.
 */
final class Triggers {
    private static boolean opening;

    private Triggers() { }

    /** A player earned an advancement: does it fire a stage? */
    static void earned(ServerPlayer player, ResourceLocation advancement) {
        MinecraftServer server = player.getServer();
        if (server == null) return;
        if (DivineStage.MOD_ID.equals(advancement.getNamespace()) && advancement.getPath().startsWith("stage/")) {
            fired(server, advancement.getPath().substring("stage/".length()));
            return;
        }
        for (StageConfig.Stage s : StageConfig.stages().values())
            if (s.advancements().contains(advancement)) fired(server, s.id());
    }

    /** This stage's trigger fired. Returns what happened, for the commands. */
    static String fired(MinecraftServer server, String stage) {
        Stages.load(server);
        if (Stages.isOpen(stage)) return "already open";
        StageData data = Stages.data(server);
        if (data.fired.add(stage)) data.setDirty();
        List<String> missing = missing(stage);
        if (!missing.isEmpty()) {
            DivineStage.LOG.info("divine_stage: {} fired; it opens once {} is open", stage, missing);
            return "fired; waits for " + String.join(", ", missing);
        }
        open(server, stage);
        return "opened";
    }

    /** The stages this one requires that aren't open yet. */
    static List<String> missing(String stage) {
        StageConfig.Stage s = StageConfig.get(stage);
        List<String> out = new ArrayList<>();
        if (s != null) for (String need : s.requires()) if (!Stages.isOpen(need)) out.add(need);
        return out;
    }

    private static void open(MinecraftServer server, String stage) {
        if (!Stages.set(server, stage, true)) return;
        DivineStage.LOG.info("divine_stage: stage {} opened", stage);
    }

    /**
     * Called after every change of the open stages: runs the commands of a stage that just opened (however it
     * opened), and opens the stages that had fired and were only waiting for it.
     */
    static void changed(MinecraftServer server, String stage, boolean opened) {
        if (server == null || stage == null) return;
        StageData data = Stages.data(server);
        if (!opened) { // closed by an admin: its trigger may fire again
            if (data.fired.remove(stage)) data.setDirty();
            revoke(server, stage);
            return;
        }
        if (data.fired.remove(stage)) data.setDirty(); // it is open: nothing left to wait for
        StageConfig.Stage s = StageConfig.get(stage);
        if (s != null && !s.commands().isEmpty()) {
            CommandSourceStack source = server.createCommandSourceStack().withSuppressedOutput().withPermission(4);
            for (String command : s.commands()) {
                try { server.getCommands().performPrefixedCommand(source, command); }
                catch (RuntimeException ex) { DivineStage.LOG.error("divine_stage: {}'s command failed: {}", stage, command, ex); }
            }
        }
        if (opening) return; // the loop below is already going through the waiting stages
        opening = true;
        try {
            boolean again = true;
            while (again) {
                again = false;
                for (String waiting : new TreeSet<>(data.fired)) {
                    if (Stages.isOpen(waiting) || !missing(waiting).isEmpty()) continue;
                    open(server, waiting);
                    again = true;
                }
            }
        } finally { opening = false; }
    }

    /** All stages were closed at once (reset). */
    static void resetAll(MinecraftServer server, Set<String> wereOpen) {
        StageData data = Stages.data(server);
        Set<String> all = new TreeSet<>(wereOpen);
        all.addAll(data.fired);
        if (!data.fired.isEmpty()) { data.fired.clear(); data.setDirty(); }
        for (String s : all) revoke(server, s);
    }

    /** Takes the stage's hidden advancement back from the players online, so its trigger can fire again. */
    private static void revoke(MinecraftServer server, String stage) {
        Advancement adv = server.getAdvancements().getAdvancement(StageConfig.trigger(stage));
        if (adv == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            PlayerAdvancements of = p.getAdvancements();
            AdvancementProgress progress = of.getOrStartProgress(adv);
            List<String> done = new ArrayList<>();
            progress.getCompletedCriteria().forEach(done::add);
            for (String criterion : done) of.revoke(adv, criterion);
        }
    }

    // ------------------------------------------------------------------ for testing a design without a player

    /**
     * Plays out "a player killed this mob" against each closed stage's hidden advancement as the server loaded it:
     * the game's own kill check decides whether the mob counts (ids and tags alike), and a stage whose trigger is
     * complete with that kill fires exactly as it would for a player. A stand-in player gives the check a place in
     * the world. The one link this leaves untested is a real player's advancement reaching us (Forge refuses
     * advancements for stand-in players): that needs a real client. Returns what happened.
     */
    static String simulateKill(ServerLevel level, EntityType<?> type) {
        MinecraftServer server = level.getServer();
        Stages.load(server);
        Entity victim = type.create(level);
        if (victim == null) return "that mob can't be made here";
        Set<String> openBefore = Set.copyOf(Stages.open());
        Set<String> firedBefore = Set.copyOf(Stages.data(server).fired);
        List<String> partly = new ArrayList<>();
        try {
            FakePlayer player = FakePlayerFactory.getMinecraft(level);
            LootContext context = EntityPredicate.createContext(player, victim);
            DamageSource source = level.damageSources().playerAttack(player);
            for (String stage : List.copyOf(StageConfig.stages().keySet())) {
                if (Stages.isOpen(stage)) continue;
                Advancement adv = server.getAdvancements().getAdvancement(StageConfig.trigger(stage));
                if (adv == null) continue;
                Set<String> met = new TreeSet<>();
                for (Map.Entry<String, Criterion> c : adv.getCriteria().entrySet())
                    if (c.getValue().getTrigger() instanceof KilledTrigger.TriggerInstance kill
                            && CriteriaTriggers.PLAYER_KILLED_ENTITY.getId().equals(kill.getCriterion())
                            && kill.matches(player, context, source)) met.add(c.getKey());
                if (met.isEmpty()) continue;
                boolean complete = true;
                for (String[] group : adv.getRequirements()) {
                    boolean any = false;
                    for (String name : group) if (met.contains(name)) { any = true; break; }
                    if (!any) { complete = false; break; }
                }
                if (complete) fired(server, stage);
                else partly.add(stage);
            }
        } finally {
            victim.discard();
        }
        Set<String> opened = new TreeSet<>(Stages.open());
        opened.removeAll(openBefore);
        Set<String> waiting = new TreeSet<>(Stages.data(server).fired);
        waiting.removeAll(firedBefore);
        List<String> parts = new ArrayList<>();
        if (!opened.isEmpty()) parts.add("opened " + String.join(", ", opened));
        if (!waiting.isEmpty()) parts.add("fired and waiting for what they require: " + String.join(", ", waiting));
        if (!partly.isEmpty()) parts.add("counts towards " + String.join(", ", partly) + ", which need more than this kill");
        return parts.isEmpty() ? "no stage's trigger fired" : String.join("; ", parts);
    }
}
