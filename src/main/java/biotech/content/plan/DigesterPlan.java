package biotech.content.plan;

import java.util.Collections;

import biotech.core.farm.FarmPlan;
import biotech.core.farm.FarmPlan.Status;
import biotech.core.farm.FarmPlan.Supply;
import biotech.core.farm.WorldTree;
import biotech.core.farm.WorldTree.Kind;
import biotech.core.farm.WorldTree.Route;

/** One click approves one input and one lot. The processing machine keeps all outputs and consumes its own supplies. */
public enum DigesterPlan {

    MIX("biotech:mix/compost", "biotech:wheat", 4, 100, "biotech:compost", 1, 200, 15),
    BREW("biotech:brew/biomass", "biotech:compost", 4, 750, "biotech:biomass", 750, 128, 4);

    public static final String STATION = "biotech:digester";

    public final String id, input, output;
    public final int batch, water, amount, ticks, power;

    DigesterPlan(String id, String input, int batch, int water, String output, int amount, int ticks, int power) {
        this.id = id;
        this.input = input;
        this.batch = batch;
        this.water = water;
        this.output = output;
        this.amount = amount;
        this.ticks = ticks;
        this.power = power;
    }

    /** Use the installed machine's effective work and draw. A successful check only permits a physical transfer. */
    public Status check(String sample, Kind kind, int floor, long stock, long room, long energy, long duration,
        long draw) {
        if (floor < 1 || floor > 64 || !input.equals(sample)) return Status.NOT_LISTED;
        if (duration < 1 || draw < 1) return Status.UNCALIBRATED;
        WorldTree policy = new WorldTree(Collections.singletonMap(sample, (long) floor));
        Route route = new Route(id, input, batch, output, amount, duration, draw);
        Supply capacity = new Supply(
            Collections.singleton(id),
            Collections.singletonMap(input, stock),
            Collections.singletonMap(output, room),
            draw);
        FarmPlan plan = policy.plan(route, input, kind, 1, capacity);
        return plan.ready() && energy < plan.energy ? Status.NO_POWER : plan.status;
    }
}
