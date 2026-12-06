package divine.unlocks.mixin;

import divine.unlocks.Loot;
import net.minecraft.world.level.storage.loot.entries.CompositeEntryBase;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Step 4 (Loot): the entries inside alternatives, groups and sequences, for Loot to judge. Read only. */
@Mixin(CompositeEntryBase.class)
public abstract class CompositeEntryBaseMixin implements Loot.Children {
    @Shadow @Final protected LootPoolEntryContainer[] children;

    @Override
    public LootPoolEntryContainer[] divine$children() { return this.children; }
}
