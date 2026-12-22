package biotech.core.power;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * "The last light in the city". One bounded shift on the server clock, including dimensions without a day cycle.
 * The selected orders may use the reserve. Other orders run only while ordinary power remains.
 */
public final class NightShift {

    public static final String ID = "biotech:last_light";
    public static final int VERSION = 1;

    public final UUID id, network;
    public final long start, end;
    public final Set<UUID> essential;
    private long tick = -1;
    private long observed, energy, lampEnergy;
    private boolean closed;
    private final Map<UUID, Long> powered = new HashMap<>();
    private final Map<UUID, Delivery> deliveries = new HashMap<>();
    private final Set<UUID> deferred = new HashSet<>();
    private final Set<UUID> attempted = new HashSet<>();
    private final Set<UUID> lamps = new HashSet<>();
    private final Set<UUID> paid = new HashSet<>();
    private final Set<UUID> lit = new HashSet<>();

    public NightShift(UUID id, UUID network, long start, long ticks, Set<UUID> essential) {
        this.id = Objects.requireNonNull(id);
        this.network = Objects.requireNonNull(network);
        if (start < 0 || ticks <= 0 || essential.isEmpty()) throw new IllegalArgumentException("Invalid shift");
        this.start = start;
        end = Math.addExact(start, ticks);
        this.essential = copy(essential);
    }

    /** Request a ready local load. A successful call is the receipt for exactly one paid order tick. */
    public boolean supply(PowerGrid grid, UUID bank, PowerGrid.Route route, long now, UUID order, long requested) {
        return draw(grid, bank, route, now, order, requested, false);
    }

    /** Returns the actual supplemental greenhouse light. Lamps never contribute to a solar generation reading. */
    public long illuminate(PowerGrid grid, UUID bank, PowerGrid.Route route, long now, UUID order, int count,
        long drawPerLamp, long lightPerLamp) {
        if (count < 1 || drawPerLamp < 1 || lightPerLamp < 1) throw new IllegalArgumentException("Invalid lamps");
        long light = Math.multiplyExact(count, lightPerLamp);
        long power = Math.multiplyExact(count, drawPerLamp);
        return draw(grid, bank, route, now, order, power, true) ? light : 0;
    }

    private boolean draw(PowerGrid grid, UUID bank, PowerGrid.Route route, long now, UUID order, long requested,
        boolean lighting) {
        if (requested <= 0 || !network.equals(grid.network) || !observe(now, order)) return false;
        if (!(lighting ? lamps : attempted).add(order)) return false;
        long total = Math.addExact(energy, requested);
        PowerGrid.Flow flow = essential.contains(order) ? PowerGrid.Flow.ESSENTIAL : PowerGrid.Flow.SUPPLY;
        if (!grid.supplyExact(now, bank, route, flow, requested)) {
            deferred.add(order);
            return false;
        }
        energy = total;
        if (!paid.contains(order) && !lit.contains(order)) powered.merge(order, 1L, Math::addExact);
        if (lighting) {
            lampEnergy += requested;
            lit.add(order);
        } else {
            paid.add(order);
        }
        return true;
    }

    /** Record an explicit decision to skip this tick without pretending a disconnected order was seen. */
    public boolean defer(long now, UUID order) {
        if (!observe(now, order) || attempted.contains(order) || lamps.contains(order)) return false;
        attempted.add(order);
        lamps.add(order);
        deferred.add(order);
        return true;
    }

    private boolean observe(long now, UUID order) {
        if (closed || now < start || now >= end || now < tick || order == null) return false;
        if (now > tick) {
            tick = now;
            observed++;
            attempted.clear();
            lamps.clear();
            paid.clear();
            lit.clear();
        }
        return true;
    }

    /** Record a server-confirmed final delivery only. Forecasts, attempts and a repeated batch are never output. */
    public boolean deliver(long now, UUID order, UUID batch, String product, long units) {
        if (closed || now != tick || batch == null || !paid.contains(order) || deliveries.containsKey(batch)) {
            return false;
        }
        deliveries.put(batch, new Delivery(now, order, product, units));
        return true;
    }

    public static final class Delivery {

        public final long tick, units;
        public final UUID order;
        public final String product;

        public Delivery(long tick, UUID order, String product, long units) {
            if (tick < 0 || units <= 0 || product == null || !product.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
                throw new IllegalArgumentException("Invalid shift delivery");
            }
            this.tick = tick;
            this.order = Objects.requireNonNull(order);
            this.product = product;
            this.units = units;
        }
    }

    /** No early progress rewards or estimates. Missing observations stay missing even when time advanced. */
    public Report report(long now) {
        if (now < end) return null;
        closed = true;
        return new Report(this);
    }

    public static final class Report {

        public final UUID shift, network;
        public final long start, end, observedTicks, unknownTicks, energy, lampEnergy;
        public final Set<UUID> essential, deferred;
        public final Map<UUID, Long> poweredTicks;
        public final Map<UUID, Delivery> evidence;
        public final Map<String, Long> delivered, priorityDeliveries;
        public final boolean keptOn;

