package biotech.core.industry.street;

/** One operator's observation budget, shared by all eyes during the same visit. */
public final class CargoSurvey {

    public static final int READINGS = 3, PERIOD = 200, VISIBLE = 2;
    private static final int GAP = 10;
    private final long[] uses = new long[READINGS];
    private int count;

    /** Return the number of ticks until another reading, consuming one only when the return value is zero. */
    public int request(long now) {
        if (now < 0 || count > 0 && now < uses[count - 1]) return PERIOD;
        int expired = 0;
        while (expired < count && now - uses[expired] >= PERIOD) expired++;
        if (expired > 0) {
            count -= expired;
            System.arraycopy(uses, expired, uses, 0, count);
        }
        int wait = count == READINGS ? PERIOD - (int) (now - uses[0]) : 0;
        if (count > 0) wait = Math.max(wait, GAP - (int) (now - uses[count - 1]));
        if (wait > 0) return wait;
        uses[count++] = now;
        return 0;
    }
}
