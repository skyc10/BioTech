package biotech.core.power;

import java.util.Objects;
import java.util.UUID;

/**
 * Independent mirrors indexed by twelve bits. The adapter reports loaded, valid petals and metered natural input.
 * Artificial light is a separate load and cannot be fed into this collector.
 */
public final class SunflowerArray {

    public static final String ID = "biotech:sunflower_array";
    public static final int ALL = 0xfff;
    public static final int VERSION = 1;

    public final UUID port;
    public final long powerPerPetal, lightPerPetal;
    private long lastTick = -1;

    public SunflowerArray(UUID port, long powerPerPetal, long lightPerPetal) {
        this.port = Objects.requireNonNull(port);
        if (powerPerPetal < 1 || lightPerPetal < 1
            || powerPerPetal > Long.MAX_VALUE / 12
            || lightPerPetal > Long.MAX_VALUE / 12) {
            throw new IllegalArgumentException("Invalid mirror ratings");
        }
        this.powerPerPetal = powerPerPetal;
        this.lightPerPetal = lightPerPetal;
    }

    public static final class Harvest {

        public final long tick, generationLimit, greenhouseLight, accepted, stored, sequence;
        public final int sunPermille, generating, illuminating;

        private Harvest(long tick, int sunPermille, int generating, int illuminating, long generationLimit,
            long greenhouseLight, long accepted, long stored, long sequence) {
            this.tick = tick;
            this.sunPermille = sunPermille;
            this.generating = generating;
            this.illuminating = illuminating;
            this.generationLimit = generationLimit;
            this.greenhouseLight = greenhouseLight;
            this.accepted = accepted;
            this.stored = stored;
            this.sequence = sequence;
        }
    }

    /**
     * Consume this tick's single natural-light observation. A missing observation never produces catch-up energy.
     * Only accepted input is taken from the collector. The grid applies intake losses and owns the residue.
     */
    public Harvest collect(PowerGrid grid, UUID bank, PowerGrid.Route route, long tick, int loaded, int generators,
        int greenhouse, int sunPermille, long measuredInput) {
        if (tick <= lastTick || !port.equals(route.port)
            || ((loaded | generators | greenhouse) & ~ALL) != 0
            || (generators & greenhouse) != 0
            || sunPermille < 0
            || sunPermille > 1000
            || measuredInput < 0) {
            throw new IllegalArgumentException("Invalid or repeated sunlight observation");
        }
        int generating = Integer.bitCount(loaded & generators);
        int illuminating = Integer.bitCount(loaded & greenhouse);
        long limit = Conversion.output(generating * powerPerPetal, sunPermille, 0);
        long light = Conversion.output(illuminating * lightPerPetal, sunPermille, 0);
        long available = Math.min(limit, measuredInput);
        long accepted = 0, stored = 0, sequence = 0;
        if (available > 0) {
            long before = grid.stored(bank);
            PowerGrid.Transfer transfer = grid
                .prepare(Math.addExact(grid.lastSequence(), 1), tick, bank, route, PowerGrid.Flow.CHARGE, available);
            if (transfer != null) {
                sequence = transfer.sequence;
                accepted = transfer.offered;
                if (!grid.settle(sequence, accepted)) throw new IllegalStateException("Unreconciled solar power");
                stored = grid.stored(bank) - before;
            }
        }
        lastTick = tick;
        return new Harvest(tick, sunPermille, generating, illuminating, limit, light, accepted, stored, sequence);
    }

    public static final class Snapshot {

        public final int version;
        public final UUID port;
        public final long powerPerPetal, lightPerPetal, lastTick;

        public Snapshot(int version, UUID port, long powerPerPetal, long lightPerPetal, long lastTick) {
            this.version = version;
            this.port = port;
            this.powerPerPetal = powerPerPetal;
            this.lightPerPetal = lightPerPetal;
            this.lastTick = lastTick;
        }
    }

    public Snapshot snapshot() {
        return new Snapshot(VERSION, port, powerPerPetal, lightPerPetal, lastTick);
    }

    public static SunflowerArray restore(Snapshot state) {
        if (state.version != VERSION || state.lastTick < -1) throw new IllegalArgumentException("Invalid array record");
        SunflowerArray result = new SunflowerArray(state.port, state.powerPerPetal, state.lightPerPetal);
        result.lastTick = state.lastTick;
        return result;
    }
}
