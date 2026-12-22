package biotech.core.industry.street;

/**
 * One immediate transfer among neighbouring stores. The caller has already checked material identity.
 * An occupied destination is deliberately different from a free one with insufficient room.
 */
public final class SplitPlan {

    public static final int SHARE = 4;
    public static final int LOT = SHARE * 2;
    public static final int RESERVE = SHARE;
    public static final int OCCUPIED = -1, INVALID_ROOM = -2;

    public enum Status {
        READY,
        SHORT,
        BUSY,
        BLOCKED,
        INVALID
    }

    public final Status status;
    public final int westTaken, northTaken, northSent, eastSent, southSent, missing;

    private SplitPlan(Status status, int westTaken, int northTaken, int northSent, int eastSent, int southSent,
        int missing) {
        this.status = status;
        this.westTaken = westTaken;
        this.northTaken = northTaken;
        this.northSent = northSent;
        this.eastSent = eastSent;
        this.southSent = southSent;
        this.missing = missing;
    }

    private static SplitPlan stop(Status status, int missing) {
        return new SplitPlan(status, 0, 0, 0, 0, 0, missing);
    }

    /** A regular order serves every idle branch equally. Propagation also keeps one complete starter lot. */
    public static SplitPlan divide(int west, int northRoom, int eastRoom, boolean propagate) {
        if (west < 0 || northRoom < OCCUPIED || eastRoom < OCCUPIED) return stop(Status.INVALID, 0);
        boolean north = northRoom != OCCUPIED, east = eastRoom != OCCUPIED;
        int branches = (north ? 1 : 0) + (east ? 1 : 0);
        if (branches == 0) return stop(Status.BUSY, 0);
        int required = propagate ? RESERVE + SHARE * branches : branches;
        if (west < required) return stop(Status.SHORT, required - west);
        int share = propagate ? SHARE : Math.min(SHARE, west / branches);
        if (north && northRoom < share || east && eastRoom < share) return stop(Status.BLOCKED, 0);
        return new SplitPlan(Status.READY, share * branches, 0, north ? share : 0, east ? share : 0, 0, 0);
    }

    /** The rush outlet is excluded from ordinary division. */
    public static SplitPlan express(int west, int southRoom) {
        if (west < 0 || southRoom < OCCUPIED) return stop(Status.INVALID, 0);
        if (southRoom == OCCUPIED) return stop(Status.BUSY, 0);
        if (west == 0) return stop(Status.SHORT, 1);
        int sent = Math.min(SHARE, west);
        if (southRoom < sent) return stop(Status.BLOCKED, 0);
        return new SplitPlan(Status.READY, sent, 0, 0, 0, sent, 0);
    }

    /** Take equal shares where possible, then make up a short side from the other. The odd item goes west. */
    public static SplitPlan combine(int west, int north, int eastRoom, boolean rush) {
        if (west < 0 || north < 0 || eastRoom < OCCUPIED) return stop(Status.INVALID, 0);
        if (eastRoom == OCCUPIED) return stop(Status.BUSY, 0);
        int amount = (int) Math.min(LOT, (long) west + north);
        int required = rush ? 1 : LOT;
        if (amount < required) return stop(Status.SHORT, required - amount);
        if (eastRoom < amount) return stop(Status.BLOCKED, 0);
        int fromWest = Math.min(west, Math.max((amount + 1) / 2, amount - north));
        return new SplitPlan(Status.READY, fromWest, amount - fromWest, 0, amount, 0, 0);
    }
}
