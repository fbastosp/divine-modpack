package divine.tools.testkit;

import com.google.common.collect.Multimap;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Items' own stats as the game has them (step 5, divine_scaling), for tools\StrengthTest.java. Nothing here asks the mod
 * under test.
 * <ul>
 * <li>items LABEL: every item: how many uses, what it gives in each slot, in the order the game hands it out, and its bar once half worn.</li>
 * <li>wield PLAYER LABEL: the test player holds some and hits a villager with each, rested; wears others; uses one up.</li>
 * </ul>
 * Server thread.
 */
final class StrengthItems {
    private static final List<String> HELD = List.of("minecraft:diamond_sword", "minecraft:iron_sword", "minecraft:stick", "minecraft:stone_pickaxe");
    private static final Map<EquipmentSlot, String> WORN = Map.of(EquipmentSlot.CHEST, "minecraft:netherite_chestplate", EquipmentSlot.HEAD, "minecraft:golden_helmet", EquipmentSlot.FEET, "minecraft:iron_boots");

    private static ServerPlayer player;
    private static String label;
    private static int step, wait;
    private static JsonObject record;
    private static Villager target;

    private StrengthItems() { }

    static boolean busy() { return player != null; }

    static void forget() { player = null; record = null; target = null; }

    static String dump(String name) {
        JsonArray out = new JsonArray();
        for (Item item : ForgeRegistries.ITEMS) {
            JsonObject o = new JsonObject();
            o.addProperty("id", String.valueOf(ForgeRegistries.ITEMS.getKey(item)));
            JsonArray tags = new JsonArray();
            item.builtInRegistryHolder().tags().forEach(t -> tags.add(t.location().toString()));
            o.add("tags", tags);
            try {
                ItemStack stack = new ItemStack(item);
                o.addProperty("uses", stack.getMaxDamage());
                o.addProperty("home", LivingEntity.getEquipmentSlotForItem(stack).getName());
                JsonObject slots = new JsonObject();
                for (EquipmentSlot s : EquipmentSlot.values()) {
                    Multimap<Attribute, AttributeModifier> given = stack.getAttributeModifiers(s);
                    if (given.isEmpty()) continue;
                    JsonArray l = new JsonArray();
                    given.entries().forEach(e -> {
                        JsonArray m = new JsonArray();
                        m.add(String.valueOf(ForgeRegistries.ATTRIBUTES.getKey(e.getKey())));
                        m.add(e.getValue().getId().toString());
                        m.add(e.getValue().getName());
                        m.add(e.getValue().getOperation().name());
                        m.add(e.getValue().getAmount());
                        l.add(m);
                    });
                    slots.add(s.getName(), l);
                }
                if (slots.size() > 0) o.add("slots", slots);
                if (stack.getMaxDamage() > 1) { // half worn: how long the game draws its bar (13 when new)
                    stack.setDamageValue(stack.getMaxDamage() / 2);
                    o.addProperty("bar", stack.getBarWidth());
                }
            } catch (RuntimeException | LinkageError ex) { o.addProperty("error", ex.toString()); }
            out.add(o);
        }
        JsonObject root = new JsonObject();
        root.add("items", out);
        return "items: " + StrengthChecks.write(name + "-items", root, out.size() + " items") + "; " + cost();
    }

    /** What the game's two questions to a stack cost here: the quickest of five rounds over every item. */
    private static String cost() {
        List<ItemStack> all = new ArrayList<>();
        for (Item i : ForgeRegistries.ITEMS) {
            try {
                ItemStack s = new ItemStack(i);
                s.getMaxDamage();
                s.getAttributeModifiers(EquipmentSlot.MAINHAND);
                all.add(s);
            } catch (RuntimeException | LinkageError ex) { } // its error is in the list above
        }
        double uses = Double.MAX_VALUE, stats = Double.MAX_VALUE;
        long sum = 0;
        for (int round = 0; round < 5; round++) {
            long t = System.nanoTime();
            for (int n = 0; n < 20; n++) for (ItemStack s : all) sum += s.getMaxDamage();
            uses = Math.min(uses, (System.nanoTime() - t) / 20.0 / all.size());
            t = System.nanoTime();
            for (int n = 0; n < 4; n++) for (ItemStack s : all) sum += s.getAttributeModifiers(EquipmentSlot.MAINHAND).size();
            stats = Math.min(stats, (System.nanoTime() - t) / 4.0 / all.size());
        }
        return String.format(java.util.Locale.ROOT, "asked for its uses, a stack takes %.0f ns; for what it gives in the hand, %.0f ns%s", uses, stats, sum == 0 ? "" : " (the quickest of 5 rounds)");
    }

    static String wield(ServerPlayer p, String name) {
        if (busy()) return "busy: wield";
        player = p;
        label = name;
        step = 0;
        wait = 0;
        record = new JsonObject();
        return p.getGameProfile().getName() + " tries " + HELD + " and wears " + WORN.values();
    }

    static void tick() {
        if (player == null || --wait > 0) return;
        ServerLevel level = player.serverLevel();
        if (step > 0 && step <= HELD.size()) { // held for two seconds: rested, and the game has counted it in
            JsonObject o = new JsonObject();
            o.addProperty("damage", player.getAttributeValue(Attributes.ATTACK_DAMAGE));
            o.addProperty("speed", player.getAttributeValue(Attributes.ATTACK_SPEED));
            o.addProperty("rested", player.getAttackStrengthScale(0.5F));
            target = EntityType.VILLAGER.create(level);
            if (target != null) {
                target.moveTo(player.getX() + 1.5, player.getY(), player.getZ(), 0, 0);
                target.setNoAi(true);
                level.addFreshEntity(target);
                player.setOnGround(true);
                player.fallDistance = 0;
                float before = target.getHealth();
                player.attack(target);
                o.addProperty("took", before - Math.max(0, target.getHealth()));
                target.discard();
            }
            record.add(HELD.get(step - 1), o);
        }
        if (step < HELD.size()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, make(HELD.get(step++)));
            wait = 40;
            return;
        }
        if (step == HELD.size()) {
            step++;
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            WORN.forEach((slot, id) -> player.setItemSlot(slot, make(id)));
            wait = 5;
            return;
        }
        JsonObject o = new JsonObject();
        for (Attribute a : List.of(Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS, Attributes.KNOCKBACK_RESISTANCE, Attributes.MAX_HEALTH))
            o.addProperty(String.valueOf(ForgeRegistries.ATTRIBUTES.getKey(a)), player.getAttributeValue(a));
        record.add("worn", o);
        WORN.keySet().forEach(slot -> player.setItemSlot(slot, ItemStack.EMPTY));
        ItemStack wood = make("minecraft:wooden_sword");
        int uses = 0;
        while (!wood.isEmpty() && uses < 100_000) { wood.hurtAndBreak(1, player, x -> { }); uses++; }
        record.addProperty("wooden_sword_uses", uses);
        StrengthChecks.said = "wield: " + StrengthChecks.write(label + "-wield", record, "a wooden sword lasted " + uses + " uses");
        forget();
    }

    private static ItemStack make(String id) { return new ItemStack(ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(id))); }
}
