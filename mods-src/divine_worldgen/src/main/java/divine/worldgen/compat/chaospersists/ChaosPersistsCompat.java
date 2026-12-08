package divine.worldgen.compat.chaospersists;

import divine.worldgen.DivineWorldgen;
import divine.worldgen.Rates;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

import java.util.Arrays;

/**
 * Chaos Persists (a remake of OreSpawn): everything divine_worldgen has for it is in this folder (D-050), so that our
 * features reach the generator of its own, which decorates each chunk from its own queue after the chunk is made and
 * asks the game nothing:
 * <ul>
 * <li>Locks and copies (D-028): where the rules keep Chaos Persists out, its generator doesn't run; in a copy that
 * allows it, the copy answers "the overworld" to its code while the generator runs; its relight queue is given the
 * copy's real name (mixin/ChaosWorldMixin, mixin/ChaosPersistsRelightMixin).</li>
 * <li>Rates by stage (D-049): its generator split into six kinds a design names under features
 * (chaospersists:generator/ores, egg_ores, crops, plants, hills, rocks); before each part runs, the general answer "how
 * many runs" (Rates.runs) says whether to skip it, run it once or run it again (Generator, mixin/).</li>
 * </ul>
 * Its buildings follow the structure rules with nothing of their own (D-047). This folder holds no stage logic: it says
 * what Chaos Persists does and asks the general code. Declared when Chaos Persists is installed. Checked against Chaos
 * Persists 0.9.2; every hook counts what it did (HookCounts, E-08).
 */
@Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ChaosPersistsCompat {
    public static final String MOD = "chaospersists";

    private ChaosPersistsCompat() { }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent e) {
        if (!ModList.get().isLoaded(MOD)) return;
        for (Generator.Kind k : Generator.Kind.values()) Rates.addKind(k.id);
        // a new server tick: nothing of its generator can still be running on the server thread, whatever an error left
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent t) -> { if (t.phase == TickEvent.Phase.START) Generator.newTick(); });
        DivineWorldgen.LOG.info("divine_worldgen: Chaos Persists is installed: its generator's kinds {} can be named under features (D-049)",
                Arrays.stream(Generator.Kind.values()).map(k -> k.id.toString()).toList());
    }
}
