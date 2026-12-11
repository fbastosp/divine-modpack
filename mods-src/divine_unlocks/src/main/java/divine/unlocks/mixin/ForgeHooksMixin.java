package divine.unlocks.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.unlocks.Loot;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifierManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Collection;

/**
 * Step 4 (Loot): the loot modifiers a roll runs are those Loot lets through (a locked mod's modifiers, and modifiers
 * that add something locked, are left out of the list), worked out when the stages change.
 */
@Mixin(value = ForgeHooks.class, remap = false)
public abstract class ForgeHooksMixin {
    /**
     * Around the call that asks Forge for its modifiers: the game's own call runs (and whatever another mod wrapped
     * around it), and Loot answers with its list worked out beforehand (C-17: a wrapper chains where a redirect would
     * have owned the call). Any thread that rolls loot.
     */
    @WrapOperation(method = "modifyLoot(Lnet/minecraft/resources/ResourceLocation;Lit/unimi/dsi/fastutil/objects/ObjectArrayList;Lnet/minecraft/world/level/storage/loot/LootContext;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;",
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/common/loot/LootModifierManager;getAllLootMods()Ljava/util/Collection;"), remap = false)
    private static Collection<IGlobalLootModifier> divine$openModifiers(LootModifierManager manager, Operation<Collection<IGlobalLootModifier>> original) {
        return Loot.modifiers(manager, original.call(manager));
    }
}
