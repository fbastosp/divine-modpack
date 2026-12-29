package divine.stage;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModFileInfo;
import net.minecraftforge.forgespi.language.IModInfo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * The names a mod's things carry. Nearly always the mod's own id: Quark's crab is "quark:crab". A datapack offered as a
 * mod is the exception: the site that wraps it gives the file an id ("ultris_mr") and everything in it keeps the datapack's
 * name ("1_splatus:..."). A design names the mod, and has to reach all of it (the owner, 2026-12-29: "either way it should
 * work"), so every rule on a whole mod asks here what else its things are called (StageConfig; divine_worldgen's Rules).
 * <p>
 * A name is a mod's own when no installed mod has it as its id, and only this mod's file brings anything under it. Tags don't
 * count: many mods add to shared ones ("c:ores"). What several mods bring under one name is for a mod that isn't installed
 * (recipes for another mod's machines), and belongs to none of them.
 */
public final class ModNames {
    /** One mod file: the mods in it, and the names under which its data folder brings something besides tags. */
    record Brings(Set<String> mods, Set<String> names) { }

    /** Worked out at the first question; the mod files don't change while the game runs. Published in one write (C-04). */
    private static volatile Map<String, Set<String>> others;

    private ModNames() { }

    /** What else this mod's things are called, besides its id: nothing for nearly every mod. Any thread. */
    public static Set<String> others(String modId) {
        Map<String, Set<String>> known = others;
        if (known == null) others = known = read();
        return known.getOrDefault(modId, Set.of());
    }

    /** The rule by itself, from what each mod file brings. */
    static Map<String, Set<String>> work(Collection<Brings> files) {
        Set<String> ids = new HashSet<>();
        Map<String, Integer> broughtBy = new HashMap<>();
        for (Brings f : files) {
            ids.addAll(f.mods());
            for (String name : f.names()) broughtBy.merge(name, 1, Integer::sum);
        }
        Map<String, Set<String>> out = new HashMap<>();
        for (Brings f : files)
            for (String name : f.names())
                if (!ids.contains(name) && broughtBy.get(name) == 1)
                    for (String mod : f.mods()) out.computeIfAbsent(mod, k -> new TreeSet<>()).add(name);
        return Map.copyOf(out);
    }

    /** Looks into the data folder of every installed mod: the names of its folders, and whether they hold more than tags. */
    private static Map<String, Set<String>> read() {
        long t0 = System.nanoTime();
        ModList list = ModList.get();
        if (list == null) return Map.of(); // no mods loaded: a unit test
        List<Brings> files = new ArrayList<>();
        for (IModFileInfo file : list.getModFiles()) {
            Set<String> mods = new TreeSet<>(), names = new TreeSet<>();
            for (IModInfo mod : file.getMods()) mods.add(mod.getModId());
            try {
                Path data = file.getFile().findResource("data");
                if (Files.isDirectory(data)) for (Path name : folders(data))
                    for (Path kind : folders(name)) if (!plain(kind).equals("tags")) { names.add(plain(name)); break; }
            } catch (IOException | RuntimeException ex) { // one file that can't be read never stops the others (C-31)
                DivineStage.LOG.warn("divine_stage: could not see what {} calls its things; a rule on it reaches only what carries its id", mods, ex);
            }
            files.add(new Brings(mods, names));
        }
        Map<String, Set<String>> out = work(files);
        DivineStage.LOG.info("divine_stage: {} mod(s) whose things carry another name than the mod's: {} ({} mod files, {} ms)",
                out.size(), new java.util.TreeMap<>(out), files.size(), (System.nanoTime() - t0) / 1_000_000);
        return out;
    }

    private static List<Path> folders(Path in) throws IOException {
        try (Stream<Path> s = Files.list(in)) { return s.filter(Files::isDirectory).toList(); }
    }

    /** A folder's own name: inside a jar it can come with a slash at the end. */
    private static String plain(Path p) { return p.getFileName().toString().replace("/", ""); }
}
