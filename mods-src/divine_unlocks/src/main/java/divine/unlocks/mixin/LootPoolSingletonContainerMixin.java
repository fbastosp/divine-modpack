package divine.unlocks.mixin;

import divine.unlocks.Loot;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Step 4 (Loot): every single loot entry carries a mark, set when the stages change. A marked entry answers "no" to
 * the game's own "can this entry run?" when a pool expands its entries, so it is not among the candidates and its
 * weight isn't counted: the roll picks among the rest, as if it weren't there. Nothing is checked during the roll
 * but this one field.
 */
@Mixin(LootPoolSingletonContainer.class)
public abstract class LootPoolSingletonContainerMixin extends LootPoolEntryContainer implements Loot.Marked {
    @Unique private boolean divine$isLocked;

    protected LootPoolSingletonContainerMixin(LootItemCondition[] conditions) { super(conditions); }

    @Override
    public boolean divine$locked() { return this.divine$isLocked; }

    @Override
    public void divine$setLocked(boolean locked) { this.divine$isLocked = locked; }

    @Redirect(method = "expand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/storage/loot/entries/LootPoolSingletonContainer;canRun(Lnet/minecraft/world/level/storage/loot/LootContext;)Z"))
    private boolean divine$canRun(LootPoolSingletonContainer self, LootContext context) {
        return !this.divine$isLocked && this.canRun(context);
    }
}
