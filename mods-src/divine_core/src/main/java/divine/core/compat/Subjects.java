package divine.core.compat;

import divine.core.Content;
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
 * an enchantment or a villager profession, in their fields and in their plain "get" methods. No add-on is named.
 */
final class Subjects {
    private Subjects() { }

    /** Whether the page is about something that doesn't exist yet. */
    static boolean locked(Object page) {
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
        return !(c.isArray() || n.startsWith("java.") || n.startsWith("javax.") || n.startsWith("net.minecraft.") || n.startsWith("net.minecraftforge.")
                || n.startsWith("com.mojang.") || n.startsWith("mezz.jei.") || n.startsWith("it.unimi.") || n.startsWith("com.google."));
    }

    private static boolean subject(Class<?> t) {
        return Entity.class.isAssignableFrom(t) || EntityType.class.isAssignableFrom(t) || MobEffect.class.isAssignableFrom(t)
                || Enchantment.class.isAssignableFrom(t) || VillagerProfession.class.isAssignableFrom(t);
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
