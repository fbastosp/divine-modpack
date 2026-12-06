package divine.unlocks.mixin;

import divine.unlocks.Loot;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifierManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Map;

/** Step 4 (Loot): Forge's loot modifiers with their ids, for Loot to judge. Read only. */
@Mixin(value = LootModifierManager.class, remap = false)
public abstract class LootModifierManagerMixin implements Loot.Modifiers {
    @Shadow(remap = false) private Map<ResourceLocation, IGlobalLootModifier> registeredLootModifiers;

    @Override
    public Map<ResourceLocation, IGlobalLootModifier> divine$modifiers() { return this.registeredLootModifiers; }
}
