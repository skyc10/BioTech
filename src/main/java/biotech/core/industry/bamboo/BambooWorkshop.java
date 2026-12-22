package biotech.core.industry.bamboo;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongUnaryOperator;

import biotech.core.construction.SiteBudget;
import biotech.core.industry.IndustryLedger;
import biotech.core.industry.IndustryLedger.Job;
import biotech.core.industry.IndustryLedger.Node;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Operation;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.industry.bamboo.BambooHarvest.Outlet;
import biotech.core.industry.bamboo.BambooLayout.Section;

/**
 * An isolated, owner-thread crystal workshop. All production uses supplied routes, local physical buffers and
 * the ordinary industry ledger. Each stalk has one order. Only the sliced route occupies the shared cutter.
 */
public final class BambooWorkshop {

    public static final int VERSION = 1;

    public final UUID id;
    public final BambooLayout layout;
    private final Map<String, BambooHarvest> programs = new HashMap<>();
    private final Set<Resource> inputs = new HashSet<>(), rods = new HashSet<>(), cutOutputs = new HashSet<>();
    private final long peak;
    private IndustryLedger book;
    private int stalks;
    private boolean slicer, exchanging;
    private boolean online = true;
    private UUID cutting, uncertain;
    private long revision, energy, tick = -1, spent;
    private final Map<Resource, Long> intake = new HashMap<>(), limits = new HashMap<>();
    private final Map<UUID, Long> credit = new HashMap<>();
    private final Set<String> worked = new HashSet<>();

    public BambooWorkshop(UUID id, BambooLayout layout, int acceptedBench, long peak, BambooHarvest... catalog) {
        this.id = Objects.requireNonNull(id);
        this.layout = Objects.requireNonNull(layout);
        if (acceptedBench != layout.bench) throw new IllegalArgumentException("Unverified crystal bench");
        this.peak = peak;
        book = new IndustryLedger(peak);
        for (BambooHarvest program : catalog) {
            if (programs.put(program.id, program) != null) throw new IllegalArgumentException("Duplicate harvest");
            inputs.addAll(program.whole.startup.keySet());
            rods.add(program.rod);
            if (program.sliced != null) {
                inputs.addAll(program.sliced.startup.keySet());
                cutOutputs.addAll(program.sliced.outputs.keySet());
            }
        }
        if (!Collections.disjoint(rods, cutOutputs) || !Collections.disjoint(inputs, rods)
            || !Collections.disjoint(inputs, cutOutputs)) throw new IllegalArgumentException("Shared input and output");
    }

    /** Only the construction owner may apply a confirmed addition. The bench remains in both expansion orders. */
    public boolean install(long expectedRevision, Section section, int addedBlocks) {
        writable();
        if (revision != expectedRevision || addedBlocks <= 0 || addedBlocks != layout.next(stalks, slicer, section))
            return false;
        revision = Math.incrementExact(revision);
        if (section == Section.STALK) stalks++;
        else slicer = true;
        return true;
    }

    public boolean detachSlicer(long expectedRevision) {
        writable();
        if (revision != expectedRevision || !slicer || cutting != null) return false;
        for (Resource product : cutOutputs) if (book.stock(product) != 0) return false;
        revision = Math.incrementExact(revision);
        slicer = false;
        return true;
    }

    public int blocks() {
        return layout.blocks(stalks, slicer);
    }

    public int stalks() {
        return stalks;
    }

    public long revision() {
        return revision;
    }

    public long energy() {
        return energy;
    }

    public void connected(boolean connected) {
        writable();
        online = connected;
        book.connected(connected);
    }

    public void capacity(Resource resource, long capacity) {
        writable();
        if (!inputs.contains(resource) && !rods.contains(resource) && !cutOutputs.contains(resource))
            throw new IllegalArgumentException("Unknown crystal material");
        book.capacity(resource, capacity);
    }

    public long stock(Resource resource) {
        return book.stock(resource);
    }

    public String stage(UUID job) {
        return book.stage(job);
    }

