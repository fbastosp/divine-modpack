package divine.unlocks.mixin;

import divine.unlocks.Loot;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

/**
 * A pool's entries: read by step 4 (Loot) to judge them, and extended by loot by stage (LootByStage), which adds the
 * entries a stage brings to the pool once, after the loot has loaded (they stay out of rolls until their stage).
 */
@Mixin(LootPool.class)
public abstract class LootPoolMixin implements Loot.Entries {
    @Shadow @Final @Mutable LootPoolEntryContainer[] entries;

    @Override
    public LootPoolEntryContainer[] divine$entries() { return this.entries; }

    @Override
    public void divine$setEntries(LootPoolEntryContainer[] entries) { this.entries = entries; }
}
