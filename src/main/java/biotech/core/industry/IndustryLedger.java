package biotech.core.industry;

import static biotech.core.industry.ProcessRoute.key;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import biotech.core.industry.ProcessRoute.Operation;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.industry.corridor.ToolWall;

/**
 * One server-owned pool of local buffers. All changes run on the owning thread. The adapter supplies the team's
 * current permissions and paid progress. It must persist the local inventory and corresponding receipts together.
 */
public final class IndustryLedger {

    public static final String RESERVED = "biotech:reserved";
    public static final String RUNNING = "biotech:running";
    public static final String OUTPUT = "biotech:output";
    public static final String DELIVERED = "biotech:delivered";
    public static final String CANCELLED = "biotech:cancelled";
    private static final String SHIPPED = "biotech:shipped";
    public static final String TRANSFERRED = "biotech:transferred";

    public enum Result {
        OK,
        DUPLICATE,
        WRONG_STAGE,
        OFFLINE,
        DENIED,
        BUSY,
        NOT_ALLOWED,
        RESEARCH,
        FIRST_COPY,
        CLEAN_ROOM,
        VOLTAGE,
        POWER,
        CIRCUIT,
        MOLD_BUSY,
        MOLD_MISSING,
        SHORT_INPUT,
        OUTPUT_BLOCKED
    }

    /** Fresh observations from the server at reservation and again at start. Never serialized with a recipe. */
    public static final class Node {

        public final String id;
        private final long voltage;
        private final boolean clean;
        private final boolean authorized;
        private final boolean online;
        private final Set<String> allowed = new HashSet<>();
        private final Set<String> research = new HashSet<>();
        private final Set<String> first = new HashSet<>();
        private final Set<String> circuits = new HashSet<>();
        private boolean busy;

        public Node(String id, long voltage, boolean clean, boolean authorized, boolean online, String... allowed) {
            this.id = key(id);
            if (voltage < 0) throw new IllegalArgumentException("Invalid voltage");
            this.voltage = voltage;
            this.clean = clean;
            this.authorized = authorized;
            this.online = online;
            for (String recipe : allowed) this.allowed.add(key(recipe));
        }

        public Node research(String technology) {
            research.add(key(technology));
            return this;
        }

        public Node first(String product) {
            first.add(key(product));
            return this;
        }

        /** A fixed selector limits this node. Otherwise it can program each operation's selector from its order. */
        public Node circuit(String selector) {
            circuits.add(key(selector));
            return this;
        }

        public Node busy() {
            busy = true;
            return this;
        }

        public boolean authorized() {
            return authorized;
        }

        /** Revalidate a live machine before paying a tick, without creating a reservation. */
        public Result check(ProcessRoute route) {
            return check(route, false);
        }

        private Result check(ProcessRoute route, boolean staging) {
            if (!authorized) return Result.DENIED;
            if (!online) return Result.OFFLINE;
            if (busy && !staging) return Result.BUSY;
            if (route.operations.size() > 1 && !allowed.contains(route.id)) return Result.NOT_ALLOWED;
            for (Operation op : route.operations) {
                if (!allowed.contains(op.recipe)) return Result.NOT_ALLOWED;
                if (op.research != null && !research.contains(op.research)) return Result.RESEARCH;
                if (op.first != null && !first.contains(op.first)) return Result.FIRST_COPY;
                if (op.clean && !clean) return Result.CLEAN_ROOM;
                if (op.voltage > voltage) return Result.VOLTAGE;
                if (!circuits.isEmpty() && !circuits.contains(op.circuit)) return Result.CIRCUIT;
            }
            return Result.OK;
        }
    }

    /** A recipe and its selector sequence are pinned to this order even when another node takes a different order. */
    public static final class Job {

        public final UUID id;
        public final ProcessRoute route;
        public final String node;
        public final String stage;
        public final int paidTicks;

        public Job(UUID id, ProcessRoute route, String node, String stage, int paidTicks) {
            this.id = Objects.requireNonNull(id);
            this.route = Objects.requireNonNull(route);
            this.node = key(node);
            if (!(RESERVED.equals(stage) && paidTicks == 0
                || RUNNING.equals(stage) && paidTicks >= 0 && paidTicks < route.ticks
                || OUTPUT.equals(stage) && paidTicks == route.ticks)) {
                throw new IllegalArgumentException("Invalid order " + id + " at " + stage);
            }
            this.stage = stage;
            this.paidTicks = paidTicks;
        }
    }

    /** Detached codec input. Jobs include original costs. Authorizations and live node reports stay outside. */
    public static final class Snapshot {