    /** A local physical offer. Only the returned quantity changes hands. Unused throughput never accumulates. */
    public long accept(long now, Resource input, long offered, long upstreamLimit) {
        writable();
        if (offered < 0 || upstreamLimit < 0) throw new IllegalArgumentException("Invalid supply");
        if (!online || !inputs.contains(input)) return 0;
        clock(now);
        long limit = limits.merge(input, upstreamLimit, Math::min);
        long used = intake.getOrDefault(input, 0L);
        long amount = Math.min(offered, Math.min(Math.max(0, limit - used), book.inboundRoom(input)));
        if (amount > 0) {
            book.supply(input, amount);
            intake.put(input, used + amount);
        }
        return amount;
    }

    public Result ship(UUID receipt, Resource product, long units, boolean authorized) {
        writable();
        if (!rods.contains(product) && !cutOutputs.contains(product)) return Result.NOT_ALLOWED;
        return book.ship(receipt, Collections.singletonMap(product, units), authorized);
    }

    public static String bay(int index) {
        if (index < 0) throw new IllegalArgumentException("Negative bay");
        return "biotech:crystal_bamboo/bay/" + index;
    }

    /** The caller supplies live authorization, voltage, selector and research gates for the chosen bay. */
    public Result start(int index, UUID job, String program, Outlet outlet, boolean manual, Node node) {
        writable();
        if (!online) return Result.OFFLINE;
        if (book.stage(job) != null) return Result.DUPLICATE;
        if (index < 0 || index >= Math.max(1, stalks) || stalks == 0 && !manual) return Result.WRONG_STAGE;
        if (!bay(index).equals(node.id)) return Result.DENIED;
        BambooHarvest found = programs.get(program);
        if (found == null || found.route(outlet) == null) return Result.NOT_ALLOWED;
        if (outlet == Outlet.WAFERS) {
            if (!slicer) return Result.WRONG_STAGE;
            if (cutting != null) return Result.BUSY;
        }
        Result reserved = book.reserve(job, found.route(outlet), node);
        if (reserved != Result.OK) return reserved;
        Result result = book.start(job, node);
        if (result != Result.OK) book.cancel(job, true);
        else if (outlet == Outlet.WAFERS) cutting = job;
        return result;
    }

    /** A live controller checks its bay, authorization, heat qualification and selectors before every payment. */
    public Result advance(UUID job, Node node, long now, SiteBudget budget, UUID network, SiteBudget.Power power,
        LongUnaryOperator debit) {
        writable();
        if (!online) return Result.OFFLINE;
        Job order = book.active(job);
        if (order == null) return Result.WRONG_STAGE;
        if (node == null || !order.node.equals(node.id)) return Result.DENIED;
        Result allowed = node.check(order.route);
        return allowed == Result.OK ? advance(job, now, budget, network, power, debit) : allowed;
    }

    /**
     * Request one paid tick on one stalk after the host has checked its live gates. Partial payment survives restart.
     * Output retries perform no payment, no input debit and no work on the cutter.
     */
    public Result advance(UUID job, long now, SiteBudget budget, UUID network, SiteBudget.Power power,
        LongUnaryOperator debit) {
        writable();
        if (!online) return Result.OFFLINE;
        clock(now);
        Job order = book.active(job);
        if (order == null) return Result.WRONG_STAGE;
        if (IndustryLedger.RUNNING.equals(order.stage)) {
            if (worked.contains(order.node)) return Result.DUPLICATE;
            long paid = credit.getOrDefault(job, 0L);
            long required = order.route.operationAt(order.paidTicks).power - paid;
            if (required > peak - spent || required > Long.MAX_VALUE - energy) return Result.POWER;
            Objects.requireNonNull(debit);
            SiteBudget.Usage bill;
            exchanging = true;
            try {
                bill = budget.draw(network, now, power, required, amount -> {
                    uncertain = job;
                    return debit.applyAsLong(amount);
                });
                // The meter also validates the reply. A thrown callback or an impossible receipt remains unresolved.
                uncertain = null;
            } finally {
                exchanging = false;
            }
            if (bill.received > 0) {
                worked.add(order.node);
                spent += bill.received;
                energy += bill.received;
                credit.put(job, paid + bill.received);
            }
            if (!bill.ready()) return Result.POWER;
            credit.remove(job);
            Result advanced = book.advance(job, order.paidTicks + 1);
            if (advanced != Result.OK) throw new IllegalStateException("Changed crystal order");
            if (!IndustryLedger.OUTPUT.equals(book.stage(job))) return Result.OK;
        }
        Result delivered = book.deliver(job);
        if (delivered == Result.OK && job.equals(cutting)) cutting = null;
        return delivered;
    }

