package biotech.core.industry;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.util.Objects;

/** Read-only sizing of a group sharing one recipe, organ and operating conditions. Never places an order. */
public final class ExpansionAdvice {

    public enum Reason {
        OBSERVE,
        NO_DELIVERY,
        UPSTREAM,
        DOWNSTREAM,
        POWER,
        MACHINE_LIMIT,
        SATISFIED,
        WAKE,
        IN_PROGRESS,
        BUILD
    }

    public enum Condition {
        BASE,
        RESONANCE,
        OFFLINE,
        OUTPUT_BLOCKED,
        POWER_LOSS
    }

    /** A complete interval [from, until) of distinct, accepted deliveries. Flag the entire boosted batch. */
    public static final class Window {

        private final long from, until, delivered;
        private final Condition condition;

        public Window(long from, long until, long delivered, Condition condition) {
            if (from < 0 || until <= from || delivered < 0)
                throw new IllegalArgumentException("Invalid delivery window");
            this.from = from;
            this.until = until;
            this.delivered = delivered;
            this.condition = Objects.requireNonNull(condition);
        }
    }

    /**
     * Rates use the same product units per second after recipe conversion. Power is the sustained EU/t for this
     * entire group after other loads and reserves, excluding temporary resonance. The cap includes existing sites.
     */
    public static final class Limits {

        private final long target, upstream, downstream, budget, power;
        private final int maximum;

        public Limits(long target, long upstream, long downstream, long budget, long power, int maximum) {
            if (target < 0 || upstream < 0 || downstream < 0 || budget < 0 || power < 1 || maximum < 0)
                throw new IllegalArgumentException("Invalid expansion limit");
            this.target = target;
            this.upstream = upstream;
            this.downstream = downstream;
            this.budget = budget;
            this.power = power;
            this.maximum = maximum;
        }
    }

    public final Reason reason;
    public final int wake, countedConstruction, build;
    /** Product per second. Potential includes hypothetical construction. Expected includes only the advised steps. */
    public final BigDecimal perMachine, current, potentialGain, expectedGain;

    private ExpansionAdvice(Reason reason) {
        this.reason = reason;
        wake = countedConstruction = build = 0;
        perMachine = current = potentialGain = expectedGain = BigDecimal.ZERO;
    }

    /**
     * Pass windows oldest first. All times are elapsed seconds on the same monotonic clock. stableSince is the
     * latest change to demand, fleet or configuration, including a newly commissioned machine. A missing, boosted
     * or interrupted interval starts a fresh observation period. Never infer real throughput from nominal TPS.
     */
    public static ExpansionAdvice assess(Limits limits, int running, int dormant, int building, long now,
        long stableSince, long minimumSeconds, Window... history) {
        Objects.requireNonNull(limits);
        if (running < 0 || dormant < 0 || building < 0 || stableSince < 0 || now < stableSince || minimumSeconds < 1)
            throw new IllegalArgumentException("Invalid fleet or observation period");
        long start = now;
        BigInteger units = BigInteger.ZERO;
        for (int i = history.length - 1; i >= 0 && now - start < minimumSeconds; --i) {
            Window sample = history[i];
            if (sample.until != start || sample.condition != Condition.BASE || sample.from < stableSince) break;
            start = sample.from;
            units = units.add(BigInteger.valueOf(sample.delivered));
        }
        if (running == 0 || now - start < minimumSeconds) return new ExpansionAdvice(Reason.OBSERVE);
        if (units.signum() == 0) return new ExpansionAdvice(Reason.NO_DELIVERY);
        // Keep exact ratios for the decision, including slow batches and totals larger than a signed long.
        BigInteger denominator = BigInteger.valueOf(now - start)
            .multiply(BigInteger.valueOf(running));
        return new ExpansionAdvice(limits, running, dormant, building, units, denominator);
    }

    private ExpansionAdvice(Limits limits, int running, int dormant, int building, BigInteger rate, BigInteger scale) {
        BigInteger baseline = rate.multiply(BigInteger.valueOf(running));
        BigInteger goal = scale.multiply(BigInteger.valueOf(limits.target));
        BigInteger supply = scale.multiply(BigInteger.valueOf(limits.upstream));
        BigInteger sink = scale.multiply(BigInteger.valueOf(limits.downstream));
        BigInteger power = rate.multiply(BigInteger.valueOf(limits.budget / limits.power));
        BigInteger slots = rate.multiply(BigInteger.valueOf(limits.maximum));
        BigInteger possible = goal.min(supply)
            .min(sink)
            .min(power)
            .min(slots);
        int needed = possible.add(rate)
            .subtract(BigInteger.ONE)
            .divide(rate)
            .intValueExact();
        int gap = Math.max(0, needed - running);
        wake = Math.min(dormant, gap);
        countedConstruction = Math.min(building, gap - wake);
        // Existing capacity can still be used during a shortage. Do not propose construction for a blocked goal.
        build = possible.equals(goal) ? gap - wake - countedConstruction : 0;
        BigInteger planned = rate.multiply(BigInteger.valueOf((long) running + wake + countedConstruction + build));
        perMachine = display(rate, scale);
        current = display(baseline, scale);
        potentialGain = display(
            possible.subtract(baseline)
                .max(BigInteger.ZERO),
            scale);
        expectedGain = display(
            possible.min(planned)
                .subtract(baseline)
                .max(BigInteger.ZERO),
            scale);
        if (!possible.equals(goal)) {
            if (possible.equals(supply)) reason = Reason.UPSTREAM;
            else if (possible.equals(sink)) reason = Reason.DOWNSTREAM;
            else if (possible.equals(power)) reason = Reason.POWER;
            else reason = Reason.MACHINE_LIMIT;
        } else if (gap == 0) reason = Reason.SATISFIED;
        else if (wake > 0) reason = Reason.WAKE;
        else if (build == 0) reason = Reason.IN_PROGRESS;
        else reason = Reason.BUILD;
    }

    private static BigDecimal display(BigInteger amount, BigInteger scale) {
        return new BigDecimal(amount).divide(new BigDecimal(scale), MathContext.DECIMAL128);
    }
}
