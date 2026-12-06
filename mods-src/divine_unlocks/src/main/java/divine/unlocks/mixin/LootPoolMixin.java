package divine.unlocks.mixin;

import divine.unlocks.Loot;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Step 4 (Loot): a pool's entries, for Loot to judge. Read only. */
@Mixin(LootPool.class)
public abstract class LootPoolMixin implements Loot.Entries {
    @Shadow @Final LootPoolEntryContainer[] entries;

    @Override
    public LootPoolEntryContainer[] divine$entries() { return this.entries; }
}
