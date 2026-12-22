package biotech.content.plan;

import java.util.EnumSet;

/** Independent single-cut distilleries share one crude supply. No tank contents or orders are created here. */
public enum RefineryPlan {

    SAC("living_distiller", 1, 1, 0),
    REFINERY("living_refinery", 2, 4, 1),
    OCEAN("black_ocean", 4, 16, 4);

    public static final int TARGET_STEP = 600;
    public static final int MAX_STEPS = 64;
    public final String name;
    public final int lanes, limit, defaultSteps;

    RefineryPlan(String name, int lanes, int limit, int defaultSteps) {
        this.name = name;
        this.lanes = lanes;
        this.limit = limit;
        this.defaultSteps = defaultSteps;
    }

    public static RefineryPlan station(String name) {
        for (RefineryPlan plan : values()) if (plan.name.equals(name)) return plan;
        return null;
    }

    /** West, east, north-west and north-east. The feed is north of the console and receivers sit above tools. */
    public int east(int lane) {
        return lane % 2 == 0 ? -1 : 1;
    }

    public int south(int lane) {
        return lane < 2 ? 0 : -1;
    }

    public enum Cut {

        HEAVY(1, 100, 30, 60),
        LIGHT(2, 50, 50, 30),
        NAPHTHA(3, 100, 40, 60),
        GAS(4, 50, 60, 30);

        public static final int POWER = 24;
        public final int circuit, oil, product, ticks;

        Cut(int circuit, int oil, int product, int ticks) {
            this.circuit = circuit;
            this.oil = oil;
            this.product = product;
            this.ticks = ticks;
        }
    }

    public static final class Lane {

        public final Cut cut;
        public final int stock;
        private final int capacity;

        /** Both the receiver and the tool's own output must fit even if automatic ejection stalls. */
        public Lane(Cut cut, int stock, int receiverRoom, int inputRoom, int outputRoom) {
            if (cut == null || stock < 0 || receiverRoom < 0 || inputRoom < 0 || outputRoom < 0)
                throw new IllegalArgumentException("Invalid distillery lane");
            this.cut = cut;
            this.stock = stock;
            capacity = Math.min(inputRoom / cut.oil, Math.min(receiverRoom, outputRoom) / cut.product);
        }
    }

    public static final class Feed {

        private final int[] oil;
        public final int total, batches, target;

        private Feed(int[] oil, int total, int batches, int target) {
            this.oil = oil;
            this.total = total;
            this.batches = batches;
            this.target = target;
        }

        public int oil(int lane) {
            return oil[lane];
        }
    }

    /** Allocate whole runs to the largest remaining deficit, with layout order breaking ties. */
    public Feed allocate(int available, int steps, Lane... ports) {
        if (available < 0 || ports == null
            || ports.length != lanes
            || (this == OCEAN ? steps < 1 || steps > MAX_STEPS : steps != defaultSteps))
            throw new IllegalArgumentException("Invalid crude supply, target or layout");
        EnumSet<Cut> used = EnumSet.noneOf(Cut.class);
        for (Lane lane : ports) {
            if (lane == null || !used.add(lane.cut)) throw new IllegalArgumentException("Repeated or missing cut");
        }
        int target = steps * TARGET_STEP;
        int[] counts = new int[lanes], oil = new int[lanes];
        int total = 0, batches = 0;
        while (batches < limit) {
            int best = -1;
            long largest = 0;
            for (int i = 0; i < lanes; i++) {
                Lane lane = ports[i];
                if (counts[i] >= lane.capacity || available - total < lane.cut.oil) continue;
                long gap = this == SAC ? lane.cut.product : (long) target - lane.stock - counts[i] * lane.cut.product;
                if (gap >= lane.cut.product && gap > largest) {
                    largest = gap;
                    best = i;
                }
            }
            if (best < 0) break;
            counts[best]++;
            oil[best] += ports[best].cut.oil;
            total += ports[best].cut.oil;
            batches++;
        }
        return new Feed(oil, total, batches, target);
    }
}
