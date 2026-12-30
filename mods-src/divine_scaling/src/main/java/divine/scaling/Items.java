package divine.scaling;

import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import com.google.common.collect.Multimaps;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Items' own stats, from the design, the same from the first day to the last (D-039, D-040): what a weapon hits for and how
 * fast, what armour takes off, how long a thing lasts, or any stat an item gives, by its id. An item is asked for them in
 * two places of the game (mixin/ItemStackMixin), and once more for the bar of a worn one (mixin/ItemMixin); it answers what the
 * design makes of what its mod gave. Nothing is written into the item, so its tooltip, its bar and its use agree, and a stack
 * made before is as one made after.
 * docs/systems/scaling.md, section 4.4.
 * <p>
 * Which lines name which item is worked out when the settings or the #tags load. The game of a player elsewhere needs the
 * same answers (tooltips, how fast a sword is ready again): the server tells it the design's lines with the stages, and it
 * works out its own (C-13); in single player there is one table for both, and only the server writes it (C-02).
 * <p>
 * Threads: worked out on the server thread (or on the client's, told by a server elsewhere); asked from any, one finished
 * table (C-04).
 */
public final class Items {
    /**
     * The game's ids for a weapon's own damage and speed, which its tooltip shows with the player's counted in. The very objects:
     * the tooltip knows them by identity, and an equal one would show as "+4 Attack Damage". The game shows them only to a kind of item.
     */
    private static final class Main extends Item {
        static final UUID DAMAGE = BASE_ATTACK_DAMAGE_UUID, SPEED = BASE_ATTACK_SPEED_UUID;

        private Main() { super(new Properties()); } // never made
    }

    /** the name of a stat an item was given: whoever wears it, a mob as well, shows where it comes from */
    private static final String GIVEN = Change.NAME + " item";

    /** One stat of an item. {@code main}, {@code base}: ItemNumbers.changed. */
    private record Own(Attribute stat, Change change, UUID main, double base) { }

    /**
     * What the design makes of an item. {@code anew}: those of its stats it may be given without having them, only by a line that
     * names the item itself: a line for a whole mod that adds armour means the mod's armour, not every block and sword of it
     * held in the hand. {@code durability}: null when the design says nothing of it. {@code deeds}: of what it does beside its plain
     * hit (Deeds), by the design's word; null when nothing is said. {@code from}: every number, with its line.
     */
    record Strength(Map<Attribute, Own> stats, List<Own> anew, Change durability, Map<String, Change> deeds, Map<String, Strengths.Number> from) { }

    private static Strengths.Section lines = Strengths.Section.of(null, List.of());
    /** the lines as the settings hold them, for a player's game elsewhere */
    private static String text = "[]";
    private static volatile Map<Item, Strength> table = Map.of();
    /** what a server elsewhere told this game (client thread), or null: its table goes when it leaves */
    private static byte[] told;
    private static String lastChange = "never";

    private Items() { }

    // ------------------------------------------------------------------ the design's lines
    /** New settings (null: none). Worked out at the next work(). */
    static void settings(JsonElement items, List<String> problems) {
        lines = Strengths.items(items, problems);
        text = items == null ? "[]" : items.toString();
    }

    /** Which item gets what: new settings, or new #tags. */
    static void work(String why) {
        long t0 = System.nanoTime();
        table = of(lines, true);
        told = null;
        lastChange = table.size() + " item(s) named by the design, worked out in " + Math.round((System.nanoTime() - t0) / 1e5) / 10.0 + " ms (" + why + ")";
        if (!lines.rules().isEmpty()) DivineScaling.LOG.info("divine_scaling: {}", lastChange);
    }

    /** The server stopped (C-08). */
    static void forget() {
        table = Map.of();
        lastChange = "never";
    }

    @SuppressWarnings("deprecation")
    private static Map<Item, Strength> of(Strengths.Section section, boolean say) {
        if (section.rules().isEmpty()) return Map.of();
        Map<Item, Strength> out = new IdentityHashMap<>();
        Map<Strengths.Rule, Set<String>> does = new IdentityHashMap<>(); // a line that names some item -> what of it one of them has
        AttributeSupplier player = DefaultAttributes.getSupplier(EntityType.PLAYER);
        for (Item item : ForgeRegistries.ITEMS) {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
            Set<String> tags = item.builtInRegistryHolder().tags().map(t -> t.location().toString()).collect(Collectors.toSet());
            List<Strengths.Rule> naming = section.naming(id, tags::contains);
            if (naming.isEmpty()) continue;
            for (Strengths.Rule r : naming) {
                Set<String> known = does.computeIfAbsent(r, k -> new HashSet<>());
                if (say) for (String stat : r.gives().keySet()) if (!known.contains(stat) && has(item, stat, r)) known.add(stat);
            }
            Map<String, Strengths.Number> from = Strengths.inForce(List.of(section), s -> naming, null);
            Map<Attribute, Own> stats = new IdentityHashMap<>();
            List<Own> anew = new ArrayList<>();
            Change durability = null;
            Map<String, Change> deeds = new HashMap<>();
            for (Map.Entry<String, Strengths.Number> e : from.entrySet()) {
                Change c = e.getValue().change();
                if (c.nothing()) continue;
                if (e.getKey().equals(Strengths.DURABILITY)) { durability = c; continue; }
                if (Strengths.DEEDS.contains(e.getKey())) { deeds.put(e.getKey(), c); continue; }
                Attribute stat = Mobs.statOf(e.getKey());
                if (stat == null) continue; // said below
                boolean shown = stat == Attributes.ATTACK_DAMAGE || stat == Attributes.ATTACK_SPEED;
                Own own = new Own(stat, c, stat == Attributes.ATTACK_SPEED ? Main.SPEED : Main.DAMAGE, shown && player.hasAttribute(stat) ? player.getBaseValue(stat) : 0);
                stats.put(stat, own);
                if (c.adds() && e.getValue().rule().target().rule().exact() != null) anew.add(own);
            }
            out.put(item, new Strength(Collections.unmodifiableMap(stats), List.copyOf(anew), durability, deeds.isEmpty() ? null : Map.copyOf(deeds), from));
        }
        if (say) for (Strengths.Rule r : section.rules()) {
            Set<String> known = does.get(r);
            if (known == null) {
                DivineScaling.LOG.warn("divine_scaling: items, {}: no item is called that{}", r.text(), Mobs.missing(r));
                continue;
            }
            for (String stat : r.gives().keySet()) if (!known.contains(stat))
                DivineScaling.LOG.warn("divine_scaling: items, {}: none of the items it names has {}{}", r.text(), stat, stat.equals(Strengths.DURABILITY) || Mobs.statOf(stat) != null ? "" : " (the game knows no such stat)");
        }
        return Collections.unmodifiableMap(out);
    }

    /**
     * Whether a line does something to this item with what it says of this stat: the item has it, as its mod made it, or is given
     * it. What an item does (its power, a wait) can't be told beforehand: taken as had.
     */
    private static boolean has(Item item, String stat, Strengths.Rule line) {
        if (Strengths.DEEDS.contains(stat)) return true;
        try {
            ItemStack stack = new ItemStack(item);
            if (stat.equals(Strengths.DURABILITY)) return item.getMaxDamage(stack) > 0;
            Attribute a = Mobs.statOf(stat);
            if (a == null) return false;
            if (line.gives().get(stat).adds() && line.target().rule().exact() != null) return true;
            for (EquipmentSlot slot : EquipmentSlot.values()) // past our own say in it (ItemStackMixin)
                if (ForgeHooks.getAttributeModifiers(stack, slot, item.getAttributeModifiers(slot, stack)).containsKey(a)) return true;
            return false;
        } catch (RuntimeException | LinkageError ex) { // another mod's item that can't be asked here: no reason to complain of the line
            DivineScaling.LOG.debug("divine_scaling: {} could not be asked for its stats", item, ex);
            return true;
        }
    }

    // ------------------------------------------------------------------ what the game asks
    /** What a stack gives to whoever wears or holds it there, after every other mod's say in it. The order stays: it is the tooltip's. */
    public static Multimap<Attribute, AttributeModifier> modifiers(ItemStack stack, EquipmentSlot slot, Multimap<Attribute, AttributeModifier> given) {
        Strength s = table.get(stack.getItem());
        if (s == null || s.stats().isEmpty() || given.isEmpty() && s.anew().isEmpty()) return given; // most items, most slots
        Multimap<Attribute, AttributeModifier> out = LinkedHashMultimap.create();
        for (Attribute stat : given.keySet()) {
            Own own = s.stats().get(stat);
            List<AttributeModifier> now = List.copyOf(given.get(stat));
            out.putAll(stat, own == null ? now : ItemNumbers.changed(now, own.change(), own.base(), own.main()));
        }
        for (Own own : s.anew()) { // given a stat it doesn't have: where it is worn or held
            if (slot != LivingEntity.getEquipmentSlotForItem(stack) || ItemNumbers.firstToAdd(List.copyOf(given.get(own.stat())), own.main()) != null) continue;
            // a stat's modifiers are told apart by their ids: two pieces of armour that both add armour need two
            UUID id = own.base() != 0 && slot == EquipmentSlot.MAINHAND ? own.main() : UUID.nameUUIDFromBytes((Change.NAME + slot.getName() + own.stat().getDescriptionId()).getBytes(StandardCharsets.UTF_8));
            out.put(own.stat(), new AttributeModifier(id, GIVEN, own.change().amount(), AttributeModifier.Operation.ADDITION));
        }
        return Multimaps.unmodifiableMultimap(out);
    }

    /** How many uses a stack has. */
    public static int durability(ItemStack stack, int given) {
        Strength s = table.get(stack.getItem());
        return s == null || s.durability() == null ? given : ItemNumbers.durability(given, s.durability());
    }

    static Strength of(Item item) { return table.get(item); }

    /** What the design says of what an item does beside its plain hit, by kind of deed, or null. */
    static Map<String, Change> deeds(Item item) {
        Strength s = table.get(item);
        return s == null ? null : s.deeds();
    }

    /** How long an item takes to be ready again after its use, in ticks. The server's own list; it tells the player's game. */
    public static int cooldown(Item item, int given) {
        Map<String, Change> its = deeds(item);
        Change number = its == null ? null : its.get(Deeds.COOLDOWN);
        return number == null || given <= 0 ? given : Deeds.lasting(given, number);
    }

    // ------------------------------------------------------------------ a player's game elsewhere
    /** The format of what is told, its first byte: a game with another build of this mod refuses it (C-14). 1: the lines on items as the settings hold them, packed. */
    private static final int FORMAT = 1;
    /** the most text a game unpacks: a server is not trusted with its memory (C-15) */
    private static final int MOST = 8_000_000;

    /** What a player's game is told: the design's lines on items, packed (a long design is many lines). */
    static byte[] tell() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(FORMAT);
        try (GZIPOutputStream z = new GZIPOutputStream(out)) { z.write(text.getBytes(StandardCharsets.UTF_8)); }
        catch (IOException ex) { throw new IllegalStateException("packing in memory", ex); }
        return out.toByteArray();
    }

    private static Map<Item, Strength> unpack(byte[] data) {
        try {
            if (data.length == 0 || data[0] != FORMAT) throw new IOException("told in another format than " + FORMAT + ": another build of this mod");
            byte[] plain;
            try (GZIPInputStream z = new GZIPInputStream(new ByteArrayInputStream(data, 1, data.length - 1))) { plain = z.readNBytes(MOST + 1); }
            if (plain.length > MOST) throw new IOException("more than " + MOST + " bytes of lines");
            return of(Strengths.items(JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)), new ArrayList<>()), false);
        } catch (IOException | RuntimeException ex) {
            DivineScaling.LOG.error("divine_scaling: could not read what the server says of items; they show as their mods made them", ex);
            return Map.of();
        }
    }

    /** Client thread, from a server elsewhere: its lines become this game's. */
    static void hear(byte[] data) {
        table = unpack(data);
        told = data;
    }

    /**
     * Client thread: #tags came from a server. At joining they come after what is told, so that the lines that name a #tag
     * found nothing yet: worked out once more. In single player nothing was told: the server's own table is both sides'.
     */
    public static void tagsCame() { if (told != null) table = unpack(told); }

    /** Client thread: this game left a server elsewhere. */
    public static void leave() {
        if (told == null) return; // its own server's table: that one clears it (C-02)
        told = null;
        table = Map.of();
    }

    /** For the test: whether a game that is only told would answer the same as this one. */
    static String compareTold() {
        byte[] data = tell();
        Map<Item, Strength> theirs = unpack(data);
        Map<String, String> differ = new TreeMap<>();
        for (Item i : ForgeRegistries.ITEMS) {
            Strength a = table.get(i), b = theirs.get(i);
            boolean same = a == null || b == null ? a == b : java.util.Objects.equals(a.durability(), b.durability()) && a.anew().equals(b.anew()) && java.util.Objects.equals(a.deeds(), b.deeds())
                    && new HashMap<>(a.stats()).equals(new HashMap<>(b.stats())); // by what they say, not which objects say it
            if (!same) differ.put(String.valueOf(ForgeRegistries.ITEMS.getKey(i)), a + " / " + b);
        }
        return "a game told by this server (" + data.length + " bytes) answers " + (differ.isEmpty() ? "the same for all " + theirs.size() + " items the design names" : "differently for " + differ);
    }

    static String summary() { return lastChange; }
}
