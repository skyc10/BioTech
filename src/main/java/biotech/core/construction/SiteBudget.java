package biotech.core.construction;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.LongUnaryOperator;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * One server-owned budget shared by the sites using a store or power network. The caller authenticates each
 * job revision and supplies fresh observations. The durable job ledger owns withdrawal and placement receipts.
 */
public final class SiteBudget {

    public static final int VERSION = 1;
    private static final Pattern KEY = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    public enum Reason {
        READY,
        EMPTY,
        VERSION,
        STALE,
        CONFLICT,
        SHORTAGE,
        EXPIRED,
        OFFLINE,
        UNKNOWN_STOCK,
        DENIED,
        UNLOADED,
        CHANGED,
        NO_READING,
        STALE_READING,
        STORAGE,
        POWER_LIMIT,
        NO_POWER
    }

    /** The catalog maps every permitted metadata and tag combination to its own exact key before counting. */
    private static Map<String, Long> counts(Map<String, Long> source) {
        Map<String, Long> copy = new LinkedHashMap<>();
        source.forEach((key, count) -> {
            if (key == null || key.length() > 128
                || !KEY.matcher(key)
                    .matches()
                || count == null
                || count < 0) {
                throw new IllegalArgumentException("Invalid material or quantity");
            }
            if (count > 0) copy.put(key, count);
        });
        return copy;
    }

    /** Saturate after each deduction. The sum of two valid protection amounts can exceed Long.MAX_VALUE. */
    private static long less(long value, long protectedAmount) {
        return Math.max(0, value - protectedAmount);
    }

    public static final class Stock {

        public final UUID store;
        private final Map<String, Long> free;
        private final Reason reason;

        private Stock(UUID store, Map<String, Long> free, Reason reason) {
            this.store = Objects.requireNonNull(store);
            this.free = free;
            this.reason = reason;
        }

        /** Gross physical stock includes all unclaimed reservations. Priority includes players and essential work. */
        public static Stock total(UUID store, Map<String, Long> physical, Map<String, Long> floors,
            Map<String, Long> priority) {
            Map<String, Long> free = counts(physical);
            Map<String, Long> minimum = counts(floors);
            Map<String, Long> protectedWork = counts(priority);
            free.replaceAll(
                (key, n) -> less(less(n, minimum.getOrDefault(key, 0L)), protectedWork.getOrDefault(key, 0L)));
            return new Stock(store, free, Reason.READY);
        }

        /**
         * Already net of external protections. This budget's private construction holds are never published upstream.
         */
        public static Stock net(UUID store, Map<String, Long> free) {
            return new Stock(store, counts(free), Reason.READY);
        }

        public static Stock unavailable(UUID store, Reason reason) {
            if (reason != Reason.OFFLINE && reason != Reason.UNKNOWN_STOCK
                && reason != Reason.DENIED
                && reason != Reason.UNLOADED
                && reason != Reason.STALE_READING) {
                throw new IllegalArgumentException("Expected a stock access failure");
            }
            return new Stock(store, Collections.emptyMap(), reason);
        }
    }

    /** Availability is before this one package is taken. Missing reports the deficit for just that package. */
    public static final class Plan {

        public final Reason reason;
        public final long packs;
        public final Map<String, Long> available, missing;
        private final Map<String, Long> need;

        private Plan(Reason reason) {
            this.reason = reason;
            packs = 0;
            need = available = missing = Collections.emptyMap();
        }

        private Plan(Map<String, Long> need, Map<String, Long> free) {
            Map<String, Long> stock = new LinkedHashMap<>();
            Map<String, Long> deficit = new LinkedHashMap<>();
            long capacity = Long.MAX_VALUE;
            for (Map.Entry<String, Long> line : need.entrySet()) {
                String key = line.getKey();
                long n = free.getOrDefault(key, 0L), required = line.getValue();
                stock.put(key, n);
                capacity = Math.min(capacity, n / required);
                if (n < required) deficit.put(key, required - n);
            }
            this.need = Collections.unmodifiableMap(need);
            available = Collections.unmodifiableMap(stock);
            missing = Collections.unmodifiableMap(deficit);
            packs = capacity;
            reason = capacity == 0 ? Reason.SHORTAGE : Reason.READY;
        }

