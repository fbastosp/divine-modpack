package divine.unlocks.mixin;

import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Loot by stage (LootByStage): which item a single item entry gives, to find the entries a stage removes or reweights. */
@Mixin(LootItem.class)
public interface LootItemAccessor {
    @Accessor("item")
    Item divine$item();
}
