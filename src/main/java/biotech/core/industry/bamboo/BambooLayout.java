package biotech.core.industry.bamboo;

/** Counts accepted physical additions only. The caller verifies the shape and construction receipts. */
public final class BambooLayout {

    public enum Section {
        STALK,
        SLICER
    }

    public final int bench, first, extra, maximum, slicer, bridge;

    public BambooLayout(int bench, int first, int extra, int maximum, int slicer, int bridge) {
        if (bench < 1 || first < 1 || extra < 1 || maximum < 1 || slicer < 1 || bridge < 1) {
            throw new IllegalArgumentException("Invalid crystal workshop dimensions");
        }
        this.bench = bench;
        this.first = first;
        this.extra = extra;
        this.maximum = maximum;
        this.slicer = slicer;
        this.bridge = bridge;
        linked(maximum, true, maximum, true);
    }

    public int blocks(int stalks, boolean cutting) {
        if (stalks < 0 || stalks > maximum || stalks == 0 && cutting) {
            throw new IllegalArgumentException("Invalid crystal workshop");
        }
        if (stalks == 0) return bench;
        int rack = Math.addExact(first, Math.multiplyExact(stalks - 1, extra));
        return Math.addExact(Math.addExact(bench, rack), cutting ? slicer : 0);
    }

    /** Zero means the requested addition cannot be installed at this stage. */
    public int next(int stalks, boolean cutting, Section section) {
        blocks(stalks, cutting);
        switch (section) {
            case STALK:
                return stalks == maximum ? 0 : stalks == 0 ? first : extra;
            case SLICER:
                return stalks == 0 || cutting ? 0 : slicer;
            default:
                throw new IllegalArgumentException("Unknown section");
        }
    }

    public int linked(int left, boolean leftCutting, int right, boolean rightCutting) {
        if (left != maximum || right != maximum) throw new IllegalArgumentException("Two workshops required");
        return Math.addExact(Math.addExact(blocks(left, leftCutting), blocks(right, rightCutting)), bridge);
    }
}
