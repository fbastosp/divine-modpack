package divine.core;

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

    static void changed() {
        for (Runnable r : LISTENERS) {
            try { r.run(); }
            catch (RuntimeException ex) { DivineCore.LOG.error("divine_core: a client part failed to follow the stage change", ex); }
        }
    }
}
