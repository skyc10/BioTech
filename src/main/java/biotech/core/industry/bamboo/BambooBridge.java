package biotech.core.industry.bamboo;

import java.util.Objects;
import java.util.UUID;

import biotech.core.industry.IndustryLedger.Node;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.bamboo.BambooHarvest.Outlet;

/** A dispatch connection between independent workshops. No inventory, power or job moves into the bridge. */
public final class BambooBridge {

    public static final class Target {

        public final long desired;
        public final int bay;
        public final Node node;

        public Target(long desired, int bay, Node node) {
            if (desired < 0 || bay < 0) throw new IllegalArgumentException("Invalid crystal order");
            this.desired = desired;
            this.bay = bay;
            this.node = Objects.requireNonNull(node);
        }
    }

    private final BambooWorkshop left, right;
    private final int bridge;

    public BambooBridge(BambooWorkshop left, BambooWorkshop right, int acceptedBlocks) {
        if (left.id.equals(right.id) || left.stalks() != left.layout.maximum
            || right.stalks() != right.layout.maximum
            || acceptedBlocks != left.layout.bridge
            || acceptedBlocks != right.layout.bridge) {
            throw new IllegalArgumentException("Expected two distinct full racks and a verified bridge");
        }
        this.left = left;
        this.right = right;
        this.bridge = acceptedBlocks;
    }

    public int blocks() {
        return Math.addExact(Math.addExact(left.blocks(), right.blocks()), bridge);
    }

    /** Choose the larger gap that can accept a full batch. A fallback must have its own unmet demand. */
    public Result dispatch(UUID job, String program, Outlet outlet, Target a, Target b) {
        if (left.stage(job) != null || right.stage(job) != null) return Result.DUPLICATE;
        if (!left.compatible(right, program, outlet)) return Result.NOT_ALLOWED;
        long first = left.gap(program, outlet, a.desired);
        long second = right.gap(program, outlet, b.desired);
        if (first == 0 && second == 0) return Result.WRONG_STAGE;
        boolean preferLeft = first >= second;
        Target primary = preferLeft ? a : b;
        Target fallback = preferLeft ? b : a;
        BambooWorkshop site = preferLeft ? left : right;
        Result result = site.start(primary.bay, job, program, outlet, false, primary.node);
        if (result == Result.OK || first == 0 || second == 0 || site.stage(job) != null) return result;
        return (preferLeft ? right : left).start(fallback.bay, job, program, outlet, false, fallback.node);
    }
}
