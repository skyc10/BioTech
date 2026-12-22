package biotech.core.industry.lotus;

import java.util.Objects;
import java.util.UUID;

import biotech.core.industry.ProcessRoute;
import biotech.core.industry.lotus.TwinLotus.History;
import biotech.core.industry.lotus.TwinLotus.Organ;

/**
 * Two original machines qualify a local pairing. Only completed samples survive a restart.
 * A proof is evidence, never credit for a product or permission to replay an old shipment.
 */
public final class LotusResearch implements History {

    public static final class Proof {

        public final Organ organ;
        public final long count, clock, voltage, power;
        public final int duration, kelvin;

        public Proof(Organ organ, long count, long clock, long voltage, long power, int duration, int kelvin) {
            this.organ = Objects.requireNonNull(organ);
            if (organ.machine.equals(organ.receipt) || count < 1
                || duration < 1
                || clock < duration
                || voltage < 1
                || power < 1
                || power > voltage
                || kelvin < 0
                || power > Long.MAX_VALUE / duration) throw new IllegalArgumentException("Invalid original delivery");
            this.count = count;
            this.clock = clock;
            this.voltage = voltage;
            this.power = power;
            this.duration = duration;
            this.kelvin = kelvin;
        }

        public boolean current(UUID machine, long completed, long tick) {
            return organ.machine.equals(machine) && completed >= count && tick >= clock;
        }

        private boolean disjoint(Proof other) {
            return !contains(other.organ.machine) && !contains(other.organ.receipt);
        }

        private boolean contains(UUID id) {
            return organ.machine.equals(id) || organ.receipt.equals(id);
        }
    }

    /** Observe one locked operation from progress zero, with its own clock and an initially empty output. */
    public static final class Trial {

        private final Proof expected;
        private int elapsed;
        private boolean ended;

        public Trial(UUID machine, long completed, long clock, long voltage, long power, int duration, int kelvin) {
            expected = new Proof(
                new Organ(machine, UUID.randomUUID()),
                Math.addExact(completed, 1),
                Math.addExact(clock, duration),
                voltage,
                power,
                duration,
                kelvin);
        }

        /** Missing samples, a clock rewind, early output or a changed power draw invalidate the entire attempt. */
        public boolean running(long clock, int progress, long completed, long power, long stock) {
            if (ended || elapsed >= expected.duration
                || progress != elapsed
                || clock != expected.clock - expected.duration + elapsed
                || completed != expected.count - 1
                || power != expected.power
                || stock != 0) {
                ended = true;
                return false;
            }
            elapsed++;
            return true;
        }

        /** The station admits only single-output, single-unit catalog entries. */
        public Proof finish(long clock, long lastWorkingTick, long completed, long stock) {
            if (ended) return null;
            ended = true;
            return elapsed == expected.duration && clock == expected.clock
                && lastWorkingTick == clock
                && completed == expected.count
                && stock == 1 ? expected : null;
        }
    }

    public final LotusPair pair;
    public final UUID team;
    public final Proof hot, cold;

    public LotusResearch(LotusPair pair, UUID team, Proof hot, Proof cold) {
        this.pair = Objects.requireNonNull(pair);
        this.team = Objects.requireNonNull(team);
        this.hot = Objects.requireNonNull(hot);
        this.cold = cold;
        if (pair.batch != 1 || pair.furnace.outputs.size() != 1
            || pair.freezer.outputs.size() != 1
            || hot.contains(team)
            || hot.kelvin < pair.minimumHeat
            || hot.voltage < pair.furnace.operations.get(0).voltage
            || cold != null && (!hot.disjoint(cold) || cold.contains(team)
                || cold.kelvin != 0
                || cold.voltage < pair.freezer.operations.get(0).voltage))
            throw new IllegalArgumentException("Unqualified lotus pairing");
    }

    @Override
    public boolean delivered(UUID team, Organ organ, ProcessRoute route) {
        if (!this.team.equals(team) || organ == null) return false;
        Proof proof = pair.furnace.same(route) ? hot : pair.freezer.same(route) ? cold : null;
        return proof != null && proof.organ.machine.equals(organ.machine) && proof.organ.receipt.equals(organ.receipt);
    }

    /** A transfer needs another observed hot delivery. Neither qualification sample can be spent. */
    public boolean canForward(UUID operatorTeam, UUID freezer, Proof next) {
        return team.equals(operatorTeam) && cold != null
            && cold.organ.machine.equals(freezer)
            && next != null
            && hot.organ.machine.equals(next.organ.machine)
            && next.count > hot.count
            && next.clock - next.duration >= hot.clock
            && next.kelvin >= pair.minimumHeat
            && next.voltage >= pair.furnace.operations.get(0).voltage
            && !next.organ.receipt.equals(hot.organ.receipt)
            && !cold.contains(next.organ.receipt)
            && !next.contains(team);
    }
}
