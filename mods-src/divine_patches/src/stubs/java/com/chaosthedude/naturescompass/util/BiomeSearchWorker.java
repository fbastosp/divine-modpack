package com.chaosthedude.naturescompass.util;

/**
 * A stand-in for a class of Nature's Compass 1.12.0, for the compiler only: never put in our jar (build.gradle, the
 * "stubs" source set). Our hook on the compass's item (divine.patches.fixes.naturescompass) reads the item's field of
 * this type; in the game the name means Nature's Compass's own class. It holds none of that mod's code: only the name.
 * We never make one (the mod does), so it can't be made here.
 */
public class BiomeSearchWorker {
    private BiomeSearchWorker() { }
}
