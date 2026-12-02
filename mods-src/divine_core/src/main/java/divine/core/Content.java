package divine.core;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Which stage a thing belongs to (docs/proposals/divine-core.md, "What belongs to a stage"). The design gives each
 * stage what it opens: a whole mod by default, and single ids, patterns and tags placed independently of their mod.
 * The most specific rule wins: an exact id, then a pattern, then a tag, then the whole mod. "always" rules use the
 * same scale and mean "never locked". Anything no rule names is always available: vanilla stays as it is (D-032).
 * <p>
 * The same rules run on the server and on clients (the server sends them), so both agree on what doesn't exist yet.
 */
public final class Content {
    /** `stage` null: an "always available" rule. Exactly one of ns, exact, glob, tag is set. */
    record Rule(String stage, String ns, String exact, Pattern glob, String tag, int weight, String text) {
        static Rule parse(String stage, String s) {
            s = s.trim();
            if (s.startsWith("#")) return new Rule(stage, null, null, null, s.substring(1), 2, s);
            if (s.contains("*")) return new Rule(stage, null, null, Pattern.compile(Pattern.quote(s).replace("*", "\\E.*\\Q")), null, 3, s);
            if (s.contains(":")) return new Rule(stage, null, s, null, null, 4, s);
            return new Rule(stage, s, null, null, null, 1, s);
        }

        boolean matches(ResourceLocation id, Predicate<String> inTag) {
            if (ns != null) return ns.equals(id.getNamespace());
            if (exact != null) return exact.equals(id.toString());
            if (glob != null) return glob.matcher(id.toString()).matches();
            return inTag != null && inTag.test(tag);
        }
    }

    /** The rules in force and the open stages they are judged by; replaced as a whole when either changes. */
    private record State(List<Rule> rules, Set<String> open, Map<Item, Boolean> lockedItems) { }

    private static volatile State state = new State(List.of(), Set.of(), new IdentityHashMap<>());
    private static volatile int version;

    private Content() { }

    /** New rules (the config was read, or the server sent its own to this client). */
    static void setRules(List<Rule> rules) { state = new State(List.copyOf(rules), state.open(), new IdentityHashMap<>()); version++; }

    /** The open stages changed. */
    static void setOpen(Set<String> open) { state = new State(state.rules(), Set.copyOf(open), new IdentityHashMap<>()); version++; }

    static List<Rule> rules() { return state.rules(); }

    /** Goes up whenever what is locked may have changed. */
    public static int version() { return version; }

    /** The rule that decides for this id, or null when no rule names it. `inTag`: whether the thing is in a tag, or null if it has no tags (a recipe id). */
    static Rule ruleFor(ResourceLocation id, Predicate<String> inTag) {
        Rule best = null;
        for (Rule r : state.rules()) if ((best == null || r.weight() > best.weight()) && r.matches(id, inTag)) best = r;
        return best;
    }

    /** The stage this id belongs to, or null when it is always available. */
    public static String stageOf(ResourceLocation id, Predicate<String> inTag) {
        Rule r = ruleFor(id, inTag);
        return r == null ? null : r.stage();
    }

    /** Whether something with this id doesn't exist yet: it belongs to a stage that isn't open. For things without tags. */
    public static boolean locked(ResourceLocation id) {
        State s = state;
        Rule best = null;
        for (Rule r : s.rules()) if ((best == null || r.weight() > best.weight()) && r.matches(id, null)) best = r;
        return best != null && best.stage() != null && !s.open().contains(best.stage());
    }

    /** Whether this item doesn't exist yet. Remembered per item until the rules or the stages change. */
    @SuppressWarnings("deprecation")
    public static boolean locked(Item item) {
        State s = state;
        if (s.rules().isEmpty()) return false;
        Boolean known;
        synchronized (s.lockedItems()) { known = s.lockedItems().get(item); }
        if (known != null) return known;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        var holder = item.builtInRegistryHolder();
        Rule best = null;
        for (Rule r : s.rules())
            if ((best == null || r.weight() > best.weight())
                    && r.matches(id, tag -> holder.tags().anyMatch(t -> t.location().toString().equals(tag)))) best = r;
        boolean locked = best != null && best.stage() != null && !s.open().contains(best.stage());
        synchronized (s.lockedItems()) { s.lockedItems().put(item, locked); }
        return locked;
    }

    /**
     * Whether this stack doesn't exist yet: its item, or what it carries. A potion, a tipped arrow or an enchanted
     * book is a vanilla item holding a potion or an enchantment that may belong to a closed stage.
     */
    public static boolean locked(ItemStack stack) {
        if (stack.isEmpty() || state.rules().isEmpty()) return false;
        if (locked(stack.getItem())) return true;
        if (!stack.hasTag()) return false;
        try {
            net.minecraft.world.item.alchemy.Potion potion = net.minecraft.world.item.alchemy.PotionUtils.getPotion(stack);
            if (potion != net.minecraft.world.item.alchemy.Potions.EMPTY) {
                ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.POTIONS.getKey(potion);
                if (id != null && locked(id)) return true;
            }
            for (net.minecraft.world.item.enchantment.Enchantment e : net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantments(stack).keySet()) {
                ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ENCHANTMENTS.getKey(e);
                if (id != null && locked(id)) return true;
            }
        } catch (RuntimeException ex) {
            // a stack with data we can't read: judged by its item alone
        }
        return false;
    }

    /** Every item that doesn't exist yet. */
    public static List<Item> lockedItems() {
        List<Item> out = new ArrayList<>();
        if (state.rules().isEmpty()) return out;
        for (Item item : BuiltInRegistries.ITEM) if (locked(item)) out.add(item);
        return out;
    }
}
