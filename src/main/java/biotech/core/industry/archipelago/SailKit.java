package biotech.core.industry.archipelago;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import biotech.core.industry.IndustryLedger;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.ProcessRoute.Resource;

/**
 * The paired station can work alone. Both exact sail variants and all supports leave the source together.
 * The receiver must be ready for the complete kit before the owner confirms this local handover.
 */
public final class SailKit {

    public final Resource left, right, brace;
    public final long braces;
    public final Map<Resource, Long> contents;

    public SailKit(Resource left, Resource right, Resource brace, long braces) {
        if (left.fluid || right.fluid
            || brace.fluid
            || left.equals(right)
            || left.equals(brace)
            || right.equals(brace)
            || braces < 1) throw new IllegalArgumentException("Expected two different sails and their supports");
        this.left = left;
        this.right = right;
        this.brace = brace;
        this.braces = braces;
        Map<Resource, Long> kit = new LinkedHashMap<>();
        kit.put(left, 1L);
        kit.put(right, 1L);
        kit.put(brace, braces);
        contents = Collections.unmodifiableMap(kit);
    }

    /** Stage one complete set at a time, keeping a second set in the local return loop. */
    public Result releaseBraces(long available, long waiting) {
        if (available < 0 || waiting < 0) throw new IllegalArgumentException("Invalid brace inventory");
        if (waiting != 0) return Result.OUTPUT_BLOCKED;
        // Subtract once rather than doubling a configurable bill of materials.
        return available - braces >= braces ? Result.OK : Result.SHORT_INPUT;
    }

    /** Physical shortage only. Protected balances and pending holds are checked atomically on handover. */
    public Map<Resource, Long> missing(IndustryLedger source) {
        Map<Resource, Long> shortage = new LinkedHashMap<>();
        contents.forEach((key, required) -> {
            long held = source.stock(key);
            if (held < required) shortage.put(key, required - held);
        });
        return Collections.unmodifiableMap(shortage);
    }

    public Result handover(IndustryLedger source, UUID receipt, boolean authorized, boolean receiverReady) {
        if (!authorized) return Result.DENIED;
        if (!receiverReady) return Result.OUTPUT_BLOCKED;
        return source.ship(Objects.requireNonNull(receipt), contents, true);
    }
}
