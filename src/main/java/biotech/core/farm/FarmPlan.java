package biotech.core.farm;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** A read-only preflight. The caller must reserve retained items and output space before debiting any inputs. */
public final class FarmPlan {

    public enum Status {
        READY,
        UNKNOWN_CROP,
        UNCALIBRATED,
        MISSING,
        NO_SPACE,
        NO_POWER,
        OVERFLOW,
        RECORDED,
        PROTECTED,
        NOT_LISTED,
        RESERVED
    }

    /** Stock counts exact eligible variants only. Room is capacity along the entire route to the destination. */
    public static final class Supply {

        public final Set<String> unlocked;
        public final Map<String, Long> stock, room;
        public final long power;

        public Supply(Collection<String> unlocked, Map<String, Long> stock, Map<String, Long> room, long power) {
            if (power < 0) throw new IllegalArgumentException("Negative power limit");
            Set<String> gates = new LinkedHashSet<>();
            for (String gate : unlocked) gates.add(Crop.key(gate));
            this.unlocked = Collections.unmodifiableSet(gates);
            this.stock = amounts(stock, 0);
            this.room = amounts(room, 0);
            this.power = power;
        }

        /**
         * Use the returned snapshot for the next concurrent preflight. Both consumables and retained stock are
         * unavailable until the server settles the order. Predicted output only occupies room, never input stock.
         * The adapter still owns actual inventory transfers and layer occupancy.
         */
        public Supply reserve(FarmPlan plan) {
            if (plan == null || plan.checked != this) throw new IllegalArgumentException("Blocked or stale farm plan");
            Map<String, Long> free = new LinkedHashMap<>(stock);
            plan.retained.forEach((key, count) -> free.put(key, free.get(key) - count));
            plan.inputs.forEach((key, count) -> free.put(key, free.get(key) - count));
            Map<String, Long> space = new LinkedHashMap<>(room);
            plan.outputs.forEach((key, count) -> space.put(key, space.get(key) - count));
            return new Supply(unlocked, free, space, power - plan.power);
        }
    }

    private final Supply checked;
    public final Status status;
    public final Set<String> missing;
    public final Map<String, Long> inputs, retained, outputs;
    public final long ticks, power, energy;

    private FarmPlan(Supply checked, Status status, Set<String> missing, Map<String, Long> inputs,
        Map<String, Long> retained, Map<String, Long> outputs, long ticks, long power) {
        this.checked = checked;
        this.status = status;
        this.missing = Collections.unmodifiableSet(new LinkedHashSet<>(missing));
        this.inputs = amounts(inputs, 1);
        this.retained = amounts(retained, 1);
        this.outputs = amounts(outputs, 1);
        this.ticks = ticks;
        this.power = power;
        this.energy = Math.multiplyExact(ticks, power);
    }

    public boolean ready() {
        return status == Status.READY;
    }

    static FarmPlan stopped(Status status) {
        return stopped(status, Collections.emptySet());
    }

    static FarmPlan stopped(Status status, Set<String> missing) {
        Map<String, Long> empty = Collections.emptyMap();
        return new FarmPlan(null, status, missing, empty, empty, empty, 0, 0);
    }

    static FarmPlan check(Supply supply, String recipe, Set<String> missing, Map<String, Long> inputs,
        Map<String, Long> retained, Map<String, Long> outputs, long ticks, long power) {
        Set<String> gaps = new LinkedHashSet<>(missing);
        if (!supply.unlocked.contains(recipe)) gaps.add(recipe);
        Map<String, Long> required = new LinkedHashMap<>(retained);
        inputs.forEach((key, count) -> required.merge(key, count, Math::addExact));
        required.forEach((key, count) -> { if (supply.stock.getOrDefault(key, 0L) < count) gaps.add(key); });
        if (!gaps.isEmpty()) return stopped(Status.MISSING, gaps);
        if (power > supply.power) return stopped(Status.NO_POWER);
        outputs.forEach((key, count) -> { if (supply.room.getOrDefault(key, 0L) < count) gaps.add(key); });
        if (!gaps.isEmpty()) return stopped(Status.NO_SPACE, gaps);
        return new FarmPlan(supply, Status.READY, gaps, inputs, retained, outputs, ticks, power);
    }

    static Map<String, Long> amounts(Map<String, Long> values, long minimum) {
        if (values == null) throw new IllegalArgumentException("Missing item amounts");
        Map<String, Long> copy = new LinkedHashMap<>();
        values.forEach((key, count) -> {
            if (count == null || count < minimum) throw new IllegalArgumentException("Invalid count: " + key);
            if (copy.put(Crop.key(key), count) != null) throw new IllegalArgumentException("Repeated item: " + key);
        });
        return Collections.unmodifiableMap(copy);
    }

    static Map<String, Long> scale(Map<String, Long> values, long times) {
        Map<String, Long> scaled = new LinkedHashMap<>();
        values.forEach((key, count) -> scaled.put(key, Math.multiplyExact(count, times)));
        return scaled;
    }
}
