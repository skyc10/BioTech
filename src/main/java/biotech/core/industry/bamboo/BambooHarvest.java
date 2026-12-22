package biotech.core.industry.bamboo;

import java.util.Objects;

import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Operation;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.industry.ProcessRoute.Step;

/**
 * An approved pair of routes for one crystal grade and harvest timing. The sliced route shares the exact
 * growth step with whole rods. A rod becomes an intermediate or a saleable output, never both.
 */
public final class BambooHarvest {

    public enum Timing {
        SHOOT,
        MATURE,
        RIPE,
        FORCED
    }

    public enum Outlet {
        RODS,
        WAFERS
    }

    public final String id;
    public final Timing timing;
    public final ProcessRoute whole, sliced;
    public final Resource rod, wafer;

    public BambooHarvest(String id, Timing timing, Step growth, Step cut) {
        this(id, timing, growth, cut, null);
    }

    /**
     * Name the wafer explicitly for cutting recipes with additional item outputs. The dispatch target counts only
     * this product, while all outputs require real space. Without a primary key the single-output rule still applies.
     */
    public BambooHarvest(String id, Timing timing, Step growth, Step cut, Resource primaryWafer) {
        this.id = ProcessRoute.item(id).id;
        this.timing = Objects.requireNonNull(timing);
        whole = new ProcessRoute(id + "/whole", growth);
        rod = product(whole, null);
        if (cut == null) {
            if (primaryWafer != null) throw new IllegalArgumentException("Expected a cutting step");
            sliced = null;
            wafer = null;
        } else {
            sliced = new ProcessRoute(id + "/sliced", growth, cut);
            wafer = product(sliced, primaryWafer);
            Operation cutting = sliced.operations.get(1);
            if (sliced.outputs.containsKey(rod) || !whole.outputs.get(rod)
                .equals(cutting.inputs.get(rod))) {
                throw new IllegalArgumentException("Slicing must consume exactly the harvested rods");
            }
        }
    }

    private static Resource product(ProcessRoute route, Resource primary) {
        boolean assigned = primary == null ? route.outputs.size() == 1 : route.outputs.containsKey(primary);
        if (!assigned || !route.moldWear.isEmpty()) {
            throw new IllegalArgumentException("Expected a known primary crystal output and no tool loan");
        }
        for (Resource output : route.outputs.keySet()) {
            if (output.fluid || route.startup.containsKey(output))
                throw new IllegalArgumentException("Invalid product");
        }
        return primary == null ? route.outputs.keySet()
            .iterator()
            .next() : primary;
    }

    public ProcessRoute route(Outlet outlet) {
        return Objects.requireNonNull(outlet) == Outlet.RODS ? whole : sliced;
    }
}
