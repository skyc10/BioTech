package biotech.core.industry.district;

/**
 * One hand-off per request, starting at the finished end. The only progress record is the actual
 * output sitting in each machine. A negative count denotes a foreign, damaged or unreadable stack.
 */
public enum WindowOrder {

    CUT,
    ASSEMBLE,
    DELIVER,
    MIXED,
    BUSY,
    BLOCKED;

    public static WindowOrder next(boolean idle, int plates, int perWindow, int windows, boolean room) {
        if (!idle) return BUSY;
        if (perWindow <= 0 || plates != 0 && plates != perWindow || windows < 0 || windows > 1) return MIXED;
        if (!room) return BLOCKED;
        if (windows == 1) return DELIVER;
        return plates == perWindow ? ASSEMBLE : CUT;
    }
}
