package com.chaosthedude.explorerscompass.worker;

/**
 * A stand-in for a class of Explorer's Compass 1.4.0, for the compiler only: never put in our jar (build.gradle, the
 * "stubs" source set). Our hook on the compass's item (divine.patches.fixes.explorerscompass) reads the item's field of
 * this type and makes one per compass; in the game the name means Explorer's Compass's own class. It holds none of that
 * mod's code: only the name, and the constructor without parameters that the real class has.
 */
public class SearchWorkerManager {
    public SearchWorkerManager() { }
}
