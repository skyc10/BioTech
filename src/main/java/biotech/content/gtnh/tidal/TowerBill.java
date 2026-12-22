package biotech.content.gtnh.tidal;

/** Reusable shell bill from art/plan.js modes 3 and 5, not a count of the appearance cards' decorative blocks. */
public final class TowerBill {

    public static final int CLASSIC_FRAMES = 4994, CLASSIC_BUSES = 260, CLASSIC_GLASS = 24192;
    public static final int LEAF_FRAMES = 9754, LEAF_BUSES = 5059, LEAF_GLASS = 15090;
    public static final int FRAMES = LEAF_FRAMES - CLASSIC_FRAMES;
    public static final int BUSES = LEAF_BUSES - CLASSIC_BUSES;
    public static final int RETURNED = CLASSIC_GLASS - LEAF_GLASS;
    public static final int STACK = 64;
    public static final int PAIRS = Math.min(FRAMES, BUSES) / STACK;
    public static final int TAIL_FRAMES = FRAMES - STACK * PAIRS;
    public static final int TAIL_BUSES = BUSES - STACK * PAIRS;

    private TowerBill() {}
}
