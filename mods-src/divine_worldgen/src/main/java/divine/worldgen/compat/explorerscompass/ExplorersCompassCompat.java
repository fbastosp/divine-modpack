package divine.worldgen.compat.explorerscompass;

import divine.worldgen.DivineWorldgen;
import divine.worldgen.HookCounts;
import divine.worldgen.Reach;
import divine.worldgen.Searches;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Explorer's Compass (a compass that finds structures): everything divine_worldgen has for it is in this folder (D-050,
 * D-083). The compass lists every structure of the game and searches with a loop of its own, so by itself it would show
 * a structure a stage still keeps out (D-031: the player never notices a lock), walk out to its limit for one that
 * can't exist, and stop at its own radius for one the progression requires. With our rules:
 * <ul>
 * <li><b>its list</b> holds the structures that can exist in the player's dimension right now (Searches.canExistHere);
 * the compass sends its list at every right-click, and when the stages change it is sent again to every player
 * holding one, so a stage's structures join the list as the stage opens;</li>
 * <li><b>a search</b> for a structure that can't exist there right now has nothing to walk: the compass answers "not
 * found" at once, as the game's own search does (D-081);</li>
 * <li><b>the reach</b> the design sets for a structure (Reach) stands in for the compass's own radius, and such a search
 * ends after the design's time (the safety stop), as "not found".</li>
 * </ul>
 * No stage logic here: the folder says what the compass asks and asks the rules. Its hooks are in mixin/ (config
 * divine/worldgen/compat/explorerscompass/mixins.json); they do nothing when it isn't installed. (Its search moved off
 * the server thread is a fix of the mod's own, in divine_patches: D-050.) Checked against Explorer's Compass 1.4.0
 * (1.20.1-1.4.0-forge). Threads: the list and the search's start on the server thread; the reach from the search's
 * thread (the server thread, or divine_patches' search thread): finished tables only (C-04).
 */
@Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ExplorersCompassCompat {
    static final String MOD = "explorerscompass";

    /** Its list: asked for, and how many structures were left out of it. */
    public static final HookCounts.Hook LIST = HookCounts.hook("explorerscompass|list", "asked", "leftOut");
    /** Its searches: begun, and how many structures were left out of them as they can't exist. */
    public static final HookCounts.Hook SEARCH = HookCounts.hook("explorerscompass|search", "begun", "leftOut");
    /** Its searches whose reach the design sets, and those that ran out of time. */
    public static final HookCounts.Hook REACH = HookCounts.hook("explorerscompass|reach", "set", "timeUp");

    private ExplorersCompassCompat() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        if (!ModList.get().isLoaded(MOD)) return;
        // the stages changed: every player's compass gets its list again (after the rules took the change in: DivineWorldgen listens first)
        divine.stage.Stages.onChange(change -> { if (change.stages()) sendListToAll(); });
    }

    // ------------------------------------------------------------------ the list

    /** The compass's list for a player in this dimension: of the ids it gathered, those that can exist here right now. */
    public static List<ResourceLocation> listed(ServerLevel level, List<ResourceLocation> gathered) {
        Registry<Structure> structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<ResourceLocation> kept = new ArrayList<>(gathered.size());
        for (ResourceLocation id : gathered) {
            Optional<Holder.Reference<Structure>> holder = id == null ? Optional.empty() : structures.getHolder(ResourceKey.create(Registries.STRUCTURE, id));
            if (holder.isEmpty() || Searches.canExistHere(level, holder.get())) kept.add(id);
        }
        LIST.count(level.dimension(), 0);
        LIST.add(level.dimension(), 1, gathered.size() - kept.size());
        return kept;
    }

    /**
     * The stages changed: the compass's own right-click on the server (it gathers its list and sends it to the player)
     * is run for every player holding a compass, so a compass screen that is open shows what the stage brought in (a
     * screen is only open in the hands of someone holding one; anyone else gets the list at their next right-click,
     * as always). A sneaking player is left out: for them that right-click means "stop my search".
     */
    private static void sendListToAll() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ResourceLocation id = new ResourceLocation(MOD, MOD);
        if (server == null || !ForgeRegistries.ITEMS.containsKey(id)) return;
        Item compass = ForgeRegistries.ITEMS.getValue(id);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isCrouching() || !player.isHolding(compass)) continue;
            try {
                compass.use(player.serverLevel(), player, InteractionHand.MAIN_HAND);
            } catch (RuntimeException | LinkageError ex) {
                DivineWorldgen.LOG.warn("divine_worldgen: Explorer's Compass's list could not be sent to {} after a stage change; their next right-click with it brings it (written for 1.4.0)",
                        player.getGameProfile().getName(), ex);
                return;
            }
        }
    }

    // ------------------------------------------------------------------ a search

    /** The structures a search is about to walk for: without those that can't exist in this dimension right now. */
    public static List<Structure> searchable(ServerLevel level, List<Structure> asked) {
        Registry<Structure> structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<Structure> kept = new ArrayList<>(asked.size());
        for (Structure structure : asked) {
            if (structure == null) continue;
            Optional<Holder.Reference<Structure>> holder = structures.getResourceKey(structure).flatMap(structures::getHolder);
            if (holder.isEmpty() || !Searches.leaveOut(level.dimension(), holder.get())) kept.add(structure);
        }
        SEARCH.count(level.dimension(), 0);
        SEARCH.add(level.dimension(), 1, asked.size() - kept.size());
        return kept.size() == asked.size() ? asked : kept;
    }

    /**
     * The reach of a search for these structures, in blocks: the farthest the design sets among them (Reach.UNLIMITED:
     * no limit), or -1 when it sets none (the compass's own limits stand). In [1]: 1 when some of them have no reach set
     * (they count for the compass's own radius), else 0. Asked on the thread the search runs on: on the server thread
     * (the compass by itself, its search not moved off it) the compass's own limits stand, as for every finder (Reach).
     */
    public static int[] reach(ServerLevel level, List<Structure> searched) {
        if (!Reach.any() || level.getServer().isSameThread()) return new int[]{-1, 0};
        Registry<Structure> structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        int farthest = -1, own = 0;
        for (Structure structure : searched) {
            Optional<Holder.Reference<Structure>> holder = structure == null ? Optional.empty() : structures.getResourceKey(structure).flatMap(structures::getHolder);
            int reach = holder.isEmpty() ? Reach.OWN : Reach.ofStructure(holder.get());
            if (reach == Reach.OWN) own = 1;
            else farthest = Math.max(farthest, reach);
        }
        if (farthest > 0) REACH.count(level.dimension(), 0);
        return new int[]{farthest, own};
    }

    /** A search whose reach is set ran out of time: said, and it ends as "not found". */
    public static void timeUp(ServerLevel level, List<Structure> searched, long startedNanos) {
        REACH.count(level.dimension(), 1);
        Registry<Structure> structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<String> names = new ArrayList<>();
        for (Structure structure : searched) if (names.size() < 3 && structure != null) names.add(String.valueOf(structures.getKey(structure)));
        DivineWorldgen.LOG.info(String.format(Locale.ROOT, "divine_worldgen: Explorer's Compass's search for %s in %s ended after %.0f s without finding it (the safety stop of a search whose reach the design sets): \"not found\"",
                names, level.dimension().location(), (System.nanoTime() - startedNanos) / 1e9));
    }
}
