package divine.unlocks.mixin;

import divine.unlocks.Loot;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Step 4 (Loot, E-10): while loot data loads, a loot entry built in code records whose code built it, so an entry a
 * locked mod's code added waits for that mod even when it gives a vanilla thing. Entries read from data files record
 * nothing (their file's pack says whose they are); nothing is recorded during play.
 */
@Mixin(LootPoolEntryContainer.class)
public abstract class LootPoolEntryContainerMixin implements Loot.Built {
    @Unique private Class<?>[] divine$builtBy;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void divine$recordBuilder(LootItemCondition[] conditions, CallbackInfo ci) {
        if (Loot.recording) this.divine$builtBy = Loot.builders();
    }

    @Override
    public Class<?>[] divine$builtBy() { return this.divine$builtBy; }
}