    private void writable() {
        if (exchanging) throw new IllegalStateException("Nested crystal workshop operation");
        if (uncertain != null) throw new IllegalStateException("Unreconciled crystal payment " + uncertain);
    }

    private void clock(long now) {
        if (now < 0 || now < tick) throw new IllegalArgumentException("Invalid workshop tick");
        if (now == tick) return;
        tick = now;
        worked.clear();
        intake.clear();
        limits.clear();
        spent = 0;
    }

    boolean compatible(BambooWorkshop other, String program, Outlet outlet) {
        BambooHarvest a = programs.get(program), b = other.programs.get(program);
        return a != null && b != null
            && a.timing == b.timing
            && a.route(outlet) != null
            && (outlet == Outlet.RODS || a.wafer.equals(b.wafer))
            && a.route(outlet)
                .same(b.route(outlet));
    }

    /** Remaining local demand after saleable stock and all in-flight batches for this exact output. */
    long gap(String program, Outlet outlet, long target) {
        BambooHarvest harvest = programs.get(program);
        if (harvest == null || harvest.route(outlet) == null) return 0;
        ProcessRoute route = harvest.route(outlet);
        Resource product = outlet == Outlet.RODS ? harvest.rod : harvest.wafer;
        long remaining = book.needed(product, target, 0);
        return remaining < route.outputs.get(product) ? 0 : remaining;
    }

    /** Detached Java snapshot, including the current tick's input and energy use. No live permissions are saved. */
    public static final class Snapshot {

        public final int version;
        public final UUID id;
        public final BambooLayout layout;
        public final int stalks;
        public final boolean slicer;
        public final long revision, energy, tick, spent;
        public final Map<Resource, Long> intake, limits;
        public final Map<UUID, Long> credit;
        public final UUID uncertain;
        public final Map<String, BambooHarvest> catalog;
        public final Set<String> worked;
        private final IndustryLedger inventory;

        private Snapshot(BambooWorkshop source) {
            this(
                VERSION,
                source.id,
                source.layout,
                source.stalks,
                source.slicer,
                source.revision,
                source.energy,
                source.tick,
                source.spent,
                source.intake,
                source.limits,
                source.credit,
                source.uncertain,
                source.worked,
                source.book.snapshot(),
                source.programs.values());
        }

        /** The adapter supplies the verified layout and harvests after matching their complete saved definitions. */
        public Snapshot(int version, UUID id, BambooLayout layout, int stalks, boolean slicer, long revision,
            long energy, long tick, long spent, Map<Resource, Long> intake, Map<Resource, Long> limits,
            Map<UUID, Long> credit, UUID uncertain, Set<String> worked, IndustryLedger.Snapshot inventory,
            Iterable<BambooHarvest> verified) {
            this.version = version;
            this.id = Objects.requireNonNull(id);
            this.layout = Objects.requireNonNull(layout);
            this.stalks = stalks;
            this.slicer = slicer;
            this.revision = revision;
            this.energy = energy;
            this.tick = tick;
            this.spent = spent;
            this.intake = Collections.unmodifiableMap(new HashMap<>(intake));
            this.limits = Collections.unmodifiableMap(new HashMap<>(limits));
            this.credit = Collections.unmodifiableMap(new HashMap<>(credit));
            this.uncertain = uncertain;
            this.worked = Collections.unmodifiableSet(new HashSet<>(worked));
            Map<String, BambooHarvest> index = new HashMap<>();
            for (BambooHarvest harvest : verified) {
                if (index.put(harvest.id, harvest) != null) throw new IllegalArgumentException("Duplicate harvest");
            }
            catalog = Collections.unmodifiableMap(index);
            this.inventory = IndustryLedger.restore(inventory, route -> known(catalog, route));
        }

