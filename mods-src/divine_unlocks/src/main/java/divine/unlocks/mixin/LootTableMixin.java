package divine.unlocks.mixin;

import divine.unlocks.Loot;
import divine.unlocks.Nets;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.function.Consumer;

/**
 * Step 4 (Loot, Nets), on every loot table:
 * <ul>
 * <li>its pools, for Loot to judge their entries;</li>
 * <li>a stand-in: while a locked mod's version of this table is the one loaded, the version without that mod rolls
 * instead (the owner's answer 1). The table itself is left whole, so what other mods read of it (a recipe viewer's
 * loot pages) is the table as installed;</li>
 * <li>the safety net after the roll: what a roll produced, after the loot modifiers ran (Forge's and those other
 * mods attach at the end of the roll), is looked at once before anyone gets it. Hooked where the game takes that
 * result, so it sees what every other mod added.</li>
 * </ul>
 */
@Mixin(LootTable.class)
public abstract class LootTableMixin implements Loot.StandInHolder, Loot.Pools {
    @Shadow @Final private List<LootPool> pools;
    @Unique private LootTable divine$standInTable;

    @Shadow private ObjectArrayList<ItemStack> getRandomItems(LootContext context) { throw new AssertionError(); }

    @Shadow(remap = false) public abstract ResourceLocation getLootTableId(); // Forge's own method: not renamed

    @Override
    public List<LootPool> divine$pools() { return this.pools; }

    @Override
    public LootTable divine$standIn() { return this.divine$standInTable; }

    @Override
    public void divine$setStandIn(LootTable table) { this.divine$standInTable = table; }

    @Inject(method = "getRandomItemsRaw(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)V", at = @At("HEAD"), cancellable = true)
    private void divine$rollStandIn(LootContext context, Consumer<ItemStack> output, CallbackInfo ci) {
        LootTable standIn = this.divine$standInTable;
        if (standIn != null && standIn != (Object) this) {
            standIn.getRandomItemsRaw(context, output);
            ci.cancel();
        }
    }

    @Redirect(method = { "fill", "getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;J)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;",
            "getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;",
            "getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;JLjava/util/function/Consumer;)V",
            "getRandomItems(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)V" },
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItems(Lnet/minecraft/world/level/storage/loot/LootContext;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
    private ObjectArrayList<ItemStack> divine$net(LootTable self, LootContext context) {
        return Nets.afterRoll(this.getLootTableId(), this.getRandomItems(context));
    }
}