        public boolean ready() {
            return reason == Reason.READY;
        }
    }

    private static final class Hold {

        final UUID store;
        final long revision, expiresAt;
        final Map<String, Long> need;

        Hold(UUID store, long revision, long expiresAt, Map<String, Long> need) {
            this.store = store;
            this.revision = revision;
            this.expiresAt = expiresAt;
            this.need = need;
        }

        boolean fits(Map<String, Long> free) {
            for (Map.Entry<String, Long> line : need.entrySet()) {
                if (free.getOrDefault(line.getKey(), 0L) < line.getValue()) return false;
            }
            return true;
        }
    }

    private final Map<UUID, Hold> holds = new LinkedHashMap<>();
    private final Map<UUID, Long> closed = new HashMap<>();
    private long stockTick = -1;
    private boolean exchanging;

    public synchronized Plan preview(UUID job, long revision, int version, Map<String, Long> need, Stock stock,
        long tick) {
        return assess(job, revision, version, need, stock, tick, false);
    }

    /** Hold one whole package until the exclusive deadline. Retrying never renews its lease. */
    public synchronized Plan reserve(UUID job, long revision, int version, Map<String, Long> need, Stock stock,
        long tick, long expiresAt) {
        writable();
        if (expiresAt <= tick) return new Plan(Reason.EXPIRED);
        Plan plan = assess(job, revision, version, need, stock, tick, true);
        if (plan.ready()) holds.putIfAbsent(job, new Hold(stock.store, revision, expiresAt, plan.need));
        return plan;
    }

    /**
     * With or without a prior hold, re-read stock and authorize a single all-or-nothing withdrawal.
     * The adapter must check the same stock at commit and return false only if nothing changed. An exception
     * leaves the revision closed for reconciliation. Never use an old snapshot for the next withdrawal.
     */
    public synchronized Plan take(UUID job, long revision, int version, Map<String, Long> need, Stock stock, long tick,
        Predicate<Map<String, Long>> withdraw) {
        writable();
        Objects.requireNonNull(withdraw);
        Plan plan = assess(job, revision, version, need, stock, tick, true);
        if (!plan.ready()) return plan;
        exchanging = true;
        boolean close = true;
        try {
            close = withdraw.test(plan.need);
            return close ? plan : new Plan(Reason.CHANGED);
        } finally {
            exchanging = false;
            if (close) release(job, revision);
        }
    }

    private Plan assess(UUID job, long revision, int version, Map<String, Long> demand, Stock stock, long tick,
        boolean commit) {
        Objects.requireNonNull(job);
        if (revision < 0 || tick < 0) throw new IllegalArgumentException("Negative revision or tick");
        if (version != VERSION) return new Plan(Reason.VERSION);
        if (tick < stockTick) return new Plan(Reason.STALE_READING);
        Map<String, Long> need = counts(demand);
        if (need.isEmpty()) return new Plan(Reason.EMPTY);
        Hold own = holds.get(job);
        if (revision <= closed.getOrDefault(job, -1L) || own != null && revision < own.revision)
            return new Plan(Reason.STALE);
        if (stock == null) return new Plan(Reason.UNKNOWN_STOCK);
        if (stock.reason != Reason.READY) return new Plan(stock.reason);
        boolean retry = own != null && revision == own.revision;
        if (retry && (!own.store.equals(stock.store) || !own.need.equals(need))) return new Plan(Reason.CONFLICT);

        // Allocate whole holds in arrival order against the new, player-first snapshot. A displaced package
        // releases every line, so two builders cannot both lose the last package to each other's stale holds.
        if (commit) {
            stockTick = tick;
            // Even a waiting job may have moved on from a cheaper, now obsolete request.
            if (revision > 0) closed.merge(job, revision - 1, Math::max);
        }
        Map<String, Long> free = new HashMap<>(stock.free);
        boolean retained = false;
        Iterator<Map.Entry<UUID, Hold>> entries = holds.entrySet()
            .iterator();
        while (entries.hasNext()) {
            Map.Entry<UUID, Hold> entry = entries.next();
            Hold hold = entry.getValue();
            if (tick < hold.expiresAt && (hold != own || retry)) {
                if (!hold.store.equals(stock.store)) continue;
                if (hold.fits(free)) {
                    hold.need.forEach((key, n) -> free.put(key, free.get(key) - n));
                    if (hold == own) retained = true;
                    continue;
                }
            }
            if (commit) {
                closed.merge(entry.getKey(), hold.revision, Math::max);
                entries.remove();
            }
        }
        if (retry && tick >= own.expiresAt) return new Plan(Reason.EXPIRED);
        if (retained) own.need.forEach((key, n) -> free.merge(key, n, Math::addExact));
        return new Plan(need, free);
    }

