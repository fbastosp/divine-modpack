// The generator for the progression design (D-014, D-015): turns the design file into what the game reads.
//
// Usage:  java tools/Progression.java <design.yaml> <outDir>
//   writes <outDir>/config/divine_stage.json  the stages, what opens them and what belongs to each, read by divine_stage (D-040)
//          <outDir>/map.md                    a picture of the stages (Mermaid), never edited by hand
// Exit code 1 and nothing written when the design has an error. Run it through tools\progression.ps1.
//
// The design file (a subset of YAML, the same reader as tools/Balance.java):
//   stages:                      # or  acts: [ { id, name, stages: [...] } ]
//     - id: after_guardian       # lower-case letters, digits, underscores
//       name: "After the Guardian"            # optional, for the map
//       requires: [another_stage]             # optional: stages that must be open first
//       unlock: { kill: undergarden:forgotten_guardian }
//       on_unlock: ["say hello"]              # optional: commands run once when it opens
//       opens: [alexsmobs, "iceandfire:dragon*", "#forge:ingots/silver", minecraft:elytra]
//                                             # what doesn't exist until this stage: whole mods, ids, patterns, #tags
//   always: [alexsmobs:banana]                # at the top of the file: never locked, whatever its mod's stage
// The most specific rule wins: an id, then a pattern, then a tag, then the whole mod. What no rule names is always there.
// What can open a stage (any player doing it opens it for the whole world):
//   kill: <mob or #tag>   enter_dimension: <dimension>   enter_biome: <biome>   enter_structure: <structure>
//   obtain: <item or #tag>   advancement: <an existing advancement>
//   criteria: { <name>: { trigger: ..., conditions: ... } }     # any vanilla advancement criterion, as is
//   any: [ {..}, {..} ]   one of them is enough        all: [ {..}, {..} ]   every one is needed
// Several triggers written side by side in "unlock" mean any of them. A stage without "unlock" opens by command only.
//
// Pure ASCII on purpose: Java 17 reads single-file sources as Windows-1252.

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class Progression {
    static final List<String> errors = new ArrayList<>(), warnings = new ArrayList<>(), always = new ArrayList<>();

    static final class Stage {
        String id, name, act;
        List<String> requires = new ArrayList<>(), commands = new ArrayList<>(), advancements = new ArrayList<>(), labels = new ArrayList<>(), opens = new ArrayList<>();
        Map<String, Object> criteria = new LinkedHashMap<>();
        List<List<String>> requirements = new ArrayList<>();
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) { System.err.println("usage: java tools/Progression.java <design.yaml> <outDir>"); System.exit(2); }
        Path design = Paths.get(args[0]), out = Paths.get(args[1]);
        String text = Files.readString(design, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == 0xFEFF) text = text.substring(1); // a byte-order mark some editors add
        Object root = Yaml.parse(text);
        List<Stage> stages = new ArrayList<>();
        Map<String, String> actNames = new LinkedHashMap<>();
        if (root instanceof Map<?, ?> m) {
            if (m.get("acts") instanceof List<?> acts) for (Object a : acts) {
                if (!(a instanceof Map<?, ?> am)) { errors.add("an act must be a mapping with id and stages"); continue; }
                String act = str(am.get("id"));
                if (act == null) { errors.add("an act without an id"); continue; }
                actNames.put(act, am.get("name") == null ? act : str(am.get("name")));
                readStages(am.get("stages"), act, stages);
            }
            if (m.get("stages") != null) readStages(m.get("stages"), null, stages);
            always.addAll(strings(m.get("always"), "always"));
        }
        if (stages.isEmpty()) errors.add("the design has no stages (expected \"stages:\" or \"acts:\")");

        Map<String, Stage> byId = new LinkedHashMap<>();
        for (Stage s : stages) if (byId.put(s.id, s) != null) errors.add("stage listed twice: " + s.id);
        for (Stage s : stages) for (String need : s.requires) {
            if (!byId.containsKey(need)) errors.add(s.id + " requires a stage that doesn't exist: " + need);
            if (need.equals(s.id)) errors.add(s.id + " requires itself");
        }
        for (Stage s : stages) if (loops(s, byId, new LinkedHashSet<>())) { errors.add("the stages require each other in a circle, through " + s.id); break; }
        // what belongs to each stage: a mod, an id, a pattern with *, or a #tag. The same rule can't sit in two places
        Map<String, String> owner = new LinkedHashMap<>();
        for (String a : always) {
            if (!rule(a)) errors.add("always: not a mod, an id, a pattern or a #tag: " + a);
            else if (owner.put(a, "always") != null) errors.add("\"" + a + "\" is listed twice under always");
        }
        for (Stage s : stages) for (String o : s.opens) {
            if (!rule(o)) { errors.add(s.id + ".opens: not a mod, an id, a pattern or a #tag: " + o); continue; }
            String other = owner.put(o, s.id);
            if (other != null) errors.add("\"" + o + "\" is opened by both " + other + " and " + s.id);
        }
        for (Stage s : stages) if (s.criteria.isEmpty() && s.advancements.isEmpty()) warnings.add(s.id + " has no \"unlock\": only a command opens it");

        for (String w : warnings) System.out.println("note: " + w);
        if (!errors.isEmpty()) {
            for (String e : errors) System.err.println("error: " + e);
            System.err.println(errors.size() + " error(s) in " + design + "; nothing written");
            System.exit(1);
        }

        List<Object> list = new ArrayList<>();
        for (Stage s : stages) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("id", s.id);
            if (!s.requires.isEmpty()) o.put("requires", s.requires);
            if (!s.criteria.isEmpty()) {
                Map<String, Object> unlock = new LinkedHashMap<>();
                unlock.put("criteria", s.criteria);
                unlock.put("requirements", s.requirements);
                o.put("unlock", unlock);
            }
            if (!s.advancements.isEmpty()) o.put("advancements", s.advancements);
            if (!s.commands.isEmpty()) o.put("commands", s.commands);
            if (!s.opens.isEmpty()) o.put("content", s.opens);
            list.add(o);
        }
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("_generated", "by tools/Progression.java from " + design.getFileName() + "; do not edit");
        if (!always.isEmpty()) config.put("always", always);
        config.put("stages", list);
        Path file = out.resolve("config").resolve("divine_stage.json");
        Files.createDirectories(file.getParent());
        StringBuilder sb = new StringBuilder();
        json(config, sb, 0);
        Files.writeString(file, sb.append('\n').toString(), StandardCharsets.UTF_8);
        Files.writeString(out.resolve("map.md"), map(stages, actNames, design.getFileName().toString()), StandardCharsets.UTF_8);
        long triggers = stages.stream().filter(s -> !s.criteria.isEmpty() || !s.advancements.isEmpty()).count();
        System.out.println(stages.size() + " stage(s), " + triggers + " with a trigger -> " + file + " and " + out.resolve("map.md"));
    }

    // ------------------------------------------------------------------ reading the design
    static void readStages(Object o, String act, List<Stage> out) {
        if (!(o instanceof List<?> list)) { errors.add("\"stages\" must be a list" + (act == null ? "" : " (act " + act + ")")); return; }
        for (Object e : list) {
            if (!(e instanceof Map<?, ?> m)) { errors.add("a stage must be a mapping with an id"); continue; }
            Stage s = new Stage();
            s.id = str(m.get("id"));
            s.act = act;
            if (s.id == null || !s.id.matches("[a-z0-9_]{1,64}")) { errors.add("not a stage id (lower-case letters, digits, underscores): " + m.get("id")); continue; }
            s.name = m.get("name") == null ? s.id : str(m.get("name"));
            s.requires.addAll(strings(m.get("requires"), s.id + ".requires"));
            s.commands.addAll(strings(m.get("on_unlock"), s.id + ".on_unlock"));
            s.opens.addAll(strings(m.get("opens"), s.id + ".opens"));
            for (Object k : m.keySet()) if (!Set.of("id", "name", "requires", "unlock", "on_unlock", "opens").contains(String.valueOf(k)))
                warnings.add(s.id + ": \"" + k + "\" is not read yet by this version of the generator");
            Object unlock = m.get("unlock");
            if (unlock != null) {
                if (!(unlock instanceof Map<?, ?> u)) errors.add(s.id + ".unlock must be a mapping, like { kill: minecraft:zombie }");
                else readUnlock(s, u);
            }
            out.add(s);
        }
    }

    static void readUnlock(Stage s, Map<?, ?> u) {
        List<String> any = new ArrayList<>();
        for (Map.Entry<?, ?> e : u.entrySet()) {
            String key = String.valueOf(e.getKey());
            if (key.equals("any") || key.equals("all")) {
                if (!(e.getValue() instanceof List<?> parts)) { errors.add(s.id + ".unlock." + key + " must be a list of triggers"); continue; }
                for (Object part : parts) {
                    if (!(part instanceof Map<?, ?> pm)) { errors.add(s.id + ".unlock." + key + ": each entry must be a trigger, like { kill: minecraft:zombie }"); continue; }
                    for (Map.Entry<?, ?> t : pm.entrySet()) {
                        List<String> names = trigger(s, String.valueOf(t.getKey()), t.getValue(), key.equals("all"));
                        if (key.equals("all")) for (String n : names) s.requirements.add(List.of(n));
                        else any.addAll(names);
                    }
                }
            } else any.addAll(trigger(s, key, e.getValue(), false));
        }
        if (!any.isEmpty()) s.requirements.add(any);
    }

    /** Adds one trigger to the stage. Returns the criterion names it made (none for "advancement"). */
    static List<String> trigger(Stage s, String kind, Object value, boolean inAll) {
        List<String> names = new ArrayList<>();
        if (kind.equals("criteria")) {
            if (!(value instanceof Map<?, ?> raw)) { errors.add(s.id + ": \"criteria\" must map a name to a vanilla criterion"); return names; }
            for (Map.Entry<?, ?> e : raw.entrySet()) {
                String name = unique(s, String.valueOf(e.getKey()));
                s.criteria.put(name, e.getValue());
                s.labels.add(String.valueOf(e.getKey()));
                names.add(name);
            }
            return names;
        }
        String v = str(value);
        if (v == null || !v.matches("#?[a-z0-9_.-]+:[a-z0-9_./-]+")) { errors.add(s.id + ": \"" + kind + "\" needs an id like minecraft:zombie, got: " + value); return names; }
        boolean tag = v.startsWith("#");
        Map<String, Object> conditions = new LinkedHashMap<>();
        String trigger;
        switch (kind) {
            case "kill" -> {
                trigger = "minecraft:player_killed_entity";
                conditions.put("entity", List.of(entityCheck(map("type", v))));
            }
            case "enter_dimension" -> {
                if (tag) { errors.add(s.id + ": enter_dimension takes one dimension, not a tag"); return names; }
                trigger = "minecraft:changed_dimension";
                conditions.put("to", v);
            }
            case "enter_biome", "enter_structure" -> {
                if (tag) { errors.add(s.id + ": " + kind + " takes one id, not a tag"); return names; }
                trigger = "minecraft:location";
                conditions.put("player", List.of(entityCheck(map("location", map(kind.equals("enter_biome") ? "biome" : "structure", v)))));
            }
            case "obtain" -> {
                trigger = "minecraft:inventory_changed";
                conditions.put("items", List.of(tag ? map("tag", v.substring(1)) : map("items", List.of(v))));
            }
            case "advancement" -> {
                if (tag) { errors.add(s.id + ": advancement takes one id, not a tag"); return names; }
                if (inAll) { errors.add(s.id + ": \"advancement\" can't be part of \"all\" yet; use it alone or under \"any\""); return names; }
                s.advancements.add(v);
                s.labels.add("advancement " + v);
                return names;
            }
            default -> { errors.add(s.id + ": unknown trigger \"" + kind + "\" (kill, enter_dimension, enter_biome, enter_structure, obtain, advancement, criteria, any, all)"); return names; }
        }
        Map<String, Object> criterion = new LinkedHashMap<>();
        criterion.put("trigger", trigger);
        criterion.put("conditions", conditions);
        String name = unique(s, kind + "_" + v.replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", ""));
        s.criteria.put(name, criterion);
        s.labels.add(kind.replace('_', ' ') + " " + v);
        names.add(name);
        return names;
    }

    static Map<String, Object> entityCheck(Map<String, Object> predicate) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("condition", "minecraft:entity_properties");
        c.put("entity", "this");
        c.put("predicate", predicate);
        return c;
    }

    static Map<String, Object> map(String k, Object v) { Map<String, Object> m = new LinkedHashMap<>(); m.put(k, v); return m; }

    static String unique(Stage s, String name) {
        String n = name; int i = 2;
        while (s.criteria.containsKey(n)) n = name + "_" + i++;
        return n;
    }

    /** "alexsmobs", "alexsmobs:banana", "iceandfire:dragon*", "#forge:ingots/silver" */
    static boolean rule(String s) {
        return s != null && (s.matches("[a-z0-9_.-]+") || s.matches("#[a-z0-9_.-]+:[a-z0-9_./-]+") || s.matches("[a-z0-9_.*-]+:[a-z0-9_./*-]+"));
    }

    static boolean loops(Stage s, Map<String, Stage> byId, Set<String> path) {
        if (!path.add(s.id)) return true;
        for (String need : s.requires) { Stage n = byId.get(need); if (n != null && n != s && loops(n, byId, path)) return true; }
        path.remove(s.id);
        return false;
    }

    static String str(Object o) {
        if (o == null) return null;
        if (o instanceof Double d && d == Math.rint(d)) return String.valueOf(d.longValue());
        return String.valueOf(o);
    }

    static List<String> strings(Object o, String where) {
        List<String> out = new ArrayList<>();
        if (o == null) return out;
        if (o instanceof List<?> l) { for (Object e : l) out.add(str(e)); return out; }
        if (o instanceof Map<?, ?>) { errors.add(where + " must be a value or a list"); return out; }
        out.add(str(o));
        return out;
    }

    // ------------------------------------------------------------------ writing
    static void json(Object o, StringBuilder sb, int depth) {
        String pad = "  ".repeat(depth), in = "  ".repeat(depth + 1);
        if (o instanceof Map<?, ?> m) {
            if (m.isEmpty()) { sb.append("{}"); return; }
            sb.append("{\n");
            int i = 0;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                sb.append(in).append(quote(String.valueOf(e.getKey()))).append(": ");
                json(e.getValue(), sb, depth + 1);
                sb.append(++i < m.size() ? ",\n" : "\n");
            }
            sb.append(pad).append('}');
        } else if (o instanceof List<?> l) {
            boolean simple = l.stream().allMatch(e -> !(e instanceof Map) && !(e instanceof List));
            if (l.isEmpty()) { sb.append("[]"); return; }
            if (simple) {
                sb.append('[');
                for (int i = 0; i < l.size(); i++) { if (i > 0) sb.append(", "); json(l.get(i), sb, depth + 1); }
                sb.append(']');
                return;
            }
            sb.append("[\n");
            for (int i = 0; i < l.size(); i++) {
                sb.append(in);
                json(l.get(i), sb, depth + 1);
                sb.append(i + 1 < l.size() ? ",\n" : "\n");
            }
            sb.append(pad).append(']');
        } else if (o instanceof Double d) sb.append(d == Math.rint(d) ? String.valueOf(d.longValue()) : String.valueOf(d));
        else if (o instanceof Number || o instanceof Boolean) sb.append(o);
        else if (o == null) sb.append("null");
        else sb.append(quote(String.valueOf(o)));
    }

    static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c == '\n') sb.append("\\n");
            else if (c < 0x20 || c > 0x7e) sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        return sb.append('"').toString();
    }

    static String map(List<Stage> stages, Map<String, String> actNames, String source) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Progression map\n\nGenerated from `").append(source).append("` by `tools\\progression.ps1`. Do not edit: change the design file.\n\n");
        sb.append("An arrow means \"must be open first\". Under each stage: what opens it.\n\n```mermaid\nflowchart TD\n");
        String act = "\u0000";
        boolean open = false;
        for (Stage s : stages) {
            String a = s.act == null ? "" : s.act;
            if (!a.equals(act)) {
                if (open) sb.append("  end\n");
                open = !a.isEmpty();
                if (open) sb.append("  subgraph ").append(a).append("[\"").append(label(actNames.getOrDefault(a, a))).append("\"]\n");
                act = a;
            }
            String how = s.labels.isEmpty() ? "by command only" : String.join(s.requirements.size() > 1 ? " and " : " or ", s.labels);
            sb.append(open ? "    " : "  ").append(s.id).append("[\"").append(label(s.name)).append("<br/><i>").append(label(how)).append("</i>\"]\n");
        }
        if (open) sb.append("  end\n");
        for (Stage s : stages) for (String need : s.requires) sb.append("  ").append(need).append(" --> ").append(s.id).append('\n');
        return sb.append("```\n").toString();
    }

    static String label(String s) { return s.replace("\"", "'").replace("#", "&#35;"); }

    // ================================================================== minimal YAML reader (the subset our stage files use)
    // Block mappings and sequences by indentation, "- " items (also "- key: value" maps), flow lists [a, b] and
    // flow maps {a: b}, quoted or plain scalars, and # comments. No anchors, multi-line strings or tags.
    static final class Yaml {
        final List<String> lines = new ArrayList<>(); final List<Integer> ind = new ArrayList<>(); int p;

        static Object parse(String text) {
            Yaml y = new Yaml();
            String carry = null; int carryInd = 0;
            for (String raw : text.replace("\t", "  ").split("\r?\n")) {
                String t = stripComment(raw);
                if (t.trim().isEmpty()) continue;
                int n = 0; while (n < t.length() && t.charAt(n) == ' ') n++;
                String body = t.substring(n).replaceAll("\\s+$", "");
                // a flow list or map may span several lines: join until the brackets balance
                if (carry != null) { carry += " " + body.trim(); if (depth(carry) <= 0) { y.lines.add(carry); y.ind.add(carryInd); carry = null; } continue; }
                if (depth(body) > 0) { carry = body; carryInd = n; continue; }
                y.lines.add(body); y.ind.add(n);
            }
            if (carry != null) { y.lines.add(carry); y.ind.add(carryInd); }
            return y.lines.isEmpty() ? new LinkedHashMap<>() : y.block(y.ind.get(0));
        }

        static int depth(String s) {
            boolean sq = false, dq = false; int d = 0;
            for (char c : s.toCharArray()) {
                if (c == '\'' && !dq) sq = !sq; else if (c == '"' && !sq) dq = !dq;
                else if (!sq && !dq && (c == '[' || c == '{')) d++;
                else if (!sq && !dq && (c == ']' || c == '}')) d--;
            }
            return d;
        }

        static String stripComment(String s) {
            boolean sq = false, dq = false;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '\'' && !dq) sq = !sq; else if (c == '"' && !sq) dq = !dq;
                else if (c == '#' && !sq && !dq && (i == 0 || s.charAt(i - 1) == ' ')) return s.substring(0, i);
            }
            return s;
        }

        Object block(int indent) {
            if (lines.get(p).startsWith("- ") || lines.get(p).equals("-")) return seq(indent);
            return map(indent);
        }

        List<Object> seq(int indent) {
            List<Object> out = new ArrayList<>();
            while (p < lines.size() && ind.get(p) == indent && (lines.get(p).startsWith("- ") || lines.get(p).equals("-"))) {
                String rest = lines.get(p).equals("-") ? "" : lines.get(p).substring(2).trim();
                int itemIndent = indent + 2;
                if (rest.isEmpty()) { p++; out.add(p < lines.size() && ind.get(p) > indent ? block(ind.get(p)) : null); continue; }
                if (isKeyLine(rest)) {
                    // "- key: value" starts a mapping whose other keys sit at the item indent
                    lines.set(p, rest); ind.set(p, itemIndent);
                    out.add(map(itemIndent));
                } else { p++; out.add(scalar(rest)); }
            }
            return out;
        }

        Map<String, Object> map(int indent) {
            Map<String, Object> out = new LinkedHashMap<>();
            while (p < lines.size() && ind.get(p) == indent && !lines.get(p).startsWith("- ")) {
                String line = lines.get(p);
                int c = keyColon(line);
                if (c < 0) { p++; continue; }
                String key = unquote(line.substring(0, c).trim());
                String rest = line.substring(c + 1).trim();
                p++;
                if (rest.isEmpty()) {
                    if (p < lines.size() && (ind.get(p) > indent || (ind.get(p) == indent && lines.get(p).startsWith("- ")))) out.put(key, block(ind.get(p)));
                    else out.put(key, null);
                } else out.put(key, scalar(rest));
            }
            return out;
        }

        static boolean isKeyLine(String s) { return keyColon(s) > 0 && !s.startsWith("[") && !s.startsWith("{") && !s.startsWith("\"") && !s.startsWith("'"); }

        static int keyColon(String s) {
            boolean sq = false, dq = false; int depth = 0;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '\'' && !dq) sq = !sq; else if (c == '"' && !sq) dq = !dq;
                else if (!sq && !dq && (c == '[' || c == '{')) depth++;
                else if (!sq && !dq && (c == ']' || c == '}')) depth--;
                else if (c == ':' && !sq && !dq && depth == 0 && (i + 1 == s.length() || s.charAt(i + 1) == ' ')) return i;
            }
            return -1;
        }

        static Object scalar(String s) {
            s = s.trim();
            if (s.startsWith("[")) return flowList(s.substring(1, s.lastIndexOf(']')));
            if (s.startsWith("{")) return flowMap(s.substring(1, s.lastIndexOf('}')));
            if (s.startsWith("\"") || s.startsWith("'")) return unquote(s);
            if (s.equals("true")) return Boolean.TRUE;
            if (s.equals("false")) return Boolean.FALSE;
            if (s.equals("null") || s.equals("~")) return null;
            if (s.matches("-?\\d+(\\.\\d+)?")) return Double.parseDouble(s);
            return s;
        }

        static List<String> splitTop(String s) {
            List<String> parts = new ArrayList<>(); StringBuilder cur = new StringBuilder();
            boolean sq = false, dq = false; int depth = 0;
            for (char c : s.toCharArray()) {
                if (c == '\'' && !dq) sq = !sq; else if (c == '"' && !sq) dq = !dq;
                else if (!sq && !dq && (c == '[' || c == '{')) depth++;
                else if (!sq && !dq && (c == ']' || c == '}')) depth--;
                if (c == ',' && !sq && !dq && depth == 0) { parts.add(cur.toString()); cur.setLength(0); } else cur.append(c);
            }
            if (cur.toString().trim().length() > 0) parts.add(cur.toString());
            return parts;
        }

        static List<Object> flowList(String s) { List<Object> out = new ArrayList<>(); for (String part : splitTop(s)) if (!part.trim().isEmpty()) out.add(scalar(part)); return out; }

        static Map<String, Object> flowMap(String s) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (String part : splitTop(s)) {
                int c = keyColon(part.trim());
                if (c < 0) continue;
                String t = part.trim();
                out.put(unquote(t.substring(0, c).trim()), scalar(t.substring(c + 1)));
            }
            return out;
        }

        static String unquote(String s) {
            s = s.trim();
            if (s.length() >= 2 && ((s.startsWith("\"") && s.endsWith("\"")) || (s.startsWith("'") && s.endsWith("'")))) return s.substring(1, s.length() - 1);
            return s;
        }
    }
}
