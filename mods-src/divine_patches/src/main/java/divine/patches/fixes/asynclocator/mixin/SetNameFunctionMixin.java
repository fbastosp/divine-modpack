package divine.patches.fixes.asynclocator.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.patches.fixes.asynclocator.AsyncLocatorFixes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.functions.SetNameFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The loot function set_name (asynclocator_loot_names, asynclocator_stand_ins): Async Locator 1.3.0 takes its call to
 * setHoverName for itself (a @Redirect, its SetNameFunctionMixin) to keep the name of its stand-in maps for later, and by
 * mistake names nothing else (its issue #12, open since 2023). This wraps the same call (MixinExtras applies a wrap after
 * any redirect of the call, and wraps it: C-17), lets it run, and then names what it left unnamed, or writes a stand-in's
 * name into its search (AsyncLocatorFixes.named). A hook into the game's own code: it must apply (C-19); without Async
 * Locator installed it runs the game's call and nothing else. The server thread (loot is rolled there).
 */
@Mixin(SetNameFunction.class)
public abstract class SetNameFunctionMixin {
    @WrapOperation(method = "run", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;setHoverName(Lnet/minecraft/network/chat/Component;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack divine$nameKept(ItemStack stack, Component name, Operation<ItemStack> original) {
        ItemStack result = original.call(stack, name); // the game's call, or Async Locator's in its place
        AsyncLocatorFixes.named(stack, name);
        return result;
    }
}
