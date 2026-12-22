package biotech.core.power;

import java.math.BigInteger;
import java.util.Objects;

/** Fixed-rate forecast for two independent lines. The base power of both lines is already in the factory load. */
public final class Resonance {

    public static final String ID = "biotech:resonance_hub";
    private static final int[] SPEEDS = { 0, 1, 2, 4, 8 };

    private Resonance() {}

    public enum Policy {

        FASTEST("biotech:all_orders"),
        FIRST("biotech:first_line"),
        SECOND("biotech:second_line");

        public final String id;

        Policy(String id) {
            this.id = id;
        }
    }

    /** Positive list. Ordinary energy input says nothing about whether an output may safely be accelerated. */
    public enum Use {
        PROCESS,
        AUDITED_CROP,
        UNCHECKED_CROP,
        GENERATION,
        STORAGE,
        POTENTIAL_CONVERSION,
        HEAT_RECOVERY,
        DIRECT_RETURN,
        ALREADY_BOOSTED,
        EXTERNAL
    }

    public static final class Line {

        public final long power, ticks;
        public final int limit;
        public final Use use;
        public final boolean ready;

        /** Ready entails a validated recipe, loaded inputs, sufficient output space and no prior sale of this work. */
        public Line(long power, long ticks, int limit, Use use, boolean ready) {
            if (power < 1 || ticks < 1 || !level(limit)) throw new IllegalArgumentException("Invalid production line");
            this.power = power;
            this.ticks = ticks;
            this.limit = limit;
            this.use = Objects.requireNonNull(use);
            this.ready = ready;
        }

        public static Line process(long power, long ticks, int limit) {
            return new Line(power, ticks, limit, Use.PROCESS, true);
        }

        public boolean allows(int speed) {
            if (!ready || !level(speed) || speed > limit || speed > ticks) return false;
            return speed == 1 || use == Use.PROCESS || use == Use.AUDITED_CROP;
        }

        /** Negative means this choice would exceed the available VP or the machine's guardrails. */
        long cost(int speed, long available) {
            if (speed == 0) return ready ? -1 : 0;
            if (!allows(speed)) return -1;
            int factor = speed * speed - 1;
            return factor > 0 && power > available / factor ? -1 : power * factor;
        }

        private long duration(int speed) {
            return speed == 0 ? -1 : 1 + (ticks - 1) / speed;
        }
    }

    static boolean level(int speed) {
        return speed == 1 || speed == 2 || speed == 4 || speed == 8;
    }

    public static final class Plan {

        public final int first, second;
        public final long firstVp, secondVp, vp, draw, firstTicks, secondTicks, finishTicks;
        private final Line a, b;
        private final int efficiency;

        private Plan(Line a, Line b, int first, int second, long firstVp, long secondVp, int efficiency) {
            this.a = a;
            this.b = b;
            this.first = first;
            this.second = second;
            this.firstVp = firstVp;
            this.secondVp = secondVp;
            this.efficiency = efficiency;
            vp = firstVp + secondVp;
            draw = Conversion.input(vp, efficiency, 0);
            firstTicks = a.duration(first);
            secondTicks = b.duration(second);
            finishTicks = first == 0 || second == 0 ? -1 : Math.max(firstTicks, secondTicks);
        }

        private boolean better(Plan other, Policy policy) {
            int speed = first + second;
            int alternative = other.first + other.second;
            if (policy == Policy.FASTEST) {
                if (finishTicks < 0 && speed != alternative) return speed > alternative;
                if (finishTicks != other.finishTicks) return finishTicks < other.finishTicks;
            } else {
                int preferred = policy == Policy.FIRST ? first - other.first : second - other.second;
                if (preferred != 0) return preferred > 0;
                if (speed != alternative) return speed > alternative;
            }
            return vp != other.vp ? vp < other.vp : speed > alternative;
        }

        public Forecast forecast(long ticks) {
            if (ticks < 0) throw new IllegalArgumentException("Negative observation interval");
            return new Forecast(this, BigInteger.valueOf(ticks));
        }
    }

    /** Estimate for repeated independent orders. Only whole completions count, with no reallocations mid-period. */
    public static final class Forecast {

        public final BigInteger firstExtra, secondExtra, extraEnergy, savedMachineTicks;
        /** -1 means paused. */
        public final int gainPercent;

        private Forecast(Plan plan, BigInteger ticks) {
            firstExtra = extra(ticks, plan.first, plan.a.ticks);
            secondExtra = extra(ticks, plan.second, plan.b.ticks);
            int active = (plan.first > 0 ? 1 : 0) + (plan.second > 0 ? 1 : 0);
            int gain = plan.first + plan.second - active;
            gainPercent = active == 0 ? -1 : gain * 100 / active;
            savedMachineTicks = ticks.multiply(BigInteger.valueOf(gain));
            extraEnergy = ticks.multiply(BigInteger.valueOf(plan.vp))
                .multiply(BigInteger.valueOf(1000))
                .add(BigInteger.valueOf(plan.efficiency - 1))
                .divide(BigInteger.valueOf(plan.efficiency));
        }

        private static BigInteger extra(BigInteger ticks, int speed, long cycle) {
            if (speed <= 1) return BigInteger.ZERO;
            BigInteger period = BigInteger.valueOf(cycle);
            return ticks.multiply(BigInteger.valueOf(speed))
                .divide(period)
                .subtract(ticks.divide(period));
        }
    }

    /** Instantaneous planning for an explicit, already protected budget. No consumption takes place here. */
    public static Plan plan(Line a, Line b, Policy policy, long budget, int efficiency) {
        return choose(a, b, policy, budget, efficiency, 8);
    }

    public static Plan plan(Line a, Line b, Policy policy, ResonanceGuard.Window window, int efficiency) {
        if (window.deficit) return new Plan(a, b, 0, 0, 0, 0, Conversion.efficiency(efficiency));
        return choose(a, b, policy, window.budget, efficiency, window.ceiling);
    }

    private static Plan choose(Line a, Line b, Policy policy, long budget, int efficiency, int ceiling) {
        Objects.requireNonNull(policy);
        if (budget < 0) throw new IllegalArgumentException("Negative converter budget");
        long available = Conversion.output(budget, Conversion.efficiency(efficiency), 0);
        Plan best = null;
        for (int first : SPEEDS) {
            if (first > ceiling) break;
            long left = a.cost(first, available);
            if (left < 0) continue;
            for (int second : SPEEDS) {
                if (second > ceiling) break;
                long right = b.cost(second, available - left);
                if (right < 0) continue;
                Plan candidate = new Plan(a, b, first, second, left, right, efficiency);
                if (best == null || candidate.better(best, policy)) best = candidate;
            }
        }
        // Every ready line has a base speed. An unavailable line has exactly one choice, suspension.
        return Objects.requireNonNull(best);
    }
}
