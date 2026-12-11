package divine.unlocks.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import divine.unlocks.Loot;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Every single loot entry carries two marks, set when the stages change, never during a roll:
 * <ul>
 * <li>step 4 (Loot): locked, it holds something that doesn't exist yet;</li>
 * <li>loot by stage (LootByStage): closed, the stage that brings it isn't open yet, or a stage that takes it away is.</li>
 * </ul>
 * A marked entry answers "no" to the game's own "can this entry run?" when a pool expands its entries, so it is not
 * among the candidates and its weight isn't counted: the roll picks among the rest, as if it weren't there. Loot by
 * stage can also change an entry's weight while a stage is open (the original is kept and put back).
 */
@Mixin(LootPoolSingletonContainer.class)
public abstract class LootPoolSingletonContainerMixin extends LootPoolEntryContainer implements Loot.Marked, Loot.Gated, Loot.Weighted {
    @Shadow @Final @Mutable protected int weight;
    @Unique private boolean divine$isLocked;
    @Unique private boolean divine$isClosed;

    protected LootPoolSingletonContainerMixin(LootItemCondition[] conditions) { super(conditions); }

    @Override
    public boolean divine$locked() { return this.divine$isLocked; }

    @Override
    public void divine$setLocked(boolean locked) { this.divine$isLocked = locked; }

    @Override
    public boolean divine$closed() { return this.divine$isClosed; }

    @Override
    public void divine$setClosed(boolean closed) { this.divine$isClosed = closed; }

    @Override
    public int divine$weight() { return this.weight; }

    @Override
    public void divine$setWeight(int weight) { this.weight = weight; }

    /**
     * The game's own answer to "can this entry run?", and no when the entry carries a mark. It adjusts the answer
     * rather than replace the question, so another mod doing the same chains with it (C-17). Two field reads per
     * entry of a pool when a roll expands it. Any thread that rolls loot.
     */
    @ModifyExpressionValue(method = "expand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/storage/loot/entries/LootPoolSingletonContainer;canRun(Lnet/minecraft/world/level/storage/loot/LootContext;)Z"))
    private boolean divine$canRun(boolean canRun) {
        return canRun && !this.divine$isLocked && !this.divine$isClosed;
    }
}