    /** Cancel unclaimed work through this revision. A stale cancellation cannot displace a newer package. */
    public synchronized void release(UUID job, long revision) {
        writable();
        Objects.requireNonNull(job);
        if (revision < 0) throw new IllegalArgumentException("Negative revision");
        Hold hold = holds.get(job);
        if (hold != null && hold.revision <= revision) holds.remove(job);
        closed.merge(job, revision, Math::max);
    }

    /** Only after the durable job ledger has retired this ID and will reject all later requests for it. */
    public synchronized void forget(UUID job) {
        writable();
        holds.remove(job);
        closed.remove(job);
    }

    private void writable() {
        if (exchanging) throw new IllegalStateException("Nested construction transfer");
    }

    /** Rate limits are in units per tick. The measured storage and its floor are energy quantities. */
    public static final class Power {

        public final long limit, percentLimit;
        private final long sampleTick, headroom;
        private final Reason reason;

        private Power(long sampleTick, long limit, long percentLimit, long headroom, Reason reason) {
            this.sampleTick = sampleTick;
            this.limit = limit;
            this.percentLimit = percentLimit;
            this.headroom = headroom;
            this.reason = reason;
        }

        /** Explicit dedicated port. This does not infer a production rate from stored energy. */
        public static Power fixed(long portLimit, long absoluteLimit) {
            if (portLimit < 0 || absoluteLimit < 0) throw new IllegalArgumentException("Invalid fixed limit");
            return new Power(
                -1,
                Math.min(portLimit, absoluteLimit),
                0,
                Long.MAX_VALUE,
                portLimit == 0 ? Reason.NO_POWER : Reason.READY);
        }

        /** The default share is ten percent of measured generation. */
        public static Power measured(long sampleTick, long generated, long base, long safety, long resonance,
            long portLimit, long absoluteLimit, long stored, long floor) {
            return measured(
                sampleTick,
                generated,
                base,
                safety,
                resonance,
                portLimit,
                absoluteLimit,
                10,
                stored,
                floor);
        }

        /** Base load includes emergency and manual orders. Resonance has already received its allocation. */
        public static Power measured(long sampleTick, long generated, long base, long safety, long resonance,
            long portLimit, long absoluteLimit, int percent, long stored, long floor) {
            if (sampleTick < 0 || generated < 0
                || base < 0
                || safety < 0
                || resonance < 0
                || portLimit < 0
                || absoluteLimit < 0
                || percent < 0
                || percent > 100
                || stored < 0
                || floor < 0) {
                throw new IllegalArgumentException("Invalid construction power observation");
            }
            long share = generated / 100 * percent + generated % 100 * percent / 100;
            long surplus = less(less(less(generated, base), safety), resonance);
            long limit = Math.min(Math.min(share, surplus), Math.min(portLimit, absoluteLimit));
            Reason reason = stored <= floor ? Reason.STORAGE
                : portLimit == 0 || generated == 0 ? Reason.NO_POWER : Reason.READY;
            return new Power(sampleTick, reason == Reason.READY ? limit : 0, share, less(stored, floor), reason);
        }

