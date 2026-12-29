// What the mobs, bosses and items of a set of mods do beyond their stats (step 5, D-106), read from the bytecode of their
// jars: nothing is run. For each creature and item it follows the code from its class (its own methods, its goals,
// helpers and the projectiles it makes) and lists every place where that code hurts, gives an effect, heals, explodes,
// calls a creature, throws something, burns, pushes, teleports or starts a cooldown; for a hit or an effect also whether
// the code says who did it, and whether the amount is a number in the code, the damage stat or a setting.
//
// Usage (through tools\powers.ps1):
//   java -cp <asm;asm-tree;asm-analysis> tools/PowerScan.java <srg2official.tsv> <rawDir> <bosses.md or -> <tsvDir> <report.md> <jar or folder>...
//   rawDir holds entities.json and items.json, as tools\balance.ps1 dumps them (which class is behind each id).
// Exit code 0 when the report was written; 1 when a class behind an id is in none of the jars (listed).
//
// What it can't see: what a datapack's functions do, what a mod changes through its own hooks into the game, code that
// only a script reaches. An amount worked out while playing shows as "worked out". It lists what the code can do, not
// how often it does it.
//
// Pure ASCII on purpose: Java 17 reads single-file sources as Windows-1252.

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class PowerScan {
    static final String ENTITY = "net/minecraft/world/entity/Entity", LIVING = "net/minecraft/world/entity/LivingEntity", MOB = "net/minecraft/world/entity/Mob",
            PROJECTILE = "net/minecraft/world/entity/projectile/Projectile", ITEM = "net/minecraft/world/item/Item", EFFECT = "net/minecraft/world/effect/MobEffectInstance";

    // ------------------------------------------------------------------ the classes
    static final class Cls {
        String name, parent, jar;
        byte[] bytes;
        ClassNode node;
    }

    static final Map<String, String> OFFICIAL = new HashMap<>();
    static final Map<String, Cls> CLASSES = new HashMap<>();

    static String readable(String name) { return OFFICIAL.getOrDefault(name, name); }

    static Cls cls(String name) { return name == null ? null : CLASSES.get(name); }

    static ClassNode node(Cls c) {
        if (c.node == null) {
            c.node = new ClassNode();
            new ClassReader(c.bytes).accept(c.node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return c.node;
    }

    static boolean isA(String name, String base) {
        for (int i = 0; name != null && i < 40; i++) {
            if (name.equals(base)) return true;
            Cls c = cls(name);
            if (c == null) return false;
            name = c.parent;
        }
        return false;
    }

    static MethodNode method(Cls c, String name, String desc) {
        for (MethodNode m : node(c).methods) if (m.name.equals(name) && m.desc.equals(desc)) return m;
        return null;
    }

    /** The class that declares a method, from owner upwards. */
    static Cls declaring(String owner, String name, String desc) {
        for (Cls c = cls(owner); c != null; c = cls(c.parent)) if (method(c, name, desc) != null) return c;
        return null;
    }

    static void load(Path p) throws IOException {
        if (Files.isDirectory(p)) {
            List<Path> jars;
            try (Stream<Path> s = Files.list(p)) { jars = s.filter(x -> x.toString().endsWith(".jar")).sorted().toList(); }
            for (Path j : jars) load(j);
            return;
        }
        try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(Files.newInputStream(p)))) { load(z, p.getFileName().toString()); }
    }

    static void load(ZipInputStream z, String jar) throws IOException {
        for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
            String n = e.getName();
            if (n.startsWith("META-INF/") && n.endsWith(".jar")) { load(new ZipInputStream(new ByteArrayInputStream(z.readAllBytes())), jar + "!" + n.substring(n.lastIndexOf('/') + 1)); continue; }
            if (!n.endsWith(".class") || n.startsWith("META-INF/")) continue;
            byte[] b = z.readAllBytes();
            try {
                ClassReader r = new ClassReader(b);
                if (CLASSES.containsKey(r.getClassName())) continue; // the first jar given wins: Forge's own copy of a game class
                Cls c = new Cls();
                c.name = r.getClassName(); c.parent = r.getSuperName(); c.jar = jar; c.bytes = b;
                CLASSES.put(c.name, c);
            } catch (RuntimeException ex) { System.err.println("not readable, left out: " + jar + " " + n + " (" + ex + ")"); }
        }
    }

    static String shortName(String internal) { return internal.substring(internal.lastIndexOf('/') + 1); }

    // ------------------------------------------------------------------ where a value comes from
    static final Map<MethodNode, Frame<SourceValue>[]> FRAMES = new IdentityHashMap<>();
    static final Map<MethodNode, Set<String>> RETURNED = new IdentityHashMap<>(), SOURCES = new IdentityHashMap<>();

    static Frame<SourceValue>[] frames(Cls c, MethodNode m) {
        if (FRAMES.containsKey(m)) return FRAMES.get(m);
        Frame<SourceValue>[] f;
        try { f = new Analyzer<>(new SourceInterpreter()).analyze(c.name, m); }
        catch (Exception | LinkageError ex) { f = null; } // a method ASM can't follow: its facts say "?"
        FRAMES.put(m, f);
        return f;
    }

    static Set<AbstractInsnNode> fresh() { return Collections.newSetFromMap(new IdentityHashMap<>()); }

    static SourceValue fromTop(Frame<SourceValue> f, int n) {
        int i = f.getStackSize() - 1 - n;
        return i < 0 ? null : f.getStack(i);
    }

    static boolean copies(int op) { return op >= Opcodes.DUP && op <= Opcodes.DUP2_X2; }

    /** Numbers, "stat:attack_damage", "config:x", "field:x", "param", "health", "random", "this", "null"... */
    static void origin(Cls c, MethodNode m, Frame<SourceValue>[] fr, SourceValue v, Set<String> out, Set<AbstractInsnNode> seen, int depth) {
        if (v == null) { out.add("?"); return; }
        if (v.insns.isEmpty()) { out.add("param"); return; }
        for (AbstractInsnNode p : v.insns) {
            if (!seen.add(p)) continue;
            int at = m.instructions.indexOf(p), op = p.getOpcode();
            Frame<SourceValue> f = at >= 0 && at < fr.length ? fr[at] : null;
            if (op == Opcodes.ACONST_NULL) out.add("null");
            else if (op >= Opcodes.ICONST_M1 && op <= Opcodes.ICONST_5) out.add(String.valueOf(op - Opcodes.ICONST_0));
            else if (op == Opcodes.LCONST_0 || op == Opcodes.LCONST_1) out.add(String.valueOf(op - Opcodes.LCONST_0));
            else if (op >= Opcodes.FCONST_0 && op <= Opcodes.FCONST_2) out.add((op - Opcodes.FCONST_0) + ".0");
            else if (op == Opcodes.DCONST_0 || op == Opcodes.DCONST_1) out.add((op - Opcodes.DCONST_0) + ".0");
            else if (p instanceof IntInsnNode i) out.add(String.valueOf(i.operand));
            else if (p instanceof LdcInsnNode l) out.add(l.cst instanceof String s ? "\"" + (s.length() > 80 ? s.substring(0, 80) + ".." : s) + "\"" : String.valueOf(l.cst));
            else if (f == null) out.add("?");
            else if (p instanceof VarInsnNode vi) {
                if (op >= Opcodes.ILOAD && op <= Opcodes.ALOAD) {
                    SourceValue l = f.getLocal(vi.var);
                    if (l == null || l.insns.isEmpty()) out.add(vi.var == 0 && (m.access & Opcodes.ACC_STATIC) == 0 ? "this" : "param");
                    else origin(c, m, fr, l, out, seen, depth);
                } else origin(c, m, fr, fromTop(f, 0), out, seen, depth); // a store: what was stored
            } else if (p instanceof MethodInsnNode mi) called(c, m, fr, f, mi, out, seen, depth);
            else if (p instanceof FieldInsnNode fi) {
                String owner = shortName(fi.owner), n = readable(fi.name);
                if (owner.toLowerCase(Locale.ROOT).contains("config") || fi.desc.contains("ForgeConfigSpec")) out.add("config:" + n);
                else out.add((op == Opcodes.GETSTATIC ? "static:" + owner + "." : "field:") + n);
            } else if (copies(op) || op == Opcodes.CHECKCAST || (op >= Opcodes.INEG && op <= Opcodes.DNEG) || (op >= Opcodes.I2L && op <= Opcodes.I2S)) origin(c, m, fr, fromTop(f, 0), out, seen, depth);
            else if (op >= Opcodes.IADD && op <= Opcodes.DREM) { origin(c, m, fr, fromTop(f, 1), out, seen, depth); origin(c, m, fr, fromTop(f, 0), out, seen, depth); }
            else if (op == Opcodes.NEW) out.add("new " + shortName(((TypeInsnNode) p).desc));
            else out.add("?");
        }
    }

    static void called(Cls c, MethodNode m, Frame<SourceValue>[] fr, Frame<SourceValue> f, MethodInsnNode mi, Set<String> out, Set<AbstractInsnNode> seen, int depth) {
        String n = readable(mi.name);
        int args = Type.getArgumentTypes(mi.desc).length;
        if (n.equals("getAttributeValue") || n.equals("getAttributeBaseValue") || n.equals("getAttribute")) {
            Set<String> a = new TreeSet<>();
            origin(c, m, fr, fromTop(f, 0), a, seen, depth);
            out.add("stat:" + a.stream().map(s -> s.substring(s.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)).collect(Collectors.joining("+")));
        } else if ((n.equals("getValue") || n.equals("getBaseValue")) && mi.owner.endsWith("AttributeInstance")) origin(c, m, fr, fromTop(f, 0), out, seen, depth);
        else if (n.equals("getMaxHealth") || n.equals("getHealth")) out.add("health");
        else if (mi.owner.contains("ForgeConfigSpec") || shortName(mi.owner).toLowerCase(Locale.ROOT).contains("config")) out.add("config");
        else if (n.equals("get") && args == 0) {
            Set<String> a = new TreeSet<>();
            origin(c, m, fr, fromTop(f, 0), a, seen, depth);
            for (String s : a) out.add(s.toLowerCase(Locale.ROOT).contains("config") ? "config" : s);
        } else if (Set.of("doubleValue", "floatValue", "intValue", "longValue", "valueOf").contains(n)) origin(c, m, fr, fromTop(f, 0), out, seen, depth);
        else if (Set.of("min", "max", "clamp", "lerp", "abs", "sqrt", "round", "floor", "ceil", "pow").contains(n)) { for (int i = 0; i < args; i++) origin(c, m, fr, fromTop(f, i), out, seen, depth); }
        else if (n.startsWith("next") && mi.owner.toLowerCase(Locale.ROOT).contains("random")) out.add("random");
        else if (n.equals("getBaseDamage")) out.add("the arrow's own");
        else {
            Cls d = depth < 3 ? declaring(mi.owner, mi.name, mi.desc) : null;
            MethodNode t = d == null || d.name.startsWith("net/minecraft/") ? null : method(d, mi.name, mi.desc);
            Set<String> r = t == null || t.instructions.size() == 0 || t.instructions.size() > 400 ? Set.of() : returned(d, t, depth + 1);
            if (r.isEmpty()) out.add(shortName(mi.owner) + "." + n + "()"); else out.addAll(r);
        }
    }

    static Set<String> returned(Cls c, MethodNode m, int depth) {
        Set<String> known = RETURNED.get(m);
        if (known != null) return known;
        Set<String> out = new TreeSet<>();
        RETURNED.put(m, out); // before the work: also ends a method that calls itself
        Frame<SourceValue>[] fr = frames(c, m);
        if (fr != null) for (int i = 0; i < m.instructions.size(); i++) {
            int op = m.instructions.get(i).getOpcode();
            if (op >= Opcodes.IRETURN && op <= Opcodes.ARETURN && fr[i] != null) origin(c, m, fr, fromTop(fr[i], 0), out, fresh(), depth);
        }
        return out;
    }

    static String words(Cls c, MethodNode m, Frame<SourceValue>[] fr, SourceValue v) {
        Set<String> a = new TreeSet<>();
        origin(c, m, fr, v, a, fresh(), 0);
        return String.join("/", a);
    }

    static boolean onSelf(Cls c, MethodNode m, Frame<SourceValue>[] fr, SourceValue v) { return (m.access & Opcodes.ACC_STATIC) == 0 && words(c, m, fr, v).equals("this"); }

    // ------------------------------------------------------------------ who a damage source names
    static final Set<String> NAMES_NOBODY = Set.of("inFire", "lightningBolt", "onFire", "lava", "hotFloor", "inWall", "cramming", "drown", "starve", "cactus", "fall", "flyIntoWall",
            "fellOutOfWorld", "generic", "magic", "wither", "dragonBreath", "dryOut", "sweetBerryBush", "freeze", "stalagmite", "badRespawnPointExplosion", "outOfBorder", "genericKill");

    /** "names", "nobody", "passed on" (a parameter: a body part handing its hit to the whole), "?". */
    static void source(Cls c, MethodNode m, Frame<SourceValue>[] fr, SourceValue v, Set<String> out, Set<AbstractInsnNode> seen, int depth) {
        if (v == null) { out.add("?"); return; }
        if (v.insns.isEmpty()) { out.add("passed on"); return; }
        for (AbstractInsnNode p : v.insns) {
            if (!seen.add(p)) continue;
            int at = m.instructions.indexOf(p), op = p.getOpcode();
            Frame<SourceValue> f = at >= 0 && at < fr.length ? fr[at] : null;
            if (f == null) { out.add("?"); continue; }
            if (p instanceof VarInsnNode vi) {
                SourceValue l = op == Opcodes.ALOAD ? f.getLocal(vi.var) : fromTop(f, 0);
                if (l == null || (op == Opcodes.ALOAD && l.insns.isEmpty())) out.add("passed on"); else source(c, m, fr, l, out, seen, depth);
            } else if (copies(op) || op == Opcodes.CHECKCAST) source(c, m, fr, fromTop(f, 0), out, seen, depth);
            else if (op == Opcodes.NEW) {
                MethodInsnNode made = constructor(m, at, ((TypeInsnNode) p).desc);
                Frame<SourceValue> g = made == null ? null : fr[m.instructions.indexOf(made)];
                if (g == null) { out.add("?"); continue; }
                Type[] a = Type.getArgumentTypes(made.desc);
                boolean named = false;
                for (int k = 0; k < a.length; k++) if (a[k].getSort() == Type.OBJECT && isA(a[k].getInternalName(), ENTITY) && !words(c, m, fr, fromTop(g, a.length - 1 - k)).equals("null")) named = true;
                out.add(named ? "names" : "nobody");
            } else if (p instanceof MethodInsnNode mi) {
                String n = readable(mi.name);
                if (mi.owner.endsWith("damagesource/DamageSources")) { out.add(NAMES_NOBODY.contains(n) ? "nobody" : "names"); continue; }
                Cls d = depth < 4 ? declaring(mi.owner, mi.name, mi.desc) : null;
                MethodNode t = d == null ? null : method(d, mi.name, mi.desc);
                Set<String> r = Set.of();
                if (t != null && t.instructions.size() > 0) {
                    r = SOURCES.get(t);
                    if (r == null) {
                        SOURCES.put(t, r = new TreeSet<>());
                        Frame<SourceValue>[] tf = frames(d, t);
                        if (tf != null) for (int i = 0; i < t.instructions.size(); i++) if (t.instructions.get(i).getOpcode() == Opcodes.ARETURN && tf[i] != null) source(d, t, tf, fromTop(tf[i], 0), r, fresh(), depth + 1);
                    }
                }
                if (!r.isEmpty() && !r.contains("?")) out.addAll(r);
                else out.add(Arrays.stream(Type.getArgumentTypes(mi.desc)).anyMatch(x -> x.getSort() == Type.OBJECT && isA(x.getInternalName(), ENTITY)) ? "names" : "?");
            } else out.add("?");
        }
    }

    /** The constructor call that fills the object made at this place. */
    static MethodInsnNode constructor(MethodNode m, int from, String type) {
        for (int i = from + 1; i < m.instructions.size(); i++) if (m.instructions.get(i) instanceof MethodInsnNode mi && mi.name.equals("<init>") && mi.owner.equals(type)) return mi;
        return null;
    }

    /** Where the arguments of a new object's constructor come from, or an empty list when it isn't made here. */
    static List<String> madeWith(Cls c, MethodNode m, Frame<SourceValue>[] fr, SourceValue v, String type) {
        Deque<SourceValue> todo = new ArrayDeque<>();
        Set<AbstractInsnNode> seen = fresh();
        if (v != null) todo.add(v);
        while (!todo.isEmpty()) for (AbstractInsnNode p : todo.poll().insns) {
            int at = m.instructions.indexOf(p);
            if (!seen.add(p) || at < 0 || fr[at] == null) continue;
            SourceValue before = p instanceof VarInsnNode vi && p.getOpcode() == Opcodes.ALOAD ? fr[at].getLocal(vi.var) : p instanceof VarInsnNode || copies(p.getOpcode()) ? fromTop(fr[at], 0) : null;
            if (before != null) todo.add(before);
            if (p.getOpcode() != Opcodes.NEW || !((TypeInsnNode) p).desc.equals(type)) continue;
            MethodInsnNode made = constructor(m, at, type);
            Frame<SourceValue> g = made == null ? null : fr[m.instructions.indexOf(made)];
            if (g == null) continue;
            List<String> out = new ArrayList<>();
            int n = Type.getArgumentTypes(made.desc).length;
            for (int k = 0; k < n; k++) out.add(words(c, m, fr, fromTop(g, n - 1 - k)));
            return out;
        }
        return List.of();
    }

    // ------------------------------------------------------------------ what one method does
    static final class Fact {
        String kind, detail = "", amount = "", who = "", where, root = "";
        boolean self, projectile, later;

        Fact(String kind, String where) { this.kind = kind; this.where = where; }

        Fact from(Ref r) {
            Fact f = new Fact(kind, where);
            f.detail = detail; f.amount = amount; f.who = who; f.self = self; f.root = r.root; f.projectile = r.projectile; f.later = r.later;
            return f;
        }

        String key() { return kind + "|" + detail + "|" + amount + "|" + who + "|" + where + "|" + self + "|" + projectile + "|" + later; }
    }

    static final Map<MethodNode, List<Fact>> FACTS = new IdentityHashMap<>();
    static final Set<String> CALLS = Set.of("hurt", "doHurtTarget", "heal", "setHealth", "addEffect", "forceAddEffect", "explode", "addCooldown", "setSecondsOnFire", "setTicksFrozen", "knockback", "push",
            "performPrefixedCommand", "teleportTo", "randomTeleport", "setBaseDamage", "setAmount");

    static List<Fact> facts(Cls c, MethodNode m) {
        List<Fact> known = FACTS.get(m);
        if (known != null) return known;
        List<Fact> out = new ArrayList<>();
        FACTS.put(m, out);
        String where = shortName(c.name) + "." + readable(m.name);
        boolean makes = false;
        for (AbstractInsnNode p : m.instructions) if (p instanceof MethodInsnNode mi && mi.owner.endsWith("entity/EntityType") && Set.of("create", "spawn").contains(readable(mi.name))) makes = true;
        for (int i = 0; i < m.instructions.size(); i++) {
            AbstractInsnNode p = m.instructions.get(i);
            String made = p.getOpcode() == Opcodes.NEW ? ((TypeInsnNode) p).desc : makes && p.getOpcode() == Opcodes.GETSTATIC ? entityOf((FieldInsnNode) p) : null;
            if (made != null && isA(made, ENTITY)) { Fact f = new Fact(isA(made, LIVING) ? "calls" : "throws or places", where); f.detail = shortName(made); out.add(f); }
            // the game's own way of biting: a goal or a behaviour of its own, whose code isn't the mod's to follow
            if ((made != null && isA(made, "net/minecraft/world/entity/ai/goal/MeleeAttackGoal")) || (p instanceof MethodInsnNode bite && bite.owner.equals("net/minecraft/world/entity/ai/behavior/MeleeAttack"))) out.add(new Fact("plain hit", where));
            if (p instanceof MethodInsnNode mi && CALLS.contains(readable(mi.name))) {
                Frame<SourceValue>[] fr = frames(c, m);
                Fact f = fr == null || fr[i] == null ? null : fact(c, m, fr, fr[i], mi, where);
                if (f != null) out.add(f);
            }
        }
        return out;
    }

    static Fact fact(Cls c, MethodNode m, Frame<SourceValue>[] fr, Frame<SourceValue> f, MethodInsnNode mi, String where) {
        String n = readable(mi.name);
        Type[] a = Type.getArgumentTypes(mi.desc);
        boolean onParent = mi.getOpcode() == Opcodes.INVOKESPECIAL; // super.hurt(...): the method's own way on, not a power
        switch (n) {
            case "hurt" -> {
                if (onParent || a.length != 2 || !a[0].getClassName().endsWith("DamageSource")) return null;
                Fact x = new Fact("hit", where);
                Set<String> s = new TreeSet<>();
                source(c, m, fr, fromTop(f, 1), s, fresh(), 0);
                x.who = String.join("/", s); x.amount = words(c, m, fr, fromTop(f, 0)); x.self = onSelf(c, m, fr, fromTop(f, 2));
                return x;
            }
            case "doHurtTarget" -> { return onParent ? null : new Fact("plain hit", where); }
            case "heal", "setHealth" -> {
                if (a.length != 1 || a[0] != Type.FLOAT_TYPE || onParent) return null;
                Fact x = new Fact(n.equals("heal") ? "heal" : "set health", where);
                x.self = onSelf(c, m, fr, fromTop(f, 1)); x.amount = words(c, m, fr, fromTop(f, 0));
                return x;
            }
            case "addEffect", "forceAddEffect" -> {
                if (a.length == 0 || !a[0].getInternalName().equals(EFFECT) || onParent) return null;
                Fact x = new Fact("effect", where);
                x.who = a.length > 1 && !words(c, m, fr, fromTop(f, 0)).equals("null") ? "names" : "nobody";
                x.self = onSelf(c, m, fr, fromTop(f, a.length));
                List<String> b = madeWith(c, m, fr, fromTop(f, a.length - 1), EFFECT);
                if (!b.isEmpty()) x.detail = b.get(0);
                if (b.size() > 1) x.amount = b.get(1) + " ticks" + (b.size() > 2 ? ", level " + b.get(2) : "");
                return x;
            }
            case "explode" -> {
                if (a.length < 5) return null;
                Fact x = new Fact("explosion", where);
                x.who = words(c, m, fr, fromTop(f, a.length - 1)).equals("null") ? "nobody" : "names";
                for (int k = 0; k < a.length; k++) if (a[k] == Type.FLOAT_TYPE) { x.amount = words(c, m, fr, fromTop(f, a.length - 1 - k)); break; }
                return x;
            }
            case "addCooldown", "setSecondsOnFire", "setTicksFrozen" -> {
                if (n.equals("addCooldown") && a.length != 2) return null;
                Fact x = new Fact(n.equals("addCooldown") ? "cooldown" : n.equals("setTicksFrozen") ? "freeze" : "burn", where);
                x.self = !n.equals("addCooldown") && onSelf(c, m, fr, fromTop(f, 1)); x.amount = words(c, m, fr, fromTop(f, 0));
                return x;
            }
            case "knockback", "push" -> {
                if (a.length != 3 || a[0] != Type.DOUBLE_TYPE || onParent) return null;
                Fact x = new Fact("push", where);
                x.self = onSelf(c, m, fr, fromTop(f, 3));
                return x;
            }
            case "teleportTo", "randomTeleport" -> { Fact x = new Fact("teleport", where); x.self = onSelf(c, m, fr, fromTop(f, a.length)); return x; }
            case "performPrefixedCommand" -> { Fact x = new Fact("command", where); x.detail = words(c, m, fr, fromTop(f, 0)); return x; }
            case "setBaseDamage" -> { Fact x = new Fact("arrow damage", where); x.amount = words(c, m, fr, fromTop(f, 0)); return x; }
            case "setAmount" -> { if (!mi.owner.contains("event/entity/living")) return null; Fact x = new Fact("changes a hit", where); x.amount = words(c, m, fr, fromTop(f, 0)); return x; }
            default -> { return null; }
        }
    }

    static final Pattern NAMED_TYPE = Pattern.compile("L([A-Za-z0-9_$/]+)");

    /** The entity a registry field is for, from its generic type (RegistryObject of EntityType of Foo), or null. */
    static String entityOf(FieldInsnNode fi) {
        Cls c = cls(fi.owner);
        if (c != null) for (FieldNode f : node(c).fields) if (f.name.equals(fi.name) && f.signature != null && f.signature.contains("EntityType"))
            for (Matcher k = NAMED_TYPE.matcher(f.signature); k.find(); ) if (isA(k.group(1), ENTITY)) return k.group(1);
        return null;
    }

    // ------------------------------------------------------------------ following the code from a class
    static final class Ref {
        Cls c;
        MethodNode m;
        String root;
        boolean projectile, later;
        int depth;
    }

    /** What the game, Forge and the usual libraries call on a creature or an item by its own name (the game's own names start with m_). */
    static final Set<String> CALLED_BY_NAME = Set.of("onItemUseFirst", "onLeftClickEntity", "onUsingTick", "onArmorTick", "onEntitySwing", "onStopUsing", "onEntityItemUpdate", "createArrow", "customArrow",
            "curioTick", "onEquip", "onUnequip", "onDroppedByPlayer", "onKeyPacket", "onAddedToWorld", "onRemovedFromWorld");

    static List<Fact> follow(Cls start) {
        boolean game = start.name.startsWith("net/minecraft/");
        Set<String> line = new HashSet<>(), jars = new HashSet<>();
        Deque<Ref> todo = new ArrayDeque<>(), helpers = new ArrayDeque<>();
        Set<MethodNode> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Cls c = start; c != null; c = cls(c.parent)) {
            if ((!game && c.name.startsWith("net/minecraft/")) || Set.of(LIVING, ENTITY, ITEM, MOB, "net/minecraft/world/entity/PathfinderMob").contains(c.name)) break;
            line.add(c.name); jars.add(c.jar);
            for (MethodNode m : node(c).methods) {
                if (m.name.equals("<clinit>") && c != start) continue;
                // what the game calls comes first; a helper of the class is then reached from there, under that name
                boolean entry = m.name.startsWith("m_") || m.name.startsWith("<") || CALLED_BY_NAME.contains(m.name);
                (entry ? todo : helpers).add(ref(c, m, entry ? readable(m.name) : "helper " + m.name, false, false, 0));
            }
        }
        Map<String, Fact> out = new LinkedHashMap<>();
        for (int steps = 0; steps < 6000 && !(todo.isEmpty() && helpers.isEmpty()); steps++) {
            Ref r = todo.isEmpty() ? helpers.poll() : todo.poll();
            if (r.m.instructions.size() == 0 || !seen.add(r.m)) continue;
            for (Fact f : facts(r.c, r.m)) { Fact g = f.from(r); out.putIfAbsent(g.key(), g); }
            if (r.depth < 7) next(r, todo, line, jars, game);
        }
        return new ArrayList<>(out.values());
    }

    static Ref ref(Cls c, MethodNode m, String root, boolean projectile, boolean later, int depth) {
        Ref r = new Ref();
        r.c = c; r.m = m; r.root = root; r.projectile = projectile; r.later = later; r.depth = depth;
        return r;
    }

    /** The code this method leads to, within the same jar: what it calls, its small functions, and every method of what it makes. */
    static void next(Ref r, Deque<Ref> todo, Set<String> line, Set<String> jars, boolean game) {
        for (AbstractInsnNode p : r.m.instructions) {
            if (p instanceof MethodInsnNode mi) {
                Cls d = declaring(mi.owner, mi.name, mi.desc);
                if (d == null || !jars.contains(d.jar)) continue;
                if (isA(d.name, ENTITY) && !line.contains(d.name) && !isA(d.name, PROJECTILE) && (isA(d.name, LIVING) || !r.projectile)) continue; // another creature's own doing
                if (game && (Set.of(LIVING, ENTITY, MOB).contains(d.name) || !(d.name.contains("/entity/") || d.name.contains("/item/")))) continue;
                todo.add(ref(d, method(d, mi.name, mi.desc), r.root, r.projectile, r.later, r.depth + 1));
            } else if (p instanceof InvokeDynamicInsnNode id) {
                AbstractInsnNode taker = p.getNext();
                while (taker != null && !(taker instanceof MethodInsnNode)) taker = taker.getNext();
                String t = taker == null ? "" : ((MethodInsnNode) taker).name.toLowerCase(Locale.ROOT);
                boolean later = r.later || t.contains("queue") || t.contains("schedule") || t.contains("delay"); // MCreator's queueServerWork: outside the mob's turn
                for (Object a : id.bsmArgs) if (a instanceof Handle h) {
                    Cls d = cls(h.getOwner());
                    MethodNode x = d == null || !jars.contains(d.jar) ? null : method(d, h.getName(), h.getDesc());
                    if (x != null) todo.add(ref(d, x, r.root, r.projectile, later, r.depth + 1));
                }
            } else {
                String made = p.getOpcode() == Opcodes.NEW ? ((TypeInsnNode) p).desc : p.getOpcode() == Opcodes.GETSTATIC ? entityOf((FieldInsnNode) p) : null;
                Cls d = cls(made);
                if (d == null || !jars.contains(d.jar) || isA(made, LIVING)) continue;
                boolean thing = isA(made, ENTITY);
                if (p.getOpcode() == Opcodes.GETSTATIC && facts(r.c, r.m).stream().noneMatch(f -> f.detail.equals(shortName(made)))) continue; // named, not made
                if (game && !thing && !made.contains("/ai/") && !made.contains("$")) continue;
                for (Cls k = d; k != null && k.jar.equals(d.jar) && !k.name.equals(ENTITY); k = cls(k.parent))
                    for (MethodNode m : node(k).methods) if (!m.name.equals("<clinit>")) todo.add(ref(k, m, r.root, r.projectile || thing, r.later, r.depth + 1));
            }
        }
    }

    // ------------------------------------------------------------------ powers kept in a mod's event handlers
    record Handler(String jar, String event, String where, List<Fact> facts, Set<String> items) { }

    static List<Handler> handlers() {
        List<Handler> out = new ArrayList<>();
        byte[] mark = "net/minecraftforge/event/".getBytes(StandardCharsets.ISO_8859_1);
        for (Cls c : new ArrayList<>(CLASSES.values())) {
            if (c.name.startsWith("net/minecraft") || c.name.startsWith("com/mojang/") || !contains(c.bytes, mark)) continue;
            for (MethodNode m : node(c).methods) {
                Type[] t = Type.getArgumentTypes(m.desc);
                if (t.length != 1 || t[0].getSort() != Type.OBJECT || !t[0].getInternalName().startsWith("net/minecraftforge/event/") || m.instructions.size() == 0) continue;
                Map<String, Fact> found = new LinkedHashMap<>();
                Set<String> items = new TreeSet<>();
                Set<MethodNode> seen = Collections.newSetFromMap(new IdentityHashMap<>());
                Deque<Ref> todo = new ArrayDeque<>(List.of(ref(c, m, "event", false, false, 0)));
                while (!todo.isEmpty() && seen.size() < 300) {
                    Ref r = todo.poll();
                    if (r.m.instructions.size() == 0 || !seen.add(r.m)) continue;
                    for (Fact f : facts(r.c, r.m)) found.putIfAbsent(f.key(), f.from(r));
                    for (AbstractInsnNode p : r.m.instructions) {
                        if (p instanceof FieldInsnNode fi && fi.getOpcode() == Opcodes.GETSTATIC && isItem(fi)) items.add(readable(fi.name).toLowerCase(Locale.ROOT));
                        if (r.depth < 4 && p instanceof MethodInsnNode mi && mi.getOpcode() == Opcodes.INVOKESTATIC) {
                            Cls d = declaring(mi.owner, mi.name, mi.desc);
                            if (d != null && d.jar.equals(c.jar)) todo.add(ref(d, method(d, mi.name, mi.desc), "event", false, false, r.depth + 1));
                        }
                    }
                }
                List<Fact> powers = found.values().stream().filter(f -> Set.of("hit", "effect", "changes a hit", "heal", "burn", "explosion", "push").contains(f.kind)).toList();
                if (!powers.isEmpty()) out.add(new Handler(c.jar, shortName(t[0].getInternalName()).replaceAll(".*\\$", ""), shortName(c.name) + "." + m.name, powers, items));
            }
        }
        return out;
    }

    static boolean contains(byte[] in, byte[] what) {
        outer:
        for (int i = 0; i <= in.length - what.length; i++) {
            for (int k = 0; k < what.length; k++) if (in[i + k] != what[k]) continue outer;
            return true;
        }
        return false;
    }

    static boolean isItem(FieldInsnNode fi) {
        if (fi.desc.equals("Lnet/minecraft/world/item/Item;")) return !fi.owner.startsWith("net/minecraft/");
        Cls c = cls(fi.owner);
        if (c != null) for (FieldNode f : node(c).fields) if (f.name.equals(fi.name)) return f.signature != null && f.signature.contains("RegistryObject") && (f.signature.contains("/item") || f.signature.contains("Item;"));
        return false;
    }

    // ------------------------------------------------------------------ in words
    record Thing(String id, String name, String className, List<Fact> facts) {
        String mod() { return id.substring(0, id.indexOf(':')); }
    }

    static final Pattern ENTRY = Pattern.compile("\\{\"id\":\"([^\"]+)\",\"name\":\"([^\"]*)\".*?(?=\\},\\{\"id\":\"|\\]\\s*$)", Pattern.DOTALL), CLASS = Pattern.compile("\"class\":\"([^\"]+)\"");

    static List<Thing> things(Path json, Set<String> missing) throws IOException {
        List<Thing> out = new ArrayList<>();
        Map<String, List<Fact>> done = new HashMap<>();
        for (Matcher k = ENTRY.matcher(Files.readString(json, StandardCharsets.UTF_8)); k.find(); ) {
            Matcher c = CLASS.matcher(k.group());
            if (!c.find()) continue; // not a living creature, or one that couldn't be made
            String id = k.group(1), name = c.group(1).replace('.', '/');
            Cls s = cls(name);
            if (s == null) { missing.add(id + " (" + name + ")"); continue; }
            boolean plain = name.startsWith("net/minecraft/") && !id.startsWith("minecraft:"); // a mod's plain sword or block: the game's own class
            out.add(new Thing(id, k.group(2), shortName(name), plain ? List.of() : done.computeIfAbsent(name, x -> follow(s))));
        }
        return out;
    }

    /** An amount as a person reads it: the numbers in the code, "its damage stat", "a setting", "a share of health", "worked out". */
    static String amount(String a) {
        Set<String> out = new LinkedHashSet<>();
        for (String s : a.split("/")) {
            if (s.isEmpty() || s.equals("0") || s.equals("0.0") || s.equals("random")) continue;
            if (s.matches("-?[\\d.]+(E-?\\d+)?")) { double d = Double.parseDouble(s); out.add(d == Math.rint(d) && Math.abs(d) < 1e6 ? String.valueOf((long) d) : d >= 1e6 ? "certain death" : String.valueOf(Math.round(d * 100) / 100.0)); }
            else if (s.contains("attack_damage")) out.add("its damage stat");
            else if (s.startsWith("config")) out.add("a setting");
            else if (s.equals("health")) out.add("a share of health");
            else if (s.equals("the arrow's own")) out.add(s);
            else out.add("worked out");
        }
        if (out.size() > 1) out.remove("worked out");
        return String.join(" and ", out);
    }

    static String effect(String detail) {
        Set<String> out = new TreeSet<>();
        for (String s : detail.split("/")) { String n = s.substring(s.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT); if (n.matches("[a-z_]{3,}")) out.add(n); }
        return out.isEmpty() ? "an effect" : String.join(", ", out);
    }

    static final Set<String> NOT_A_POWER = Set.of("ItemEntity", "ExperienceOrb", "Boat", "ChestBoat", "AreaEffectCloud");

    static String describe(List<Fact> facts) {
        Map<String, Set<String>> w = new LinkedHashMap<>();
        for (String k : List.of("hits", "gives", "burns", "freezes", "explodes", "throws or places", "calls", "heals itself", "heals", "gives itself", "pushes", "teleports", "cooldown", "arrows", "changes hits", "commands")) w.put(k, new TreeSet<>());
        for (Fact f : facts) {
            String a = amount(f.amount);
            switch (f.kind) {
                case "hit" -> { if (!f.self) w.get("hits").add((a.isEmpty() ? "worked out" : a) + (f.who.equals("nobody") ? " (doesn't say who)" : "")); }
                case "plain hit" -> w.get("hits").add("its damage stat");
                case "effect" -> w.get(f.self ? "gives itself" : "gives").add(effect(f.detail));
                case "burn" -> { if (!f.self) w.get("burns").add("yes"); }
                case "freeze" -> { if (!f.self) w.get("freezes").add("yes"); }
                case "explosion" -> w.get("explodes").add(a.isEmpty() ? "yes" : "size " + a);
                case "throws or places" -> { if (!NOT_A_POWER.contains(f.detail) && !f.detail.endsWith("Boat")) w.get("throws or places").add(f.detail); }
                case "calls" -> w.get("calls").add(f.detail);
                case "heal" -> w.get(f.self ? "heals itself" : "heals").add(a.isEmpty() ? "yes" : a);
                case "set health" -> { if (f.self && !f.root.equals("<init>") && !f.where.endsWith("finalizeSpawn") && !f.where.contains("<init>")) w.get("heals itself").add("sets its health"); }
                case "push" -> { if (!f.self) w.get("pushes").add("yes"); }
                case "teleport" -> w.get("teleports").add("yes");
                case "cooldown" -> w.get("cooldown").add(a.isEmpty() ? "worked out" : a.matches("\\d+( and \\d+)*") ? a + " ticks" : a);
                case "arrow damage" -> w.get("arrows").add(a.isEmpty() ? "worked out" : a);
                case "changes a hit" -> w.get("changes hits").add("yes");
                case "command" -> w.get("commands").add("yes");
                default -> { }
            }
        }
        return w.entrySet().stream().filter(e -> !e.getValue().isEmpty()).map(e -> e.getValue().equals(Set.of("yes")) ? e.getKey() : e.getKey() + " " + String.join("; ", e.getValue())).collect(Collectors.joining(" | ")).replace("|", "\u00b7");
    }

    static final Set<String> OWN_TURN = Set.of("use", "useOn", "onItemUseFirst", "interactLivingEntity", "hurtEnemy", "onLeftClickEntity", "releaseUsing", "onUseTick", "onUsingTick", "finishUsingItem", "inventoryTick",
            "onArmorTick", "onEntitySwing", "onStopUsing", "mineBlock");

    /** The kinds that make an item special (a boat, a spawn egg and a bucket only place what they hold). */
    static boolean power(Fact f) { return Set.of("hit", "effect", "heal", "burn", "freeze", "explosion", "push", "cooldown", "arrow damage", "changes a hit", "teleport", "command").contains(f.kind) || (f.kind.equals("throws or places") && !NOT_A_POWER.contains(f.detail) && !f.detail.endsWith("Boat")); }

    static String when(List<Fact> facts) {
        Set<String> roots = facts.stream().filter(PowerScan::power).map(f -> f.root).collect(Collectors.toSet());
        if (roots.stream().anyMatch(OWN_TURN::contains)) return "in its own turn";
        if (roots.contains("createArrow") || roots.contains("customArrow")) return "as an arrow, in its bow's turn";
        if (roots.contains("onKeyPacket")) return "by a key";
        if (roots.stream().anyMatch(r -> r.toLowerCase(Locale.ROOT).contains("curio") || r.contains("quip"))) return "worn as a trinket";
        return "elsewhere";
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 6) { System.err.println("usage: PowerScan <srg2official.tsv> <rawDir> <bosses.md or -> <tsvDir> <report.md> <jar or folder>..."); System.exit(2); }
        for (String l : Files.readAllLines(Path.of(args[0]))) { int t = l.indexOf('\t'); if (t > 0) OFFICIAL.put(l.substring(0, t), l.substring(t + 1).trim()); }
        for (int i = 5; i < args.length; i++) load(Path.of(args[i]));
        Path raw = Path.of(args[1]), tsv = Path.of(args[3]), report = Path.of(args[4]);
        Set<String> missing = new TreeSet<>();
        List<Thing> mobs = things(raw.resolve("entities.json"), missing), items = things(raw.resolve("items.json"), missing);
        List<Handler> handlers = handlers();
        Files.createDirectories(tsv);
        Files.createDirectories(report.toAbsolutePath().getParent());
        table(tsv.resolve("mobs.tsv"), mobs);
        table(tsv.resolve("items.tsv"), items);
        List<String> bosses = new ArrayList<>(), strong = new ArrayList<>();
        if (!args[2].equals("-")) {
            boolean second = false;
            for (String l : Files.readAllLines(Path.of(args[2]), StandardCharsets.UTF_8)) {
                if (l.startsWith("## ")) second = true;
                Matcher k = Pattern.compile("^\\| .*?`([a-z0-9_:/.-]+)` \\|").matcher(l);
                if (k.find()) (second ? strong : bosses).add(k.group(1));
            }
        }
        Files.writeString(report, report(mobs, items, handlers, bosses, strong), StandardCharsets.UTF_8);
        System.out.println(CLASSES.size() + " classes, " + mobs.size() + " creatures, " + items.size() + " items -> " + report);
        for (String m : missing) System.out.println("MISSING, its class is in none of the jars given: " + m);
        System.exit(missing.isEmpty() ? 0 : 1);
    }

    static void table(Path file, List<Thing> things) throws IOException {
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(file, StandardCharsets.UTF_8))) {
            w.println("id\tname\tclass\tkind\tdetail\tamount\twho\tself\tprojectile\tlater\tcalled by the game as\twhere");
            for (Thing t : things) for (Fact f : t.facts()) w.println(String.join("\t", t.id(), t.name(), t.className(), f.kind, f.detail, f.amount, f.who, f.self ? "self" : "", f.projectile ? "projectile" : "", f.later ? "later" : "", f.root, f.where));
        }
    }

    static String report(List<Thing> mobs, List<Thing> items, List<Handler> handlers, List<String> bosses, List<String> strong) {
        StringBuilder sb = new StringBuilder("# What mobs, bosses and items do beyond their stats\n\nGenerated by `tools\\powers.ps1` (read from the mods' code, nothing run). Regenerable. "
                + "What it means for `divine_scaling`: `docs/systems/scaling.md`. Damage is in half hearts, 20 ticks are a second.\n\n");
        // how many places say who did it: each place once, however many creatures share it
        Map<String, Set<String>> hits = new TreeMap<>(), effects = new TreeMap<>(), from = new TreeMap<>();
        Map<String, Set<String>> kinds = new LinkedHashMap<>(), mods = new HashMap<>();
        for (Thing t : mobs) for (Fact f : t.facts()) {
            String kind = f.kind.equals("set health") ? null : f.kind + (f.self ? " (itself)" : "");
            if (kind != null) { kinds.computeIfAbsent(kind, k -> new HashSet<>()).add(t.id()); mods.computeIfAbsent(kind, k -> new HashSet<>()).add(t.mod()); }
            if (f.self) continue;
            String who = f.who.equals("nobody") ? "doesn't say who" + (f.later ? ", and happens later" : ", in the mob's or its projectile's turn") : f.who.contains("names") ? "says who did it" : f.who;
            if (f.kind.equals("hit")) {
                hits.computeIfAbsent(who, k -> new HashSet<>()).add(f.where + f.amount);
                String a = f.amount.contains("attack_damage") ? "follows the damage stat" : f.amount.contains("config") ? "a setting of the mod" : f.amount.matches("[\\d./E-]+") ? "a number in the code" : f.amount.contains("health") ? "a share of the target's health" : "worked out while playing";
                from.computeIfAbsent(a, k -> new HashSet<>()).add(f.where + f.amount);
            } else if (f.kind.equals("effect")) effects.computeIfAbsent(who, k -> new HashSet<>()).add(f.where + f.detail + f.amount);
        }
        sb.append("## In numbers\n").append(mobs.size()).append(" creatures, ").append(items.size()).append(" items.\n\n| What a creature does | Creatures | Mods |\n|---|---:|---:|\n");
        kinds.entrySet().stream().sorted((a, b) -> b.getValue().size() - a.getValue().size()).forEach(e -> sb.append("| ").append(e.getKey()).append(" | ").append(e.getValue().size()).append(" | ").append(mods.get(e.getKey()).size()).append(" |\n"));
        counts(sb, "Hits on others, by place in the code", hits);
        counts(sb, "Where the damage of those hits comes from", from);
        counts(sb, "Effects given to others, by place in the code", effects);
        List<Thing> special = items.stream().filter(t -> !t.id().matches(".*(_spawn_egg|_bucket|_boat|_raft)$") && t.facts().stream().anyMatch(f -> power(f) && !f.root.equals("<init>"))).toList();
        Map<String, Set<String>> whens = new TreeMap<>();
        for (Thing t : special) whens.computeIfAbsent(when(t.facts()), k -> new HashSet<>()).add(t.id());
        counts(sb, special.size() + " items with a power of their own, by when it acts", whens);

        Map<String, Thing> byId = new HashMap<>();
        for (Thing t : mobs) byId.put(t.id(), t);
        for (List<String> list : List.of(bosses, strong)) {
            if (list.isEmpty()) continue;
            sb.append(list == bosses ? "\n## The bosses\nA boss bar or the boss tag.\n" : "\n## Strong creatures without a boss bar\n30 health or more.\n").append("\n| Creature | Mod | What it does |\n|---|---|---|\n");
            for (String id : list) {
                Thing t = byId.get(id);
                String d = t == null ? (id.startsWith("datapack:") ? "a creature of the game's, its powers in a datapack's functions: not read here" : "not in the dump") : describe(t.facts());
                sb.append("| ").append(t == null ? "" : t.name() + " ").append("`").append(id).append("` | ").append(id, 0, id.indexOf(':')).append(" | ").append(d.isEmpty() ? "nothing beyond its stats found" : d).append(" |\n");
            }
        }
        sb.append("\n## Items with a power of their own\n\n| Item | Acts | What it does |\n|---|---|---|\n");
        for (Thing t : special) sb.append("| `").append(t.id()).append("` | ").append(when(t.facts())).append(" | ").append(describe(t.facts())).append(" |\n");
        sb.append("\n## Powers kept in a mod's event handlers\nCode that answers a moment of the game (a hit, a tick) and names items or changes hits: not part of the item's own code.\n\n| Mod file | Moment | What it does | Items named |\n|---|---|---|---|\n");
        handlers.stream().filter(h -> !h.items().isEmpty() || h.facts().stream().anyMatch(f -> f.kind.equals("changes a hit"))).sorted((a, b) -> (a.jar() + a.event()).compareTo(b.jar() + b.event()))
                .forEach(h -> sb.append("| ").append(h.jar().replaceAll("[-_]?(forge|1\\.20).*", "")).append(" | ").append(h.event()).append(" | ").append(describe(h.facts())).append(" | ").append(h.items().stream().limit(12).collect(Collectors.joining(", "))).append(h.items().size() > 12 ? ", ..." : "").append(" |\n"));
        return sb.toString();
    }

    static void counts(StringBuilder sb, String title, Map<String, Set<String>> m) {
        sb.append("\n**").append(title).append(":** ").append(m.entrySet().stream().sorted((a, b) -> b.getValue().size() - a.getValue().size()).map(e -> e.getValue().size() + " " + e.getKey()).collect(Collectors.joining("; "))).append(".\n");
    }
}