        public int version = 1;
        public long peakLimit;
        public final Map<Resource, Long> stock = new LinkedHashMap<>();
        public final Map<Resource, Long> capacity = new LinkedHashMap<>();
        public final Map<Resource, Long> floors = new LinkedHashMap<>();
        public final Map<Resource, Long> overflow = new LinkedHashMap<>();
        public final Map<Resource, Long> overflowCapacity = new LinkedHashMap<>();
        public final Map<String, Long> molds = new LinkedHashMap<>();
        public final Map<UUID, Job> active = new LinkedHashMap<>();
        public final Map<UUID, String> receipts = new LinkedHashMap<>();

        private void copyFrom(Snapshot source) {
            peakLimit = source.peakLimit;
            stock.putAll(source.stock);
            capacity.putAll(source.capacity);
            floors.putAll(source.floors);
            overflow.putAll(source.overflow);
            overflowCapacity.putAll(source.overflowCapacity);
            molds.putAll(source.molds);
            active.putAll(source.active);
            receipts.putAll(source.receipts);
        }
    }

    private final Snapshot data = new Snapshot();
    private boolean connected = true;
    private ToolWall.Custody tools;

    public IndustryLedger(long peakLimit) {
        if (peakLimit < 1) throw new IllegalArgumentException("Invalid power ceiling");
        data.peakLimit = peakLimit;
    }

    public void connected(boolean online) {
        connected = online;
    }

    public void supply(Resource resource, long amount) {
        data.stock.merge(Objects.requireNonNull(resource), nonnegative(amount), Math::addExact);
    }

    public long stock(Resource resource) {
        return data.stock.getOrDefault(resource, 0L);
    }

    public void capacity(Resource resource, long limit) {
        data.capacity.put(Objects.requireNonNull(resource), nonnegative(limit));
    }

    public void floor(Resource resource, long minimum) {
        data.floors.put(Objects.requireNonNull(resource), nonnegative(minimum));
    }

    public void overflowCapacity(Resource resource, long limit) {
        data.overflowCapacity.put(Objects.requireNonNull(resource), nonnegative(limit));
    }

    public long overflow(Resource resource) {
        return data.overflow.getOrDefault(resource, 0L);
    }

    public long durability(String slot) {
        return data.molds.getOrDefault(slot, 0L);
    }

    /** One physical custodian per pool. Anonymous slots on older machines continue to use the ledger directly. */
    public void attach(ToolWall.Custody custodian) {
        if (tools != null || !custodian.wall()
            .belongsTo(this)) throw new IllegalArgumentException("Unrelated tool pool");
        tools = custodian;
    }

    public ToolWall toolWall() {
        return tools == null ? null : tools.wall();
    }

    public Result loadMold(String slot, long remaining) {
        return loadMold(slot, remaining, null);
    }

    public Result loadMold(String slot, long remaining, ToolWall.Custody custodian) {
        if (custodian != tools) return Result.DENIED;
        if (loaned(key(slot), null)) return Result.MOLD_BUSY;
        data.molds.put(slot, nonnegative(remaining));
        return Result.OK;
    }

    private boolean loaned(String slot, UUID except) {
        for (Job job : data.active.values()) {
            if (!job.id.equals(except) && !OUTPUT.equals(job.stage) && job.route.moldWear.containsKey(slot)) {
                return true;
            }
        }
        return false;
    }

    private static long nonnegative(long amount) {
        if (amount < 0) throw new IllegalArgumentException("Negative quantity");
        return amount;
    }

    public Job active(UUID id) {
        return data.active.get(id);
    }

    public String stage(UUID id) {
        Job job = active(id);
        if (job != null) return job.stage;
        String receipt = data.receipts.get(id);
        // Existing freight consumers use DELIVERED for a successful outbound shipment.
        return SHIPPED.equals(receipt) ? DELIVERED : receipt;
    }

    /** A warehouse shipment must not complete a dispatch order merely because their IDs coincide. */
    public boolean produced(UUID id) {
        return DELIVERED.equals(data.receipts.get(id));
    }

    private long free(Resource resource, UUID except) {
        long left = stock(resource);
        for (Job job : data.active.values()) {
            if (RESERVED.equals(job.stage) && !job.id.equals(except)) {
                left = Math.subtractExact(left, job.route.startup.getOrDefault(resource, 0L));
            }
        }
        return left;
    }