        public static Power unavailable(Reason reason) {
            if (reason != Reason.NO_READING && reason != Reason.STALE_READING
                && reason != Reason.NO_POWER
                && reason != Reason.DENIED
                && reason != Reason.UNLOADED
                && reason != Reason.OFFLINE) {
                throw new IllegalArgumentException("Expected a power access failure");
            }
            return new Power(-1, 0, 0, 0, reason);
        }
    }

    /** Limit is a rate. Spent is this network's actual energy this tick. Received is this attempt's contribution. */
    public static final class Usage {

        public final Reason reason;
        public final long limit, spent, received;

        private Usage(Reason reason, long limit, long spent, long received) {
            this.reason = reason;
            this.limit = limit;
            this.spent = spent;
            this.received = received;
        }

        public boolean ready() {
            return reason == Reason.READY;
        }
    }

    private static final class Meter {

        long limit, spent;
        final long headroom;
        boolean uncertain;

        Meter(Power power) {
            limit = power.limit;
            headroom = power.headroom;
        }
    }

    private long powerTick = -1;
    private final Map<UUID, Meter> meters = new HashMap<>();

    /**
     * Use the shared network ID for percentage mode and the physical port ID for an independent fixed supply.
     * Each call asks for one indivisible step. Short delivery counts against the meter but does not permit work.
     * The caller records all actual receipts, including a partial debit. No unused rate carries across ticks.
     */
    public synchronized Usage draw(UUID network, long tick, Power power, long stepEU, LongUnaryOperator debit) {
        writable();
        Objects.requireNonNull(network);
        Objects.requireNonNull(debit);
        if (tick < 0 || stepEU <= 0) throw new IllegalArgumentException("Invalid tick or step energy");
        if (tick < powerTick) return new Usage(Reason.STALE_READING, 0, 0, 0);
        if (tick > powerTick) {
            meters.clear();
            powerTick = tick;
        }
        Meter meter = meters.get(network);
        long spent = meter == null ? 0 : meter.spent;
        if (power == null) return new Usage(Reason.NO_READING, 0, spent, 0);
        if (power.sampleTick >= 0 && power.sampleTick != tick) return new Usage(Reason.STALE_READING, 0, spent, 0);
        if (power.reason != Reason.READY) return new Usage(power.reason, 0, spent, 0);
        if (meter == null) {
            meter = new Meter(power);
            meters.put(network, meter);
        }
        // A second site or a changed cap cannot create a fresh allowance in the same tick.
        meter.limit = Math.min(meter.limit, power.limit);
        if (meter.uncertain) return new Usage(Reason.CHANGED, 0, spent, 0);
        if (stepEU > meter.limit - spent) return new Usage(Reason.POWER_LIMIT, meter.limit, spent, 0);
        if (stepEU > power.headroom || stepEU > meter.headroom - spent) {
            return new Usage(Reason.STORAGE, meter.limit, spent, 0);
        }

        exchanging = true;
        meter.uncertain = true;
        try {
            long received = debit.applyAsLong(stepEU);
            if (received < 0 || received > stepEU)
                throw new IllegalStateException("Invalid construction energy receipt");
            meter.spent += received;
            meter.uncertain = false;
            return new Usage(received == stepEU ? Reason.READY : Reason.NO_POWER, meter.limit, meter.spent, received);
        } finally {
            exchanging = false;
        }
    }

    /** Dispose server-session data only when the owning world has closed. */
    public synchronized void clear() {
        writable();
        holds.clear();
        closed.clear();
        meters.clear();
        stockTick = powerTick = -1;
    }
}
