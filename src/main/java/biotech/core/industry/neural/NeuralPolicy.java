package biotech.core.industry.neural;

import biotech.core.industry.corridor.CorridorSession.Status;
import biotech.core.industry.corridor.CorridorSession.Window;
import biotech.core.industry.corridor.MoltingPolicy;

/** No new order book. Each sorter owns its requests, live batch, reference piece and unconsumed stock. */
public final class NeuralPolicy {

    private NeuralPolicy() {}

    /** A successor may be staged while the first job owns the die. Never refill an idle or blocked station. */
    public static boolean requestsLoad(Window view) {
        if (view == null || !view.mounted
            || view.changing
            || view.unresolved != 0
            || view.feed != 0
            || view.fines != 0
            || view.status != Status.INPUT && view.status != Status.WORKING) return false;
        long open = view.pending - (view.port == null ? 0 : 1);
        return open >= (view.paired ? 2 : 1);
    }

    public enum Demand {
        STOP,
        DONE,
        WAIT,
        LOAD
    }

    /** A grant names a specific pair of signed jobs on one load of one station. It owns no stock or quote. */
    public static final class Assignment {

        private final Object placement;
        private final long signature;
        private final boolean paired;
        private final int pieces;

        private Assignment(Object placement, Window initial, int pieces) {
            this.placement = placement;
            signature = initial.signature;
            paired = initial.paired;
            this.pieces = pieces;
        }

        public Demand demand(Object station, Window view) {
            if (placement != station || view == null
                || view.signature < signature
                || paired != view.paired
                || view.changing
                || view.unresolved != 0
                || view.status == Status.REVIEW
                || view.status == Status.DENIED
                || view.status == Status.OFFLINE) return Demand.STOP;
            // Both the pending count and the visible progress can repeat on an immediate cancel and re-sign.
            if (view.signature != signature || view.pending == 0) return Demand.DONE;
            if (!view.mounted || view.status == Status.TOOL) return Demand.STOP;
            long open = view.pending - (view.port == null ? 0 : 1);
            if (open == 0
                || view.feed >= open && view.fines >= open * pieces && (view.reference > 0 || view.port != null))
                return Demand.DONE;
            return requestsLoad(view) ? Demand.LOAD : Demand.WAIT;
        }
    }

    public static Assignment assign(Object placement, Window view, int pieces) {
        if (placement == null || view == null || pieces <= 0 || view.signature <= 0) return null;
        Assignment assignment = new Assignment(placement, view, pieces);
        Demand demand = assignment.demand(placement, view);
        return demand == Demand.LOAD || demand == Demand.WAIT ? assignment : null;
    }

    /** No change requiring a refund, cancellation, tool handoff or inventory copy can be a blueprint edit. */
    public static boolean configurable(Window view) {
        return MoltingPolicy.canReplace(view) && view.mounted && view.revision < Long.MAX_VALUE - 2;
    }

    /** A short-lived comparison. Identity markers belong to one load, even if an old revision is restored. */
    public static final class Difference {

        private final Object source, target;
        private final long north, south, issued;
        public final boolean before, after;

        private Difference(Object source, Window a, Object target, Window b, long tick) {
            this.source = source;
            this.target = target;
            north = a.revision;
            south = b.revision;
            issued = tick;
            before = b.paired;
            after = a.paired;
        }

        public boolean matches(Object source, Window a, Object target, Window b, long tick, int lifetime) {
            return this.source == source && this.target == target
                && tick >= issued
                && tick - issued < lifetime
                && configurable(a)
                && configurable(b)
                && a.revision == north
                && b.revision == south
                && before == b.paired
                && after == a.paired;
        }
    }

    public static Difference compare(Object source, Window a, Object target, Window b, long tick) {
        if (tick < 0 || source == null
            || target == null
            || source == target
            || !configurable(a)
            || !configurable(b)
            || a.paired == b.paired) return null;
        return new Difference(source, a, target, b, tick);
    }
}