    /** Pending outputs include blocked deliveries. External transit excludes batches already in this pool. */
    public long needed(Resource resource, long target, long externalTransit) {
        long gap = Math.max(0, nonnegative(target) - free(resource, null));
        gap = Math.max(0, gap - nonnegative(externalTransit));
        for (Job job : data.active.values()) {
            gap = Math.max(0, gap - job.route.outputs.getOrDefault(resource, 0L));
        }
        return gap;
    }

    public Map<Resource, Long> missing(ProcessRoute route) {
        return missing(route, null);
    }

    /** Only an already committed return can cover the floor. Future surplus cannot fund a new batch. */
    private long protectedStock(Resource resource, UUID except) {
        long minimum = data.floors.getOrDefault(resource, 0L);
        for (Job job : data.active.values()) {
            if (minimum == 0) break;
            if (!job.id.equals(except)) minimum = Math.max(0, minimum - job.route.recycled(resource));
        }
        return minimum;
    }

    private Map<Resource, Long> missing(ProcessRoute route, UUID except) {
        Map<Resource, Long> missing = new LinkedHashMap<>();
        route.startup.forEach((resource, amount) -> {
            // A loop may borrow its own seed only to the extent it returns it on completion.
            long keep = Math.max(0, protectedStock(resource, except) - route.outputs.getOrDefault(resource, 0L));
            long deficit = amount - free(resource, except);
            long shortage = deficit > Long.MAX_VALUE - keep ? Long.MAX_VALUE : deficit + keep;
            if (shortage > 0) missing.put(resource, shortage);
        });
        return Collections.unmodifiableMap(missing);
    }

    public Result reserve(UUID id, ProcessRoute route, Node node) {
        return reserve(id, route, node, false, null);
    }

    /** A local buffer wall can prepare exactly one complete successor while its node is working. */
    public Result stageNext(UUID id, ProcessRoute route, Node node) {
        return reserve(id, route, node, true, null);
    }

    public Result reserve(UUID id, ProcessRoute route, Node node, boolean staging, ToolWall.Custody custodian) {
        Objects.requireNonNull(id);
        if (!route.moldWear.isEmpty() && custodian != tools) return Result.DENIED;
        if (stage(id) != null) return Result.DUPLICATE;
        return assign(new Job(id, route, node.id, RESERVED, 0), node, staging);
    }

    /** The caller explicitly selects a fallback. Failure leaves every previous reservation intact. */
    public Result reroute(UUID id, ProcessRoute selected, Node fallback) {
        if (!fallback.authorized()) return Result.DENIED;
        if (!RESERVED.equals(stage(id))) return Result.WRONG_STAGE;
        if (tools != null && (!active(id).route.moldWear.isEmpty() || !selected.moldWear.isEmpty())) {
            return Result.MOLD_BUSY;
        }
        return assign(new Job(id, selected, fallback.id, RESERVED, 0), fallback, false);
    }

    private Result assign(Job candidate, Node node, boolean staging) {
        Result result = check(candidate, node, staging);
        if (result == Result.OK) data.active.put(candidate.id, candidate);
        return result;
    }

    private Result check(Job job, Node node, boolean staging) {
        if (!connected) return Result.OFFLINE;
        if (!node.id.equals(job.node)) return Result.DENIED;
        ProcessRoute route = job.route;
        Result result = node.check(route, staging);
        if (result != Result.OK) return result;
        if (route.peakPower > data.peakLimit) return Result.POWER;
        boolean occupied = false;
        for (Job other : data.active.values()) {
            if (!other.node.equals(node.id) || other.id.equals(job.id)) continue;
            if (!staging || RESERVED.equals(other.stage)) return Result.BUSY;
            occupied = true;
        }
        if (staging && !occupied) return Result.WRONG_STAGE;
        for (Map.Entry<String, Long> mold : route.moldWear.entrySet()) {
            String slot = mold.getKey();
            if (loaned(slot, job.id)) return Result.MOLD_BUSY;
            if (durability(slot) < Math.max(1L, mold.getValue())) return Result.MOLD_MISSING;
        }
        if (!missing(route, job.id).isEmpty()) return Result.SHORT_INPUT;
        return fits(job, true) ? Result.OK : Result.OUTPUT_BLOCKED;
    }

    public Result cancel(UUID id, boolean authorized) {
        if (!authorized) return Result.DENIED;
        if (!RESERVED.equals(stage(id))) return Result.WRONG_STAGE;
        close(id, CANCELLED);
        return Result.OK;
    }

