package biotech.core.batch;

import java.util.UUID;

import biotech.core.batch.WorkOrder.Stage;

/** One local reserve, one paid plan. No prediction of elapsed world time, deliveries or past energy usage. */
public final class BatchOutlook {

    public final UUID id;
    public final boolean paused;
    public final int progress, duration, pending;
    public final long power, stored;
    public final int reserveTicks, poweredTicks;
    public final long energyNeeded, shortfall;

    /** A null order means a verified idle machine. A null result means the projection is unsafe. */
    public static BatchOutlook read(WorkOrder order, boolean paused, long stored) {
        if (stored < 0) return null;
        if (order != null) {
            if (order.stage() != Stage.RUNNING && order.stage() != Stage.OUTPUT) return null;
            if (order.plan.ticks - order.progress() > Long.MAX_VALUE / order.plan.power) return null;
        }
        return new BatchOutlook(order, paused, stored);
    }

    private BatchOutlook(WorkOrder order, boolean paused, long stored) {
        this.paused = paused;
        this.stored = stored;
        id = order == null ? null : order.id;
        progress = order == null ? 0 : order.progress();
        duration = order == null ? 0 : order.plan.ticks;
        // While RUNNING the hidden balance may still be cancelled. Do not copy it, even into a server preview.
        pending = order != null && order.stage() == Stage.OUTPUT ? order.remaining() : 0;
        poweredTicks = duration - progress;
        power = poweredTicks == 0 ? 0 : order.plan.power;
        reserveTicks = poweredTicks == 0 ? 0 : (int) Math.min(poweredTicks, stored / power);
        energyNeeded = poweredTicks * power;
        shortfall = Math.max(0, energyNeeded - stored);
    }
}
