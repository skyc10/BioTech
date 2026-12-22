package biotech.core.industry.bamboo;

/** Four independent workshops in two rows. Neither expansion nor the harvest clock grants a recipe. */
public final class BambooTillers {

    public static final int PLACES = 4;
    public static final int PERIOD = 400;
    private static final int INTERVAL = PERIOD / PLACES;
    static final int PITCH = 7;

    private BambooTillers() {}

    /** Place a second row towards the longer side, retaining the original bench even in a narrow plot. */
    public static int row(int before, int after) {
        if (before < 0 || after < 0 || Math.max(before, after) < 5)
            throw new IllegalArgumentException("Narrow crystal plot");
        return before > after ? -Math.min(PITCH, before) : Math.min(PITCH, after);
    }

    /** At a five-block pitch, offset the second power supply by one level to clear the original bench. */
    public static int rise(int place, int row, boolean below) {
        if (place < 0 || place >= PLACES || Math.abs(row) < 5 || Math.abs(row) > PITCH)
            throw new IllegalArgumentException("Invalid crystal row");
        int height = place / 2 * PITCH + (Math.abs(row) == 5 ? place % 2 : 0);
        return below ? -height : height;
    }

    public static int next(int turn) {
        check(turn);
        return turn == PLACES ? 0 : turn + 1;
    }

    /** Only the transfer of a finished rod is timed. Missed turns do not accrue a debt or extra output. */
    public static boolean open(int turn, long now) {
        check(turn);
        return turn == 0 || Math.floorMod(now, PERIOD) == (turn - 1) * INTERVAL;
    }

    private static void check(int turn) {
        if (turn < 0 || turn > PLACES) throw new IllegalArgumentException("Invalid harvest turn");
    }
}
