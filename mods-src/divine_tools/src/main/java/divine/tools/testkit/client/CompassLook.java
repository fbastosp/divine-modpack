package divine.tools.testkit.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.item.ItemPropertyFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What a compass in the player's hand shows on the client (the client driver's step "compass": "explorer" or
 * "nature"; docs/guides/test-tools.md): the test's eyes for what only the client decides.
 * <ul>
 * <li><b>The needle</b>: the direction the compass's own item property ("angle", what its model turns by) gives, asked
 * once a tick for three seconds, as the game asks it to draw the item. A needle that points settles on one direction
 * while the player stands still ("steady"); one that points nowhere keeps moving ("wandering"). Judged on the last
 * half of the samples, by how far the needle travelled in them.</li>
 * <li><b>The numbers</b>: whether the compass's screen text would show coordinates and a distance (the item's own
 * shouldDisplayCoordinates, which that text asks).</li>
 * </ul>
 * Written for Explorer's Compass 1.4.0 and Nature's Compass 1.12.0; what can't be reached is said in the answer (C-32).
 * Threads: the client's thread (the driver's tick).
 */
final class CompassLook {
    private static final int SAMPLES = 60;
    private static final List<Float> SEEN = new ArrayList<>();

    private CompassLook() { }

    /** One tick of the step. Returns null while it still watches, then what it saw. */
    static String tick(Minecraft mc, String kind, int stepTick) {
        if (stepTick == 1) SEEN.clear();
        String id = kind.toLowerCase(Locale.ROOT).startsWith("n") ? "naturescompass" : "explorerscompass";
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(id, id));
        if (mc.player == null || mc.level == null || item == null) return "no player, no world or no " + id;
        ItemStack stack = mc.player.getMainHandItem();
        if (!stack.is(item)) return "no " + id + " in the player's main hand";
        ItemPropertyFunction angle = ItemProperties.getProperty(item, new ResourceLocation("angle"));
        if (angle == null) return id + " has no needle property";
        SEEN.add(angle.call(stack, mc.level, mc.player, 0));
        if (SEEN.size() < SAMPLES) return null;
        double travelled = 0;
        for (int i = SAMPLES / 2 + 1; i < SAMPLES; i++) {
            double step = Math.abs(SEEN.get(i) - SEEN.get(i - 1));
            travelled += Math.min(step, 1 - step); // the needle's turn is a circle: 0.99 to 0.01 is a small step
        }
        String needle = travelled < 0.03 ? "steady" : travelled > 0.15 ? "wandering" : "unclear";
        String numbers;
        try {
            Method shows = item.getClass().getMethod("shouldDisplayCoordinates", ItemStack.class);
            numbers = (Boolean) shows.invoke(item, stack) ? "shown" : "hidden";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            numbers = "unknown (" + ex + ")";
        }
        CompoundTag tag = stack.getTag();
        int state = tag == null ? 0 : tag.getInt("State");
        return String.format(Locale.ROOT, "%s in %s: needle %s (travelled %.3f of a turn in %d ticks), numbers %s, state %d", id,
                mc.level.dimension().location(), needle, travelled, SAMPLES - SAMPLES / 2 - 1, numbers, state);
    }
}
