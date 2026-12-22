package biotech.core.industry.lotus;

import java.math.BigInteger;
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
import biotech.core.industry.ProcessRoute.Resource;

/** Server-thread prototype. The ledger owns all raw materials, hot stock, outputs, orders and shipment receipts. */
public final class TwinLotus {

    public static final int VERSION = 1;
    public static final String FURNACE = "biotech:lotus/furnace";
    public static final String FREEZER = "biotech:lotus/freezer";

    public static final class Organ {

        public final UUID machine, receipt;

        public Organ(UUID machine, UUID receipt) {
            this.machine = Objects.requireNonNull(machine);
            this.receipt = Objects.requireNonNull(receipt);
        }
    }

    /** The server must confirm delivery by this original machine, on this exact route, for this team. */
    @FunctionalInterface
    public interface History {

        boolean delivered(UUID team, Organ organ, ProcessRoute route);
    }

    /** Fresh server observations for one end. Never carried across reloads or inherited in a blueprint. */
    public static final class Reading {

        private final UUID team, machine;
        private final Node node;
        private final int kelvin;

        public Reading(UUID team, UUID machine, Node node, int kelvin) {
            if (kelvin < 0) throw new IllegalArgumentException("Invalid temperature");
            this.team = Objects.requireNonNull(team);
            this.machine = Objects.requireNonNull(machine);
            this.node = Objects.requireNonNull(node);
            this.kelvin = kelvin;
        }
    }

    public final LotusPair pair;
    private final UUID team;
    private final Organ furnace, freezer;
    private final long peak, capacity;
    private IndustryLedger book;
    private final Map<UUID, Long> credit = new HashMap<>();
    private final Set<String> worked = new HashSet<>();
    private long energy, tick = -1, spent;
    private boolean online = true, exchanging, uncertain;

    public TwinLotus(LotusPair pair, UUID team, Organ furnace, Organ freezer, History history, long peak,
        long capacity) {
        this.pair = Objects.requireNonNull(pair);
        this.team = Objects.requireNonNull(team);
        this.furnace = Objects.requireNonNull(furnace);
        this.freezer = Objects.requireNonNull(freezer);
        if (furnace.machine.equals(freezer.machine) || furnace.receipt.equals(freezer.receipt)
            || !history.delivered(team, furnace, pair.furnace)
            || !history.delivered(team, freezer, pair.freezer)) {
            throw new IllegalArgumentException("Two distinct original deliveries required");
        }
        if (capacity < pair.batch) throw new IllegalArgumentException("Hot buffer cannot hold one batch");
        this.peak = peak;
        this.capacity = capacity;
        book = new IndustryLedger(peak);
        book.capacity(pair.hot, capacity);
    }

    public void connected(boolean connected) {
        writable();
        online = connected;
        book.connected(connected);
    }

    /** A blocked receiver can lose capacity while an order runs. The internal hot buffer has a fixed size. */
    public void capacity(Resource material, long units) {
        writable();
        if (pair.hot.equals(material) || !pair.supplies.contains(material) && !pair.products.contains(material))
            throw new IllegalArgumentException("Unknown or internal port");
        book.capacity(material, units);
    }

    /** Accept one physical offer. The caller transfers the offered units only on OK. Hot stock has no inlet. */
    public Result supply(Resource input, long units, boolean authorized) {
        writable();
        if (!authorized) return Result.DENIED;
        if (!online) return Result.OFFLINE;
        if (!pair.supplies.contains(input)) return Result.NOT_ALLOWED;
        if (units <= 0) throw new IllegalArgumentException("Invalid delivery quantity");
        if (units > book.inboundRoom(input)) return Result.OUTPUT_BLOCKED;
        book.supply(input, units);
        return Result.OK;
    }

    public long stock(Resource material) {
        return book.stock(material);
    }

    public String stage(UUID job) {
        return book.stage(job);
    }

    public Job active(UUID job) {
        return book.active(job);
    }

    public long partialEU(UUID job) {
        return credit.getOrDefault(job, 0L);
    }

    public long energy() {
        return energy;
    }