        public IndustryLedger.Snapshot inventory() {
            return inventory.snapshot();
        }
    }

    public Snapshot snapshot() {
        // A save inside the debit sees the same frozen order as a save after a failed meter call.
        if (exchanging && uncertain == null) throw new IllegalStateException("Payment in progress");
        return new Snapshot(this);
    }

    private static boolean known(Map<String, BambooHarvest> programs, ProcessRoute saved) {
        for (BambooHarvest harvest : programs.values()) {
            if (saved.same(harvest.whole) || saved.same(harvest.sliced)) return true;
        }
        return false;
    }

    public static BambooWorkshop restore(Snapshot saved, BambooHarvest... catalog) {
        if (saved.version != VERSION) throw new IllegalArgumentException("Unknown crystal workshop version");
        if (saved.uncertain != null)
            throw new IllegalArgumentException("Unreconciled crystal payment " + saved.uncertain);
        IndustryLedger.Snapshot inventory = saved.inventory();
        BambooWorkshop shop = new BambooWorkshop(
            saved.id,
            saved.layout,
            saved.layout.bench,
            inventory.peakLimit,
            catalog);
        for (BambooHarvest old : saved.catalog.values()) {
            BambooHarvest current = shop.programs.get(old.id);
            if (current == null || current.timing != old.timing
                || !old.whole.same(current.whole)
                || old.sliced != null && (!old.wafer.equals(current.wafer) || !old.sliced.same(current.sliced))) {
                throw new IllegalArgumentException("Unreconciled crystal recipe");
            }
        }
        shop.book = IndustryLedger.restore(inventory, route -> known(shop.programs, route));
        shop.connected(false);
        shop.stalks = saved.stalks;
        shop.slicer = saved.slicer;
        shop.revision = saved.revision;
        shop.energy = saved.energy;
        shop.tick = saved.tick;
        shop.spent = saved.spent;
        shop.intake.putAll(saved.intake);
        shop.limits.putAll(saved.limits);
        shop.credit.putAll(saved.credit);
        shop.worked.addAll(saved.worked);
        shop.validate(inventory);
        return shop;
    }

