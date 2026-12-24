// ModScan.java - static content analysis of a Forge 1.20.1 mods folder.
// Reads every jar in place (nothing is extracted to disk), including nested jar-in-jar libs.
//
// Usage:  java ModScan.java <modsDir> <outDir>
// Output: <outDir>/atlas.json (full data)  and  <outDir>/atlas.md (human readable)
//
// What it extracts per jar:
//   - mods.toml / fabric.mod.json metadata (id, name, version, license, required deps)
//   - datapack content: dimensions, biomes, structures + structure_set spacing, advancements,
//     loot tables, recipes, boss entity tags, forge biome_modifier spawn rules
//   - en_us lang: entity / item / biome / enchantment / effect display names
//   - what it explains itself with (D-090): guide books in the usual folders (Patchouli, Modonomicon, Citadel, GuideME),
//     items whose name says there is something to read, how many advancements show on the player's screen.
//     A guide drawn by the mod's own code is in none of these: "nothing found" is not "nothing there"
//   - bytecode: class hierarchy -> concrete living-entity classes, and boss candidates
//     (entity classes that reference ServerBossEvent directly or through a parent class)

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

public class ModScan {

    // ------------------------------------------------------------------ data model
    static final class ModInfo {
        String file, parent; boolean disabled;
        List<Map<String, Object>> mods = new ArrayList<>();
        String manifestVersion;
        List<String> nested = new ArrayList<>();
        TreeSet<String> dimensions = new TreeSet<>(), dimensionTypes = new TreeSet<>(), biomes = new TreeSet<>(),
                structures = new TreeSet<>(), advancements = new TreeSet<>(), entityLoot = new TreeSet<>(), spawnEggs = new TreeSet<>();
        List<Map<String, Object>> structureSets = new ArrayList<>();
        List<Map<String, Object>> spawnModifiers = new ArrayList<>();
        Map<String, Object> bossTags = new TreeMap<>();
        TreeSet<String> guideBooks = new TreeSet<>();
        int lootTables, recipes, classes, structureTemplates, blockNames, shownAdvancements;
        TreeMap<String, String> entityNames = new TreeMap<>(), itemNames = new TreeMap<>(), biomeNames = new TreeMap<>(),
                enchantNames = new TreeMap<>(), effectNames = new TreeMap<>();
        List<String> classList = new ArrayList<>();
        // computed
        List<String> livingClasses = new ArrayList<>(), bossCandidates = new ArrayList<>();
    }

    static final List<ModInfo> ALL = new ArrayList<>();
    static final Map<String, String> SUPER = new HashMap<>();
    static final Set<String> ABSTRACT = new HashSet<>();
    static final Map<String, Set<String>> BOSS_REFS = new HashMap<>(); // class -> referenced classes whose name contains "Boss"

