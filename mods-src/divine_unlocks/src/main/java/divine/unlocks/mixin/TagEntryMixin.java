package divine.unlocks.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import divine.unlocks.Loot;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.entries.TagEntry;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Step 4 (Loot): a "tag" loot entry gives an item of a tag (or all of them). The tag's items that don't exist yet are
 * left out when the entry is rolled (a lookup in what Loot remembers per tag), and an entry with a mark doesn't run.
 * Both hooks adjust what the game's own call gave, so another mod doing the same chains with them (C-17). Any thread
 * that rolls loot.
 */
@Mixin(TagEntry.class)
public abstract class TagEntryMixin extends LootPoolSingletonContainer {
    @Shadow @Final private TagKey<Item> tag;

    protected TagEntryMixin(int weight, int quality, LootItemCondition[] conditions, LootItemFunction[] functions) { super(weight, quality, conditions, functions); }

    @ModifyExpressionValue(method = "expandTag", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/storage/loot/entries/TagEntry;canRun(Lnet/minecraft/world/level/storage/loot/LootContext;)Z"))
    private boolean divine$canRun(boolean canRun) {
        return canRun && !((Loot.Marked) (Object) this).divine$locked();
    }

    /** One call in each of the two methods (D-053: both must apply). */
    @ModifyExpressionValue(method = { "expandTag", "createItemStack" }, require = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/DefaultedRegistry;getTagOrEmpty(Lnet/minecraft/tags/TagKey;)Ljava/lang/Iterable;"))
    private Iterable<Holder<Item>> divine$openItems(Iterable<Holder<Item>> items) {
        return Loot.tagItems(items, this.tag);
    }
}