    private void validate(IndustryLedger.Snapshot inventory) {
        layout.blocks(stalks, slicer);
        long minimumRevision = stalks + (slicer ? 1L : 0L);
        if (revision < minimumRevision || (revision - minimumRevision) % 2 != 0
            || stalks == 0 && revision != 0
            || tick < -1
            || energy < 0
            || spent < worked.size()
            || spent > peak
            || spent > energy
            || worked.isEmpty() && spent != 0
            || tick == 0 && spent != energy
            || tick == -1 && (energy != 0 || !limits.isEmpty() || !inventory.stock.isEmpty())
            || !inventory.floors.isEmpty()
            || !inventory.overflow.isEmpty()
            || !inventory.overflowCapacity.isEmpty()
            || !inventory.molds.isEmpty()) throw new IllegalArgumentException("Invalid crystal workshop state");
        Set<String> bays = new HashSet<>();
        for (int i = 0; i < Math.max(1, stalks); i++) bays.add(bay(i));
        if (!bays.containsAll(worked)) throw new IllegalArgumentException("Unknown powered bay");
        for (Resource key : inventory.capacity.keySet()) {
            if (!inputs.contains(key) && !rods.contains(key) && !cutOutputs.contains(key))
                throw new IllegalArgumentException("Unknown crystal material");
        }
        // A reduced capacity closes the inlet. It must not strand the material already received.
        inventory.stock.forEach((key, amount) -> {
            if (!inventory.capacity.containsKey(key) || !slicer && cutOutputs.contains(key) && amount > 0)
                throw new IllegalArgumentException("Invalid crystal stock");
        });
        limits.forEach((key, limit) -> {
            if (!inputs.contains(key) || limit == null || limit < 0)
                throw new IllegalArgumentException("Invalid upstream limit");
        });
        // A later reading in this tick may have lowered the limit below the amount already accepted.
        intake.forEach((key, amount) -> {
            if (!limits.containsKey(key) || !inventory.stock.containsKey(key) || amount == null || amount <= 0)
                throw new IllegalArgumentException("Invalid crystal intake");
        });
        credit.forEach((id, amount) -> {
            Job job = inventory.active.get(id);
            if (job == null || !IndustryLedger.RUNNING.equals(job.stage)
                || amount == null
                || amount <= 0
                || amount >= job.route.operationAt(job.paidTicks).power)
                throw new IllegalArgumentException("Invalid crystal payment");
        });
        long balance = energy;
        for (Job job : inventory.active.values()) {
            if (id.equals(job.id) || !bays.contains(job.node)
                || IndustryLedger.RESERVED.equals(job.stage)
                || !inventory.stock.keySet()
                    .containsAll(job.route.startup.keySet())
                || !inventory.capacity.keySet()
                    .containsAll(job.route.outputs.keySet()))
                throw new IllegalArgumentException("Invalid crystal order");
            if (job.route.operations.size() == 2) {
                if (!slicer || cutting != null) throw new IllegalArgumentException("Conflicting slicer");
                cutting = job.id;
            }
            long paid = credit.getOrDefault(job.id, 0L);
            int remaining = job.paidTicks;
            for (Operation step : job.route.operations) {
                int ticks = Math.min(remaining, step.ticks);
                paid += ticks * step.power;
                remaining -= ticks;
            }
            if (paid > balance) throw new IllegalArgumentException("Unpaid crystal work");
            balance -= paid;
        }
        long delivered = 0;
        boolean shipped = false;
        for (UUID receipt : inventory.receipts.keySet()) {
            if (id.equals(receipt)) throw new IllegalArgumentException("Repeated workshop identity");
            if (IndustryLedger.CANCELLED.equals(book.stage(receipt))) continue;
            if (!IndustryLedger.DELIVERED.equals(book.stage(receipt)))
                throw new IllegalArgumentException("Invalid crystal receipt");
            if (book.produced(receipt)) delivered++;
            else shipped = true;
        }
        if (delivered == 0 && (shipped || !Collections.disjoint(inventory.stock.keySet(), rods)
            || !Collections.disjoint(inventory.stock.keySet(), cutOutputs)))
            throw new IllegalArgumentException("Missing crystal delivery");
        checkDeliveries(delivered, balance);
    }

    /** Receipts distinguish deliveries from shipments. Only completed orders can account for the remaining EU. */
    private void checkDeliveries(long delivered, long balance) {
        if (delivered == 0) {
            if (balance != 0) throw new IllegalArgumentException("Missing crystal receipt");
            return;
        }
        long min = Long.MAX_VALUE, max = 0;
        for (BambooHarvest harvest : programs.values()) {
            if (harvest.whole.peakPower > peak) continue;
            min = Math.min(min, harvest.whole.energy);
            max = Math.max(max, harvest.whole.energy);
            if (revision > stalks && harvest.sliced != null && harvest.sliced.peakPower <= peak)
                max = Math.max(max, harvest.sliced.energy);
        }
        // Division avoids overflowing a hypothetical maximum. A single program has only two possible costs.
        if (max == 0 || balance / delivered < min
            || (balance - 1) / delivered >= max
            || programs.size() == 1 && min < max && (balance - min * delivered) % (max - min) != 0)
            throw new IllegalArgumentException("Inconsistent crystal energy");
    }
}
