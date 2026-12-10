package divine.worldgen.compat.zeta;

import divine.worldgen.HookCounts;

/**
 * Zeta (Quark's library, and the mods built on it): everything divine_worldgen has for it is in this folder (D-050).
 * Zeta generates for its mods through one nameless feature of its own, which runs each mod's "generators", so neither
 * a lock nor a copy's allow list would reach them by the feature's name (D-029):
 * <ul>
 * <li>each generator belongs to the mod whose jar holds its class; where the rules keep that mod out (a dimension that
 * leaves it out, a stage lock), the generator doesn't run, including the vanilla blocks it places;</li>
 * <li>in a copy that allows the mod, the copy answers "the overworld" while the generator is asked and runs, so Zeta's
 * per-dimension setting ("overworld only") lets it through.</li>
 * </ul>
 * Its hook is in mixin/ (config divine/worldgen/compat/zeta/mixins.json); it does nothing when Zeta isn't installed.
 * No stage logic: it says whose generator it is and asks the rules. Checked against Zeta 1.0-30 (Quark 4.0-462).
 */
public final class ZetaCompat {
    private ZetaCompat() { }

    /** The hook on its generators: asked whether to run (canGenerate), ran (generate), kept out by the rules, run in a copy. */
    public static final HookCounts.Hook GENERATORS = HookCounts.hook("zeta|generator", "asked", "ran", "keptOut", "inCopy");

    /** The scope its hook opens at a generator's start and closes at its end, counted (Pairs). */
    public static final divine.worldgen.Pairs.Pair ASKED = divine.worldgen.Pairs.of("zeta generator asked (canGenerate)"), RAN = divine.worldgen.Pairs.of("zeta generator ran (generate)");
}
