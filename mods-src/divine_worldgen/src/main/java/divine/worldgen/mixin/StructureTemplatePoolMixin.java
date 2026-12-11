package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import divine.worldgen.ModScope;
import divine.worldgen.Rules;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mods add their own pieces to other structures' piece pools in code (Waystones puts a waystone in vanilla's
 * villages), and the rules see the village as vanilla (D-029). While a structure is laid out for a dimension, each
 * pool is read without the pieces of mods the rules keep out there, before the game shuffles or picks, so the
 * structure comes out as it would without those mods.
 */
@Mixin(StructureTemplatePool.class)
public abstract class StructureTemplatePoolMixin {
    @Shadow @Final private ObjectArrayList<StructurePoolElement> templates;

    /** the mods (other than vanilla) with pieces in this pool; null until first asked */
    @Unique private volatile String[] divine$mods;
    @Unique private volatile int divine$version = -1;
    @Unique private final Map<ResourceKey<Level>, ObjectArrayList<StructurePoolElement>> divine$byDimension = new ConcurrentHashMap<>();

    @Unique
    private static String divine$modOf(StructurePoolElement e) {
        if (!(e instanceof SinglePoolElement)) return null;
        Optional<ResourceLocation> id = ((SinglePoolElementAccessor) e).divine$template().left();
        return id.map(ResourceLocation::getNamespace).orElse(null);
    }

    /**
     * The pieces to pick from: {@code given} is what the game read (its own list, unless another mod's hook on the same
     * read handed it another). The game's own list is judged once per dimension and remembered; another mod's is judged
     * as it comes. World generation threads.
     */
    @Unique
    private ObjectArrayList<StructurePoolElement> divine$allowed(ObjectArrayList<StructurePoolElement> given) {
        ResourceKey<Level> dim = ModScope.layoutDimension();
        if (dim == null || !Rules.active()) return given;
        if (given != templates) {
            ObjectArrayList<StructurePoolElement> kept = new ObjectArrayList<>();
            for (StructurePoolElement e : given) { String m = divine$modOf(e); if (m == null || !ModScope.piecesLeftOut(dim, m)) kept.add(e); }
            return kept.isEmpty() || kept.size() == given.size() ? given : kept;
        }
        String[] mods = divine$mods;
        if (mods == null) {
            java.util.Set<String> seen = new java.util.TreeSet<>();
            for (StructurePoolElement e : templates) { String m = divine$modOf(e); if (m != null && !"minecraft".equals(m)) seen.add(m); }
            divine$mods = mods = seen.toArray(new String[0]);
        }
        if (mods.length == 0) return templates;
        if (divine$version != Rules.version) { divine$byDimension.clear(); divine$version = Rules.version; }
        ObjectArrayList<StructurePoolElement> out = divine$byDimension.get(dim);
        if (out == null) {
            out = templates;
            boolean any = false;
            for (String m : mods) if (ModScope.piecesLeftOut(dim, m)) { any = true; break; }
            if (any) {
                ObjectArrayList<StructurePoolElement> kept = new ObjectArrayList<>();
                for (StructurePoolElement e : templates) { String m = divine$modOf(e); if (m == null || !ModScope.piecesLeftOut(dim, m)) kept.add(e); }
                if (!kept.isEmpty()) out = kept; // a pool of nothing but such pieces is its mod's own: the structure itself is gated
            }
            divine$byDimension.put(dim, out);
        }
        return out;
    }

    /** What the method read from the pool's list, adjusted: another mod adjusting the same read chains with this (C-17). */
    @ModifyExpressionValue(method = "getRandomTemplate", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/levelgen/structure/pools/StructureTemplatePool;templates:Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
    private ObjectArrayList<StructurePoolElement> divine$pickFromAllowed(ObjectArrayList<StructurePoolElement> read) { return divine$allowed(read); }

    @ModifyExpressionValue(method = "getShuffledTemplates", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/levelgen/structure/pools/StructureTemplatePool;templates:Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
    private ObjectArrayList<StructurePoolElement> divine$shuffleAllowed(ObjectArrayList<StructurePoolElement> read) { return divine$allowed(read); }
}
