package biotech.core.farm;

import java.util.Collections;
import java.util.Map;

import biotech.core.farm.FarmPlan.Status;
import biotech.core.farm.FarmPlan.Supply;

/** Player-approved recycling. Only explicitly verified surplus stacks can enter a known route. */
public final class WorldTree {

    public static final int VERSION = 1;
    public final Map<String, Long> floors;

    /** Classify each exact stack before counting eligible stock. Never pool protected variants with plain items. */
    public enum Kind {
        PLAIN,
        SEED,
        PLATED_MACHINE,
        BLUEPRINT,
        QUEST,
        UNKNOWN_DATA,
        RECONSTRUCTED
    }

    public static final class Route {

        public final String id, input, output;
        public final long cost, amount, ticks, power;

        public Route(String id, String input, long cost, String output, long amount, long ticks, long power) {
            this.id = Crop.key(id);
            this.input = Crop.key(input);
            this.output = Crop.key(output);
            if (input.equals(output) || cost < 1 || amount < 1 || ticks < 1 || power < 1) {
                throw new IllegalArgumentException("Invalid recycling route");
            }
            this.cost = cost;
            this.amount = amount;
            this.ticks = ticks;
            this.power = power;
        }
    }

    /** Only keys present in this map are allowed, even if a known recipe could process another material. */
    public WorldTree(Map<String, Long> floors) {
        this.floors = FarmPlan.amounts(floors, 0);
    }

    public static WorldTree restore(int version, Map<String, Long> floors) {
        if (version != VERSION) throw new IllegalArgumentException("Unknown recycling policy format");
        return new WorldTree(floors);
    }

    public FarmPlan plan(Route route, String item, Kind kind, long requestedBatches, Supply supply) {
        if (requestedBatches < 1) throw new IllegalArgumentException("Empty order");
        if (kind != Kind.PLAIN) return FarmPlan.stopped(Status.PROTECTED);
        if (!floors.containsKey(item)) return FarmPlan.stopped(Status.NOT_LISTED);
        if (route == null || !route.input.equals(item)) return FarmPlan.stopped(Status.UNCALIBRATED);
        long floor = floors.get(item);
        long surplus = supply.stock.getOrDefault(item, 0L) - floor;
        if (surplus < route.cost) return FarmPlan.stopped(Status.RESERVED);
        long batches = Math.min(requestedBatches, surplus / route.cost);
        try {
            return FarmPlan.check(
                supply,
                route.id,
                Collections.emptySet(),
                Collections.singletonMap(item, Math.multiplyExact(route.cost, batches)),
                floor == 0 ? Collections.emptyMap() : Collections.singletonMap(item, floor),
                Collections.singletonMap(route.output, Math.multiplyExact(route.amount, batches)),
                Math.multiplyExact(route.ticks, batches),
                route.power);
        } catch (ArithmeticException tooLarge) {
            return FarmPlan.stopped(Status.OVERFLOW);
        }
    }
}
