package biotech.core.industry.archipelago;

/** A single local sailing. Cargo stays in the source bus until the owner confirms receipt at the other gate. */
public final class FreightWindow {

    public static final int CAPACITY = 8;
    public static final int DELAY = 100;
    public static final int EXPIRES = 1200;
    public static final int RANGE = 6;

    public final int kits;
    private final long requested;

    public FreightWindow(int kits, long requested) {
        if (kits < 1 || kits > CAPACITY || requested < 0) throw new IllegalArgumentException("Invalid freight call");
        this.kits = kits;
        this.requested = requested;
    }

    /** -1 closes the call, 0 allows receipt, positive values count down in server ticks. */
    public int remaining(long now) {
        if (now < requested || now - requested >= EXPIRES) return -1;
        return (int) Math.max(0, DELAY - (now - requested));
    }

    public static boolean inRange(int east, int south) {
        return east >= -RANGE && east <= RANGE
            && south >= -RANGE
            && south <= RANGE
            && (east != 0 || south != 0)
            && east * east + south * south <= RANGE * RANGE;
    }
}
