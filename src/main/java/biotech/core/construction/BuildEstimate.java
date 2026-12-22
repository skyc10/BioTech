package biotech.core.construction;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import biotech.core.construction.BuildOrder.State;
import biotech.core.construction.BuildPlan.Step;

/**
 * Shopping list for one exclusive physical store. The stock is gross, after actual withdrawals.
 * A held pack still needs placement energy but can never appear on the list a second time.
 */
public final class BuildEstimate {

    public final int reused, placed, remaining, nextPack;
    public final long remainingEU;
    public final Map<String, Long> held, outstanding, topUp, nextTopUp;

    public static BuildEstimate preview(List<Step> steps, long reused, long stepEU, Map<String, Long> stock,
        Map<String, Long> floors) {
        return new BuildEstimate(steps, reused, stepEU, stock, floors, 0, Collections.emptyMap());
    }

    /** A torn receipt, return or closed plan must not trigger purchases. */
    public static BuildEstimate active(BuildOrder order, Map<String, Long> stock) {
        if (order.pending() != null || order.state() != State.RUNNING && order.state() != State.PAUSED) return null;
        BuildPlan plan = order.plan;
        return new BuildEstimate(
            plan.steps,
            plan.reused,
            plan.stepEU,
            stock,
            plan.floors,
            order.cursor(),
            order.escrow());
    }

    private BuildEstimate(List<Step> steps, long mask, long stepEU, Map<String, Long> stock, Map<String, Long> floors,
        int cursor, Map<String, Long> custody) {
        if (steps.isEmpty() || steps.size() > 63 || (mask >>> steps.size()) != 0 || stepEU < 1)
            throw new IllegalArgumentException("Invalid construction estimate");
        reused = Long.bitCount(mask);
        held = custody;
        int committed = held.isEmpty() ? 0 : steps.get(cursor).pack;
        int next = 0, cells = 0;
        Map<String, Long> all = new LinkedHashMap<>(), pack = new LinkedHashMap<>();
        for (int i = cursor; i < steps.size(); ++i) {
            if ((mask & (1L << i)) != 0) continue;
            ++cells;
            Step step = steps.get(i);
            if (step.pack == committed) continue;
            if (next == 0) next = step.pack;
            all.merge(step.material, 1L, Long::sum);
            if (step.pack == next) pack.merge(step.material, 1L, Long::sum);
        }
        remaining = cells;
        placed = steps.size() - remaining - reused;
        remainingEU = Math.multiplyExact(stepEU, remaining);
        nextPack = next;
        outstanding = Collections.unmodifiableMap(all);
        topUp = replenish(all, stock, floors);
        nextTopUp = replenish(pack, stock, floors);
    }

    /** Include any uncovered floor only for materials that must still be taken. */
    private static Map<String, Long> replenish(Map<String, Long> need, Map<String, Long> stock,
        Map<String, Long> floors) {
        Map<String, Long> additions = new LinkedHashMap<>();
        need.forEach((key, amount) -> {
            long have = stock.getOrDefault(key, 0L), floor = floors.getOrDefault(key, 0L);
            if (have < 0 || floor < 0) throw new IllegalArgumentException("Invalid stock observation");
            long missing = Math.addExact(amount - have, floor);
            if (missing > 0) additions.put(key, missing);
        });
        return Collections.unmodifiableMap(additions);
    }
}