    /** Hot-only mode simply omits freezer starts. Direct export and cooling compete for the same real stock. */
    public Result ship(UUID receipt, Resource product, long units, boolean authorized) {
        writable();
        if (!authorized) return Result.DENIED;
        if (!pair.products.contains(product)) return Result.NOT_ALLOWED;
        if (prior(receipt)) return Result.DUPLICATE;
        return book.ship(receipt, Collections.singletonMap(product, units), true);
    }

    private boolean prior(UUID id) {
        return furnace.receipt.equals(id) || freezer.receipt.equals(id);
    }

    private ProcessRoute route(Reading port) {
        if (!team.equals(port.team)) return null;
        if (FURNACE.equals(port.node.id) && furnace.machine.equals(port.machine)) return pair.furnace;
        if (FREEZER.equals(port.node.id) && freezer.machine.equals(port.machine)) return pair.freezer;
        return null;
    }

    private Result check(Reading port, ProcessRoute route, boolean working) {
        if (!online) return Result.OFFLINE;
        if (route == null) return Result.DENIED;
        Result gate = port.node.check(route);
        if (gate != Result.OK) return gate;
        if (working && route == pair.furnace && pair.missingHeat(port.kelvin) > 0) return Result.NOT_ALLOWED;
        return Result.OK;
    }

    /** Each end has one independent slot. All inputs and all product space are checked before the debit. */
    public Result start(UUID job, Reading port) {
        writable();
        ProcessRoute route = route(port);
        Result gate = check(port, route, true);
        if (gate != Result.OK) return gate;
        if (prior(job)) return Result.DUPLICATE;
        Result result = book.reserve(job, route, port.node);
        if (result != Result.OK) return result;
        result = book.start(job, port.node);
        if (result != Result.OK) book.cancel(job, true);
        return result;
    }

    /**
     * Pay the next numbered tick. Partial receipts are bound to that order. A stalled freezer can resume while
     * the furnace is off. A completed but blocked batch retries delivery without invoking the power port.
     */
    public Result advance(UUID job, int through, long now, Reading port, SiteBudget budget, UUID network,
        SiteBudget.Power power, LongUnaryOperator debit) {
        writable();
        Job active = book.active(job);
        if (active == null) return book.produced(job) ? Result.DUPLICATE : Result.WRONG_STAGE;
        ProcessRoute route = route(port);
        boolean running = IndustryLedger.RUNNING.equals(active.stage);
        Result gate = check(port, route, running);
        if (gate != Result.OK) return gate;
        if (!active.node.equals(port.node.id) || !active.route.same(route)) return Result.DENIED;
        if (now < 0 || now < tick) return Result.WRONG_STAGE;
        if (!running) return through == active.paidTicks ? book.deliver(job) : Result.WRONG_STAGE;
        if (through <= active.paidTicks) return Result.DUPLICATE;
        if (through != active.paidTicks + 1) return Result.WRONG_STAGE;
        if (now > tick) {
            tick = now;
            spent = 0;
            worked.clear();
        }
        if (worked.contains(active.node)) return Result.DUPLICATE;
        long paid = partialEU(job);
        long due = route.peakPower - paid;
        if (due > peak - spent || due > Long.MAX_VALUE - energy) return Result.POWER;
        Objects.requireNonNull(debit);
        SiteBudget.Usage bill;
        exchanging = true;
        try {
            bill = budget.draw(network, now, power, due, amount -> {
                uncertain = true;
                return debit.applyAsLong(amount);
            });
            uncertain = false;
        } finally {
            exchanging = false;
        }
        if (bill.received > 0) {
            worked.add(active.node);
            spent += bill.received;
            energy += bill.received;
            credit.put(job, paid + bill.received);
        }
        if (!bill.ready()) return Result.POWER;
        credit.remove(job);
        if (book.advance(job, through) != Result.OK) throw new IllegalStateException("Changed lotus order");
        return through == route.ticks ? book.deliver(job) : Result.OK;
    }

    private void writable() {
        if (exchanging || uncertain) throw new IllegalStateException("Unreconciled lotus payment");
    }

    /** Detached shutdown image, including partial debits and same-tick limits. No network or player authority. */
    public static final class Snapshot {

        public final int version;
        public final LotusPair pair;
        public final UUID team;
        public final Organ furnace, freezer;
        public final Map<UUID, Long> credit;
        public final Set<String> worked;
        public final long capacity, energy, tick, spent;
        public final boolean uncertain;
        private final IndustryLedger pool;

