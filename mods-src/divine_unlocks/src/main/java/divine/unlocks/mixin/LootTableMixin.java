package divine.unlocks.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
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
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.function.Consumer;

/**
 * Step 4 (Loot, Nets), on every loot table:
 * <ul>
 * <li>its pools, for Loot to judge their entries;</li>
 * <li>loot by stage (LootByStage): another table that rolls in its place while a stage is open, and a pool a stage
 * adds to it (its entries stay out of rolls until their stage);</li>
 * <li>a stand-in: while a locked mod's version of this table is the one loaded, the version without that mod rolls
 * instead (the owner's answer 1). The table itself is left whole, so what other mods read of it (a recipe viewer's
 * loot pages) is the table as installed;</li>
 * <li>the safety net after the roll: what a roll produced, after the loot modifiers ran (Forge's and those other
 * mods attach at the end of the roll), is looked at once before anyone gets it. Hooked where the game takes that
 * result, so it sees what every other mod added; it looks at the result the game's own call gave rather than replace
 * the call, so another mod looking at the same result chains with it (C-17).</li>
 * </ul>
 */
@Mixin(LootTable.class)
public abstract class LootTableMixin implements Loot.StandInHolder, Loot.Replaceable, Loot.Pools {
    @Shadow @Final @Mutable private List<LootPool> pools;
    @Unique private LootTable divine$replacementTable;
    /** how deep the replacements go on this thread now: a table replaced by one that is replaced in turn rolls at most a few hops */
    @Unique private static final ThreadLocal<int[]> DIVINE$HOPS = ThreadLocal.withInitial(() -> new int[1]);
    @Unique private LootTable divine$standInTable;

    @Shadow(remap = false) public abstract ResourceLocation getLootTableId(); // Forge's own method: not renamed

    @Override
    public List<LootPool> divine$pools() { return this.pools; }

    @Override
    public void divine$setPools(List<LootPool> pools) { this.pools = pools; }

    @Override
    public LootTable divine$replacement() { return this.divine$replacementTable; }

    @Override
    public void divine$setReplacement(LootTable table) { this.divine$replacementTable = table; }

    @Override
    public LootTable divine$standIn() { return this.divine$standInTable; }

    @Override
    public void divine$setStandIn(LootTable table) { this.divine$standInTable = table; }

    @Inject(method = "getRandomItemsRaw(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)V", at = @At("HEAD"), cancellable = true)
    private void divine$rollStandIn(LootContext context, Consumer<ItemStack> output, CallbackInfo ci) {
        // a stage's replacement first (loot by stage), then the version without a locked mod (answer 1)
        LootTable instead = this.divine$replacementTable != null ? this.divine$replacementTable : this.divine$standInTable;
        if (instead == null || instead == (Object) this) return;
        int[] hops = DIVINE$HOPS.get();
        if (hops[0] >= 4) return; // tables replacing each other in a circle: this one rolls its own pools
        hops[0]++;
        try { instead.getRandomItemsRaw(context, output); }
        finally { hops[0]--; }
        ci.cancel();
    }

    @ModifyExpressionValue(method = { "fill", "getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;J)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;",
            "getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;",
            "getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;JLjava/util/function/Consumer;)V",
            "getRandomItems(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)V" },
            require = 5, // one call in each of the five (D-053: every one must apply)
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItems(Lnet/minecraft/world/level/storage/loot/LootContext;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
    private ObjectArrayList<ItemStack> divine$net(ObjectArrayList<ItemStack> rolled) {
        return Nets.afterRoll(this.getLootTableId(), rolled);
    }
}
