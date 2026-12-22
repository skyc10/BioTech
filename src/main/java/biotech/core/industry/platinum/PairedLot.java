package biotech.core.industry.platinum;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Operation;
import biotech.core.industry.ProcessRoute.Resource;

/**
 * Route the final machine's solid outputs together with one selected fluid. Other ports and earlier residues
 * remain with their original machines. This is a material requirement, never proof that processing happened.
 */
public final class PairedLot {

    public enum Status {
        READY,
        MISSING_ITEMS,
        MISSING_FLUID,
        RESERVED,
        BLOCKED
    }

    public final Map<Resource, Long> items;
    public final Resource liquid;
    public final long volume;
    public final boolean reserve;

    public PairedLot(ProcessRoute route, Resource liquid, boolean reserve) {
        Operation end = route.operations.get(route.operations.size() - 1);
        Map<Resource, Long> solids = new LinkedHashMap<>();
        end.outputs.forEach((resource, amount) -> { if (!resource.fluid) solids.put(resource, amount); });
        if (solids.isEmpty() || !liquid.fluid || !end.outputs.containsKey(liquid)) {
            throw new IllegalArgumentException("Expected a final item and fluid delivery");
        }
        items = Collections.unmodifiableMap(solids);
        this.liquid = liquid;
        volume = end.outputs.get(liquid);
        this.reserve = reserve;
        if (reserve && (route.startup.getOrDefault(liquid, 0L) != volume || route.netProduced(liquid) != 0)) {
            throw new IllegalArgumentException("The selected return does not replenish one complete charge");
        }
    }

    /** The receiver holds at most one complete starting charge. Never combine a fragment with a second full lot. */
    public Status check(Map<Resource, Long> stock, long held, long fillable) {
        if (held < 0 || fillable < 0) throw new IllegalArgumentException("Negative tank quantity");
        if (reserve && held != 0) return Status.RESERVED;
        for (Map.Entry<Resource, Long> entry : items.entrySet()) {
            if (stock.getOrDefault(entry.getKey(), 0L) < entry.getValue()) return Status.MISSING_ITEMS;
        }
        if (stock.getOrDefault(liquid, 0L) < volume) return Status.MISSING_FLUID;
        return fillable >= volume ? Status.READY : Status.BLOCKED;
    }
}