        private Snapshot(TwinLotus source) {
            this(
                source.pair,
                source.team,
                source.furnace,
                source.freezer,
                source.book.snapshot(),
                source.credit,
                source.worked,
                source.capacity,
                source.energy,
                source.tick,
                source.spent,
                source.uncertain);
        }

        /** Detached V1 codec input. Both routes must come from the caller's verified catalog. */
        public Snapshot(LotusPair pair, UUID team, Organ furnace, Organ freezer, IndustryLedger.Snapshot pool,
            Map<UUID, Long> credit, Set<String> worked, long capacity, long energy, long tick, long spent,
            boolean uncertain) {
            version = VERSION;
            this.pair = Objects.requireNonNull(pair);
            this.team = Objects.requireNonNull(team);
            this.furnace = Objects.requireNonNull(furnace);
            this.freezer = Objects.requireNonNull(freezer);
            this.pool = IndustryLedger.restore(pool, route -> pair.furnace.same(route) || pair.freezer.same(route));
            this.credit = Collections.unmodifiableMap(new HashMap<>(credit));
            this.worked = Collections.unmodifiableSet(new HashSet<>(worked));
            this.capacity = capacity;
            this.energy = energy;
            this.tick = tick;
            this.spent = spent;
            this.uncertain = uncertain;
        }

        public IndustryLedger.Snapshot pool() {
            return pool.snapshot();
        }

        /** Recover the next paid tick or retry a blocked delivery without recreating either order. */
        public Map<UUID, Job> active() {
            return Collections.unmodifiableMap(pool().active);
        }

        /** The common ledger also supports reservations, molds and remote transfers. This pair owns none of them. */
        private void validate(IndustryLedger.Snapshot ledger) {
            if (capacity < pair.batch || !ledger.floors.isEmpty()
                || !ledger.overflow.isEmpty()
                || !ledger.overflowCapacity.isEmpty()
                || !ledger.molds.isEmpty()
                || ledger.capacity.getOrDefault(pair.hot, -1L) != capacity) {
                throw new IllegalArgumentException("Invalid lotus buffer");
            }
            for (Resource key : ledger.capacity.keySet()) {
                if (!pair.supplies.contains(key) && !pair.products.contains(key))
                    throw new IllegalArgumentException("Unknown lotus material");
            }
            // External capacity can shrink below the stock already held. The ledger admits no more until it fits.
            if (!ledger.capacity.keySet()
                .containsAll(ledger.stock.keySet()) || ledger.stock.getOrDefault(pair.hot, 0L) > capacity) {
                throw new IllegalArgumentException("Missing lotus port or overfilled hot buffer");
            }
            long upper = 0;
            if (worked.contains(FURNACE)) upper += pair.furnace.peakPower;
            if (worked.contains(FREEZER)) upper += pair.freezer.peakPower;
            if (tick < -1 || (tick == -1 && energy != 0)
                || spent < worked.size()
                || spent > energy
                || spent > ledger.peakLimit
                || spent > upper
                || worked.stream()
                    .anyMatch(node -> !FURNACE.equals(node) && !FREEZER.equals(node))) {
                throw new IllegalArgumentException("Invalid lotus meter");
            }
            Set<UUID> identities = new HashSet<>();
            if (!identities.add(team) || !identities.add(furnace.machine)
                || !identities.add(freezer.machine)
                || !identities.add(furnace.receipt)
                || !identities.add(freezer.receipt)
                || !ledger.active.keySet()
                    .containsAll(credit.keySet())) {
                throw new IllegalArgumentException("Conflicting lotus identities or unclaimed debit");
            }
            long completed = energy;
            int freezing = 0;
            for (Job job : ledger.active.values()) {
                boolean hot = pair.furnace.same(job.route);
                long partial = credit.getOrDefault(job.id, 0L);
                if (!identities.add(job.id) || !(hot ? FURNACE : FREEZER).equals(job.node)
                    || IndustryLedger.RESERVED.equals(job.stage)
                    || hot && IndustryLedger.OUTPUT.equals(job.stage) && pair.furnace.outputs.size() == 1
                    || credit.containsKey(job.id)
                        && (!IndustryLedger.RUNNING.equals(job.stage) || partial <= 0 || partial >= job.route.peakPower)
                    || hot && ledger.stock.getOrDefault(pair.hot, 0L) > capacity - pair.batch) {
                    throw new IllegalArgumentException("Invalid lotus order or partial debit");
                }
                if (!hot) freezing++;
                long paid = Math.addExact(Math.multiplyExact(job.route.peakPower, job.paidTicks), partial);
                if (completed < paid) throw new IllegalArgumentException("Unpaid lotus progress");
                completed -= paid;
            }
            int deliveries = 0;
            for (Map.Entry<UUID, String> entry : ledger.receipts.entrySet()) {
                if (!identities.add(entry.getKey())) throw new IllegalArgumentException("Repeated lotus receipt");
                if (IndustryLedger.DELIVERED.equals(entry.getValue())) deliveries++;
                else if (!"biotech:shipped".equals(entry.getValue()))
                    throw new IllegalArgumentException("Invalid lotus receipt");
            }
            // Closed jobs carry only a receipt. Reconcile their exact energy and material totals without guessing
            // a route for any one ID. Equal-cost operations can have more than one feasible split.
            for (int cold = 0; cold <= deliveries / 2; cold++) {
                int hot = deliveries - cold;
                if (hot < cold + freezing || hot > completed / pair.furnace.energy) continue;
                long remaining = completed - hot * pair.furnace.energy;
                if (remaining % pair.freezer.energy == 0 && remaining / pair.freezer.energy == cold
                    && balanced(ledger, hot, cold, freezing)) return;
            }
            throw new IllegalArgumentException("Unreconciled lotus production or energy");
        }

