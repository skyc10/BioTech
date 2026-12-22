package biotech.core.planet;

import java.nio.charset.StandardCharsets;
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

import biotech.core.industry.IndustryLedger;
import biotech.core.industry.IndustryLedger.Job;
import biotech.core.industry.ProcessRoute.Resource;

/**
 * A single authorized cargo route. The source ledger, manifests and destination receipts must be saved together.
 * The host reports already loaded ports. This API never moves entities or confers a transport qualification.
 */
public final class TidalGate {

    public static final int VERSION = 2;
    public static final String BOOKED = "biotech:freight_booked";
    public static final String SAILING = "biotech:freight_in_transit";
    public static final String VERIFY = "biotech:freight_unconfirmed";
    public static final String DELIVERED = "biotech:freight_delivered";

    public enum Receipt {
        ACCEPTED,
        BLOCKED,
        UNKNOWN
    }

    /** Fresh server facts for this exact order at both stations. Never persisted as standing authorization. */
    public static final class Permit {

        private final UUID team, order, from, to;
        private final boolean valid, urgent;
        private final int slots;

        public Permit(UUID team, UUID order, UUID from, UUID to, int slots, boolean urgent, boolean sourceAllows,
            boolean destinationAllows, boolean freightUnlocked, boolean portsLoaded) {
            this.team = team;
            this.order = order;
            this.from = from;
            this.to = to;
            this.slots = slots;
            this.urgent = urgent;
            valid = sourceAllows && destinationAllows && freightUnlocked && portsLoaded;
        }
    }

    public static final class Cargo {

        public final UUID order, shipment;
        public final int slots;
        public final boolean urgent;
        public final Map<Resource, Long> contents;
        public final String stage;
        public final long departure, arrival, attempt;

        public Cargo(UUID order, UUID shipment, int slots, boolean urgent, Map<Resource, Long> contents, String stage,
            long departure, long arrival, long attempt) {
            this.order = Objects.requireNonNull(order);
            this.shipment = shipment;
            this.slots = slots;
            this.urgent = urgent;
            this.contents = Collections.unmodifiableMap(new LinkedHashMap<>(contents));
            this.stage = stage;
            this.departure = departure;
            this.arrival = arrival;
            this.attempt = attempt;
        }

        private Cargo state(String next, long sequence) {
            return new Cargo(order, shipment, slots, urgent, contents, next, departure, arrival, sequence);
        }
    }

    private final UUID team, from, to;
    private final IndustryLedger source;
    private final int bulk, emergency;
    private final long interval, travel;
    private final Map<UUID, Cargo> manifests = new LinkedHashMap<>();
    private long lastBulk = -1;
    private long lastUrgent = -1;
    private boolean receiving;

    public TidalGate(UUID team, UUID from, UUID to, IndustryLedger source, int capacity, int emergency, long interval,
        long travel) {
        this.team = Objects.requireNonNull(team);
        this.from = Objects.requireNonNull(from);
        this.to = Objects.requireNonNull(to);
        this.source = Objects.requireNonNull(source);
        if (from.equals(to) || emergency < 1 || capacity <= emergency || interval < 1 || travel < 1) {
            throw new IllegalArgumentException("Invalid freight route");
        }
        bulk = capacity - emergency;
        this.emergency = emergency;
        this.interval = interval;
        this.travel = travel;
    }

    private boolean allows(Permit permit) {
        if (receiving || permit == null
            || !permit.valid
            || !team.equals(permit.team)
            || !from.equals(permit.from)
            || !to.equals(permit.to)
            || permit.order == null) return false;
        Cargo booked = manifests.get(permit.order);
        return booked == null || (booked.urgent == permit.urgent && booked.slots == permit.slots);
    }

    /** A returned catalyst or loop seed stays in the source ledger. Only positive net output is freight. */
    private static Map<Resource, Long> net(Job job) {
        Map<Resource, Long> result = new LinkedHashMap<>();
        job.route.outputs.forEach((part, quantity) -> {
            long surplus = job.route.netProduced(part);
            if (surplus > 0) result.put(part, surplus);
        });
        return result;
    }

    /** Capture the paid surplus before delivery. The server packs exact variants into physical slots. */
    public boolean book(Permit permit) {
        if (!allows(permit) || permit.slots <= 0
            || permit.slots > (permit.urgent ? emergency : bulk)
            || manifests.containsKey(permit.order)) return false;
        Job job = source.active(permit.order);
        if (job == null || !IndustryLedger.OUTPUT.equals(job.stage)) return false;
        Map<Resource, Long> goods = net(job);
        if (goods.isEmpty() || source.stage(debit(job.id)) != null) return false;
        manifests.put(job.id, new Cargo(job.id, null, permit.slots, permit.urgent, goods, BOOKED, 0, 0, 0));
        return true;
    }

    /** Every gate sees the same debit for the same source order, even after changing the destination. */
    private static UUID debit(UUID order) {
        return UUID.nameUUIDFromBytes(("biotech:freight/" + order).getBytes(StandardCharsets.UTF_8));
    }

    /** Destination journals scope their idempotency key to the owner, both endpoints and the exact order. */
    public static UUID shipment(UUID team, UUID from, UUID to, UUID order) {
        String identity = "biotech:shipment/" + team + "/" + from + "/" + to + "/" + order;
        return UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    }

