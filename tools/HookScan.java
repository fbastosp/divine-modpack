// HookScan: which mods hook the same game methods as our mods (the overlap scan of the code audit, C-17 and C-19;
// docs/guides/mod-intake.md, "Judging a mod's code").
//
//   java -cp <asm.jar>;<asm-tree.jar> tools/HookScan.java <out.md> [--targets <file>] --ours <jar>... --mods <jar or folder>...
//
// --targets <file>: also writes the classes our hooks go into that belong to another mod, each with the scanned jar
// that holds it and the side the hooks are for ("class TAB jar TAB client|both", "-" when no scanned jar holds it):
// what tools\hooked-boot.ps1 boots.
//
// Reads every mixin class in the jars (a class carrying Mixin's @Mixin annotation): the classes it targets, its
// priority, and for each handler the kind of hook (@Inject, @Redirect, @Overwrite, MixinExtras' @WrapOperation ...),
// the methods it names, where in them (@At) and whether it can cancel. A method named in a hook is looked up in the
// jar's refmap, so a hook written with a readable name and one written with the game's runtime name (m_123_) are the
// same method here; where a jar has no refmap entry the name counts as written.
// Ours: the jars after --ours. The report lists every game method our mods hook, then, for each one that a jar after
// --mods hooks too, both sides' hooks and what the pair means. Exit 0: no overlap of a kind that clashes; 1: some
// (two hooks that each must own the same call, or a mod replacing a whole method we hook inside); 2: bad arguments.
// Pure ASCII (Java 17 reads this file as Windows-1252).

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class HookScan {
    static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    /** annotation descriptor -> the kind's short name */
    static final Map<String, String> KINDS = new LinkedHashMap<>();
    static {
        String m = "Lorg/spongepowered/asm/mixin/", x = "Lcom/llamalad7/mixinextras/injector/";
        KINDS.put(m + "injection/Inject;", "@Inject");
        KINDS.put(m + "injection/Redirect;", "@Redirect");
        KINDS.put(m + "injection/ModifyArg;", "@ModifyArg");
        KINDS.put(m + "injection/ModifyArgs;", "@ModifyArgs");
        KINDS.put(m + "injection/ModifyVariable;", "@ModifyVariable");
        KINDS.put(m + "injection/ModifyConstant;", "@ModifyConstant");
        KINDS.put(m + "Overwrite;", "@Overwrite");
        KINDS.put(x + "ModifyExpressionValue;", "@ModifyExpressionValue");
        KINDS.put(x + "ModifyReturnValue;", "@ModifyReturnValue");
        KINDS.put(x + "ModifyReceiver;", "@ModifyReceiver");
        KINDS.put(x + "WrapWithCondition;", "@WrapWithCondition");
        KINDS.put(x + "v2/WrapWithCondition;", "@WrapWithCondition");
        KINDS.put(x + "wrapoperation/WrapOperation;", "@WrapOperation");
        KINDS.put(x + "wrapmethod/WrapMethod;", "@WrapMethod");
    }
    /** hooks that own what they hook: two of them on the same spot can't both apply */
    static final Set<String> OWNING = Set.of("@Redirect", "@ModifyConstant");

    /** One hook of one mixin class on one method of one target class. */
    record Hook(String jar, String mixin, int priority, String kind, String target, String written, String name, String desc,
                String at, boolean cancellable, int require) {
        String method() { return target.replace('/', '.') + "." + name; }
        String shortTarget() { return target.substring(target.lastIndexOf('/') + 1).replace('$', '.'); }
        String where() { return at.isEmpty() ? "" : " at " + at; }
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 3) { System.err.println("usage: HookScan <out.md> [--targets <file>] --ours <jar>... --mods <jar or folder>..."); System.exit(2); }
        Path out = Paths.get(args[0]);
        Path targetsOut = null;
        List<Path> ours = new ArrayList<>(), mods = new ArrayList<>();
        List<Path> into = null;
        for (int i = 1; i < args.length; i++) {
            if (args[i].equals("--targets") && i + 1 < args.length) targetsOut = Paths.get(args[++i]);
            else if (args[i].equals("--ours")) into = ours;
            else if (args[i].equals("--mods")) into = mods;
            else if (into == null) { System.err.println("expected --ours or --mods before " + args[i]); System.exit(2); }
            else add(into, Paths.get(args[i]));
        }
        Set<String> ourNames = new TreeSet<>();
        for (Path p : ours) ourNames.add(p.getFileName().toString());
        mods.removeIf(p -> ourNames.contains(p.getFileName().toString()));
        List<Hook> ourHooks = new ArrayList<>(), theirHooks = new ArrayList<>();
        List<String> unread = new ArrayList<>();
        for (Path p : ours) scan(p, ourHooks, unread);
        int jarsWithHooks = 0;
        for (Path p : mods) {
            int before = theirHooks.size();
            scan(p, theirHooks, unread);
            if (theirHooks.size() > before) jarsWithHooks++;
        }

        if (targetsOut != null) writeTargets(targetsOut, ourHooks, mods, ours);

        // our hooks by game method; a method is the same when its class and one of its names (written or looked up) agree
        Map<String, List<Hook>> oursByMethod = new TreeMap<>();
        for (Hook h : ourHooks) oursByMethod.computeIfAbsent(h.method(), k -> new ArrayList<>()).add(h);
        Map<String, List<Hook>> overlaps = new TreeMap<>();
        for (Hook t : theirHooks)
            for (Hook o : ourHooks)
                if (sameMethod(o, t)) {
                    List<Hook> l = overlaps.computeIfAbsent(o.method(), k -> new ArrayList<>());
                    if (!l.contains(t)) l.add(t);
                    break;
                }

        StringBuilder sb = new StringBuilder();
        sb.append("# Hooks on the same game methods as ours\n\n");
        sb.append("Generated by `tools\\hook-scan.ps1` (`tools/HookScan.java`). Our jars: ").append(names(ours)).append(". Scanned: ")
                .append(mods.size()).append(" jar(s), ").append(jarsWithHooks).append(" of them with hooks of their own (").append(theirHooks.size())
                .append(" hooks read). Our mods hook ").append(oursByMethod.size()).append(" methods with ").append(ourHooks.size()).append(" hooks.\n\n");
        sb.append("How to read it (`docs/guides/code-principles.md`, C-17 to C-19): two hooks that each own the same call (`@Redirect`, `@ModifyConstant`) can't both apply, and a mod that replaces a whole method (`@Overwrite`) removes what we hook inside it: with must-apply hooks the game then stops at start-up, which the boot test catches. A hook that can leave a method early (`cancellable`) skips what comes later in it for those calls; our paired notes are wrapped around the whole method for that reason (C-06). Everything else chains.\n\n");

        int clashes = 0;
        sb.append("## Overlaps\n\n");
        if (overlaps.isEmpty()) sb.append("None: no scanned jar hooks a method our mods hook.\n\n");
        for (Map.Entry<String, List<Hook>> e : overlaps.entrySet()) {
            List<Hook> mine = oursByMethod.get(e.getKey());
            sb.append("### `").append(readable(e.getKey(), mine)).append("`\n\n");
            sb.append("| whose | mixin (priority) | hook | what it means |\n|---|---|---|---|\n");
            for (Hook o : mine)
                sb.append("| ours: ").append(o.jar()).append(" | `").append(simple(o.mixin())).append("` (").append(o.priority()).append(") | ")
                        .append(o.kind()).append(o.where()).append(o.cancellable() ? ", cancellable" : "").append(" | |\n");
            for (Hook t : e.getValue()) {
                String means = verdict(t, mine);
                if (means.startsWith("**")) clashes++;
                sb.append("| ").append(t.jar()).append(" | `").append(simple(t.mixin())).append("` (").append(t.priority()).append(") | ")
                        .append(t.kind()).append(t.where()).append(t.cancellable() ? ", cancellable" : "").append(" | ").append(means).append(" |\n");
            }
            sb.append('\n');
        }

        sb.append("## The game methods our mods hook\n\n| method | hooks |\n|---|---|\n");
        for (Map.Entry<String, List<Hook>> e : oursByMethod.entrySet()) {
            Set<String> kinds = new LinkedHashSet<>();
            for (Hook h : e.getValue()) kinds.add(h.jar().replaceAll("-[0-9.]+\\.jar$", "") + " " + h.kind() + h.where());
            sb.append("| `").append(readable(e.getKey(), e.getValue())).append("` | ").append(String.join("; ", kinds)).append(" |\n");
        }
        if (!unread.isEmpty()) {
            sb.append("\n## Not read\n\n");
            for (String u : unread) sb.append("- ").append(u).append('\n');
        }
        sb.append("\nResult: ").append(overlaps.size()).append(" method(s) hooked by others too, ").append(clashes).append(" hook(s) of a kind that clashes.\n");
        if (out.getParent() != null) Files.createDirectories(out.getParent());
        Files.writeString(out, sb.toString(), StandardCharsets.UTF_8);
        System.out.println(overlaps.size() + " method(s) of ours hooked by others too (" + clashes + " hook(s) of a kind that clashes); "
                + mods.size() + " jar(s) scanned, " + unread.size() + " thing(s) not read -> " + out);
        System.exit(clashes > 0 ? 1 : 0);
    }

    /**
     * The classes our hooks go into that are not the game's or Forge's own (another mod's code), one per line with the
     * scanned jar that holds the class, or "-" when none does, and the side its hooks are for: "class TAB jar TAB
     * side", side being "client" when every hook of ours into the class is listed under "client" in our mixin settings
     * (a dedicated server never applies those), else "both". For tools\hooked-boot.ps1.
     */
    static void writeTargets(Path file, List<Hook> ourHooks, List<Path> mods, List<Path> ours) throws IOException {
        Set<String> clientMixins = new TreeSet<>();
        Pattern pkg = Pattern.compile("\"package\"\\s*:\\s*\"([^\"]+)\""), client = Pattern.compile("\"client\"\\s*:\\s*\\[([^\\]]*)\\]"), name = Pattern.compile("\"([^\"]+)\"");
        for (Path p : ours) {
            try (ZipFile zip = new ZipFile(p.toFile())) {
                for (ZipEntry e : Collections.list(zip.entries())) {
                    if (!e.getName().endsWith(".json") || e.getName().startsWith("META-INF/") || e.getName().toLowerCase().contains("refmap")) continue;
                    String json = new String(read(zip, e), StandardCharsets.UTF_8);
                    Matcher inPackage = pkg.matcher(json), listed = client.matcher(json);
                    if (!inPackage.find() || !listed.find()) continue;
                    Matcher each = name.matcher(listed.group(1));
                    while (each.find()) clientMixins.add((inPackage.group(1) + "." + each.group(1)).replace('.', '/'));
                }
            }
        }
        Map<String, String> holder = new TreeMap<>();
        Set<String> notClientOnly = new TreeSet<>();
        for (Hook h : ourHooks) {
            String t = h.target();
            if (t.startsWith("net/minecraft/") || t.startsWith("net/minecraftforge/") || t.startsWith("com/mojang/")) continue;
            holder.put(t, "-");
            if (!clientMixins.contains(h.mixin())) notClientOnly.add(t);
        }
        for (Path p : mods) {
            try (ZipFile zip = new ZipFile(p.toFile())) {
                for (Map.Entry<String, String> e : holder.entrySet())
                    if (e.getValue().equals("-") && zip.getEntry(e.getKey() + ".class") != null) e.setValue(p.getFileName().toString());
            } catch (IOException | RuntimeException ex) { /* an unreadable jar is already listed under "Not read" */ }
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : holder.entrySet())
            sb.append(e.getKey().replace('/', '.')).append('\t').append(e.getValue()).append('\t').append(notClientOnly.contains(e.getKey()) ? "both" : "client").append('\n');
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
    }

    static void add(List<Path> into, Path p) throws IOException {
        if (Files.isDirectory(p)) {
            try (Stream<Path> s = Files.list(p)) {
                s.filter(f -> f.getFileName().toString().endsWith(".jar")).sorted().forEach(into::add);
            }
        } else if (Files.isRegularFile(p)) into.add(p);
        else { System.err.println("no such jar or folder: " + p); System.exit(2); }
    }

    static String names(List<Path> jars) {
        List<String> l = new ArrayList<>();
        for (Path p : jars) l.add("`" + p.getFileName() + "`");
        return String.join(", ", l);
    }

    static String simple(String internal) { return internal.substring(internal.lastIndexOf('/') + 1); }

    /** A method as our own hook names it, with the game's runtime name beside it when the two differ. */
    static String readable(String method, List<Hook> mine) {
        Hook h = mine.get(0);
        if (h.written().equals(h.name()) || h.written().isEmpty()) return method;
        return h.target().replace('/', '.') + "." + h.written() + " (" + h.name() + ")";
    }

    static boolean sameMethod(Hook a, Hook b) {
        if (!a.target().equals(b.target())) return false;
        boolean name = a.name().equals(b.name()) || a.name().equals(b.written()) || a.written().equals(b.name()) || a.written().equals(b.written());
        if (!name) return false;
        return a.desc().isEmpty() || b.desc().isEmpty() || a.desc().equals(b.desc()) || !a.name().equals(b.name());
    }

    /** What another mod's hook means for ours on the same method. A line starting with ** is of a kind that clashes. */
    static String verdict(Hook theirs, List<Hook> mine) {
        if (theirs.kind().equals("@Overwrite")) {
            // a hook at the method's start or end, or around all of it, lands on the replaced method all the same
            for (Hook o : mine)
                if (!o.kind().equals("@WrapMethod") && !o.at().matches("(HEAD|RETURN|TAIL)(, (HEAD|RETURN|TAIL))*"))
                    return "**replaces the whole method:** what our " + o.kind() + o.where() + " hooks inside it may be gone";
            return "replaces the whole method; our hooks at its start or end still land on it";
        }
        if (OWNING.contains(theirs.kind()))
            for (Hook o : mine)
                if (OWNING.contains(o.kind()) && !o.at().isEmpty() && o.at().equals(theirs.at())) return "**owns the same call as our " + o.kind() + ":** only one of the two can apply";
        if (theirs.cancellable()) return "can leave the method early: what runs later in it is skipped for those calls";
        if (OWNING.contains(theirs.kind())) return "owns another call in the method: no clash";
        return "chains: no clash expected";
    }

    // ------------------------------------------------------------------ reading a jar
    static void scan(Path jar, List<Hook> hooks, List<String> unread) {
        String jarName = jar.getFileName().toString();
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            // every refmap in the jar, merged: mixin class -> what it wrote -> what it means at runtime
            Map<String, Map<String, String>> refmap = new LinkedHashMap<>();
            List<ZipEntry> classes = new ArrayList<>();
            for (ZipEntry e : Collections.list(zip.entries())) {
                String n = e.getName();
                if (n.endsWith(".class")) classes.add(e);
                else if (n.endsWith(".json") && n.toLowerCase().contains("refmap")) readRefmap(new String(read(zip, e), StandardCharsets.UTF_8), refmap);
                else if (n.startsWith("META-INF/jarjar/") && n.endsWith(".jar")) { /* a library inside the jar: it is scanned when it is a jar of its own */ }
            }
            for (ZipEntry e : classes) {
                byte[] bytes = read(zip, e);
                if (indexOf(bytes, "org/spongepowered/asm/mixin/Mixin".getBytes(StandardCharsets.ISO_8859_1)) < 0) continue; // not a mixin: not parsed
                ClassNode c = new ClassNode();
                try { new ClassReader(bytes).accept(c, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES); }
                catch (RuntimeException ex) { unread.add(jarName + ": " + e.getName() + " (" + ex + ")"); continue; }
                AnnotationNode mixin = find(c.invisibleAnnotations, MIXIN);
                if (mixin == null) mixin = find(c.visibleAnnotations, MIXIN);
                if (mixin == null) continue;
                List<String> targets = new ArrayList<>();
                Object value = value(mixin, "value");
                if (value instanceof List<?> l) for (Object t : l) if (t instanceof Type type) targets.add(type.getInternalName());
                Object named = value(mixin, "targets");
                if (named instanceof List<?> l) for (Object t : l) targets.add(String.valueOf(t).replace('.', '/'));
                int priority = value(mixin, "priority") instanceof Integer i ? i : 1000;
                Map<String, String> refs = refmap.getOrDefault(c.name, Map.of());
                for (MethodNode m : c.methods) {
                    List<AnnotationNode> anns = new ArrayList<>();
                    if (m.visibleAnnotations != null) anns.addAll(m.visibleAnnotations);
                    if (m.invisibleAnnotations != null) anns.addAll(m.invisibleAnnotations);
                    for (AnnotationNode a : anns) {
                        String kind = KINDS.get(a.desc);
                        if (kind == null) continue;
                        List<String> methods = new ArrayList<>();
                        if (kind.equals("@Overwrite")) methods.add(m.name + m.desc);
                        else if (value(a, "method") instanceof List<?> l) for (Object s : l) methods.add(String.valueOf(s));
                        boolean cancellable = Boolean.TRUE.equals(value(a, "cancellable"));
                        int require = value(a, "require") instanceof Integer i ? i : -1;
                        String at = at(value(a, "at"), refs);
                        for (String written : methods) {
                            String resolved = refs.getOrDefault(written, written);
                            String[] w = split(written), r = split(resolved);
                            for (String target : targets)
                                hooks.add(new Hook(jarName, c.name, priority, kind, target, w[0], r[0], r[1], at, cancellable, require));
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException ex) {
            unread.add(jarName + " (" + ex + ")");
        }
    }

    /** "Lowner;name(desc)ret", "name(desc)ret" or "name" -> { name, desc or "" }. */
    static String[] split(String ref) {
        String s = ref.trim();
        if (s.startsWith("L") && s.indexOf(';') > 0 && (s.indexOf('(') < 0 || s.indexOf(';') < s.indexOf('('))) s = s.substring(s.indexOf(';') + 1);
        int dot = s.indexOf('.');
        if (dot >= 0 && (s.indexOf('(') < 0 || dot < s.indexOf('('))) s = s.substring(dot + 1); // "owner.name"
        int paren = s.indexOf('(');
        return paren < 0 ? new String[] { s.replace("*", ""), "" } : new String[] { s.substring(0, paren), s.substring(paren) };
    }

    /** The @At of a hook (or its several), as "HEAD", "RETURN", "INVOKE Owner.name" ... */
    static String at(Object at, Map<String, String> refs) {
        List<AnnotationNode> all = new ArrayList<>();
        if (at instanceof AnnotationNode a) all.add(a);
        else if (at instanceof List<?> l) for (Object o : l) if (o instanceof AnnotationNode a) all.add(a);
        List<String> out = new ArrayList<>();
        for (AnnotationNode a : all) {
            String v = String.valueOf(value(a, "value"));
            Object t = value(a, "target");
            if (t != null) {
                String target = refs.getOrDefault(String.valueOf(t), String.valueOf(t));
                Matcher m = Pattern.compile("^L([^;]+);([^(:]+)").matcher(target);
                v += " " + (m.find() ? simple(m.group(1)) + "." + m.group(2) : target);
            }
            if (value(a, "ordinal") instanceof Integer i && i >= 0) v += " #" + i;
            out.add(v);
        }
        return String.join(", ", out);
    }

    static AnnotationNode find(List<AnnotationNode> anns, String desc) {
        if (anns != null) for (AnnotationNode a : anns) if (desc.equals(a.desc)) return a;
        return null;
    }

    static Object value(AnnotationNode a, String key) {
        if (a.values != null) for (int i = 0; i + 1 < a.values.size(); i += 2) if (key.equals(a.values.get(i))) return a.values.get(i + 1);
        return null;
    }

    static byte[] read(ZipFile zip, ZipEntry e) throws IOException {
        try (InputStream in = zip.getInputStream(e)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            in.transferTo(out);
            return out.toByteArray();
        }
    }

    static int indexOf(byte[] hay, byte[] needle) {
        outer:
        for (int i = 0; i + needle.length <= hay.length; i++) {
            for (int j = 0; j < needle.length; j++) if (hay[i + j] != needle[j]) continue outer;
            return i;
        }
        return -1;
    }

    /**
     * A refmap's "mappings": { "mixin/Class": { "written": "meaning", ... }, ... }. Read by hand (no JSON library here):
     * the file is flat, two levels of string keys.
     */
    static void readRefmap(String json, Map<String, Map<String, String>> into) {
        int at = json.indexOf("\"mappings\"");
        if (at < 0) return;
        int open = json.indexOf('{', at);
        int depth = 0;
        String cls = null;
        Matcher str = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        int i = open;
        String key = null;
        while (i < json.length()) {
            char ch = json.charAt(i);
            if (ch == '{') { depth++; i++; }
            else if (ch == '}') { depth--; i++; if (depth == 0) return; if (depth == 1) cls = null; }
            else if (ch == '"') {
                if (!str.find(i) || str.start() != i) return;
                String s = str.group(1).replace("\\/", "/").replace("\\\"", "\"").replace("\\\\", "\\");
                i = str.end();
                if (depth == 1) cls = s;
                else if (depth == 2 && cls != null) {
                    if (key == null) key = s;
                    else { into.computeIfAbsent(cls, k -> new LinkedHashMap<>()).put(key, s); key = null; }
                }
            } else i++;
        }
    }
}
