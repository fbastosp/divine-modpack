package divine.unlocks;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Client side: what should follow when the server says the stages or their content changed (the recipe viewers'
 * item lists). Kept free of any client-only class so the dedicated server can load it.
 */
public final class ClientHooks {
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private ClientHooks() { }

    public static void onChange(Runnable listener) { LISTENERS.add(listener); }

    /**
     * The recipe viewer is about to build itself in quiet-viewer mode (true), or has just finished (false). While it
     * builds, every list it reads holds everything, existing or not, so that it never has to be rebuilt; right after,
     * the lists are back to what exists.
     */
    public static void viewerBuilding(boolean on) { Brewing.viewerBuilding(on); }

    static void changed() {
        for (Runnable r : LISTENERS) {
            try { r.run(); }
            catch (RuntimeException ex) { DivineUnlocks.LOG.error("divine_unlocks: a client part failed to follow the stage change", ex); }
        }
    }
}
