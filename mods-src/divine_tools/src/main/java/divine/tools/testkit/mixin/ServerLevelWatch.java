package divine.tools.testkit.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.tools.testkit.StrengthPowers;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

/** An explosion, how big: as it is asked for (LivingEntityWatch). How it comes out is read of Forge's event for one that starts (StrengthPowers). */
@Mixin(value = ServerLevel.class, priority = 2000)
public abstract class ServerLevelWatch {
    @WrapMethod(method = "explode")
    private Explosion divine_tools$asked(Entity source, DamageSource damage, ExplosionDamageCalculator sums, double x, double y, double z, float radius, boolean fire, Level.ExplosionInteraction blocks, Operation<Explosion> original) {
        if (!StrengthPowers.explosionAsked(source, damage, x, y, z, radius)) return original.call(source, damage, sums, x, y, z, radius, fire, blocks);
        try { return original.call(source, damage, sums, x, y, z, radius, fire, blocks); } finally { StrengthPowers.done(); }
    }
}
