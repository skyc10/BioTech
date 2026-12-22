package biotech.core.power;

import java.util.Objects;
import java.util.UUID;

/**
 * Power headroom and the energy reserve are independent. Measurements are server observations for one tick.
 * A caller without a whole-grid meter must opt in to an explicit low-priority branch limit.
 */
public final class ResonanceGuard {

    public static final int VERSION = 1;

    public static final class Reading {

        public final long tick, supply, base, reserve, converter;
        public final boolean measured;

        private Reading(long tick, long supply, long base, long reserve, long converter, boolean measured) {
            if (tick < 0 || supply < 0 || base < 0 || reserve < 0 || converter < 0) {
                throw new IllegalArgumentException("Invalid power reading");
            }
            this.tick = tick;
            this.supply = supply;
            this.base = base;
            this.reserve = reserve;
            this.converter = converter;
            this.measured = measured;
        }

        public static Reading measured(long tick, long supply, long base, long reserve, long converter) {
            return new Reading(tick, supply, base, reserve, converter, true);
        }

        public static Reading percentage(long tick, long supply, long base, int percent, long converter) {
            if (percent < 0 || percent > 100 || supply < 0) throw new IllegalArgumentException("Invalid reserve");
            long reserve = supply / 100 * percent + (supply % 100 * percent + 99) / 100;
            return measured(tick, supply, base, reserve, converter);
        }

        /** Real branch limit only. This does not claim to measure the rest of the factory. */
        public static Reading fixed(long tick, long limit) {
            return new Reading(tick, 0, 0, 0, limit, false);
        }
    }

    public static final class Window {

        private final ResonanceGuard source;
        public final UUID branch;
        public final long tick, budget;
        public final int ceiling;
        public final boolean fresh, measured, deficit, reserveBreached, storageKnown, recovering;

        private Window(ResonanceGuard source, long tick, Reading reading, boolean fresh, boolean storageKnown,
            boolean recovering, int ceiling, long budget) {
            this.source = source;
            this.branch = source.branch;
            this.tick = tick;
            this.fresh = fresh;
            measured = fresh && reading.measured;
            deficit = measured && reading.supply < reading.base;
            reserveBreached = measured && reading.supply - reading.base < reading.reserve;
            this.storageKnown = storageKnown;
            this.recovering = recovering;
            this.ceiling = ceiling;
            this.budget = budget;
        }
    }

    boolean issued(Window window) {
        return window.source == this && window.tick == lastTick;
    }

    private final UUID branch;
    private final int stopPermille, resumePermille, stableTicks;
    private long lastTick = -1;
    private int ceiling = 8;
    private int streak;

    public ResonanceGuard(int stopPermille, int resumePermille, int stableTicks) {
        this(UUID.randomUUID(), stopPermille, resumePermille, stableTicks);
    }

    public ResonanceGuard(UUID branch, int stopPermille, int resumePermille, int stableTicks) {
        this.branch = Objects.requireNonNull(branch);
        if (stopPermille < 0 || stopPermille >= resumePermille || resumePermille > 1000 || stableTicks < 1) {
            throw new IllegalArgumentException("Invalid protection thresholds");
        }
        this.stopPermille = stopPermille;
        this.resumePermille = resumePermille;
        this.stableTicks = stableTicks;
    }

    /** Null or stale reading disables new boosts. Capacity zero denotes absent telemetry, never an empty battery. */
    public Window sample(long now, Reading reading, long stored, long capacity) {
        if (now <= lastTick || stored < 0 || capacity < stored) {
            throw new IllegalArgumentException("Out-of-order sample or impossible storage level");
        }
        if (now - lastTick != 1) streak = 0;
        lastTick = now;
        boolean fresh = reading != null && reading.tick == now;
        boolean known = capacity > 0;
        long budget = 0;
        if (fresh) {
            budget = reading.converter;
            if (reading.measured) {
                long margin = reading.supply - reading.base;
                budget = margin > reading.reserve ? Math.min(budget, margin - reading.reserve) : 0;
            }
        }
        if (known && stored < threshold(capacity, stopPermille)) ceiling = 1;
        if (ceiling < 8 && known && stored >= threshold(capacity, resumePermille) && budget > 0) {
            if (++streak == stableTicks) {
                ceiling *= 2;
                streak = 0;
            }
        } else {
            streak = 0;
        }
        // Losing the meter after an observed low battery cannot clear the protective latch.
        int limit = budget == 0 || (!known && ceiling < 8) ? 1 : ceiling;
        return new Window(this, now, reading, fresh, known, ceiling < 8, limit, limit == 1 ? 0 : budget);
    }

    private static long threshold(long capacity, int rate) {
        return capacity / 1000 * rate + (capacity % 1000 * rate + 999) / 1000;
    }

    public static final class Snapshot {

        public final UUID branch;
        public final int version, stopPermille, resumePermille, stableTicks, ceiling, streak;
        public final long lastTick;

        public Snapshot(int version, UUID branch, int stopPermille, int resumePermille, int stableTicks, int ceiling,
            int streak, long lastTick) {
            this.version = version;
            this.branch = branch;
            this.stopPermille = stopPermille;
            this.resumePermille = resumePermille;
            this.stableTicks = stableTicks;
            this.ceiling = ceiling;
            this.streak = streak;
            this.lastTick = lastTick;
        }
    }

    public Snapshot snapshot() {
        return new Snapshot(VERSION, branch, stopPermille, resumePermille, stableTicks, ceiling, streak, lastTick);
    }

    public static ResonanceGuard restore(Snapshot state) {
        if (state.version != VERSION || !Resonance.level(state.ceiling)
            || state.streak < 0
            || state.streak >= state.stableTicks
            || state.lastTick < -1) {
            throw new IllegalArgumentException("Unsupported or damaged protection state");
        }
        ResonanceGuard guard = new ResonanceGuard(
            state.branch,
            state.stopPermille,
            state.resumePermille,
            state.stableTicks);
        guard.ceiling = state.ceiling;
        guard.streak = state.streak;
        guard.lastTick = state.lastTick;
        return guard;
    }
}
