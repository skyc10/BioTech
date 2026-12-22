package biotech.core.industry.street;

/** Require a pause before reusing the same station. Holding the button extends the pause on every repeat. */
public final class SplitTap {

    public static final int PAUSE = 10;
    private long last = -1;
    private int x, y, z;

    /** A waiting attended job is not a click. It must not extend the operator's manual cooldown. */
    public boolean ready(int x, int y, int z, long tick) {
        return tick >= 0 && (last < 0 || this.x != x || this.y != y || this.z != z || tick - last >= PAUSE);
    }

    public boolean accept(int x, int y, int z, long tick) {
        if (tick < 0) return false;
        boolean allowed = ready(x, y, z, tick);
        this.x = x;
        this.y = y;
        this.z = z;
        last = tick;
        return allowed;
    }
}
