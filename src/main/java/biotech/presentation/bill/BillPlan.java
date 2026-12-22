package biotech.presentation.bill;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * One private estimate. K is an opaque item or accepted ingredient group. Only exact, unique products have a
 * manufacturing route. Expand once per product after all parents contributed, then match the remaining raw materials
 * together, including overlapping alternatives. Never count future output as stock available to start a batch now.
 */
public final class BillPlan<K> {

    private static final int MAX_ITEMS = 96, MAX_DEPTH = 16, MAX_EDGES = 384;
    private final Map<K, Recipe<K>> ordered = new LinkedHashMap<>();
    private final Set<K> visiting = new HashSet<>();
    private int edges;

    public final Map<K, Step> steps;
    public final Map<K, BatchBill.Line> supplies;
    public final Map<String, Long> fluids;
    public final long energy;

    /** One actual manufacturing run, without its retained selectors. */
    public static final class Recipe<K> {

        private final long yield, energy, liquid;
        private final String fluid;
        private final Map<K, Long> inputs;

        public Recipe(long output, long energy, String fluid, long liquid, Map<K, Long> inputs) {
            if (output <= 0 || energy < 0 || liquid < 0 || (fluid == null) != (liquid == 0) || inputs.isEmpty())
                throw new IllegalArgumentException("Invalid manufacturing recipe");
            requireAmounts(inputs);
            this.yield = output;
            this.energy = energy;
            this.fluid = fluid;
            this.liquid = liquid;
            this.inputs = new LinkedHashMap<>(inputs);
        }
    }

    public static final class Step {

        public final long required, covered, batches, output, spare, ready;

        private Step(long required, long covered, long batches, long output, long ready) {
            this.required = required;
            this.covered = covered;
            this.batches = batches;
            this.output = output;
            this.spare = output - (required - covered);
            this.ready = ready;
        }
    }

    private static void requireAmounts(Map<?, Long> quantities) {
        quantities.forEach(
            (key, amount) -> {
                if (key == null || amount == null || amount <= 0) throw new IllegalArgumentException("Invalid amount");
            });
    }

    /** A postorder traversal also gives the player a usable manufacturing order, inputs before outputs. */
    private void visit(K key, Function<K, Recipe<K>> route) {
        if (ordered.containsKey(key)) return;
        if (visiting.size() >= MAX_DEPTH || ordered.size() + visiting.size() >= MAX_ITEMS || !visiting.add(key))
            throw new IllegalArgumentException("Recursive or oversized plan");
        Recipe<K> recipe = route.apply(key);
        if (recipe != null) {
            edges += recipe.inputs.size();
            if (edges > MAX_EDGES) throw new IllegalArgumentException("Too many inputs");
            for (K input : recipe.inputs.keySet()) visit(input, route);
        }
        visiting.remove(key);
        ordered.put(key, recipe);
    }

    /** Existing target items cover placement kits. A new production order still needs the entire requested output. */
    public BillPlan(Map<K, Long> targets, boolean placement, int[] inventory, Function<K, Recipe<K>> route,
        Function<K, boolean[]> accepts) {
        if (targets.isEmpty() || inventory.length > 36 || !placement && targets.size() != 1)
            throw new IllegalArgumentException("Invalid target");
        requireAmounts(targets);
        for (K key : targets.keySet()) visit(key, route);
        int[] stock = inventory.clone();
        for (int count : stock) if (count < 0 || count > 64) throw new IllegalArgumentException("Invalid stock");
        Map<K, Long> needs = new LinkedHashMap<>(targets);
        Map<K, Long> covered = new LinkedHashMap<>(), runs = new LinkedHashMap<>();
        Map<String, Long> liquids = new LinkedHashMap<>();
        long cost = 0;
        List<K> demandOrder = new ArrayList<>(ordered.keySet());
        Collections.reverse(demandOrder);
        for (K key : demandOrder) {
            Recipe<K> recipe = ordered.get(key);
            if (recipe == null || !needs.containsKey(key)) continue;
            long amount = needs.get(key);
            long missing = amount;
            if (placement || !targets.containsKey(key)) {
                boolean[] matches = accepts.apply(key);
                if (matches.length != stock.length) throw new IllegalArgumentException("Invalid stock match");
                for (int slot = 0; slot < stock.length && missing > 0; ++slot) {
                    if (!matches[slot]) continue;
                    int count = (int) Math.min(missing, stock[slot]);
                    stock[slot] -= count;
                    missing -= count;
                }
            }
            covered.put(key, amount - missing);
            long batches = missing == 0 ? 0 : 1 + (missing - 1) / recipe.yield;
            runs.put(key, batches);
            if (batches == 0) continue;
            cost = Math.addExact(cost, Math.multiplyExact(batches, recipe.energy));
            if (recipe.fluid != null)
                liquids.merge(recipe.fluid, Math.multiplyExact(batches, recipe.liquid), Math::addExact);
            recipe.inputs
                .forEach((item, units) -> needs.merge(item, Math.multiplyExact(batches, units), Math::addExact));
        }
        energy = cost;
        fluids = Collections.unmodifiableMap(liquids);
        supplies = Collections.unmodifiableMap(matchSupplies(needs, stock, accepts, covered));
        Map<K, Step> plan = new LinkedHashMap<>();
        Map<K, Long> free = new LinkedHashMap<>(covered);
        for (K key : ordered.keySet()) {
            if (!runs.containsKey(key)) continue;
            Recipe<K> recipe = ordered.get(key);
            long batches = runs.get(key);
            long ready = batches;
            if (batches > 0) {
                for (Map.Entry<K, Long> item : recipe.inputs.entrySet())
                    ready = Math.min(ready, free.get(item.getKey()) / item.getValue());
                for (Map.Entry<K, Long> item : recipe.inputs.entrySet())
                    free.put(item.getKey(), free.get(item.getKey()) - ready * item.getValue());
            }
            long output = Math.multiplyExact(batches, recipe.yield);
            plan.put(key, new Step(needs.get(key), covered.get(key), batches, output, ready));
        }
        steps = Collections.unmodifiableMap(plan);
    }

    private Map<K, BatchBill.Line> matchSupplies(Map<K, Long> needs, int[] stock, Function<K, boolean[]> accepts,
        Map<K, Long> covered) {
        List<K> leaves = new ArrayList<>();
        for (K key : ordered.keySet()) if (ordered.get(key) == null && needs.containsKey(key)) leaves.add(key);
        if (leaves.isEmpty()) return Collections.emptyMap();
        long[] amounts = new long[leaves.size()];
        boolean[][] matches = new boolean[leaves.size()][];
        for (int i = 0; i < leaves.size(); i++) {
            amounts[i] = needs.get(leaves.get(i));
            matches[i] = accepts.apply(leaves.get(i));
        }
        BatchBill quote = new BatchBill(1, 1, 0, 0, amounts, stock, matches);
        Map<K, BatchBill.Line> result = new LinkedHashMap<>();
        for (int i = 0; i < leaves.size(); ++i) {
            BatchBill.Line line = quote.lines.get(i);
            covered.put(leaves.get(i), line.required - line.missing);
            result.put(leaves.get(i), line);
        }
        return result;
    }
}
