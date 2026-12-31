package divine.worldgen;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;
import net.minecraftforge.resource.ResourcePackLoader;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * The game's data as if only some mods were installed: vanilla's own data, then the chosen mods' data packs (with the
 * mods they depend on, and the data packs built into their jars, like Tectonic's), stacked in load order the way the
 * game stacks them. An overworld copy reads its terrain, biome layout and vanilla rules through its own stack, so a mod
 * it doesn't allow can't shape it, even where that mod rewrote vanilla's own files (Terralith, Tectonic...).
 */
public final class DataStacks {
    private static final Map<Set<String>, MultiPackResourceManager> CACHE = new ConcurrentHashMap<>();

    private DataStacks() { }

    static void newRun() {
        // never closed: the mod packs in a stack are the very objects Forge uses for the real game data
        CACHE.clear();
    }

    /** The stack for these mods (namespaces that aren't loaded mods are ignored). */
    public static ResourceManager forMods(Set<String> mods) {
        Set<String> key = withDependencies(mods);
        return CACHE.computeIfAbsent(key, DataStacks::build);
    }

    /**
     * The stack of every loaded mod except these (no dependency expansion: an excluded library stays out). For the
     * main overworld when its blacklist names worldgen mods.
     */
    public static ResourceManager forAllExcept(Set<String> excluded) {
        Set<String> mods = new TreeSet<>();
        for (IModInfo mod : ModList.get().getMods()) if (!excluded.contains(mod.getModId())) mods.add(mod.getModId());
        return CACHE.computeIfAbsent(Set.copyOf(mods), DataStacks::build);
    }

    /** The packs of one mod: its own data and the data packs built into its jar. */
    public static List<PackResources> packsOf(String modId) {
        List<PackResources> out = new ArrayList<>();
        ResourcePackLoader.getPackFor(modId).ifPresent(out::add);
        ModList.get().getModContainerById(modId).ifPresent(c -> out.addAll(builtInPacks(c.getModInfo())));
        return out;
    }

    /** What the stack for these mods holds, in words, for the log. */
    static List<String> describe(Set<String> mods) {
        List<String> out = new ArrayList<>(withDependencies(mods));
        out.add(0, "vanilla");
        return out;
    }

    private static MultiPackResourceManager build(Set<String> mods) {
        List<PackResources> packs = new ArrayList<>();
        packs.add(ServerPacksSource.createVanillaPackSource());
        List<PackResources> builtIn = new ArrayList<>();
        for (IModInfo mod : ModList.get().getMods()) {  // load order
            if (!mods.contains(mod.getModId())) continue;
            ResourcePackLoader.getPackFor(mod.getModId()).ifPresent(packs::add);
            builtIn.addAll(builtInPacks(mod));
        }
        packs.addAll(builtIn); // the game places built-in packs after the mods' own data
        return new MultiPackResourceManager(PackType.SERVER_DATA, packs);
    }

    /** Data packs shipped inside a mod's jar under resourcepacks/NAME (with a data folder), e.g. Tectonic's terrain. */
    private static List<PackResources> builtInPacks(IModInfo mod) {
        List<PackResources> out = new ArrayList<>();
        Path root = mod.getOwningFile().getFile().findResource("resourcepacks");
        if (!Files.isDirectory(root)) return out;
        try (Stream<Path> dirs = Files.list(root)) {
            for (Path d : dirs.toList()) {
                if (Files.isDirectory(d.resolve("data")) && Files.exists(d.resolve("pack.mcmeta")))
                    out.add(new PathPackResources(mod.getModId() + "/" + d.getFileName(), d, true));
            }
        } catch (Exception ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: could not read the built-in packs of {}", mod.getModId(), ex);
        }
        return out;
    }

    /** The mods plus what they need (mandatory dependencies, transitively), always with Forge's own data. */
    static Set<String> withDependencies(Set<String> mods) {
        Set<String> out = new TreeSet<>();
        ArrayList<String> todo = new ArrayList<>(mods);
        todo.add("forge");
        while (!todo.isEmpty()) {
            String id = todo.remove(todo.size() - 1);
            if ("minecraft".equals(id) || out.contains(id)) continue;
            Optional<? extends net.minecraftforge.forgespi.language.IModFileInfo> file = Optional.ofNullable(ModList.get().getModFileById(id));
            if (file.isEmpty()) continue; // not a loaded mod (a namespace only)
            out.add(id);
            ModList.get().getModContainerById(id).ifPresent(c -> {
                for (IModInfo.ModVersion dep : c.getModInfo().getDependencies())
                    if (dep.isMandatory()) todo.add(dep.getModId());
            });
        }
        return out;
    }

    /** The top version of a JSON file in a stack (data/NS/PATH), or null. */
    public static JsonElement json(ResourceManager stack, ResourceLocation file) {
        Optional<Resource> r = stack.getResource(file);
        if (r.isEmpty()) return null;
        try (Reader in = r.get().openAsReader()) { return JsonParser.parseReader(in); }
        catch (Exception ex) { DivineWorldgen.LOG.warn("divine_worldgen: could not read {}", file, ex); return null; }
    }

    /** A JSON file in one pack (data/NS/PATH), or null. */
    public static JsonElement json(PackResources pack, ResourceLocation file) {
        var supplier = pack.getResource(PackType.SERVER_DATA, file);
        if (supplier == null) return null;
        try (Reader in = new java.io.InputStreamReader(supplier.get(), java.nio.charset.StandardCharsets.UTF_8)) { return JsonParser.parseReader(in); }
        catch (Exception ex) { DivineWorldgen.LOG.warn("divine_worldgen: could not read {} from {}", file, pack.packId(), ex); return null; }
    }

    /** Every version of a JSON file in a stack, lowest priority first (how tags merge). */
    public static List<JsonElement> jsonStack(ResourceManager stack, ResourceLocation file) {
        List<JsonElement> out = new ArrayList<>();
        for (Resource r : stack.getResourceStack(file)) {
            try (Reader in = r.openAsReader()) { out.add(JsonParser.parseReader(in)); }
            catch (Exception ex) { DivineWorldgen.LOG.warn("divine_worldgen: could not read {} from {}", file, r.sourcePackId(), ex); }
        }
        return out;
    }

    static Set<String> ordered(Set<String> s) { return new LinkedHashSet<>(s); }
}
