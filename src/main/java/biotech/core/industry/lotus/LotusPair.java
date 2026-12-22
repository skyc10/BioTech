package biotech.core.industry.lotus;

import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.industry.ProcessRoute.Step;

/**
 * Two separately metered single operations from an approved catalog. The hot ingot is their only shared port.
 * Research, selectors, co-products and any additional coolant stay on the original operation.
 */
public final class LotusPair {

    public final String id;
    public final ProcessRoute furnace, freezer;
    public final Resource hot, cooled;
    public final int minimumHeat;
    public final long batch, energy;
    public final Set<Resource> supplies, products;

    public LotusPair(String id, int minimumHeat, Step blast, Step cool, Resource hot, Resource cooled) {
        this.id = ProcessRoute.item(id).id;
        this.hot = Objects.requireNonNull(hot);
        this.cooled = Objects.requireNonNull(cooled);
        this.minimumHeat = minimumHeat;
        furnace = new ProcessRoute(id + "/furnace", blast);
        freezer = new ProcessRoute(id + "/freezer", cool);
        batch = furnace.outputs.getOrDefault(hot, 0L);
        if (minimumHeat <= 0 || hot.fluid
            || cooled.fluid
            || hot.equals(cooled)
            || batch == 0
            || freezer.startup.getOrDefault(hot, 0L) != batch
            || freezer.outputs.getOrDefault(cooled, 0L) != batch
            || furnace.startup.containsKey(hot)
            || freezer.outputs.containsKey(hot)
            || furnace.operations.get(0).recipe.equals(freezer.operations.get(0).recipe)
            || furnace.operations.get(0).research == null
            || freezer.operations.get(0).research == null
            || !furnace.moldWear.isEmpty()
            || !freezer.moldWear.isEmpty()) {
            throw new IllegalArgumentException("Unverified furnace and freezer pairing");
        }
        Set<Resource> incoming = new HashSet<>(furnace.startup.keySet());
        incoming.addAll(freezer.startup.keySet());
        incoming.remove(hot);
        Set<Resource> outgoing = new HashSet<>(furnace.outputs.keySet());
        outgoing.addAll(freezer.outputs.keySet());
        if (!Collections.disjoint(incoming, outgoing) || furnace.outputs.containsKey(cooled)) {
            throw new IllegalArgumentException("Unapproved material loop");
        }
        supplies = Collections.unmodifiableSet(incoming);
        products = Collections.unmodifiableSet(outgoing);
        // No heat credit or cross-stage discount. Energy is the cost of one batch through both operations.
        energy = Math.addExact(furnace.energy, freezer.energy);
    }

    public int missingHeat(int kelvin) {
        if (kelvin < 0) throw new IllegalArgumentException("Negative temperature");
        return Math.max(0, minimumHeat - kelvin);
    }

    boolean same(LotusPair other) {
        return other != null && hot.equals(other.hot)
            && cooled.equals(other.cooled)
            && minimumHeat == other.minimumHeat
            && furnace.same(other.furnace)
            && freezer.same(other.freezer);
    }
}
