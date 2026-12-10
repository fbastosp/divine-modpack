package divine.unlocks.mixin;

import divine.unlocks.Loot;
import net.minecraft.core.DefaultedRegistry;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.entries.TagEntry;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Step 4 (Loot): a "tag" loot entry gives an item of a tag (or all of them). The tag's items that don't exist yet are
 * left out when the entry is rolled (a lookup in what Loot remembers per tag), and an entry with a mark doesn't run.
 */
@Mixin(TagEntry.class)
public abstract class TagEntryMixin extends LootPoolSingletonContainer {
    protected TagEntryMixin(int weight, int quality, LootItemCondition[] conditions, LootItemFunction[] functions) { super(weight, quality, conditions, functions); }

    @Redirect(method = "expandTag", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/storage/loot/entries/TagEntry;canRun(Lnet/minecraft/world/level/storage/loot/LootContext;)Z"))
    private boolean divine$canRun(TagEntry self, LootContext context) {
        return !((Loot.Marked) (Object) this).divine$locked() && this.canRun(context);
    }

    @Redirect(method = { "expandTag", "createItemStack" }, require = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/DefaultedRegistry;getTagOrEmpty(Lnet/minecraft/tags/TagKey;)Ljava/lang/Iterable;"))
    private Iterable<Holder<Item>> divine$openItems(DefaultedRegistry<Item> registry, TagKey<Item> tag) {
        return Loot.tagItems(registry.getTagOrEmpty(tag), tag);
    }
}