    /** Recheck all gates before the single atomic debit. Charged work must reach its local output buffer. */
    public Result start(UUID id, Node node) {
        Job job = active(id);
        if (job == null || !RESERVED.equals(job.stage)) return Result.WRONG_STAGE;
        Result result = check(job, node, false);
        if (result != Result.OK) return result;
        job.route.startup.forEach((resource, amount) -> data.stock.put(resource, stock(resource) - amount));
        job.route.moldWear.forEach((slot, wear) -> data.molds.put(slot, durability(slot) - wear));
        data.active.put(id, new Job(id, job.route, job.node, RUNNING, 0));
        return Result.OK;
    }

    /** Absolute paid progress makes repeated reports harmless. Local work can finish while the network is down. */
    public Result advance(UUID id, int paidThrough) {
        Job job = active(id);
        if (job == null || !RUNNING.equals(job.stage)) return Result.WRONG_STAGE;
        if (paidThrough <= job.paidTicks) return Result.DUPLICATE;
        if (paidThrough > job.route.ticks) throw new IllegalArgumentException("Beyond order duration");
        String next = paidThrough == job.route.ticks ? OUTPUT : RUNNING;
        data.active.put(id, new Job(id, job.route, job.node, next, paidThrough));
        return Result.OK;
    }

    private long room(Resource resource, long current) {
        return Math.max(0, data.capacity.getOrDefault(resource, 0L) - current);
    }

    /** Reserved inputs still occupy their original slots. Once charged, their return needs space in full. */
    private static long incoming(Job job, Resource resource) {
        return RESERVED.equals(job.stage) ? job.route.netProduced(resource)
            : job.route.outputs.getOrDefault(resource, 0L);
    }

    public long inboundRoom(Resource resource) {
        long left = room(resource, stock(resource));
        for (Job job : data.active.values()) {
            left = Math.max(0, left - incoming(job, resource));
        }
        return left;
    }

    private boolean fits(Job job, boolean preflight) {
        for (Map.Entry<Resource, Long> output : job.route.outputs.entrySet()) {
            Resource resource = output.getKey();
            long current = stock(resource);
            long required = output.getValue();
            if (preflight) {
                current -= job.route.startup.getOrDefault(resource, 0L);
                for (Job other : data.active.values()) {
                    if (other.id.equals(job.id)) continue;
                    long reserved = incoming(other, resource);
                    if (reserved > Long.MAX_VALUE - required) return false;
                    required += reserved;
                }
            }
            long primary = Math.min(required, room(resource, current));
            if (primary == required) continue;
            if (current + primary < data.floors.getOrDefault(resource, 0L)) return false;
            long spare = data.overflowCapacity.getOrDefault(resource, 0L) - overflow(resource);
            if (required - primary > spare) return false;
        }
        return true;
    }

    /** Atomic local delivery. A blocked byproduct keeps the entire kit in this order's output buffer. */
    public Result deliver(UUID id) {
        Job job = active(id);
        if (job == null || !OUTPUT.equals(job.stage)) return Result.WRONG_STAGE;
        if (!fits(job, false)) return Result.OUTPUT_BLOCKED;
        job.route.outputs.forEach((resource, amount) -> {
            long main = Math.min(amount, room(resource, stock(resource)));
            data.stock.put(resource, stock(resource) + main);
            if (amount > main) data.overflow.put(resource, overflow(resource) + (amount - main));
        });
        close(id, DELIVERED);
        return Result.OK;
    }

    /** Pack one complete shipment from stock. A surplus-only urgent release can use the same operation. */
    public Result ship(UUID id, Map<Resource, Long> parts, boolean authorized) {
        Objects.requireNonNull(id);
        if (!authorized) return Result.DENIED;
        if (!connected) return Result.OFFLINE;
        if (stage(id) != null) return Result.DUPLICATE;
        if (parts.isEmpty()) throw new IllegalArgumentException("Empty shipment");
        Map<Resource, Long> shipment = new LinkedHashMap<>();
        for (Map.Entry<Resource, Long> part : parts.entrySet()) {
            Resource resource = Objects.requireNonNull(part.getKey());
            if (part.getValue() < 1) throw new IllegalArgumentException("Invalid shipment quantity");
            if (shipment.put(resource, part.getValue()) != null) {
                throw new IllegalArgumentException("Repeated material");
            }
            if (free(resource, null) - part.getValue() < protectedStock(resource, null)) {
                return Result.SHORT_INPUT;
            }
        }
        shipment.forEach((resource, amount) -> data.stock.put(resource, stock(resource) - amount));
        close(id, SHIPPED);
        return Result.OK;
    }

