package divine.tools;

import divine.tools.probe.DivineProbe;
import divine.tools.testkit.DivineTestkit;
import net.minecraftforge.fml.common.Mod;

/**
 * Divine Tools (D-040): our dev-only tools inside the game, never shipped. Two parts, each with its own commands,
 * folder in the game folder and log lines:
 * <ul>
 * <li>the test kit (testkit/DivineTestkit, /testkit): the test player on the server and the client driver for
 * tools\client-test.ps1 (docs/guides/test-tools.md);</li>
 * <li>the probe (probe/DivineProbe, /divineprobe): the balance toolkit's data dump (docs/guides/balance-toolkit.md).</li>
 * </ul>
 * The rest of our tools are scripts in tools\ (the design generator, mod intake, the dev client sync, the tests).
 */
@Mod(DivineTools.MOD_ID)
public final class DivineTools {
    public static final String MOD_ID = "divine_tools";

    public DivineTools() {
        new DivineTestkit();
        new DivineProbe();
    }
}
