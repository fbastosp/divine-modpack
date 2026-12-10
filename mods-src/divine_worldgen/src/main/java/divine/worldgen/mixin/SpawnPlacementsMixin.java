package divine.worldgen.mixin;

import divine.worldgen.ModScope;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While a mod's own spawn rule for its mob runs in a copy that allows the mod, the copy answers as the overworld (ModScope). */
@Mixin(SpawnPlacements.class)
public abstract class SpawnPlacementsMixin {
    @Inject(method = "checkSpawnRules", at = @At("HEAD"))
    private static void divine$ruleStarts(EntityType<?> type, ServerLevelAccessor level, MobSpawnType reason, BlockPos pos, RandomSource random, CallbackInfoReturnable<Boolean> cir) {
        divine.worldgen.Pairs.SPAWN_RULES.start();
        var id = ForgeRegistries.ENTITY_TYPES.getKey(type);
        ModScope.enterScope(level.getLevel().dimension(), id == null ? null : id.getNamespace());
    }

    @Inject(method = "checkSpawnRules", at = @At("RETURN"))
    private static void divine$ruleEnds(EntityType<?> type, ServerLevelAccessor level, MobSpawnType reason, BlockPos pos, RandomSource random, CallbackInfoReturnable<Boolean> cir) {
        divine.worldgen.Pairs.SPAWN_RULES.end();
        ModScope.exitScope();
    }
}
