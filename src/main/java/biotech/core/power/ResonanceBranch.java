package biotech.core.power;

import java.util.Objects;
import java.util.UUID;
import java.util.function.LongPredicate;

import biotech.core.batch.WorkOrder;

/**
 * One isolated converter, physically bound to one processor. The caller has already paid for and advanced the
 * ordinary step. A receipt authorizes only the remaining paid steps of the same order, never another cycle.
 */
public final class ResonanceBranch {

    public final UUID hub, station, order;
    public final int efficiency, progress, carry;
    public final long tick, payments, steps, eu, vp;

    public ResonanceBranch(UUID hub, int efficiency) {
        this(hub, efficiency, null, null, -1, 0, 0, 0, 0, 0);
    }

    private ResonanceBranch(UUID hub, int efficiency, UUID station, UUID order, long tick, int progress, long steps,
        long eu, long vp, long payments) {
        this.hub = Objects.requireNonNull(hub);
        this.efficiency = Conversion.efficiency(efficiency);
        this.station = station;
        this.order = order;
        this.tick = tick;
        this.payments = payments;
        this.progress = progress;
        this.steps = steps;
        this.eu = eu;
        this.vp = vp;
        carry = Conversion.remainder(eu, efficiency, 0);
    }

    public static ResonanceBranch restore(UUID hub, int efficiency, UUID station, UUID order, long tick, int progress,
        long steps, long eu, long vp) {
        return restore(hub, efficiency, station, order, tick, progress, steps, eu, vp, steps);
    }

    public static ResonanceBranch restore(UUID hub, int efficiency, UUID station, UUID order, long tick, int progress,
        long steps, long eu, long vp, long payments) {
        ResonanceBranch branch = new ResonanceBranch(
            hub,
            efficiency,
            station,
            order,
            tick,
            progress,
            steps,
            eu,
            vp,
            payments);
        boolean valid = steps == 0
            ? station == null && order == null && tick == -1 && progress == 0 && eu == 0 && vp == 0 && payments == 0
            : station != null && order != null
                && payments > 0
                && tick >= payments - 1
                && possible(payments, steps, vp)
                && progress >= 2
                && eu > 0
                && Conversion.output(eu, efficiency, 0) == vp
                && branch.carry < efficiency;
        if (!valid) throw new IllegalArgumentException("Invalid resonance receipt");
        return branch;
    }

    /** Each payment delivered 1, 3 or 7 extra steps and cost at least 3, 15 or 63 VP, respectively. */
    private static boolean possible(long payments, long steps, long vp) {
        if (steps < payments || (steps - payments) % 2 != 0 || vp % 3 != 0 || vp / 3 < steps) return false;
        // One 4x payment contributes one pair above 2x, one 8x payment contributes three pairs.
        long pairs = (steps - payments) / 2;
        long eights = Math.max(0, (pairs - payments + 1) / 2);
        return eights <= pairs / 3 && (vp / 3 - payments) / 4 >= pairs + 2 * eights;
    }

    /**
     * The explicit fixed branch limit includes conversion loss. The debit callback must recheck the processor and
     * output space and accept the entire quoted amount. No credit accrues for missed ticks, leaf boosts or retries.
     */
    public ResonanceBranch pay(long now, UUID device, WorkOrder batch, long available, LongPredicate debit) {
        return pay(now, device, batch, available, 2, debit);
    }

    /** A dedicated inlet may cover this tick entirely. Never split one debit between two physical hatches. */
    public boolean covers(long power, long available) {
        return power > 0 && available > 0 && power <= Conversion.output(available, efficiency, carry) / 3;
    }

    /** Choose the highest affordable complete speed tier that fits this batch, including the regular step. */
    public ResonanceBranch pay(long now, UUID device, WorkOrder batch, long available, int limit, LongPredicate debit) {
        if (now <= tick || device == null
            || !covers(batch.plan.power, available)
            || batch.stage() != WorkOrder.Stage.RUNNING
            || batch.progress() < 1
            || batch.plan.additives != 0
            || (batch.id.equals(order) && (!device.equals(station) || batch.progress() <= progress))) return null;
        long remaining = batch.plan.ticks - batch.progress() + 1L;
        Resonance.Line line = Resonance.Line.process(batch.plan.power, remaining, limit);
        long budget = Conversion.output(available, efficiency, carry);
        int speed = limit;
        while (speed > 1 && line.cost(speed, budget) < 0) speed /= 2;
        if (speed == 1) return null;
        long cost = line.cost(speed, budget);
        long input = Conversion.input(cost, efficiency, carry);
        int extra = speed - 1;
        if (eu > Long.MAX_VALUE - input || vp > Long.MAX_VALUE - cost || steps > Long.MAX_VALUE - extra) return null;
        ResonanceBranch paid = new ResonanceBranch(
            hub,
            efficiency,
            device,
            batch.id,
            now,
            batch.progress() + extra,
            steps + extra,
            eu + input,
            vp + cost,
            payments + 1);
        return debit.test(input) ? paid : null;
    }
}
