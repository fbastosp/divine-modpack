package divine.unlocks.mixin;

import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.server.PlayerAdvancements;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Map;
import java.util.Set;

/** Step 8 (Advancements.tell): what a player's game has been told, so that it can be told anew as when the player joins. Server thread. */
@Mixin(PlayerAdvancements.class)
public interface PlayerAdvancementsAccessor {
    @Accessor("progress")
    Map<Advancement, AdvancementProgress> divine$progress();

    /** What the player's game shows now, as far as the server knows. */
    @Accessor("visible")
    Set<Advancement> divine$visible();

    /** The first ones of the tabs to be looked at again when the player is next told. */
    @Accessor("rootsToUpdate")
    Set<Advancement> divine$rootsToUpdate();

    /** The next message starts from nothing, as when the player joins: the game shows no pop-up for what is in it. */
    @Accessor("isFirstPacket")
    void divine$setFirstPacket(boolean first);

    @Accessor("lastSelectedTab")
    Advancement divine$lastSelectedTab();

    /** Watches this player for what the advancement asks and the player hasn't done yet (Functions.ask); the game does it for each when a player joins. */
    @Invoker("registerListeners")
    void divine$watch(Advancement advancement);
}
