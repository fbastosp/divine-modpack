package divine.unlocks.client;

import divine.stage.Content;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * What a recipe viewer's page is about, when that isn't something in one of its slots: the mob on a mob-drops or
 * breeding page, the profession on a villager page. Add-ons keep it in the page's own object, each in its own way,
 * so it is found by looking: the page object and the objects it holds are searched for a mob, a mob type, an effect,
 * an enchantment or a villager profession, in their fields and in their plain "get" methods. No add-on is named, and
 * no viewer: the viewer's folder (compat/) tells this class which classes are the viewer's own, not to be searched
 * (D-050).
 */
public final class Subjects {
    /** the start of the viewer's own class names, given by its folder */
    private static final java.util.List<String> VIEWER = new java.util.concurrent.CopyOnWriteArrayList<>();

    private Subjects() { }

    /** A viewer's folder: classes whose names start with this are the viewer's own, and never searched. */
    public static void viewerClasses(String prefix) { if (!VIEWER.contains(prefix)) VIEWER.add(prefix); }

    /** Whether the page is about something that doesn't exist yet. */
    public static boolean locked(Object page) {
        try { return locked(page, 0); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError ex) { return false; }
    }

    private static boolean locked(Object o, int depth) throws ReflectiveOperationException {
        if (o == null || depth > 2 || !ours(o.getClass())) return false;
        for (Class<?> k = o.getClass(); k != null && k != Object.class && k != Record.class; k = k.getSuperclass()) {
            for (Field f : k.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> t = f.getType();
                if (subject(t)) {
                    if (f.trySetAccessible() && lockedSubject(f.get(o))) return true;
                } else if (t == String.class || t == ResourceLocation.class) { // the id of what the page is about, kept as text
                    if (f.trySetAccessible() && lockedId(f.get(o))) return true;
                } else if (!t.isPrimitive() && ours(t) && f.trySetAccessible() && locked(f.get(o), depth + 1)) return true;
            }
            for (Method m : k.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || !Modifier.isPublic(m.getModifiers()) || m.getParameterCount() != 0) continue;
                if (subject(m.getReturnType()) && m.getName().startsWith("get") && m.trySetAccessible() && lockedSubject(m.invoke(o))) return true;
            }
        }
        return false;
    }

    /** An add-on's own class: the game's, Java's and the viewer's are not searched. */
    private static boolean ours(Class<?> c) {
        String n = c.getName();
        if (c.isArray() || n.startsWith("java.") || n.startsWith("javax.") || n.startsWith("net.minecraft.") || n.startsWith("net.minecraftforge.")
                || n.startsWith("com.mojang.") || n.startsWith("it.unimi.") || n.startsWith("com.google.")) return false;
        for (String p : VIEWER) if (n.startsWith(p)) return false;
        return true;
    }

    private static boolean subject(Class<?> t) {
        return Entity.class.isAssignableFrom(t) || EntityType.class.isAssignableFrom(t) || MobEffect.class.isAssignableFrom(t)
                || Enchantment.class.isAssignableFrom(t) || VillagerProfession.class.isAssignableFrom(t);
    }

    /** A piece of text or an id that is the id of a mob, an item or an effect that doesn't exist yet. */
    private static boolean lockedId(Object v) {
        ResourceLocation id = v instanceof ResourceLocation r ? r : v instanceof String s && s.indexOf(':') > 0 && s.length() <= 128 ? ResourceLocation.tryParse(s) : null;
        if (id == null || "minecraft".equals(id.getNamespace())) return false;
        return (ForgeRegistries.ENTITY_TYPES.containsKey(id) || ForgeRegistries.ITEMS.containsKey(id) || ForgeRegistries.MOB_EFFECTS.containsKey(id)) && Content.locked(id);
    }

    private static boolean lockedSubject(Object v) {
        ResourceLocation id = null;
        if (v instanceof Entity e) id = EntityType.getKey(e.getType());
        else if (v instanceof EntityType<?> t) id = EntityType.getKey(t);
        else if (v instanceof MobEffect e) id = ForgeRegistries.MOB_EFFECTS.getKey(e);
        else if (v instanceof Enchantment e) id = ForgeRegistries.ENCHANTMENTS.getKey(e);
        else if (v instanceof VillagerProfession p) id = ForgeRegistries.VILLAGER_PROFESSIONS.getKey(p);
        return id != null && Content.locked(id);
    }
}