        private Report(NightShift shift) {
            this.shift = shift.id;
            network = shift.network;
            start = shift.start;
            end = shift.end;
            observedTicks = shift.observed;
            unknownTicks = end - start - observedTicks;
            energy = shift.energy;
            lampEnergy = shift.lampEnergy;
            essential = shift.essential;
            deferred = copy(shift.deferred);
            poweredTicks = Collections.unmodifiableMap(new HashMap<>(shift.powered));
            evidence = Collections.unmodifiableMap(new HashMap<>(shift.deliveries));
            Map<String, Long> output = new HashMap<>();
            Map<String, Long> priority = new HashMap<>();
            for (Delivery row : shift.deliveries.values()) {
                output.merge(row.product, row.units, Math::addExact);
                if (essential.contains(row.order)) priority.merge(row.product, row.units, Math::addExact);
            }
            delivered = Collections.unmodifiableMap(output);
            priorityDeliveries = Collections.unmodifiableMap(priority);
            keptOn = essential.stream()
                .allMatch(order -> poweredTicks.getOrDefault(order, 0L) == end - start);
        }
    }

    /** Deliveries are keyed by batch. Only the most recent tick's attempt sets are needed for restart safety. */
    public static final class Snapshot {

        public final int version;
        public final UUID id, network;
        public final long start, end, tick, observed, energy, lampEnergy;
        public final boolean closed;
        public final Set<UUID> essential, deferred, attempted, lamps, paid, lit;
        public final Map<UUID, Long> powered;
        public final Map<UUID, Delivery> deliveries;

        public Snapshot(int version, UUID id, UUID network, long start, long end, long tick, long observed, long energy,
            long lampEnergy, boolean closed, Set<UUID> essential, Set<UUID> deferred, Set<UUID> attempted,
            Set<UUID> lamps, Set<UUID> paid, Set<UUID> lit, Map<UUID, Long> powered, Map<UUID, Delivery> deliveries) {
            this.version = version;
            this.id = id;
            this.network = network;
            this.start = start;
            this.end = end;
            this.tick = tick;
            this.observed = observed;
            this.energy = energy;
            this.lampEnergy = lampEnergy;
            this.closed = closed;
            this.essential = copy(essential);
            this.deferred = copy(deferred);
            this.attempted = copy(attempted);
            this.lamps = copy(lamps);
            this.paid = copy(paid);
            this.lit = copy(lit);
            this.powered = Collections.unmodifiableMap(new HashMap<>(powered));
            this.deliveries = Collections.unmodifiableMap(new HashMap<>(deliveries));
        }
    }

    private static Set<UUID> copy(Set<UUID> source) {
        Set<UUID> result = new HashSet<>(source);
        if (result.contains(null)) throw new IllegalArgumentException("Missing order ID");
        return Collections.unmodifiableSet(result);
    }

    public Snapshot snapshot() {
        return new Snapshot(
            VERSION,
            id,
            network,
            start,
            end,
            tick,
            observed,
            energy,
            lampEnergy,
            closed,
            essential,
            deferred,
            attempted,
            lamps,
            paid,
            lit,
            powered,
            deliveries);
    }

    public static NightShift restore(Snapshot s) {
        if (s.version != VERSION || s.start < 0
            || s.end <= s.start
            || s.tick >= s.end
            || (s.tick != -1 && s.tick < s.start)
            || (s.tick == -1) != (s.observed == 0)
            || s.observed < 0
            || (s.tick >= 0 && s.observed > s.tick - s.start + 1)
            || (s.tick == -1
                && (!s.attempted.isEmpty() || !s.lamps.isEmpty() || !s.deferred.isEmpty() || s.energy != 0))
            || s.energy < s.lampEnergy
            || s.lampEnergy < 0
            || !s.attempted.containsAll(s.paid)
            || !s.powered.keySet()
                .containsAll(s.paid)
            || !s.lamps.containsAll(s.lit)
            || !s.powered.keySet()
                .containsAll(s.lit)
            || (!s.lit.isEmpty() && s.lampEnergy == 0)) {
            throw new IllegalArgumentException("Invalid night shift");
        }
        NightShift shift = new NightShift(s.id, s.network, s.start, s.end - s.start, s.essential);
        shift.tick = s.tick;
        shift.observed = s.observed;
        shift.energy = s.energy;
        shift.lampEnergy = s.lampEnergy;
        shift.closed = s.closed;
        shift.deferred.addAll(s.deferred);
        shift.attempted.addAll(s.attempted);
        shift.lamps.addAll(s.lamps);
        shift.paid.addAll(s.paid);
        shift.lit.addAll(s.lit);
        long minimum = 0;
        for (Map.Entry<UUID, Long> entry : s.powered.entrySet()) {
            long ticks = entry.getValue();
            if (entry.getKey() == null || ticks <= 0 || ticks > s.observed) {
                throw new IllegalArgumentException("Invalid powered time");
            }
            minimum = Math.addExact(minimum, ticks);
            shift.powered.put(entry.getKey(), ticks);
        }
        if (minimum > s.energy) throw new IllegalArgumentException("Missing power bill");
        s.deliveries.forEach((batch, row) -> {
            if (batch == null || row.tick < s.start
                || row.tick > s.tick
                || !s.powered.containsKey(row.order)
                || (row.tick == s.tick && !s.paid.contains(row.order))) {
                throw new IllegalArgumentException("Unverified delivery");
            }
            shift.deliveries.put(batch, row);
        });
        return shift;
    }
}
