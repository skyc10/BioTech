package biotech.core.planet;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import biotech.core.batch.BatchPlan;
import biotech.core.batch.Talent;
import biotech.core.batch.WorkOrder;

/**
 * One team's server-side chamber ledger. Same slots before and after the garden upgrade. The host supplies only
 * local stock, atomic charges, paid ticks and actual transfers. Neither remote chunks nor observers enter the API.
 */
public final class StarGarden {

    public static final int VERSION = 1;

    /** External incoming excludes this ledger. Free is physical space before incoming and chamber reservations. */
    public static final class Stock {

        public final long available;
        public final long incoming;
        public final long free;

        public Stock(long available, long incoming, long free) {
            if (available < 0 || incoming < 0 || free < 0) throw new IllegalArgumentException("Invalid stock");
            this.available = available;
            this.incoming = incoming;
            this.free = free;
        }
    }

    /** Refill is a persisted hysteresis latch. The interval between thresholds has no implicit default demand. */
    public static final class Target {

        public final String output;
        public final long low;
        public final long high;
        public final boolean critical;
        public final boolean refill;
        public final long delivered;
        public final long gardenDelivered;

        public Target(String output, long low, long high, boolean critical, boolean refill, long delivered,
            long gardenDelivered) {
            if (low <= 0 || high < low || delivered < 0 || gardenDelivered < 0 || gardenDelivered > delivered) {
                throw new IllegalArgumentException("Invalid chamber target");
            }
            this.output = PlanetArchive.key(output);
            this.low = low;
            this.high = high;
            this.critical = critical;
            this.refill = refill;
            this.delivered = delivered;
            this.gardenDelivered = gardenDelivered;
        }

        private Target refill(boolean enabled) {
            return new Target(output, low, high, critical, enabled, delivered, gardenDelivered);
        }
    }

    /** Immutable save record. The original recipe precedes any extra authorized routes. */
    public static final class Chamber {

        public final UUID id;
        public final List<String> routes;
        public final UUID order;
        public final PlanetRecipe paid;
        public final boolean scheduled;
        public final int progress;
        public final int remaining;

        public Chamber(UUID id, List<String> routes, UUID order, PlanetRecipe paid, boolean scheduled, int progress,
            int remaining) {
            this.id = Objects.requireNonNull(id);
            this.routes = Collections.unmodifiableList(new ArrayList<>(routes));
            this.order = order;
            this.paid = paid;
            this.scheduled = scheduled;
            this.progress = progress;
            this.remaining = remaining;
        }
    }

    private static final class Run {

        private final PlanetRecipe recipe;
        private final WorkOrder order;
        private final boolean scheduled;

        private Run(PlanetRecipe recipe, WorkOrder order, boolean scheduled) {
            this.recipe = recipe;
            this.order = order;
            this.scheduled = scheduled;
        }
    }

    private final PlanetArchive archive;
    private final Map<String, PlanetRecipe> recipes = new LinkedHashMap<>();
    private final Map<String, PlanetRecipe> products = new LinkedHashMap<>();
    private final Map<String, Target> targets = new LinkedHashMap<>();
    private final Map<UUID, List<String>> slots = new LinkedHashMap<>();
    private final Map<UUID, Run> active = new LinkedHashMap<>();
    private StarPlan plan;
    private boolean allocating;

    public StarGarden(PlanetArchive archive, Collection<PlanetRecipe> definitions) {
        this.archive = Objects.requireNonNull(archive);
        for (PlanetRecipe recipe : definitions) {
            if (recipes.put(recipe.id, recipe) != null || products.put(recipe.output, recipe) != null) {
                throw new IllegalArgumentException("Ambiguous chamber recipe or output");
            }
        }
    }

    public void target(String output, long low, long high, boolean critical) {
        if (!products.containsKey(output)) throw new IllegalArgumentException("Missing product");
        Target prior = targets.get(output);
        targets.put(
            output,
            new Target(
                output,
                low,
                high,
                critical,
                prior != null && prior.refill,
                prior == null ? 0 : prior.delivered,
                prior == null ? 0 : prior.gardenDelivered));
    }

    public Target target(String output) {
        return targets.get(output);
    }

    public List<Target> targets() {
        return Collections.unmodifiableList(new ArrayList<>(targets.values()));
    }

    public boolean attach(UUID chamber, String recipeId) {
        PlanetRecipe recipe = recipes.get(recipeId);
        if (chamber == null || slots.containsKey(chamber) || recipe == null || !recipe.unlocked(archive)) return false;
        slots.put(chamber, new ArrayList<>(Collections.singletonList(recipeId)));
        return true;
    }

    /**
     * Added routes require a verified compatible archive and crop origin. The original setting is never overwritten.
     */
    public boolean authorize(UUID chamber, String recipeId) {
        List<String> routes = slots.get(chamber);
        PlanetRecipe recipe = recipes.get(recipeId);
        if (routes == null || recipe == null
            || !archive.supports(PlanetArchive.GARDEN)
            || !recipe.unlocked(archive)
            || routes.contains(recipeId)) return false;
        return routes.add(recipeId);
    }

