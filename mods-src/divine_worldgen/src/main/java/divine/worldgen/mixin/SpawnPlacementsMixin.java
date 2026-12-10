package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.worldgen.ModScope;
import divine.worldgen.Pairs;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;

/** While a mod's own spawn rule for its mob runs in a copy that allows the mod, the copy answers as the overworld (ModScope). */
@Mixin(SpawnPlacements.class)
public abstract class SpawnPlacementsMixin {
    /**
     * Around the whole question, so the scope is closed whatever leaves the method (C-06). The server thread (ordinary
     * spawning) and world generation threads (animals placed with new land).
     */
    @WrapMethod(method = "checkSpawnRules")
    private static boolean divine$inScope(EntityType<?> type, ServerLevelAccessor level, MobSpawnType reason, BlockPos pos, RandomSource random,
                                          Operation<Boolean> original) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(type);
        Pairs.SPAWN_RULES.start();
        ModScope.enterScope(level.getLevel().dimension(), id == null ? null : id.getNamespace());
        try {
            return original.call(type, level, reason, pos, random);
        } finally {
            ModScope.exitScope();
            Pairs.SPAWN_RULES.end();
        }
    }
}
