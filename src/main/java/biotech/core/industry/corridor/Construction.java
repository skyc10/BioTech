package biotech.core.industry.corridor;

import static biotech.core.industry.corridor.BatchPath.logicalId;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Pure decisions for one observed site. The adapter owns geometry, inventory, permissions and all world writes. */
public final class Construction {

    public static final int BUNDLE_SIZE = 64;

    private Construction() {}

    /**
     * The catalog assigns a distinct key to every grade, material and data variant. It must classify identified,
     * special, unknown or otherwise incompatible components as loose-only, regardless of their base block.
     */
    public static final class Part {

        public static final String CASING = "biotech:casing";
        public static final String FRAME = "biotech:frame";
        public static final String CONDUCTOR = "biotech:conductor";
        public static final String GLASS = "biotech:glass";
        public static final String ORDINARY = "biotech:ordinary";
        public static final String BLANK = "biotech:blank";
        public static final String LOOSE = "biotech:loose";

        public final String variant;
        public final String role;

        public Part(String variant, String role) {
            this.variant = logicalId(variant);
            this.role = logicalId(role);
            if (!adaptive() && !ORDINARY.equals(role) && !BLANK.equals(role) && !LOOSE.equals(role)) {
                throw new IllegalArgumentException("Unmapped construction role");
            }
        }

        public boolean adaptive() {
            return CASING.equals(role) || FRAME.equals(role) || CONDUCTOR.equals(role) || GLASS.equals(role);
        }

        public boolean packable() {
            return adaptive() || ORDINARY.equals(role);
        }

        @Override
        public int hashCode() {
            return 31 * variant.hashCode() + role.hashCode();
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Part)) return false;
            Part part = (Part) other;
            return variant.equals(part.variant) && role.equals(part.role);
        }
    }

    /** One exact variant per line. A bundle is a transport unit and never a construction discount. */
    public static final class Shipment {

        public static final int VERSION = 1;
        public final Part part;
        public final long bundles;
        public final long singles;

        private Shipment(Part part, long bundles, long singles) {
            this.part = Objects.requireNonNull(part);
            if (bundles < 0 || singles < 0 || bundles > 0 && !part.packable()) {
                throw new IllegalArgumentException("Invalid bundle");
            }
            this.bundles = bundles;
            this.singles = singles;
            unpack();
        }

        public static Shipment pack(Part part, long units) {
            if (!part.packable()) return new Shipment(part, 0, units);
            return new Shipment(part, units / BUNDLE_SIZE, units % BUNDLE_SIZE);
        }

        public static Shipment restore(int version, Part part, long bundles, long singles) {
            if (version != VERSION) throw new IllegalArgumentException("Unknown shipment version");
            return new Shipment(part, bundles, singles);
        }

        public long unpack() {
            return Math.addExact(Math.multiplyExact(bundles, BUNDLE_SIZE), singles);
        }
    }

    /** One explicit conversion supplied by the catalog, or one finished block supplied directly. */
    public static final class Requirement {

        public final Part result;
        public final Map<Part, Long> inputs;

        private Requirement(Part result, Map<Part, Long> inputs) {
            this.result = Objects.requireNonNull(result);
            this.inputs = Collections.unmodifiableMap(inputs);
        }

        public static Requirement direct(Part result) {
            return new Requirement(result, Collections.singletonMap(result, 1L));
        }

        public static Requirement adaptive(Part result, Part blank, Map<Part, Long> additives) {
            if (!result.adaptive() || !Part.BLANK.equals(blank.role) || additives.isEmpty()) {
                throw new IllegalArgumentException("No adaptive conversion");
            }
            Map<Part, Long> ingredients = new LinkedHashMap<>();
            ingredients.put(blank, 1L);
            additives.forEach((part, units) -> {
                if (part == null || Part.BLANK.equals(part.role) || result.equals(part) || units < 1) {
                    throw new IllegalArgumentException("Invalid construction additive");
                }
                ingredients.put(part, units);
            });
            return new Requirement(result, ingredients);
        }
    }

    /** Aggregate only the outstanding cells. Surplus of one material cannot pay for a different variant. */
    public static Map<Part, Long> missing(Map<Requirement, Long> outstanding, Map<Part, Long> available) {
        Map<Part, Long> deficit = new LinkedHashMap<>();
        outstanding.forEach((cell, count) -> {
            if (count < 0) throw new IllegalArgumentException("Negative cell count");
            cell.inputs
                .forEach((part, amount) -> { deficit.merge(part, Math.multiplyExact(amount, count), Math::addExact); });
        });
        deficit.replaceAll((part, amount) -> {
            long stock = available.getOrDefault(part, 0L);
            if (stock < 0) throw new IllegalArgumentException("Negative construction stock");
            return Math.max(0, amount - stock);
        });
        deficit.values()
            .removeIf(units -> units == 0L);
        return Collections.unmodifiableMap(deficit);
    }

    public enum Action {
        UNLOADED,
        DENIED,
        PRESENT,
        OCCUPIED,
        SHORTAGE,
        PLACE
    }

    public static final class Plan {

        public final Action action;
        /** Populated only when all checks permit placement. */
        public final Part place;
        public final Map<Part, Long> consume;
        public final Map<Part, Long> missing;

        private Plan(Action action, Requirement ready, Map<Part, Long> missing) {
            this.action = action;
            place = ready == null ? null : ready.result;
            consume = ready == null ? Collections.emptyMap() : ready.inputs;
            this.missing = missing;
        }
    }

    /** Null existing means confirmed empty. The platform rechecks the observation before a single atomic placement. */
    public static Plan plan(Requirement target, boolean loaded, boolean authorized, Part existing,
        Map<Part, Long> available) {
        Map<Part, Long> none = Collections.emptyMap();
        if (!loaded) return new Plan(Action.UNLOADED, null, none);
        if (!authorized) return new Plan(Action.DENIED, null, none);
        if (existing != null) {
            return new Plan(existing.equals(target.result) ? Action.PRESENT : Action.OCCUPIED, null, none);
        }
        Map<Part, Long> shortage = missing(Collections.singletonMap(target, 1L), available);
        if (!shortage.isEmpty()) return new Plan(Action.SHORTAGE, null, shortage);
        return new Plan(Action.PLACE, target, none);
    }

    /** A successful removal returns only the finished block. No conversion inputs survive placement. */
    public static Map<Part, Long> dismantle(Part removed) {
        return Collections.singletonMap(Objects.requireNonNull(removed), 1L);
    }
}