    public StarPlan plan() {
        return plan;
    }

    /** Null restores the original chamber recipes. Paid orders always keep their snapshot. */
    public boolean plan(StarPlan next) {
        if (next != null && !next.available(archive, products.get(next.target))) return false;
        plan = next;
        return true;
    }

    public long inFlight(String output) {
        long count = 0;
        for (Run run : active.values()) {
            if (run.recipe.output.equals(output)) count = Math.addExact(count, run.order.remaining());
        }
        return count;
    }

    /** Start the chamber's original route using a single local inventory reading. */
    public boolean start(UUID chamber, long available, long incoming, long free, Predicate<PlanetRecipe> charge) {
        List<String> routes = slots.get(chamber);
        if (routes == null) return false;
        PlanetRecipe original = recipes.get(routes.get(0));
        if (original == null) return false;
        Stock stock = new Stock(available, incoming, free);
        return schedule(chamber, output -> original.output.equals(output) ? stock : null, charge);
    }

    /** Read fresh stock per route. A missing reading is unavailable, never zero. Only the chosen route is charged. */
    public boolean schedule(UUID chamber, Function<String, Stock> inventory, Predicate<PlanetRecipe> charge) {
        if (allocating) return false;
        allocating = true;
        try {
            return allocate(chamber, inventory, charge);
        } finally {
            allocating = false;
        }
    }

    private boolean allocate(UUID chamber, Function<String, Stock> inventory, Predicate<PlanetRecipe> charge) {
        List<String> routes = slots.get(chamber);
        if (routes == null || active.containsKey(chamber)) return false;
        if (plan != null && !plan.available(archive, products.get(plan.target))) return false;
        PlanetRecipe selected = null;
        long best = 0;
        long selectedRoom = 0;
        for (String id : routes) {
            if (plan == null && !id.equals(routes.get(0))) break;
            PlanetRecipe recipe = recipes.get(id);
            if (recipe == null || !recipe.unlocked(archive)) continue;
            Target target = targets.get(recipe.output);
            if (target == null || (plan != null && !plan.allows(recipe, target.critical))) continue;
            Stock stock = inventory.apply(recipe.output);
            if (stock == null) continue;
            long waiting = inFlight(recipe.output);
            long committed = saturate(stock.incoming, waiting);
            long projected = saturate(stock.available, committed);
            boolean refill = projected < target.low || (target.refill && projected < target.high);
            if (refill != target.refill) targets.put(recipe.output, target.refill(refill));
            if (!refill || stock.free - committed < recipe.amount
                || target.high - projected < recipe.amount
                || Long.MAX_VALUE - target.delivered - waiting < recipe.amount) continue;
            long deficit = Math.max(0, target.low - projected);
            if (selected == null || (plan != null && plan.prefer(recipe, deficit, selected, best))) {
                selected = recipe;
                best = deficit;
                selectedRoom = target.high - projected;
            }
        }
        if (selected == null) return false;
        WorkOrder order = WorkOrder.start(UUID.randomUUID(), costs(selected), selected.amount);
        Run run = new Run(selected, order, plan != null);
        if (!charge.test(selected)) return false;
        active.put(chamber, run);
        if (selectedRoom == selected.amount) targets.put(
            selected.output,
            targets.get(selected.output)
                .refill(false));
        return true;
    }

    private static long saturate(long a, long b) {
        return Long.MAX_VALUE - a < b ? Long.MAX_VALUE : a + b;
    }

    private static BatchPlan costs(PlanetRecipe recipe) {
        return BatchPlan.restore(1, 1, 0, recipe.ticks, recipe.power, 0, Talent.NONE.id, false);
    }

    /** Missing or retargeted definitions keep the complete paid record frozen for repair. Cost changes are harmless. */
    private Run usable(UUID chamber) {
        Run run = active.get(chamber);
        if (run == null) return null;
        PlanetRecipe paid = run.recipe;
        PlanetRecipe current = recipes.get(paid.id);
        if (current == null || !current.unlocked(archive)
            || !current.planet.equals(paid.planet)
            || !current.origin.equals(paid.origin)
            || !current.input.equals(paid.input)
            || !current.output.equals(paid.output)
            || !Objects.equals(current.mineral, paid.mineral)) return null;
        return run;
    }

    /** Server adapters must not drain power for a blocked, frozen, idle or completed chamber. */
    public long powerDue(UUID chamber) {
        Run run = usable(chamber);
        return run == null || run.order.stage() != WorkOrder.Stage.RUNNING ? 0 : run.order.plan.power;
    }

    /** Only call for loaded local chambers. True marks the last paid tick, independently of delivery. */
    public boolean tick(UUID chamber, boolean paid) {
        Run run = usable(chamber);
        return run != null && run.order.tick(paid);
    }

    public int pending(UUID chamber) {
        Run run = usable(chamber);
        return run == null || run.order.stage() != WorkOrder.Stage.OUTPUT ? 0 : run.order.remaining();
    }

