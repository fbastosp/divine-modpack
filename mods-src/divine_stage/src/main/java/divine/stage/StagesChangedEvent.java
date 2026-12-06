package divine.stage;

import net.minecraftforge.eventbus.api.Event;

import java.util.Set;

/**
 * Posted on the Forge event bus, on the server thread, whenever the world's open stages change, and once when they
 * are read at world start. For scripts and other mods: the future guidance system decides here how an unlock feels.
 */
public final class StagesChangedEvent extends Event {
    private final Set<String> open;
    private final String stage;
    private final boolean opened;

    StagesChangedEvent(Set<String> open, String stage, boolean opened) {
        this.open = open;
        this.stage = stage;
        this.opened = opened;
    }

    /** Every open stage now. */
    public Set<String> getOpen() { return open; }

    /** The stage that just changed, or null (the stages were read at world start, or all were reset). */
    public String getStage() { return stage; }

    /** True when getStage() just opened, false when it was closed. */
    public boolean isOpened() { return opened; }
}
