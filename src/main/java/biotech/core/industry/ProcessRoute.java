package biotech.core.industry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** One explicitly selected, deterministic batch. The content adapter supplies exact variants and operations. */
public final class ProcessRoute {

    private static final Pattern KEY = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    public final String id;
    public final List<Operation> operations;
    /** Maximum prefix deficit, including the first fill of a loop even if all of it comes back. */
    public final Map<Resource, Long> startup;
    /** All unconsumed intermediates, returned catalysts, byproducts and final goods. */
    public final Map<Resource, Long> outputs;
    public final Map<String, Long> moldWear;
    public final int ticks;
    public final long peakPower;
    public final long energy;

    public ProcessRoute(String id, Step... steps) {
        this.id = key(id);
        if (steps.length == 0) throw new IllegalArgumentException("Empty route");
        List<Operation> sequence = new ArrayList<>();
        Map<Resource, Long> required = new LinkedHashMap<>();
        Map<Resource, Long> buffer = new LinkedHashMap<>();
        Map<String, Long> wear = new LinkedHashMap<>();
        int duration = 0;
        long peak = 0;
        long cost = 0;
        for (Step step : steps) {
            Operation op = new Operation(step);
            sequence.add(op);
            for (Map.Entry<Resource, Long> input : op.inputs.entrySet()) {
                Resource resource = input.getKey();
                long left = buffer.getOrDefault(resource, 0L) - input.getValue();
                if (left > 0) buffer.put(resource, left);
                else buffer.remove(resource);
                if (left < 0) required.merge(resource, -left, Math::addExact);
            }
            op.outputs.forEach((resource, amount) -> buffer.merge(resource, amount, Math::addExact));
            if (op.mold != null) wear.merge(op.mold, op.wear, Math::addExact);
            duration = Math.addExact(duration, op.ticks);
            peak = Math.max(peak, op.power);
            cost = Math.addExact(cost, Math.multiplyExact(op.power, op.ticks));
        }
        operations = Collections.unmodifiableList(sequence);
        startup = Collections.unmodifiableMap(required);
        outputs = Collections.unmodifiableMap(buffer);
        moldWear = Collections.unmodifiableMap(wear);
        ticks = duration;
        peakPower = peak;
        energy = cost;
    }

    /** A recipe change across a reload requires reconciliation even if its key was reused. */
    public boolean same(ProcessRoute current) {
        if (current == null || !id.equals(current.id) || operations.size() != current.operations.size()) return false;
        for (int i = 0; i < operations.size(); i++) {
            Operation a = operations.get(i), b = current.operations.get(i);
            if (!a.recipe.equals(b.recipe) || !a.circuit.equals(b.circuit)
                || !a.inputs.equals(b.inputs)
                || !a.outputs.equals(b.outputs)
                || a.power != b.power
                || a.voltage != b.voltage
                || a.ticks != b.ticks
                || a.clean != b.clean
                || !Objects.equals(a.research, b.research)
                || !Objects.equals(a.first, b.first)
                || !Objects.equals(a.mold, b.mold)
                || a.wear != b.wear) return false;
        }
        return true;
    }

    /** A returned startup charge is available for reuse but is not newly produced stock. */
    public long netProduced(Resource resource) {
        return Math.max(0, outputs.getOrDefault(resource, 0L) - startup.getOrDefault(resource, 0L));
    }

    long recycled(Resource resource) {
        return Math.min(outputs.getOrDefault(resource, 0L), startup.getOrDefault(resource, 0L));
    }

    /** Require an explicit selection. Never infer a different process from similar output names. */
    public static ProcessRoute choose(String selected, Iterable<ProcessRoute> alternatives) {
        ProcessRoute found = null;
        for (ProcessRoute route : alternatives) {
            if (!route.id.equals(selected)) continue;
            if (found != null) throw new IllegalArgumentException("Ambiguous route " + selected);
            found = route;
        }
        if (found == null) throw new IllegalArgumentException("Unknown route " + selected);
        return found;
    }