    /** Synchronous local transfer, on the same server thread as the stock edit. */
    public int deliver(UUID chamber, int accepted, long at) {
        Run run = active.get(chamber);
        return run == null ? 0 : deliver(chamber, run.order.id, run.order.remaining(), accepted, at);
    }

    /** Match both the exact paid order and its pre-transfer balance so a partial receipt cannot be applied twice. */
    public int deliver(UUID chamber, UUID order, int before, int accepted, long at) {
        Run run = usable(chamber);
        if (run == null || !run.order.id.equals(order)
            || before != pending(chamber)
            || accepted <= 0
            || accepted > before
            || !run.recipe.unlockedBy(archive, at)) {
            return 0;
        }
        String output = run.recipe.output;
        Target t = targets.get(output);
        Target updated = new Target(
            output,
            t.low,
            t.high,
            t.critical,
            t.refill,
            Math.addExact(t.delivered, accepted),
            run.scheduled ? Math.addExact(t.gardenDelivered, accepted) : t.gardenDelivered);
        run.order.accept(accepted);
        targets.put(output, updated);
        if (PlanetRecipe.SOIL_POD.equals(output)) archive.localPod(output, order, at);
        if (run.order.stage() == WorkOrder.Stage.DELIVERED) active.remove(chamber);
        return accepted;
    }

    /** The caller verifies the prior import requirement and traces this particular order's supply to garden lots. */
    public boolean replacedImport(UUID order, String output, long required, long suppliedByGarden, long at) {
        Target t = targets.get(output);
        PlanetRecipe route = products.get(output);
        if (order == null || t == null
            || route == null
            || required <= 0
            || suppliedByGarden != required
            || suppliedByGarden > t.gardenDelivered
            || !route.unlockedBy(archive, at)
            || !archive.supports(PlanetArchive.GARDEN)) return false;
        return archive.covered(route.planet, order, at);
    }

    public Chamber chamber(UUID id) {
        List<String> routes = slots.get(id);
        if (routes == null) return null;
        Run run = active.get(id);
        if (run == null) return new Chamber(id, routes, null, null, false, 0, 0);
        return new Chamber(
            id,
            routes,
            run.order.id,
            run.recipe,
            run.scheduled,
            run.order.progress(),
            run.order.remaining());
    }

    public List<Chamber> chambers() {
        List<Chamber> result = new ArrayList<>();
        for (UUID id : slots.keySet()) result.add(chamber(id));
        return Collections.unmodifiableList(result);
    }

    /** Platform codecs retain the original record on an unknown version, team mismatch or inconsistent balance. */
    public static StarGarden restore(int version, UUID team, PlanetArchive archive, Collection<PlanetRecipe> recipes,
        StarPlan plan, Collection<Target> targets, Collection<Chamber> chambers) {
        if (version != VERSION || !archive.team.equals(team)) throw new IllegalArgumentException("Invalid garden");
        StarGarden result = new StarGarden(archive, recipes);
        result.plan = plan;
        for (Target t : targets) {
            if (result.targets.put(t.output, t) != null) throw new IllegalArgumentException("Duplicate stock target");
        }
        Set<UUID> orders = new HashSet<>();
        for (Chamber c : chambers) {
            if (c.routes.isEmpty() || new HashSet<>(c.routes).size() != c.routes.size()
                || result.slots.put(c.id, new ArrayList<>(c.routes)) != null) {
                throw new IllegalArgumentException("Duplicate or empty chamber");
            }
            for (String id : c.routes) PlanetArchive.key(id);
            if (c.order == null) {
                if (c.paid != null || c.scheduled || c.progress != 0 || c.remaining != 0) {
                    throw new IllegalArgumentException("Idle chamber contains work");
                }
                continue;
            }
            PlanetRecipe paid = c.paid;
            if (paid == null || !orders.add(c.order)
                || !c.routes.contains(paid.id)
                || (!c.scheduled && !c.routes.get(0)
                    .equals(paid.id))
                || !result.targets.containsKey(paid.output)) throw new IllegalArgumentException("Unbound paid order");
            WorkOrder.Stage stage = c.progress == paid.ticks ? WorkOrder.Stage.OUTPUT : WorkOrder.Stage.RUNNING;
            WorkOrder restored = WorkOrder
                .restore(c.order, costs(paid), paid.amount, c.progress, c.remaining, stage.id);
            result.active.put(c.id, new Run(paid, restored, c.scheduled));
        }
        for (Target t : targets) {
            if (Long.MAX_VALUE - t.delivered < result.inFlight(t.output)) {
                throw new IllegalArgumentException("Unrepresentable delivery total");
            }
            // Partially collected batches already contributed to the destination's cumulative counters.
            long ordinary = t.delivered - t.gardenDelivered;
            long garden = t.gardenDelivered;
            for (Run run : result.active.values()) {
                if (!run.recipe.output.equals(t.output)) continue;
                int transferred = run.recipe.amount - run.order.remaining();
                if (run.scheduled) garden -= transferred;
                else ordinary -= transferred;
                if (ordinary < 0 || garden < 0) throw new IllegalArgumentException("Unrecorded partial delivery");
            }
        }
        return result;
    }
}
