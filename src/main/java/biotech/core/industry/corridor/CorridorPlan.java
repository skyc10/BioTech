package biotech.core.industry.corridor;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import biotech.core.industry.IndustryLedger;
import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.industry.corridor.OutputMembrane.Port;
import biotech.core.industry.corridor.OutputMembrane.Rule;

/**
 * One measured sorting pass. Input and destination keys describe physical bins, not transformations.
 * The two material grades leave in exactly the quantities supplied. One reference piece always circulates.
 */
public final class CorridorPlan {

    public final String key, slot;
    public final List<String> branches;
    public final Resource feed, fines, reference, product;
    public final int pieces, inputLimit, mainLimit, sideLimit, overflowLimit;
    public final long voltage;
    public final ProcessRoute route;

    /** A change to the mapping, timing or bin sizes requires a different stable profile key. */
    public CorridorPlan(String key, String slot, int pieces, int inputLimit, int mainLimit, int sideLimit,
        int overflowLimit, int ticks, long voltage, long power) {
        this.key = BatchPath.logicalId(key);
        this.slot = BatchPath.logicalId(slot);
        if (key.length() > 96 || pieces < 1
            || inputLimit < 2L * pieces
            || mainLimit < 1
            || sideLimit < 1
            || overflowLimit < 0
            || (long) sideLimit + overflowLimit < pieces
            || power > voltage) throw new IllegalArgumentException("Invalid sorting capacities");
        this.pieces = pieces;
        this.inputLimit = inputLimit;
        this.mainLimit = mainLimit;
        this.sideLimit = sideLimit;
        this.overflowLimit = overflowLimit;
        this.voltage = voltage;
        branches = Collections.unmodifiableList(Arrays.asList(key + "/left", key + "/right"));
        feed = ProcessRoute.item(key + "/feed");
        fines = ProcessRoute.item(key + "/fines");
        reference = ProcessRoute.item(key + "/reference");
        product = ProcessRoute.item(key + "/checked");
        route = new ProcessRoute(
            key,
            new ProcessRoute.Step(key + "/sort", key + "/gauge", voltage, power, ticks).itemIn(feed.id, 1)
                .itemIn(fines.id, pieces)
                .itemIn(reference.id, 1)
                .itemOut(product.id, 1)
                .itemOut(reference.id, pieces + 1L)
                .mold(slot, 0));
    }

    public boolean known(String kind, String id) {
        switch (kind) {
            case "item":
                return feed.id.equals(id) || fines.id.equals(id) || reference.id.equals(id) || product.id.equals(id);
            case "zone":
            case "node":
                return branches.contains(id);
            case "mold":
                return slot.equals(id);
            case "route":
                return key.equals(id);
            case "recipe":
                return route.operationAt(0).recipe.equals(id);
            case "circuit":
                return route.operationAt(0).circuit.equals(id);
            default:
                return false;
        }
    }

    boolean matches(ProcessRoute stored) {
        return route.same(stored);
    }

    /** The receiver excludes the offered output. The reference already in the current job cannot fill its own gap. */
    OutputMembrane.Plan split(int main, int side, int overflow, boolean connected) {
        IndustryLedger receiver = new IndustryLedger(route.peakPower);
        Map<Resource, Rule> rules = new LinkedHashMap<>();
        rules.put(product, new Rule(Port.MAIN, 0, 0, 0, connected ? mainLimit - main : 0, 0));
        rules.put(reference, new Rule(Port.BYPRODUCT, 1, 0, 1, sideLimit - side, overflowLimit - overflow));
        return OutputMembrane.plan(receiver, route.outputs, rules);
    }
}