    public Result shipOverflow(UUID id, Resource resource, long amount, boolean authorized) {
        Objects.requireNonNull(id);
        if (!authorized) return Result.DENIED;
        if (!connected) return Result.OFFLINE;
        if (stage(id) != null) return Result.DUPLICATE;
        if (amount < 1) throw new IllegalArgumentException("Invalid shipment quantity");
        if (overflow(resource) < amount) return Result.SHORT_INPUT;
        data.overflow.put(resource, overflow(resource) - amount);
        close(id, SHIPPED);
        return Result.OK;
    }

    /** One local changeover, including an empty buffer. Both pools retain the transfer ID across reloads. */
    public Result returnBuffer(UUID id, IndustryLedger destination, boolean authorized) {
        if (!authorized) return Result.DENIED;
        Objects.requireNonNull(id);
        if (this == destination) throw new IllegalArgumentException("Input and return bins must differ");
        if (stage(id) != null || destination.stage(id) != null) return Result.DUPLICATE;
        if (!connected || !destination.connected) return Result.OFFLINE;
        if (!data.active.isEmpty()) return Result.BUSY;
        if (data.overflow.values()
            .stream()
            .anyMatch(quantity -> quantity > 0)) return Result.OUTPUT_BLOCKED;
        for (Map.Entry<Resource, Long> entry : data.stock.entrySet()) {
            long amount = entry.getValue();
            if (amount == 0) continue;
            if (data.floors.getOrDefault(entry.getKey(), 0L) > 0) return Result.SHORT_INPUT;
            if (destination.inboundRoom(entry.getKey()) < amount) return Result.OUTPUT_BLOCKED;
        }
        // All additions fit the receiver's remaining long-valued capacity, including pending output.
        data.stock.forEach((resource, amount) -> { if (amount > 0) destination.supply(resource, amount); });
        data.stock.clear();
        close(id, TRANSFERRED);
        destination.close(id, TRANSFERRED);
        return Result.OK;
    }

    private void close(UUID id, String stage) {
        data.active.remove(id);
        data.receipts.put(id, stage);
    }

    public Snapshot snapshot() {
        Snapshot saved = new Snapshot();
        saved.copyFrom(data);
        return saved;
    }

    /** Validate before publishing. The platform quarantines the original record if a schema or mapping is unknown. */
    public static IndustryLedger restore(Snapshot saved, Predicate<ProcessRoute> recognized) {
        if (saved.version != 1) throw new IllegalArgumentException("Unknown inventory version " + saved.version);
        IndustryLedger restored = new IndustryLedger(saved.peakLimit);
        restored.data.copyFrom(saved);
        // A restart is not evidence that the remote network is still reachable.
        restored.connected = false;
        validate(saved.stock);
        validate(saved.capacity);
        validate(saved.floors);
        validate(saved.overflow);
        validate(saved.overflowCapacity);
        saved.molds.forEach((slot, remaining) -> {
            key(slot);
            nonnegative(remaining);
        });
        saved.receipts.forEach((id, stage) -> {
            if (id == null || !(DELIVERED.equals(stage) || CANCELLED.equals(stage)
                || SHIPPED.equals(stage)
                || TRANSFERRED.equals(stage))) {
                throw new IllegalArgumentException("Invalid receipt");
            }
        });
        Set<String> occupied = new HashSet<>();
        Set<String> prepared = new HashSet<>();
        for (Map.Entry<UUID, Job> entry : saved.active.entrySet()) {
            Job job = entry.getValue();
            Set<String> nodes = RESERVED.equals(job.stage) ? prepared : occupied;
            if (!job.id.equals(entry.getKey()) || saved.receipts.containsKey(job.id)
                || !nodes.add(job.node)
                || !recognized.test(job.route)
                || job.route.peakPower > saved.peakLimit) {
                throw new IllegalArgumentException("Unknown or conflicting order " + job.id);
            }
            if (OUTPUT.equals(job.stage)) continue;
            for (Map.Entry<String, Long> mold : job.route.moldWear.entrySet()) {
                String slot = mold.getKey();
                if (restored.loaned(slot, job.id) || !saved.molds.containsKey(slot)
                    || RESERVED.equals(job.stage) && restored.durability(slot) < Math.max(1L, mold.getValue())) {
                    throw new IllegalArgumentException("Invalid mold loan " + slot);
                }
            }
            if (RESERVED.equals(job.stage)) {
                for (Resource resource : job.route.startup.keySet()) {
                    if (restored.free(resource, null) < 0) throw new IllegalArgumentException("Overbooked inputs");
                }
            }
        }
        return restored;
    }

    private static void validate(Map<Resource, Long> quantities) {
        quantities.forEach((resource, amount) -> {
            Objects.requireNonNull(resource);
            nonnegative(amount);
        });
    }
}
