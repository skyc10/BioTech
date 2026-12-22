package biotech.core.industry.water;

/** A synchronous handoff through one or two physically independent lanes. Each keeps its own fluid identity. */
public final class WaterTransfer {

    public enum Phase {
        READY,
        DRAINED,
        FILLED
    }

    public interface Lane {

        boolean matches(Phase phase);

        boolean drain();

        boolean fill();

        boolean reverseFill();

        boolean reverseDrain();
    }

    private WaterTransfer() {}

    /** Simulate all lanes first. No second choice is attempted once a write starts. */
    public static boolean commit(Lane... lanes) {
        if (lanes.length < 1 || lanes.length > 2 || lanes.length == 2 && lanes[0] == lanes[1])
            throw new IllegalArgumentException("Expected one or two distinct lanes");
        for (Lane lane : lanes) if (lane == null || !lane.matches(Phase.READY)) return false;
        int drawn = 0, filled = 0;
        boolean committed = false;
        try {
            for (Lane lane : lanes) {
                if (lanes.length > 1 && !lane.matches(Phase.READY)) return false;
                drawn++;
                if (!lane.drain()) return false;
            }
            for (Lane lane : lanes) {
                if (!lane.matches(Phase.DRAINED)) return false;
                filled++;
                if (!lane.fill()) return false;
            }
            for (Lane lane : lanes) if (!lane.matches(Phase.FILLED)) return false;
            committed = true;
            return true;
        } finally {
            if (!committed) rollback(lanes, drawn, filled);
        }
    }

    /** A failed reversal on one route must not issue its water twice or strand the other independent route. */
    private static void rollback(Lane[] lanes, int drawn, int filled) {
        IllegalStateException error = null;
        for (int i = drawn - 1; i >= 0; i--) {
            try {
                if (i < filled && !lanes[i].reverseFill()) throw new IllegalStateException("Receiver " + i);
                if (!lanes[i].reverseDrain()) throw new IllegalStateException("Source " + i);
            } catch (RuntimeException | LinkageError failure) {
                if (error == null) error = new IllegalStateException("Inspect water ports before retrying");
                error.addSuppressed(failure);
            }
        }
        if (error != null) throw error;
    }
}