    // ------------------------------------------------------------------ main
    public static void main(String[] args) throws Exception {
        Path modsDir = Paths.get(args[0]);
        Path outDir = Paths.get(args[1]);
        Files.createDirectories(outDir);
        List<Path> jars = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(modsDir)) {
            for (Path p : ds) {
                String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                if (Files.isRegularFile(p) && (n.endsWith(".jar") || n.endsWith(".jar.disabled"))) jars.add(p);
            }
        }
        jars.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)));
        int k = 0;
        for (Path jar : jars) {
            k++;
            ModInfo mi = new ModInfo();
            mi.file = jar.getFileName().toString();
            mi.disabled = mi.file.toLowerCase(Locale.ROOT).endsWith(".disabled");
            try (ZipFile zf = new ZipFile(jar.toFile())) {
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry ze = en.nextElement();
                    if (ze.isDirectory()) continue;
                    handle(mi, ze.getName(), () -> zf.getInputStream(ze).readAllBytes());
                }
            } catch (Exception e) {
                System.err.println("FAILED " + mi.file + ": " + e);
            }
            ALL.add(mi);
            if (k % 20 == 0) System.out.println("scanned " + k + "/" + jars.size());
        }
        computeEntities();
        writeJson(outDir.resolve("atlas.json"));
        writeMarkdown(outDir.resolve("atlas.md"));
        System.out.println("done: " + ALL.size() + " jars (incl. nested)");
    }

    interface Bytes { byte[] get() throws IOException; }

    static final Pattern DATA = Pattern.compile("^data/([^/]+)/(.+)$");
    static final Pattern LANG = Pattern.compile("^assets/([^/]+)/lang/en_us\\.json$");
    static final Pattern GUIDE = Pattern.compile("^(?:data|assets)/([^/]+)/(patchouli_books|modonomicon/books|guideme_guides|ae2guide|book|books|guidebook|bestiary)/([^/]+)/");
    static final Pattern READ = Pattern.compile("(?i)\\b(guide|guidebook|journal|dictionary|bestiary|manual|lexicon|compendium|codex|almanac|encyclopa?edia|handbook|tome|diary|notebook|book)\\b");

    static void handle(ModInfo mi, String name, Bytes data) throws IOException {
        if (name.endsWith(".class")) {
            if (name.startsWith("META-INF/versions/")) return;
            mi.classes++;
            try { parseClass(data.get(), mi); } catch (Exception ignored) { }
            return;
        }
        if (name.equals("META-INF/mods.toml")) { parseToml(new String(data.get(), StandardCharsets.UTF_8), mi); return; }
        if (name.equals("fabric.mod.json")) { parseFabric(new String(data.get(), StandardCharsets.UTF_8), mi); return; }
        if (name.equals("META-INF/MANIFEST.MF")) {
            Matcher m = Pattern.compile("(?m)^Implementation-Version:\\s*(\\S+)").matcher(new String(data.get(), StandardCharsets.UTF_8));
            if (m.find()) mi.manifestVersion = m.group(1);
            return;
        }
        if ((name.startsWith("META-INF/jarjar/") || name.startsWith("META-INF/jars/")) && name.endsWith(".jar")) {
            String nn = name.substring(name.lastIndexOf('/') + 1);
            mi.nested.add(nn);
            ModInfo child = new ModInfo();
            child.file = nn; child.parent = mi.file; child.disabled = mi.disabled;
            try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(data.get()))) {
                ZipEntry ze;
                while ((ze = zin.getNextEntry()) != null) {
                    if (ze.isDirectory()) continue;
                    final byte[] b = zin.readAllBytes();
                    handle(child, ze.getName(), () -> b);
                }
            } catch (Exception e) { System.err.println("nested fail " + nn + ": " + e); }
            ALL.add(child);
            return;
        }
        Matcher lm = LANG.matcher(name);
        if (lm.matches()) { parseLang(new String(data.get(), StandardCharsets.UTF_8), mi); return; }
        Matcher gm = GUIDE.matcher(name);
        if (gm.find()) mi.guideBooks.add(gm.group(1) + ":" + gm.group(3) + " (" + gm.group(2) + ")");
        Matcher dm = DATA.matcher(name);
        if (!dm.matches()) return;
        String ns = dm.group(1), rest = dm.group(2);
        String[] parts = rest.split("/");
        String cat = parts[0];
        String noExt = rest.contains(".") ? rest.substring(0, rest.lastIndexOf('.')) : rest;
        try {
            if (cat.equals("dimension") && name.endsWith(".json")) mi.dimensions.add(ns + ":" + noExt.substring("dimension/".length()));
            else if (cat.equals("dimension_type") && name.endsWith(".json")) mi.dimensionTypes.add(ns + ":" + noExt.substring("dimension_type/".length()));
            else if (cat.equals("worldgen") && parts.length > 2 && name.endsWith(".json")) {
                String sub = parts[1];
                String id = ns + ":" + noExt.substring(("worldgen/" + sub + "/").length());
                if (sub.equals("biome")) mi.biomes.add(id);
                else if (sub.equals("structure")) mi.structures.add(id);
                else if (sub.equals("structure_set")) {
                    Map<String, Object> ss = new LinkedHashMap<>();
                    ss.put("id", id);
                    Object j = Json.parse(new String(data.get(), StandardCharsets.UTF_8));
                    if (j instanceof Map) {
                        Map<?, ?> jm = (Map<?, ?>) j;
                        Object pl = jm.get("placement");
                        if (pl instanceof Map) {
                            Map<?, ?> pm = (Map<?, ?>) pl;
                            ss.put("type", String.valueOf(pm.get("type")));
                            if (pm.get("spacing") != null) ss.put("spacing", num(pm.get("spacing")));
                            if (pm.get("separation") != null) ss.put("separation", num(pm.get("separation")));
                            if (pm.get("frequency") != null) ss.put("frequency", pm.get("frequency"));
                            if (pm.get("distance") != null) ss.put("distance", num(pm.get("distance")));
                            if (pm.get("count") != null) ss.put("count", num(pm.get("count")));
                        }
                        Object st = jm.get("structures");
                        List<String> sl = new ArrayList<>();
                        if (st instanceof List) for (Object o : (List<?>) st) {
                            if (o instanceof Map && ((Map<?, ?>) o).get("structure") != null) sl.add(String.valueOf(((Map<?, ?>) o).get("structure")));
                            else if (o instanceof String) sl.add((String) o);
                        }
                        ss.put("structures", sl);
                    }
                    mi.structureSets.add(ss);
                }
            }
            else if ((cat.equals("structures") || cat.equals("structure")) && name.endsWith(".nbt")) mi.structureTemplates++;
            else if (cat.equals("loot_tables") && name.endsWith(".json")) {
                mi.lootTables++;
                if (parts.length > 1 && parts[1].equals("entities")) mi.entityLoot.add(ns + ":" + noExt.substring("loot_tables/entities/".length()));
            }
            else if (cat.equals("recipes") && name.endsWith(".json")) mi.recipes++;
            else if (cat.equals("advancements") && name.endsWith(".json")) {
                mi.advancements.add(ns + ":" + noExt.substring("advancements/".length()));
                if (new String(data.get(), StandardCharsets.UTF_8).contains("\"display\"")) mi.shownAdvancements++; // the rest only unlock recipes
            }
            else if (cat.equals("tags") && parts.length > 2 && (parts[1].equals("entity_types") || parts[1].equals("entity_type"))
                    && noExt.toLowerCase(Locale.ROOT).contains("boss")) {
                Object j = Json.parse(new String(data.get(), StandardCharsets.UTF_8));
                List<String> vals = new ArrayList<>();
                if (j instanceof Map && ((Map<?, ?>) j).get("values") instanceof List)
                    for (Object o : (List<?>) ((Map<?, ?>) j).get("values"))
                        vals.add(o instanceof Map ? String.valueOf(((Map<?, ?>) o).get("id")) : String.valueOf(o));
                mi.bossTags.put(ns + ":" + noExt.substring(("tags/" + parts[1] + "/").length()), vals);
            }
            else if (cat.equals("forge") && parts.length > 2 && parts[1].equals("biome_modifier") && name.endsWith(".json")) {
                Object j = Json.parse(new String(data.get(), StandardCharsets.UTF_8));
                if (j instanceof Map) {
                    Map<?, ?> jm = (Map<?, ?>) j;
                    String type = String.valueOf(jm.get("type"));
                    if (type.contains("add_spawns")) {
                        Object sp = jm.get("spawners");
                        List<Object> spl = new ArrayList<>();
                        if (sp instanceof List) spl.addAll((List<?>) sp); else if (sp != null) spl.add(sp);
                        for (Object o : spl) if (o instanceof Map) {
                            Map<?, ?> om = (Map<?, ?>) o;
                            Map<String, Object> r = new LinkedHashMap<>();
                            r.put("entity", String.valueOf(om.get("type")));
                            r.put("weight", num(om.get("weight")));
                            r.put("min", num(om.get("minCount")));
                            r.put("max", num(om.get("maxCount")));
                            r.put("biomes", String.valueOf(jm.get("biomes")));
                            mi.spawnModifiers.add(r);
                        }
                    }
                }
            }
        } catch (Exception e) {
            // malformed json in a mod - ignore that file
        }
    }

    static Object num(Object o) {
        if (o instanceof Double) { double d = (Double) o; if (d == Math.rint(d)) return (long) d; return d; }
        return o;
    }

    // ------------------------------------------------------------------ metadata parsers
    static String tomlVal(String block, String key) {
        Matcher m = Pattern.compile("(?s)(?m)^\\s*" + key + "\\s*=\\s*('''(.*?)'''|\"\"\"(.*?)\"\"\"|\"([^\"]*)\"|'([^']*)')").matcher(block);
        if (!m.find()) return null;
        for (int g = 2; g <= 5; g++) if (m.group(g) != null) return m.group(g).trim();
        return null;
    }

    static void parseToml(String t, ModInfo mi) {
        String license = tomlVal(t, "license");
        String[] sections = t.split("(?m)^\\s*\\[\\[");
        Map<String, List<String>> deps = new HashMap<>();
        for (String s : sections) {
            if (s.startsWith("dependencies.")) {
                String owner = s.substring("dependencies.".length(), s.indexOf(']')).trim();
                String dep = tomlVal(s, "modId");
                Matcher mand = Pattern.compile("(?m)^\\s*mandatory\\s*=\\s*(true|false)").matcher(s);
                String typ = tomlVal(s, "type");
                boolean required = (mand.find() && mand.group(1).equals("true")) || "required".equalsIgnoreCase(typ);
                if (dep != null && required && !dep.equals("forge") && !dep.equals("minecraft") && !dep.equals("neoforge"))
                    deps.computeIfAbsent(owner, x -> new ArrayList<>()).add(dep);
            }
        }
        for (String s : sections) {
            if (!s.startsWith("mods]")) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            String id = tomlVal(s, "modId");
            m.put("modId", id);
            m.put("name", tomlVal(s, "displayName"));
            String v = tomlVal(s, "version");
            if (v != null && v.contains("${")) v = mi.manifestVersion != null ? mi.manifestVersion : v;
            m.put("version", v);
            m.put("license", license);
            m.put("authors", tomlVal(s, "authors"));
            String d = tomlVal(s, "description");
            if (d != null) { d = d.replaceAll("\\s+", " ").trim(); if (d.length() > 400) d = d.substring(0, 400) + "..."; }
            m.put("description", d);
            m.put("requires", deps.getOrDefault(id, new ArrayList<>()));
            m.put("loader", "forge");
            m.put("issueTracker", tomlVal(t, "issueTrackerURL"));
            m.put("homepage", tomlVal(s, "displayURL"));
            mi.mods.add(m);
        }
    }

    static void parseFabric(String t, ModInfo mi) {
        try {
            Object j = Json.parse(t);
            if (!(j instanceof Map)) return;
            Map<?, ?> jm = (Map<?, ?>) j;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("modId", String.valueOf(jm.get("id")));
            m.put("name", jm.get("name") == null ? null : String.valueOf(jm.get("name")));
            m.put("version", String.valueOf(jm.get("version")));
            Object lic = jm.get("license");
            m.put("license", lic == null ? null : String.valueOf(lic));
            Object au = jm.get("authors");
            m.put("authors", au == null ? null : String.valueOf(au));
            Object d = jm.get("description");
            m.put("description", d == null ? null : String.valueOf(d));
            List<String> req = new ArrayList<>();
            if (jm.get("depends") instanceof Map) for (Object key : ((Map<?, ?>) jm.get("depends")).keySet()) {
                String ks = String.valueOf(key);
                if (!ks.equals("minecraft") && !ks.equals("fabricloader") && !ks.equals("java")) req.add(ks);
            }
            m.put("requires", req);
            m.put("loader", "fabric");
            mi.mods.add(m);
        } catch (Exception ignored) { }
    }

    static void parseLang(String t, ModInfo mi) {
        Object j;
        try { j = Json.parse(t); } catch (Exception e) { return; }
        if (!(j instanceof Map)) return;
        for (Map.Entry<?, ?> e : ((Map<?, ?>) j).entrySet()) {
            String k = String.valueOf(e.getKey());
            if (!(e.getValue() instanceof String)) continue;
            String v = ((String) e.getValue()).replaceAll("\u00a7.", "").trim();
            String[] p = k.split("\\.");
            if (p.length != 3) continue;
            String id = p[1] + ":" + p[2];
            switch (p[0]) {
                case "entity": mi.entityNames.put(id, v); break;
                case "item":
                    mi.itemNames.put(id, v);
                    if (p[2].endsWith("_spawn_egg")) mi.spawnEggs.add(p[1] + ":" + p[2].substring(0, p[2].length() - "_spawn_egg".length()));
                    else if (p[2].startsWith("spawn_egg_")) mi.spawnEggs.add(p[1] + ":" + p[2].substring("spawn_egg_".length()));
                    break;
                case "block": mi.blockNames++; break;
                case "biome": mi.biomeNames.put(id, v); break;
                case "enchantment": mi.enchantNames.put(id, v); break;
                case "effect": mi.effectNames.put(id, v); break;
                default:
            }
        }
    }

    // ------------------------------------------------------------------ bytecode
    static void parseClass(byte[] b, ModInfo mi) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
        if (in.readInt() != 0xCAFEBABE) return;
        in.readUnsignedShort(); in.readUnsignedShort();
        int n = in.readUnsignedShort();
        String[] utf = new String[n];
        int[] cls = new int[n];
        List<Integer> classEntries = new ArrayList<>();
        for (int i = 1; i < n; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1: utf[i] = in.readUTF(); break;
                case 3: case 4: in.readInt(); break;
                case 5: case 6: in.readLong(); i++; break;
                case 7: cls[i] = in.readUnsignedShort(); classEntries.add(i); break;
                case 8: case 16: case 19: case 20: in.readUnsignedShort(); break;
                case 9: case 10: case 11: case 12: case 17: case 18: in.readInt(); break;
                case 15: in.readUnsignedByte(); in.readUnsignedShort(); break;
                default: return;
            }
        }
        int access = in.readUnsignedShort();
        int thisIdx = in.readUnsignedShort();
        int superIdx = in.readUnsignedShort();
        String self = utf[cls[thisIdx]];
        String sup = superIdx == 0 ? null : utf[cls[superIdx]];
        if (self == null) return;
        if (sup != null) SUPER.put(self, sup);
        if ((access & 0x0400) != 0 || (access & 0x0200) != 0) ABSTRACT.add(self);
        mi.classList.add(self);
        Set<String> bossRefs = null;
        for (int ci : classEntries) {
            String c = utf[cls[ci]];
            if (c != null && c.contains("Boss") && !c.equals(self)) { if (bossRefs == null) bossRefs = new HashSet<>(); bossRefs.add(c); }
        }
        // field / method descriptors that mention a boss-event type
        for (String u : utf) if (u != null && u.contains("BossEvent") && u.startsWith("L") && u.endsWith(";")) {
            if (bossRefs == null) bossRefs = new HashSet<>();
            bossRefs.add(u.substring(1, u.length() - 1));
        }
        if (bossRefs != null) BOSS_REFS.put(self, bossRefs);
    }

    static final Set<String> MC_LIVING_ROOTS = new HashSet<>(Arrays.asList(
            "net/minecraft/world/entity/LivingEntity", "net/minecraft/world/entity/Mob", "net/minecraft/world/entity/PathfinderMob",
            "net/minecraft/world/entity/AgeableMob", "net/minecraft/world/entity/TamableAnimal", "net/minecraft/world/entity/FlyingMob"));

    static boolean isMcLiving(String c) {
        if (MC_LIVING_ROOTS.contains(c)) return true;
        if (!c.startsWith("net/minecraft/world/entity/")) return false;
        String r = c.substring("net/minecraft/world/entity/".length());
        if (c.contains("Part") || c.contains("Crystal") || c.contains("Projectile") || c.contains("Fireball") || c.contains("Skull")) return false;
        return r.startsWith("animal/") || r.startsWith("monster/") || r.startsWith("boss/") || r.startsWith("npc/") || r.startsWith("ambient/") || r.startsWith("raid/");
    }

    static final Map<String, Boolean> LIVING_CACHE = new HashMap<>();

    static boolean isLiving(String c) {
        Boolean cached = LIVING_CACHE.get(c);
        if (cached != null) return cached;
        boolean r = false; String cur = c; int guard = 0;
        while (cur != null && guard++ < 40) {
            if (isMcLiving(cur)) { r = true; break; }
            if (cur.startsWith("net/minecraft/") || cur.startsWith("java/")) break;
            cur = SUPER.get(cur);
        }
        LIVING_CACHE.put(c, r);
        return r;
    }

    static final Set<String> BOSS_EVENT_CLASSES = new HashSet<>();

    static boolean reachesBossEvent(String c) {
        String cur = c; int guard = 0;
        while (cur != null && guard++ < 40) {
            if (cur.equals("net/minecraft/server/level/ServerBossEvent") || cur.equals("net/minecraft/world/BossEvent")) return true;
            cur = SUPER.get(cur);
        }
        return false;
    }

    static boolean directBoss(String c) {
        Set<String> refs = BOSS_REFS.get(c);
        if (refs == null) return false;
        for (String r : refs) if (BOSS_EVENT_CLASSES.contains(r)) return true;
        return false;
    }

    static void computeEntities() {
        BOSS_EVENT_CLASSES.add("net/minecraft/server/level/ServerBossEvent");
        BOSS_EVENT_CLASSES.add("net/minecraft/server/bossevents/CustomBossEvent");
        for (String c : SUPER.keySet()) if (reachesBossEvent(c)) BOSS_EVENT_CLASSES.add(c);
        for (ModInfo mi : ALL) {
            for (String c : mi.classList) {
                if (ABSTRACT.contains(c) || !isLiving(c)) continue;
                String simple = c.substring(c.lastIndexOf('/') + 1);
                mi.livingClasses.add(simple);
                boolean boss = false; String how = null; String cur = c; int guard = 0;
                while (cur != null && guard++ < 40 && !cur.startsWith("net/minecraft/")) {
                    if (directBoss(cur)) { boss = true; how = cur.equals(c) ? "direct" : "via " + cur.substring(cur.lastIndexOf('/') + 1); break; }
                    cur = SUPER.get(cur);
                }
                if (boss) mi.bossCandidates.add(simple + " (" + how + ")");
            }
            Collections.sort(mi.livingClasses);
            Collections.sort(mi.bossCandidates);
        }
    }

    // ------------------------------------------------------------------ gear classification
    static final Pattern WEAPON = Pattern.compile("(?i)\\b(sword|greatsword|longsword|claymore|katana|rapier|sabre|saber|cutlass|scimitar|dagger|knife|axe|battleaxe|waraxe|hammer|warhammer|maul|mace|club|scythe|sickle|spear|lance|glaive|halberd|trident|bow|longbow|crossbow|staff|wand|scepter|sceptre|gauntlet|gauntlets|blade|flail|whip|harpoon|javelin|shield|katar|cleaver|launcher|cannon|tome)\\b");
    static final Pattern ARMOR = Pattern.compile("(?i)\\b(helmet|helm|chestplate|cuirass|leggings|greaves|boots|hood|crown|mask|tunic|robe|chestguard|breastplate|sabatons)\\b");
    static final Pattern GEAR_EXCLUDE = Pattern.compile("(?i)(template|pattern|spawn egg|banner|pottery|music disc|blueprint|mold|mould|fragment|upgrade|head$|horse armor|_head)");

    static List<String> gear(ModInfo mi, Pattern p) {
        TreeSet<String> out = new TreeSet<>();
        for (Map.Entry<String, String> e : mi.itemNames.entrySet()) {
            String v = e.getValue();
            if (p.matcher(v).find() && !GEAR_EXCLUDE.matcher(v).find() && !GEAR_EXCLUDE.matcher(e.getKey()).find()) out.add(v);
        }
        return new ArrayList<>(out);
    }

    // ------------------------------------------------------------------ output
    static String title(ModInfo mi) {
        if (!mi.mods.isEmpty() && mi.mods.get(0).get("name") != null) return String.valueOf(mi.mods.get(0).get("name"));
        return mi.file;
    }

    static Map<String, Object> toMap(ModInfo mi) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("file", mi.file);
        if (mi.parent != null) m.put("nestedIn", mi.parent);
        m.put("disabled", mi.disabled);
        m.put("mods", mi.mods);
        m.put("nestedJars", mi.nested);
        m.put("classes", mi.classes);
        m.put("dimensions", new ArrayList<>(mi.dimensions));
        m.put("dimensionTypes", new ArrayList<>(mi.dimensionTypes));
        m.put("biomes", new ArrayList<>(mi.biomes));
        m.put("biomeNames", mi.biomeNames);
        m.put("structures", new ArrayList<>(mi.structures));
        m.put("structureSets", mi.structureSets);
        m.put("structureTemplates", mi.structureTemplates);
        m.put("advancements", new ArrayList<>(mi.advancements));
        m.put("shownAdvancements", mi.shownAdvancements);
        m.put("guideBooks", new ArrayList<>(mi.guideBooks));
        m.put("thingsToRead", gear(mi, READ));
        m.put("lootTables", mi.lootTables);
        m.put("entityLootTables", new ArrayList<>(mi.entityLoot));
        m.put("recipes", mi.recipes);
        m.put("bossTags", mi.bossTags);
        m.put("spawnModifiers", mi.spawnModifiers);
        m.put("entityNames", mi.entityNames);
        m.put("spawnEggs", new ArrayList<>(mi.spawnEggs));
        m.put("livingEntityClasses", mi.livingClasses);
        m.put("bossCandidates", mi.bossCandidates);
        m.put("itemCount", mi.itemNames.size());
        m.put("blockCount", mi.blockNames);
        m.put("weapons", gear(mi, WEAPON));
        m.put("armor", gear(mi, ARMOR));
        m.put("enchantments", mi.enchantNames);
        m.put("effects", mi.effectNames);
        return m;
    }

    static void writeJson(Path out) throws IOException {
        List<Object> list = new ArrayList<>();
        for (ModInfo mi : ALL) list.add(toMap(mi));
        StringBuilder sb = new StringBuilder();
        json(list, sb, "");
        Files.write(out, sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    static void json(Object o, StringBuilder sb, String ind) {
        if (o == null) { sb.append("null"); return; }
        if (o instanceof String) { sb.append(q((String) o)); return; }
        if (o instanceof Number || o instanceof Boolean) { sb.append(o); return; }
        if (o instanceof Map) {
            Map<?, ?> m = (Map<?, ?>) o;
            if (m.isEmpty()) { sb.append("{}"); return; }
            sb.append("{\n");
            int i = 0;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                sb.append(ind).append("  ").append(q(String.valueOf(e.getKey()))).append(": ");
                json(e.getValue(), sb, ind + "  ");
                if (++i < m.size()) sb.append(',');
                sb.append('\n');
            }
            sb.append(ind).append('}');
            return;
        }
        if (o instanceof Collection) {
            Collection<?> c = (Collection<?>) o;
            if (c.isEmpty()) { sb.append("[]"); return; }
            boolean simple = true;
            for (Object x : c) if (x instanceof Map || x instanceof Collection) { simple = false; break; }
            if (simple) {
                sb.append('[');
                int i = 0;
                for (Object x : c) { json(x, sb, ind); if (++i < c.size()) sb.append(", "); }
                sb.append(']');
                return;
            }
            sb.append("[\n");
            int i = 0;
            for (Object x : c) {
                sb.append(ind).append("  ");
                json(x, sb, ind + "  ");
                if (++i < c.size()) sb.append(',');
                sb.append('\n');
            }
            sb.append(ind).append(']');
            return;
        }
        sb.append(q(String.valueOf(o)));
    }

    static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default: if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
            }
        }
        return b.append('"').toString();
    }

    static String join(Collection<?> c, int max) {
        StringBuilder b = new StringBuilder();
        int i = 0;
        for (Object o : c) {
            if (i == max) { b.append(", ... (+").append(c.size() - max).append(")"); break; }
            if (i++ > 0) b.append(", ");
            b.append(o);
        }
        return b.toString();
    }

    static boolean isContent(ModInfo mi) {
        return !mi.entityNames.isEmpty() || !mi.structures.isEmpty() || !mi.biomes.isEmpty() || !mi.dimensions.isEmpty() || mi.itemNames.size() > 15;
    }

    static void writeMarkdown(Path out) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("# Mod Content Atlas (auto-generated by tools/ModScan.java)\n\n");
        sb.append("Counts come from jar data + en_us lang + bytecode. 'Boss candidates' = concrete living-entity classes that hold a boss bar (ServerBossEvent) directly or via a parent class - verify by hand.\n\n");
        sb.append("| Mod | File | Mobs (lang) | Living classes | Boss cand. | Dims | Biomes | Structures | Items | License |\n");
        sb.append("|---|---|---|---|---|---|---|---|---|---|\n");
        List<ModInfo> sorted = new ArrayList<>(ALL);
        sorted.sort(Comparator.comparing(m -> title(m).toLowerCase(Locale.ROOT)));
        for (ModInfo mi : sorted) {
            if (!isContent(mi)) continue;
            Object lic = mi.mods.isEmpty() ? "" : mi.mods.get(0).get("license");
            sb.append("| ").append(title(mi)).append(mi.disabled ? " **(disabled)**" : "").append(mi.parent != null ? " *(nested)*" : "")
              .append(" | ").append(mi.file).append(" | ").append(mi.entityNames.size()).append(" | ").append(mi.livingClasses.size())
              .append(" | ").append(mi.bossCandidates.size()).append(" | ").append(mi.dimensions.size()).append(" | ").append(mi.biomes.size())
              .append(" | ").append(mi.structures.size()).append(" | ").append(mi.itemNames.size()).append(" | ").append(lic == null ? "" : lic).append(" |\n");
        }
        sb.append("\n---\n\n");
        for (ModInfo mi : sorted) {
            if (!isContent(mi)) continue;
            sb.append("## ").append(title(mi)).append(mi.disabled ? " (DISABLED)" : "").append("\n\n");
            sb.append("- File: `").append(mi.file).append("`").append(mi.parent != null ? " (nested in `" + mi.parent + "`)" : "").append("\n");
            for (Map<String, Object> m : mi.mods) {
                sb.append("- Mod `").append(m.get("modId")).append("` v").append(m.get("version")).append(" | license: ").append(m.get("license"))
                  .append(" | requires: ").append(m.get("requires")).append("\n");
                if (m.get("description") != null) sb.append("  - ").append(m.get("description")).append("\n");
            }
            if (!mi.dimensions.isEmpty()) sb.append("- **Dimensions:** ").append(join(mi.dimensions, 50)).append("\n");
            if (!mi.bossCandidates.isEmpty()) sb.append("- **Boss candidates:** ").append(join(mi.bossCandidates, 60)).append("\n");
            if (!mi.bossTags.isEmpty()) sb.append("- **Boss tags:** ").append(mi.bossTags).append("\n");
            if (!mi.entityNames.isEmpty()) sb.append("- **Entities (").append(mi.entityNames.size()).append("):** ").append(join(mi.entityNames.values(), 200)).append("\n");
            if (!mi.biomes.isEmpty()) sb.append("- **Biomes (").append(mi.biomes.size()).append("):** ").append(join(mi.biomeNames.isEmpty() ? mi.biomes : mi.biomeNames.values(), 80)).append("\n");
            if (!mi.structures.isEmpty()) sb.append("- **Structures (").append(mi.structures.size()).append("):** ").append(join(mi.structures, 80)).append("\n");
            if (!mi.structureSets.isEmpty()) {
                sb.append("- **Structure sets:**\n");
                for (Map<String, Object> ss : mi.structureSets)
                    sb.append("  - `").append(ss.get("id")).append("` ").append(ss.get("type")).append(" spacing=").append(ss.get("spacing"))
                      .append(" sep=").append(ss.get("separation")).append(ss.get("frequency") != null ? " freq=" + ss.get("frequency") : "")
                      .append(" -> ").append(ss.get("structures")).append("\n");
            }
            List<String> w = gear(mi, WEAPON), a = gear(mi, ARMOR);
            if (!w.isEmpty()) sb.append("- **Weapons/tools (").append(w.size()).append("):** ").append(join(w, 80)).append("\n");
            if (!a.isEmpty()) sb.append("- **Armor (").append(a.size()).append("):** ").append(join(a, 80)).append("\n");
            List<String> read = gear(mi, READ);
            if (!mi.guideBooks.isEmpty() || !read.isEmpty() || mi.shownAdvancements > 0)
                sb.append("- **Explains itself with:** ").append(mi.guideBooks.isEmpty() ? "no guide book found" : "guide books " + join(mi.guideBooks, 10))
                  .append(read.isEmpty() ? "" : "; to read, by name: " + join(read, 12)).append("; ").append(mi.shownAdvancements).append(" advancements the player sees\n");
            if (!mi.enchantNames.isEmpty()) sb.append("- **Enchantments:** ").append(join(mi.enchantNames.values(), 60)).append("\n");
            if (!mi.effectNames.isEmpty()) sb.append("- **Effects:** ").append(join(mi.effectNames.values(), 60)).append("\n");
            if (!mi.spawnModifiers.isEmpty()) {
                sb.append("- **Datapack spawns:**\n");
                for (Map<String, Object> s : mi.spawnModifiers)
                    sb.append("  - ").append(s.get("entity")).append(" w=").append(s.get("weight")).append(" [").append(s.get("min")).append("-").append(s.get("max")).append("] in ").append(s.get("biomes")).append("\n");
            }
            sb.append("- Items: ").append(mi.itemNames.size()).append(" | Blocks: ").append(mi.blockNames).append(" | Recipes: ").append(mi.recipes)
              .append(" | Loot tables: ").append(mi.lootTables).append(" | Structure templates: ").append(mi.structureTemplates)
              .append(" | Advancements: ").append(mi.advancements.size()).append(" | Classes: ").append(mi.classes).append("\n\n");
        }
        sb.append("\n---\n\n## Non-content jars (libraries, performance, utility)\n\n");
        for (ModInfo mi : sorted) {
            if (isContent(mi)) continue;
            String id = mi.mods.isEmpty() ? "?" : String.valueOf(mi.mods.get(0).get("modId"));
            Object lic = mi.mods.isEmpty() ? "" : mi.mods.get(0).get("license");
            sb.append("- ").append(title(mi)).append(" (`").append(id).append("`) `").append(mi.file).append("`")
              .append(mi.parent != null ? " nested in `" + mi.parent + "`" : "").append(mi.disabled ? " DISABLED" : "")
              .append(" - license: ").append(lic).append("\n");
        }
        Files.write(out, sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ tiny JSON parser (tolerates comments + trailing commas)
    static final class Json {
        final String s; int i;
        Json(String s) { this.s = s; }
        static Object parse(String s) {
            if (s.startsWith("\uFEFF")) s = s.substring(1);
            Json j = new Json(s);
            return j.val();
        }
        void ws() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') i++;
                else if (c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '/') { while (i < s.length() && s.charAt(i) != '\n') i++; }
                else if (c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '*') { int e = s.indexOf("*/", i + 2); i = e < 0 ? s.length() : e + 2; }
                else break;
            }
        }
        Object val() {
            ws();
            char c = s.charAt(i);
            if (c == '{') {
                i++;
                LinkedHashMap<String, Object> m = new LinkedHashMap<>();
                ws();
                if (s.charAt(i) == '}') { i++; return m; }
                while (true) {
                    ws();
                    String k = str();
                    ws();
                    if (s.charAt(i) != ':') throw new RuntimeException("expected :");
                    i++;
                    Object v = val();
                    m.put(k, v);
                    ws();
                    char d = s.charAt(i++);
                    if (d == '}') return m;
                    if (d != ',') throw new RuntimeException("expected , or }");
                    ws();
                    if (s.charAt(i) == '}') { i++; return m; }
                }
            }
            if (c == '[') {
                i++;
                ArrayList<Object> a = new ArrayList<>();
                ws();
                if (s.charAt(i) == ']') { i++; return a; }
                while (true) {
                    a.add(val());
                    ws();
                    char d = s.charAt(i++);
                    if (d == ']') return a;
                    if (d != ',') throw new RuntimeException("expected , or ]");
                    ws();
                    if (s.charAt(i) == ']') { i++; return a; }
                }
            }
            if (c == '"') return str();
            int st = i;
            while (i < s.length() && ",}] \n\r\t".indexOf(s.charAt(i)) < 0) i++;
            String t = s.substring(st, i);
            if (t.equals("true")) return Boolean.TRUE;
            if (t.equals("false")) return Boolean.FALSE;
            if (t.equals("null")) return null;
            try { return Double.parseDouble(t); } catch (Exception e) { return t; }
        }
        String str() {
            if (s.charAt(i) != '"') throw new RuntimeException("expected string at " + i);
            i++;
            StringBuilder b = new StringBuilder();
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n': b.append('\n'); break;
                        case 't': b.append('\t'); break;
                        case 'r': b.append('\r'); break;
                        case 'b': b.append('\b'); break;
                        case 'f': b.append('\f'); break;
                        case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                        default: b.append(e);
                    }
                } else b.append(c);
            }
        }
    }
}