    /** One departure per lane per tide. An explicit short-load release cannot borrow emergency slots. */
    public boolean depart(Permit permit, long now, boolean releasePartial) {
        if (!allows(permit) || now < 0 || now % interval != 0 || now > Long.MAX_VALUE - travel) {
            return false;
        }
        Cargo cargo = manifests.get(permit.order);
        if (cargo == null || !BOOKED.equals(cargo.stage)
            || now <= (cargo.urgent ? lastUrgent : lastBulk)
            || (!cargo.urgent && cargo.slots < bulk && !releasePartial)
            || !IndustryLedger.DELIVERED.equals(source.stage(cargo.order))) return false;
        UUID shipment = shipment(team, from, to, cargo.order);
        Cargo sailing = new Cargo(
            cargo.order,
            shipment,
            cargo.slots,
            cargo.urgent,
            cargo.contents,
            SAILING,
            now,
            now + travel,
            0);
        if (source.ship(debit(cargo.order), cargo.contents, true) != IndustryLedger.Result.OK) return false;
        manifests.put(cargo.order, sailing);
        if (cargo.urgent) lastUrgent = now;
        else lastBulk = now;
        return true;
    }

    /**
     * The destination must commit a whole manifest exactly once by shipment ID. BLOCKED means no movement.
     * An exception, null or uncertain receipt freezes the shipment until the receiver's journal is reconciled.
     */
    public boolean receive(Permit permit, long now, Function<Cargo, Receipt> commit) {
        if (!allows(permit)) return false;
        Cargo cargo = manifests.get(permit.order);
        if (cargo == null || !SAILING.equals(cargo.stage) || now < cargo.arrival || cargo.attempt == Long.MAX_VALUE)
            return false;
        Cargo pending = cargo.state(VERIFY, cargo.attempt + 1);
        manifests.put(cargo.order, pending);
        receiving = true;
        Receipt receipt;
        try {
            receipt = commit.apply(pending);
        } finally {
            receiving = false;
        }
        return reconcile(permit, cargo.shipment, pending.attempt, receipt);
    }

    /** Only an authoritative destination lookup can clear an uncertain shipment. No stock is moved here. */
    public boolean reconcile(Permit permit, UUID shipment, long attempt, Receipt proof) {
        if (!allows(permit) || proof == null || proof == Receipt.UNKNOWN) return false;
        Cargo cargo = manifests.get(permit.order);
        if (cargo == null || !VERIFY.equals(cargo.stage)
            || cargo.attempt != attempt
            || !cargo.shipment.equals(shipment)) return false;
        manifests.put(cargo.order, cargo.state(proof == Receipt.ACCEPTED ? DELIVERED : SAILING, attempt));
        return proof == Receipt.ACCEPTED;
    }

    public boolean delivered(UUID order) {
        Cargo cargo = manifests.get(order);
        return cargo != null && DELIVERED.equals(cargo.stage);
    }

    public List<Cargo> cargo() {
        return Collections.unmodifiableList(new ArrayList<>(manifests.values()));
    }

    /** A closed source job retains its receipt only. Also check the material manifest against the order journal. */
    public TidalGate restore(int version, UUID owner, UUID origin, UUID destination, Collection<Cargo> saved,
        Predicate<Cargo> verifiedOrder) {
        if (version != VERSION || !team.equals(owner) || !from.equals(origin) || !to.equals(destination)) {
            throw new IllegalArgumentException("Unknown freight route");
        }
        TidalGate result = new TidalGate(team, from, to, source, bulk + emergency, emergency, interval, travel);
        Set<Long> bulkDepartures = new HashSet<>(), urgentDepartures = new HashSet<>();
        for (Cargo cargo : saved) {
            if (cargo.slots < 1 || cargo.slots > (cargo.urgent ? emergency : bulk)
                || cargo.contents.isEmpty()
                || result.manifests.put(cargo.order, cargo) != null) {
                throw new IllegalArgumentException("Invalid manifest");
            }
            cargo.contents.forEach(
                (key, count) -> {
                    if (key == null || count == null || count < 1) throw new IllegalArgumentException("Invalid cargo");
                });
            boolean packed = IndustryLedger.DELIVERED.equals(source.stage(cargo.order));
            if (!verifiedOrder.test(cargo)) throw new IllegalArgumentException("Unverified contents");
            if (BOOKED.equals(cargo.stage)) {
                Job job = source.active(cargo.order);
                if (cargo.shipment != null || cargo.departure != 0
                    || cargo.arrival != 0
                    || cargo.attempt != 0
                    || source.stage(debit(cargo.order)) != null
                    || (!packed && (job == null || !IndustryLedger.OUTPUT.equals(job.stage)
                        || !net(job).equals(cargo.contents)))) {
                    throw new IllegalArgumentException("Unproven booking");
                }
            } else {
                if (!(SAILING.equals(cargo.stage) || VERIFY.equals(cargo.stage) || DELIVERED.equals(cargo.stage))
                    || !packed
                    || !shipment(team, from, to, cargo.order).equals(cargo.shipment)
                    || !IndustryLedger.DELIVERED.equals(source.stage(debit(cargo.order)))
                    || cargo.attempt < 0
                    || (cargo.attempt == 0 && !SAILING.equals(cargo.stage))
                    || cargo.departure < 0
                    || !(cargo.urgent ? urgentDepartures : bulkDepartures).add(cargo.departure)
                    || cargo.arrival <= cargo.departure) {
                    throw new IllegalArgumentException("Unproven shipment");
                }
                if (cargo.urgent) result.lastUrgent = Math.max(result.lastUrgent, cargo.departure);
                else result.lastBulk = Math.max(result.lastBulk, cargo.departure);
            }
        }
        return result;
    }
}
