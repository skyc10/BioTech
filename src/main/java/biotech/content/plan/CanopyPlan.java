package biotech.content.plan;

import biotech.core.power.SunflowerArray;

/** The two local tools have no inventory of their own. Existing GT stores are the sole source of their balances. */
public final class CanopyPlan {

    public static final String ARRAY = "sunflower_array", TREE = "world_tree";
    public static final int COLUMNS = 3, ROWS = 4;
    public static final int PETALS = COLUMNS * ROWS, PER_PETAL = 64;

    private CanopyPlan() {}

    public static int east(int petal) {
        return petal % COLUMNS - COLUMNS;
    }

    public static int south(int petal) {
        return petal / COLUMNS - 1;
    }

    /** A distinct north rim prevents two complete arrays from sharing the same patch of mirrors. */
    public static String mirror(int petal) {
        return petal < COLUMNS ? "glass_crystal" : "glass_grove";
    }

    /** One packet, never more than the shortfall for one harvest. A shaded panel contributes nothing. */
    public static long offer(int sunlit, long stored, long harvestCost) {
        if ((sunlit & ~SunflowerArray.ALL) != 0 || stored < 0 || harvestCost <= stored) return 0;
        return Math.min(harvestCost - stored, (long) Integer.bitCount(sunlit) * PER_PETAL);
    }

    public enum Shelf {

        WHEAT(11, 7 * DigesterPlan.MIX.batch),
        FOREST(12, 32);

        public final int selector, target;

        Shelf(int selector, int target) {
            this.selector = selector;
            this.target = target;
        }

        /** The hand sets the floor in the main pack. The hotbar is never counted or touched. */
        public int send(int reserve, long inPack, long onShelf) {
            if (reserve < 1 || reserve > 64 || inPack <= reserve || onShelf < 0 || onShelf >= target) return 0;
            return (int) Math.min(inPack - reserve, target - onShelf);
        }
    }
}