        private boolean balanced(IndustryLedger.Snapshot ledger, int hot, int cold, int freezing) {
            BigInteger shipments = BigInteger.valueOf(ledger.receipts.size() - hot - cold);
            BigInteger minimum = BigInteger.ZERO, units = BigInteger.ZERO;
            // Lifetime exports can exceed a long even though every individual stock and shipment fits in one.
            for (Resource key : pair.products) {
                boolean internal = key.equals(pair.hot);
                BigInteger made = produced(pair.furnace, key, internal ? hot - cold - freezing : hot)
                    .add(produced(pair.freezer, key, cold));
                BigInteger shipped = made.subtract(BigInteger.valueOf(ledger.stock.getOrDefault(key, 0L)));
                if (shipped.signum() < 0) return false;
                if (shipped.signum() == 0) continue;
                // A historical external shipment may be larger than the current port. Only the hot cap is fixed.
                BigInteger limit = BigInteger.valueOf(internal ? capacity : Long.MAX_VALUE);
                minimum = minimum.add(
                    shipped.subtract(BigInteger.ONE)
                        .divide(limit))
                    .add(BigInteger.ONE);
                units = units.add(shipped);
            }
            return minimum.compareTo(shipments) <= 0 && units.compareTo(shipments) >= 0;
        }

        private static BigInteger produced(ProcessRoute route, Resource key, int batches) {
            return BigInteger.valueOf(route.outputs.getOrDefault(key, 0L))
                .multiply(BigInteger.valueOf(batches));
        }
    }

    public Snapshot snapshot() {
        if (exchanging) throw new IllegalStateException("Payment in progress");
        return new Snapshot(this);
    }

    /** Recheck the live catalog and both original delivery witnesses before resuming the saved buffer. */
    public static TwinLotus restore(Snapshot saved, LotusPair current, History history) {
        if (saved.version != VERSION || saved.uncertain || !saved.pair.same(current)) {
            throw new IllegalArgumentException("Unreconciled lotus snapshot");
        }
        IndustryLedger.Snapshot pool = saved.pool();
        saved.validate(pool);
        TwinLotus result = new TwinLotus(
            current,
            saved.team,
            saved.furnace,
            saved.freezer,
            history,
            pool.peakLimit,
            saved.capacity);
        result.book = IndustryLedger.restore(pool, route -> current.furnace.same(route) || current.freezer.same(route));
        result.online = false;
        result.energy = saved.energy;
        result.tick = saved.tick;
        result.spent = saved.spent;
        result.credit.putAll(saved.credit);
        result.worked.addAll(saved.worked);
        return result;
    }
}
