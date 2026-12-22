package biotech.core.industry;

/** One non-persistent authorization. A turn is consumed before calling the station, even if it is busy. */
public final class AttendedShift {

    public static final int MAX_REQUEST = 64, MAX_ACTIVE = 4;
    public static final int INTERVAL = 20, DURATION = 12000, RELEASE_TICKS = 10;

    public enum Turn {
        IDLE,
        DUE,
        EXPIRED
    }

    public final int limit;
    private final long start;
    private long seen, last;
    private int sent;
    private boolean attempting, expired;

    public AttendedShift(long now, int limit) {
        if (now < 0 || limit < 1 || limit > MAX_REQUEST) throw new IllegalArgumentException("Invalid shift request");
        start = seen = last = now;
        this.limit = limit;
    }

    /** A held button repeats frequently. Measure quiet time from the latest click, including repeats. */
    public static boolean repeat(long previous, long now) {
        return previous >= 0 && now >= previous && now - previous < RELEASE_TICKS;
    }

    public int sent() {
        return sent;
    }

    /** A status query cannot consume, reschedule or extend a turn. */
    public int remaining(long now) {
        return expired || sent == limit || now < seen || now - start >= DURATION ? 0 : DURATION - (int) (now - start);
    }

    /** Missing turns are lost. Taking an item in hand or opening a container never builds a backlog. */
    public Turn poll(long now, boolean ready) {
        if (attempting || sent == limit) return Turn.IDLE;
        if (remaining(now) == 0) {
            expired = true;
            return Turn.EXPIRED;
        }
        seen = now;
        if (now - last < INTERVAL) return Turn.IDLE;
        last = now;
        attempting = ready;
        return ready ? Turn.DUE : Turn.IDLE;
    }

    /** Only the station can confirm a completed transfer. This counter grants no stock or credit. */
    public boolean finish(boolean committed) {
        if (!attempting) throw new IllegalStateException("No outstanding shift attempt");
        attempting = false;
        if (committed) sent++;
        return sent == limit;
    }
}
