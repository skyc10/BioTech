package biotech.presentation.corridor;

import biotech.core.industry.corridor.CorridorPlan;
import biotech.core.industry.corridor.CorridorSession.Status;
import biotech.core.industry.corridor.CorridorSession.Window;

/** One read-only sample. A station's quote, order handles and the physical tool never reach the display. */
public final class RingWindowView {

    public enum Blockage {
        NONE,
        MAIN,
        SIDE
    }

    public final Status status;
    public final Blockage lastBlocked;
    public final long pending;
    public final int progress, duration, feed, fines, reference, heldFeed, heldSmall;

    private RingWindowView(Window sample, Blockage blockage) {
        status = sample.status;
        lastBlocked = blockage;
        pending = sample.pending;
        progress = sample.progress;
        duration = sample.duration;
        feed = sample.feed;
        fines = sample.fines;
        reference = sample.reference;
        heldFeed = sample.heldFeed;
        heldSmall = sample.heldSmall;
    }

    /** A missing or stale sample has no numbers to show, even when the station still holds a paid batch. */
    public static RingWindowView read(CorridorPlan plan, Window sample) {
        if (sample == null) return null;
        switch (sample.status) {
            case IDLE:
            case TOOL:
            case INPUT:
            case POWER:
            case WORKING:
            case BLOCKED:
            case CHANGING:
            case DELIVERED:
                Blockage bin;
                if (sample.lastBlocked == null) bin = Blockage.NONE;
                else if (plan.product.id.equals(sample.lastBlocked)) bin = Blockage.MAIN;
                else if (plan.reference.id.equals(sample.lastBlocked)) bin = Blockage.SIDE;
                else return null;
                return new RingWindowView(sample, bin);
            default:
                return null;
        }
    }
}
