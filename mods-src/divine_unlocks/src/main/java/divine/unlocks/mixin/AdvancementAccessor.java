package divine.unlocks.mixin;

import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.DisplayInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.Set;

/**
 * Step 8 (Advancements): what an advancement shows, what it hangs from and what hangs from it, set again in the game's own
 * object when the stages change. The object stays the one everybody holds (players' progress, the goals being
 * watched, other mods), so nothing else has to be told. Server thread.
 */
@Mixin(Advancement.class)
public interface AdvancementAccessor {
    @Mutable @Accessor("display")
    void divine$setDisplay(DisplayInfo display);

    @Mutable @Accessor("parent")
    void divine$setParent(Advancement parent);

    @Accessor("children")
    Set<Advancement> divine$children();

    /** What it asks for (Functions, rule 2): nothing while the function it runs has nothing in it. */
    @Mutable @Accessor("criteria")
    void divine$setCriteria(Map<String, Criterion> criteria);

    @Mutable @Accessor("requirements")
    void divine$setRequirements(String[][] requirements);
}
