package divine.tools.probe;

import com.google.common.collect.Multimap;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraftforge.common.Tags;
import net.minecraftforge.common.TierSortingRegistry;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Turns registry objects into JSON records. Every method is defensive: mods do surprising things. */
final class Stats {
    private Stats() { }

    static String id(Item i) { ResourceLocation r = ForgeRegistries.ITEMS.getKey(i); return r == null ? "?" : r.toString(); }
    static String id(EntityType<?> t) { ResourceLocation r = ForgeRegistries.ENTITY_TYPES.getKey(t); return r == null ? "?" : r.toString(); }
    static String id(Attribute a) { ResourceLocation r = ForgeRegistries.ATTRIBUTES.getKey(a); return r == null ? a.getDescriptionId() : r.toString(); }

    // ------------------------------------------------------------------ entities
    static JsonObject entityBase(EntityType<?> type, Lang lang) {
        JsonObject o = new JsonObject();
        String id = id(type);
        o.addProperty("id", id);
        String name = lang.name(type.getDescriptionId());
        if (name != null) o.addProperty("name", name);
        o.addProperty("category", type.getCategory().getName());
        o.addProperty("width", type.getWidth());
        o.addProperty("height", type.getHeight());
        o.addProperty("fireImmune", type.fireImmune());
        o.addProperty("summonable", type.canSummon());
        o.addProperty("bossTag", type.is(Tags.EntityTypes.BOSSES));
        ResourceLocation loot = type.getDefaultLootTable();
        if (loot != null) o.addProperty("defaultLootTable", loot.toString());
        boolean living = DefaultAttributes.hasSupplier(type);
        o.addProperty("living", living);
        if (living) {
            @SuppressWarnings("unchecked")
            AttributeSupplier sup = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) type);
            JsonObject defaults = new JsonObject();
            for (Attribute a : ForgeRegistries.ATTRIBUTES) {
                if (sup.hasAttribute(a)) defaults.addProperty(id(a), sup.getBaseValue(a));
            }
            o.add("defaults", defaults);
        }
        return o;
    }

    /** Stats of a live instance (after finalizeSpawn and joining the world), so config- and event-driven changes show. */
    static JsonObject entityLive(LivingEntity e) {
        JsonObject o = new JsonObject();
        o.addProperty("class", e.getClass().getName());
        o.addProperty("maxHealth", e.getMaxHealth());
        o.addProperty("health", e.getHealth());
        if (e.getAbsorptionAmount() > 0) o.addProperty("absorption", e.getAbsorptionAmount());
        o.addProperty("armor", e.getArmorValue());
        JsonObject attrs = new JsonObject();
        for (Attribute a : ForgeRegistries.ATTRIBUTES) {
            AttributeInstance inst = e.getAttribute(a);
            if (inst == null) continue;
            JsonObject v = new JsonObject();
            v.addProperty("base", inst.getBaseValue());
            v.addProperty("value", inst.getValue());
            attrs.add(id(a), v);
        }
        o.add("attributes", attrs);
        JsonObject eq = new JsonObject();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack st = e.getItemBySlot(slot);
            if (!st.isEmpty()) eq.addProperty(slot.getName(), id(st.getItem()));
        }
        if (eq.size() > 0) o.add("equipment", eq);
        o.addProperty("mobType", mobType(e.getMobType()));
        String bar = bossBar(e);
        o.addProperty("bossBar", bar != null);
        if (bar != null && !bar.isEmpty()) o.addProperty("bossBarName", bar);
        if (e instanceof Mob m) o.addProperty("xpReward", m.xpReward);
        o.addProperty("canChangeDimensions", e.canChangeDimensions());
        o.addProperty("invulnerable", e.isInvulnerable());
        ResourceLocation loot = e.getLootTable();
        if (loot != null) o.addProperty("lootTable", loot.toString());
        return o;
    }

    static String mobType(MobType t) {
        if (t == MobType.UNDEAD) return "undead";
        if (t == MobType.ARTHROPOD) return "arthropod";
        if (t == MobType.ILLAGER) return "illager";
        if (t == MobType.WATER) return "water";
        return "undefined";
    }

    /**
     * Name of the first boss bar held in an instance field (ServerBossEvent and subclasses), or null. Some mods
     * give every mob a boss-bar object and decide per mob whether to show it (Mowzie's: hasBossBar()); when the
     * entity declares such a no-argument boolean method, its answer wins.
     */
    static String bossBar(Entity e) {
        for (String m : new String[]{"hasBossBar", "shouldShowBossBar", "showBossBar", "hasBossInfo"}) {
            try {
                java.lang.reflect.Method mt = e.getClass().getMethod(m);
                if (mt.getReturnType() == boolean.class && mt.getParameterCount() == 0 && !(Boolean) mt.invoke(e)) return null;
            } catch (NoSuchMethodException ignored) {
            } catch (Throwable ignored) { }
        }
        for (Class<?> c = e.getClass(); c != null && c != Entity.class && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !BossEvent.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Object v = f.get(e);
                    if (v instanceof BossEvent be) {
                        try { return be.getName().getString(); } catch (Throwable t) { return ""; }
                    }
                } catch (Throwable ignored) { }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ items
    static JsonObject item(Item item, Lang lang) {
        JsonObject o = new JsonObject();
        o.addProperty("id", id(item));
        ItemStack st = new ItemStack(item);
        String name = lang.name(item.getDescriptionId());
        if (name != null) o.addProperty("name", name);
        o.addProperty("class", item.getClass().getName());
        JsonArray kinds = new JsonArray();
        if (item instanceof SwordItem) kinds.add("sword");
        if (item instanceof AxeItem) kinds.add("axe");
        if (item instanceof PickaxeItem) kinds.add("pickaxe");
        if (item instanceof ShovelItem) kinds.add("shovel");
        if (item instanceof HoeItem) kinds.add("hoe");
        if (item instanceof DiggerItem) kinds.add("digger");
        if (item instanceof TieredItem) kinds.add("tiered");
        if (item instanceof ArmorItem) kinds.add("armor");
        if (item instanceof BowItem) kinds.add("bow");
        if (item instanceof CrossbowItem) kinds.add("crossbow");
        if (item instanceof ProjectileWeaponItem) kinds.add("ranged");
        if (item instanceof TridentItem) kinds.add("trident");
        if (item instanceof ShieldItem) kinds.add("shield");
        if (item instanceof ElytraItem) kinds.add("elytra");
        if (kinds.size() > 0) o.add("kinds", kinds);
        // every field on its own: one mod method that throws (e.g. an ArmorMaterial missing getName()) must not
        // cost the whole record
        JsonArray errs = new JsonArray();
        tryAdd(o, errs, "durability", () -> st.getMaxDamage());
        tryAdd(o, errs, "stack", () -> st.getMaxStackSize());
        tryAdd(o, errs, "rarity", () -> st.getRarity().name().toLowerCase());
        tryAdd(o, errs, "fireResistant", item::isFireResistant);
        tryAdd(o, errs, "enchantability", () -> item.getEnchantmentValue(st));
        if (item instanceof TieredItem ti) {
            JsonObject tier = new JsonObject();
            try {
                Tier t = ti.getTier();
                tryAdd(tier, errs, "name", () -> { ResourceLocation tn = TierSortingRegistry.getName(t); return tn != null ? tn.toString() : String.valueOf(t); });
                tryAdd(tier, errs, "level", t::getLevel);
                tryAdd(tier, errs, "uses", t::getUses);
                tryAdd(tier, errs, "speed", t::getSpeed);
                tryAdd(tier, errs, "attackBonus", t::getAttackDamageBonus);
                tryAdd(tier, errs, "enchantability", t::getEnchantmentValue);
                try { tier.add("repair", ingredient(t.getRepairIngredient())); } catch (Throwable th) { errs.add("tier.repair: " + th); }
            } catch (Throwable th) { errs.add("tier: " + th); }
            o.add("tier", tier);
        }
        if (item instanceof ArmorItem ai) {
            JsonObject a = new JsonObject();
            tryAdd(a, errs, "slot", () -> ai.getEquipmentSlot().getName());
            tryAdd(a, errs, "type", () -> ai.getType().getName());
            tryAdd(a, errs, "defense", ai::getDefense);
            tryAdd(a, errs, "toughness", ai::getToughness);
            try {
                ArmorMaterial m = ai.getMaterial();
                tryAdd(a, errs, "knockbackResistance", m::getKnockbackResistance);
                tryAdd(a, errs, "material", m::getName);
                try { a.add("repair", ingredient(m.getRepairIngredient())); } catch (Throwable th) { errs.add("armor.repair: " + th); }
            } catch (Throwable th) { errs.add("armor.material: " + th); }
            o.add("armor", a);
        }
        JsonObject mods = new JsonObject();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            Multimap<Attribute, AttributeModifier> mm;
            try { mm = st.getAttributeModifiers(slot); } catch (Throwable th) { errs.add("modifiers." + slot.getName() + ": " + th); continue; }
            if (mm == null || mm.isEmpty()) continue;
            JsonArray arr = new JsonArray();
            for (Map.Entry<Attribute, AttributeModifier> e : mm.entries()) {
                JsonObject m = new JsonObject();
                m.addProperty("attr", id(e.getKey()));
                m.addProperty("op", e.getValue().getOperation().name().toLowerCase());
                m.addProperty("amount", e.getValue().getAmount());
                arr.add(m);
            }
            mods.add(slot.getName(), arr);
        }
        if (mods.size() > 0) o.add("modifiers", mods);
        if (errs.size() > 0) o.add("errors", errs);
        return o;
    }

    private static void tryAdd(JsonObject o, JsonArray errs, String key, java.util.concurrent.Callable<Object> value) {
        try {
            Object v = value.call();
            if (v instanceof Number n) o.addProperty(key, n);
            else if (v instanceof Boolean b) o.addProperty(key, b);
            else if (v != null) o.addProperty(key, String.valueOf(v));
        } catch (Throwable th) {
            errs.add(key + ": " + th);
        }
    }

    static JsonArray ingredient(Ingredient ing) {
        JsonArray arr = new JsonArray();
        if (ing == null) return arr;
        Set<String> seen = new LinkedHashSet<>();
        try { for (ItemStack s : ing.getItems()) if (!s.isEmpty()) seen.add(id(s.getItem())); } catch (Throwable ignored) { }
        seen.forEach(arr::add);
        return arr;
    }

    // ------------------------------------------------------------------ recipes
    static JsonObject recipe(Recipe<?> r, RegistryAccess access) {
        JsonObject o = new JsonObject();
        o.addProperty("id", r.getId().toString());
        ResourceLocation type = ForgeRegistries.RECIPE_TYPES.getKey(r.getType());
        o.addProperty("type", type == null ? String.valueOf(r.getType()) : type.toString());
        ResourceLocation ser = ForgeRegistries.RECIPE_SERIALIZERS.getKey(r.getSerializer());
        if (ser != null) o.addProperty("serializer", ser.toString());
        try {
            ItemStack out = r.getResultItem(access);
            if (out != null && !out.isEmpty()) { o.addProperty("result", id(out.getItem())); o.addProperty("count", out.getCount()); }
        } catch (Throwable t) { o.addProperty("resultError", t.toString()); }
        // merge identical slots: [{items:[...], count:n}]
        Map<String, JsonObject> slots = new LinkedHashMap<>();
        try {
            for (Ingredient ing : r.getIngredients()) {
                if (ing == null || ing.isEmpty()) continue;
                JsonArray items = ingredient(ing);
                if (items.size() == 0) continue;
                String key = items.toString();
                JsonObject s = slots.get(key);
                if (s == null) { s = new JsonObject(); s.add("items", items); s.addProperty("count", 0); slots.put(key, s); }
                s.addProperty("count", s.get("count").getAsInt() + 1);
            }
        } catch (Throwable t) { o.addProperty("inputError", t.toString()); }
        if (r instanceof SmithingTransformRecipe sm) {
            for (Ingredient ing : new Ingredient[]{sm.template, sm.base, sm.addition}) {
                JsonArray items = ingredient(ing);
                if (items.size() == 0) continue;
                JsonObject s = new JsonObject(); s.add("items", items); s.addProperty("count", 1);
                slots.put(items.toString() + "#" + slots.size(), s);
            }
            o.add("smithingBase", ingredient(sm.base));
        }
        JsonArray inputs = new JsonArray();
        slots.values().forEach(inputs::add);
        o.add("inputs", inputs);
        return o;
    }

    /**
     * Inputs read from a recipe's datapack JSON, for recipe types whose class doesn't report its ingredients
     * (e.g. Ice and Fire's dragon forge): every "item" and "tag" reference outside the result is one input slot.
     */
    static JsonArray inputsFromJson(JsonElement json) {
        Map<String, JsonObject> slots = new LinkedHashMap<>();
        collectInputs(json, slots, false);
        JsonArray arr = new JsonArray();
        slots.values().forEach(arr::add);
        return arr;
    }

    private static void collectInputs(JsonElement el, Map<String, JsonObject> slots, boolean inResult) {
        if (el == null) return;
        if (el.isJsonArray()) { for (JsonElement x : el.getAsJsonArray()) collectInputs(x, slots, inResult); return; }
        if (!el.isJsonObject()) return;
        JsonObject o = el.getAsJsonObject();
        if (!inResult) {
            JsonArray items = new JsonArray();
            if (o.has("item") && o.get("item").isJsonPrimitive()) {
                String id = o.get("item").getAsString();
                if (ForgeRegistries.ITEMS.containsKey(new ResourceLocation(id))) items.add(id);
            } else if (o.has("tag") && o.get("tag").isJsonPrimitive()) {
                try {
                    TagKey<Item> key = TagKey.create(net.minecraft.core.registries.Registries.ITEM, new ResourceLocation(o.get("tag").getAsString()));
                    var tm = ForgeRegistries.ITEMS.tags();
                    if (tm != null) tm.getTag(key).forEach(i -> items.add(id(i)));
                } catch (Throwable ignored) { }
            }
            if (items.size() > 0) {
                String k = items.toString();
                JsonObject s = slots.get(k);
                if (s == null) { s = new JsonObject(); s.add("items", items); s.addProperty("count", 0); slots.put(k, s); }
                s.addProperty("count", s.get("count").getAsInt() + (o.has("count") && o.get("count").isJsonPrimitive() ? o.get("count").getAsInt() : 1));
                return;
            }
        }
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            String key = e.getKey();
            boolean result = inResult || key.equals("result") || key.equals("output") || key.equals("results") || key.equals("outputs");
            collectInputs(e.getValue(), slots, result);
        }
    }

    // ------------------------------------------------------------------ loot tables
    /** Item ids, item tags and nested tables referenced anywhere in a serialized loot table. */
    static JsonObject lootRefs(JsonElement table) {
        Set<String> items = new LinkedHashSet<>(), tags = new LinkedHashSet<>(), refs = new LinkedHashSet<>(), weak = new LinkedHashSet<>();
        walk(table, items, tags, refs, weak);
        weak.removeAll(items);
        JsonObject o = new JsonObject();
        o.add("items", arr(items));
        if (!tags.isEmpty()) {
            o.add("tags", arr(tags));
            Set<String> expanded = new LinkedHashSet<>();
            for (String t : tags) {
                try {
                    TagKey<Item> key = TagKey.create(net.minecraft.core.registries.Registries.ITEM, new ResourceLocation(t));
                    var tm = ForgeRegistries.ITEMS.tags();
                    if (tm != null) tm.getTag(key).forEach(i -> expanded.add(id(i)));
                } catch (Throwable ignored) { }
            }
            o.add("tagItems", arr(expanded));
        }
        if (!refs.isEmpty()) o.add("refs", arr(refs));
        if (!weak.isEmpty()) o.add("otherItemIds", arr(weak));
        return o;
    }

    private static void walk(JsonElement el, Set<String> items, Set<String> tags, Set<String> refs, Set<String> weak) {
        if (el == null) return;
        if (el.isJsonArray()) { for (JsonElement x : el.getAsJsonArray()) walk(x, items, tags, refs, weak); return; }
        if (!el.isJsonObject()) return;
        JsonObject o = el.getAsJsonObject();
        String type = o.has("type") && o.get("type").isJsonPrimitive() ? o.get("type").getAsString() : "";
        String name = o.has("name") && o.get("name").isJsonPrimitive() ? o.get("name").getAsString() : null;
        if (name != null) {
            if (type.equals("minecraft:item") || type.equals("item")) items.add(name);
            else if (type.equals("minecraft:tag") || type.equals("tag")) tags.add(name);
            else if (type.equals("minecraft:loot_table") || type.equals("loot_table")) refs.add(name);
        }
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            JsonElement v = e.getValue();
            if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) {
                String s = v.getAsString();
                if (s.indexOf(':') > 0 && !e.getKey().equals("type") && ResourceLocation.isValidResourceLocation(s)) {
                    ResourceLocation rl = new ResourceLocation(s);
                    if (ForgeRegistries.ITEMS.containsKey(rl) && !"minecraft:air".equals(s)) weak.add(s);
                }
            } else walk(v, items, tags, refs, weak);
        }
    }

    static JsonArray arr(Iterable<String> it) { JsonArray a = new JsonArray(); for (String s : it) a.add(s); return a; }

    static List<String> sortedKeys(Map<String, ?> m) { List<String> l = new ArrayList<>(m.keySet()); l.sort(null); return l; }
}
