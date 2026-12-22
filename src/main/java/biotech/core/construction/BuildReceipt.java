package biotech.core.construction;

import java.util.Map;
import java.util.UUID;

/** Immutable measurements of accepted work. Waiting, offline time and physical returns never buy more progress. */
public final class BuildReceipt {

    public final UUID job;
    public final String drawing;
    public final int added, reused, activeTicks;
    public final long spentEU, tracked, totalTicks, totalEU;
    public final Map<String, Long> taken, returned;

    private BuildReceipt(BuildOrder order, long tracked, long totalTicks, long totalEU) {
        if (order.state() != BuildOrder.State.ACCEPTED || order.pending() != null
            || order.placed() != order.plan.additions()
            || order.placed() == 0) throw new IllegalArgumentException("Unverified construction");
        job = order.plan.job;
        drawing = order.plan.drawing;
        added = order.placed();
        reused = Long.bitCount(order.plan.reused);
        activeTicks = order.activeTicks();
        spentEU = order.spentEU();
        taken = order.taken();
        returned = order.refunded();
        this.tracked = tracked;
        this.totalTicks = totalTicks;
        this.totalEU = totalEU;
        if (tracked <= 0 || totalTicks < activeTicks
            || totalEU < spentEU
            || totalTicks - activeTicks < tracked - 1
            || totalEU - spentEU < totalTicks - activeTicks
            || tracked == 1 && (totalTicks != activeTicks || totalEU != spentEU))
            throw new IllegalArgumentException("Invalid construction totals");
    }

    /** The caller certifies the order against the physical site before this transition. */
    public static BuildReceipt after(BuildOrder order, BuildReceipt previous) {
        if (previous != null && previous.job.equals(order.plan.job)) {
            if (order.state() != BuildOrder.State.ACCEPTED)
                throw new IllegalArgumentException("Unverified construction");
            return previous;
        }
        return new BuildReceipt(
            order,
            previous == null ? 1 : Math.incrementExact(previous.tracked),
            Math.addExact(previous == null ? 0 : previous.totalTicks, order.activeTicks()),
            Math.addExact(previous == null ? 0 : previous.totalEU, order.spentEU()));
    }

    /** Rebuild every per-job quantity from the accepted journal, never a saved display string. */
    public static BuildReceipt restore(BuildOrder order, long tracked, long totalTicks, long totalEU) {
        return new BuildReceipt(order, tracked, totalTicks, totalEU);
    }
}
