package divine.patches.fixes.minecraft;

import divine.patches.DivinePatches;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

/**
 * Minecraft's own fixes (docs/systems/patches.md): flaws of the game itself that we'd want gone even if our progression
 * didn't exist (D-081). Its hooks are in mixin/ (config divine/patches/fixes/minecraft/mixins.json). They go into the
 * game's own code, which doesn't change within 1.20.1, so unlike the hooks into other mods they must apply (C-19,
 * D-053): a hook that no longer fits stops the start, where our boot test sees it. Checked against Minecraft 1.20.1 on
 * Forge 47.4.28.
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MinecraftFixes {
    /** A structure search reads the disk, and makes an empty region file, at every spot it checks (MC-179688). */
    public static final String SEARCH_EMPTY_REGION_FILES = "minecraft_search_empty_region_files";
    /** The structure tables are plain maps; a search off the server thread reads and writes them while the server thread does (StructureTables). */
    public static final String SEARCH_TABLES_LOCK = "minecraft_search_tables_lock";
    /** A search off the server thread waits for chunks the stopping server never gives, and keeps the process alive (SearchesOffThread). */
    public static final String SEARCH_STOPS_WITH_SERVER = "minecraft_search_stops_with_server";
    /** The server thread waits while the land a search off it asks for is made (SearchLand). */
    public static final String SEARCH_LAND_WITHOUT_WAITING = "minecraft_search_land_without_waiting";
    /** A new map's picture is 16,384 biome lookups on the server thread (MapPictures). */
    public static final String MAP_PICTURE_OFF_THREAD = "minecraft_map_picture_off_thread";

    private MinecraftFixes() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        DivinePatches.add(SEARCH_EMPTY_REGION_FILES, "Minecraft 1.20.1 (bug MC-179688): a structure search (/locate, explorer and treasure maps, "
                + "dolphins, compass mods) reads the disk at every spot it checks in land it doesn't know, and makes an empty region file where "
                + "there is none, so a search through land never made takes minutes and leaves thousands of empty files. The search now skips "
                + "the disk where no region file holds any land: nothing was ever saved there, and land made in this session is already known "
                + "to the search.");
        DivinePatches.add(SEARCH_TABLES_LOCK, "Minecraft 1.20.1: a level's tables of where structures stand are plain maps the game only uses from "
                + "the server thread. A mod that runs structure searches on a thread of its own (Async Locator) reads and writes them while the "
                + "server thread records every new chunk's structures, and a table can be corrupted or a search can die. Every read and write of "
                + "them now takes one lock per level; the slow parts of a search (the disk, the prediction of a structure's spot) stay outside it, "
                + "so the server thread never waits on a search.");
        DivinePatches.add(SEARCH_STOPS_WITH_SERVER, "Minecraft 1.20.1: a structure search running on a thread of its own (Async Locator) asks the "
                + "server thread for a chunk at every spot it checks; once the server stops, nothing answers, and the search waits forever and "
                + "keeps the game from closing (single player: holds the old world in memory). Such a search now stops at its next spot when its "
                + "server stops, and the stopping server first answers the chunk requests already waiting. The stopped search gives no answer: "
                + "what waited on it stays as it was (an Async Locator map is searched again after the restart).");
        DivinePatches.add(SEARCH_LAND_WITHOUT_WAITING, "Minecraft 1.20.1: at a spot where a structure may start, a search asks for that chunk's "
                + "structure starts. When the search runs on a thread of its own (Async Locator, a compass mod's search moved off the server "
                + "thread), the game makes the server thread wait until that chunk exists, so the game still freezes, one likely spot at a "
                + "time. The server thread now only schedules the chunk (the game's own short step), and the search waits on its own thread.");
        DivinePatches.add(MAP_PICTURE_OFF_THREAD, "Minecraft 1.20.1: a new treasure or explorer map is drawn with the outline of land and water "
                + "around its target, 16,384 biome lookups on the server thread, whoever makes the map (seconds without a tick with a pack's "
                + "biome mods). The lookups are now made by the game's worker threads, and the game's own drawing code then runs on the server "
                + "thread with their answers: the same picture, a moment after the map.");
    }
}