    public Operation operationAt(int paidTicks) {
        if (paidTicks < 0) throw new IllegalArgumentException("Negative progress");
        for (Operation op : operations) {
            if (paidTicks < op.ticks) return op;
            paidTicks -= op.ticks;
        }
        throw new IllegalArgumentException("No operation beyond the last tick");
    }

    static String key(String value) {
        if (value == null || !KEY.matcher(value)
            .matches()) throw new IllegalArgumentException("Invalid logical ID");
        return value;
    }

    public static Resource item(String id) {
        return new Resource(id, false);
    }

    public static Resource fluid(String id) {
        return new Resource(id, true);
    }

    public static final class Resource {

        public final String id;
        public final boolean fluid;

        private Resource(String id, boolean fluid) {
            this.id = key(id);
            this.fluid = fluid;
        }

        @Override
        public int hashCode() {
            return 31 * id.hashCode() + Boolean.hashCode(fluid);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Resource)) return false;
            Resource that = (Resource) other;
            return fluid == that.fluid && id.equals(that.id);
        }
    }

    /** Builder used only while loading a content definition. An order holds the resulting immutable operations. */
    public static final class Step {

        private final String recipe;
        private final String circuit;
        private final long voltage;
        private final long power;
        private final int ticks;
        private final Map<Resource, Long> inputs = new LinkedHashMap<>();
        private final Map<Resource, Long> outputs = new LinkedHashMap<>();
        private String research;
        private String first;
        private boolean clean;
        private String mold;
        private long wear;

        public Step(String recipe, String circuit, long voltage, long power, int ticks) {
            this.recipe = key(recipe);
            this.circuit = key(circuit);
            if (voltage < 1 || power < 1 || ticks < 1) throw new IllegalArgumentException("Invalid operation cost");
            this.voltage = voltage;
            this.power = power;
            this.ticks = ticks;
        }

        public Step itemIn(String id, long amount) {
            return add(inputs, item(id), amount);
        }

        public Step fluidIn(String id, long amount) {
            return add(inputs, fluid(id), amount);
        }

        public Step itemOut(String id, long amount) {
            return add(outputs, item(id), amount);
        }

        public Step fluidOut(String id, long amount) {
            return add(outputs, fluid(id), amount);
        }

        private Step add(Map<Resource, Long> side, Resource resource, long amount) {
            if (amount < 1) throw new IllegalArgumentException("Invalid material amount");
            side.merge(resource, amount, Math::addExact);
            return this;
        }

        public Step research(String required) {
            research = key(required);
            return this;
        }

        public Step first(String product) {
            first = key(product);
            return this;
        }

        public Step clean() {
            clean = true;
            return this;
        }

        /** Each key names a distinct loan slot. A shared physical mold has exactly one such slot in the ledger. */
        public Step mold(String slot, long damage) {
            if (damage < 0) throw new IllegalArgumentException("Negative mold wear");
            mold = key(slot);
            wear = damage;
            return this;
        }
    }

    public static final class Operation {

        public final String recipe;
        public final String circuit;
        public final long voltage;
        public final long power;
        public final int ticks;
        public final Map<Resource, Long> inputs;
        public final Map<Resource, Long> outputs;
        public final String research;
        public final String first;
        public final boolean clean;
        public final String mold;
        public final long wear;

        private Operation(Step step) {
            if (step.inputs.isEmpty() || step.outputs.isEmpty()) {
                throw new IllegalArgumentException("Incomplete recipe");
            }
            recipe = step.recipe;
            circuit = step.circuit;
            voltage = step.voltage;
            power = step.power;
            ticks = step.ticks;
            inputs = Collections.unmodifiableMap(new LinkedHashMap<>(step.inputs));
            outputs = Collections.unmodifiableMap(new LinkedHashMap<>(step.outputs));
            research = step.research;
            first = step.first;
            clean = step.clean;
            mold = step.mold;
            wear = step.wear;
        }
    }
}
