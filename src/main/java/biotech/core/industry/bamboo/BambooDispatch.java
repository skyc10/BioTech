package biotech.core.industry.bamboo;

import biotech.core.industry.ProcessRoute;
import biotech.core.industry.bamboo.BambooHarvest.Outlet;

/** Two real, independent bays. A readout can authorize one local load, never an inter-site stock transfer. */
public final class BambooDispatch {

    public enum Choice {
        WEST,
        EAST,
        MISMATCH,
        FULL,
        BLOCKED
    }

    public static final class Reading {

        private final BambooHarvest program;
        private final Outlet outlet;
        public final long goal, stock, gap;
        public final boolean ready;

        public Reading(BambooHarvest program, Outlet outlet, int batches, long stock, boolean ready) {
            if (batches < 1 || stock < 0 || program.route(outlet) == null)
                throw new IllegalArgumentException("Invalid production target");
            this.program = program;
            this.outlet = outlet;
            this.stock = stock;
            this.ready = ready;
            ProcessRoute route = program.route(outlet);
            long lot = route.outputs.get(outlet == Outlet.RODS ? program.rod : program.wafer);
            goal = Math.multiplyExact(lot, batches);
            gap = goal - stock >= lot ? goal - stock : 0;
        }

        public boolean same(Reading other) {
            return compatible(other) && stock == other.stock && ready == other.ready;
        }

        private boolean compatible(Reading other) {
            return outlet == other.outlet && goal == other.goal
                && program.timing == other.program.timing
                && (outlet == Outlet.RODS || program.wafer.equals(other.program.wafer))
                && program.route(outlet)
                    .same(other.program.route(other.outlet));
        }
    }

    private BambooDispatch() {}

    /** Prefer the larger gap, west on ties. Failover is only considered before any local transaction starts. */
    public static Choice choose(Reading west, Reading east) {
        if (!west.compatible(east)) return Choice.MISMATCH;
        if (west.gap == 0 && east.gap == 0) return Choice.FULL;
        if (west.ready && west.gap > 0 && (west.gap >= east.gap || !east.ready)) return Choice.WEST;
        return east.ready && east.gap > 0 ? Choice.EAST : Choice.BLOCKED;
    }
}
