package biotech.core.construction;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import biotech.core.construction.BuildPlan.Step;
import biotech.core.construction.SiteBudget.Reason;

/**
 * Durable authority for one construction order. A successful operation can only advance to the next sequence
 * with the same plan, action, quantities, energy and address on the two external ports. No wall clock is used.
 */
public final class BuildOrder {

    public enum State {
        RUNNING,
        PAUSED,
        RETURNING,
        CANCELLING,
        CANCELLED,
        INSPECTION,
        ACCEPTED,
        REVIEW
    }

    public enum Operation {
        BIND,
        TAKE,
        PAY,
        REFUND
    }

    public enum Cell {
        EMPTY,
        MATCH,
        BLOCKED,
        DENIED,
        UNLOADED
    }

    public static final class Receipt {

        public final UUID job;
        public final long sequence, eu;
        public final int x, y, z;
        public final Operation action;
        public final Map<String, Long> items;

        public Receipt(UUID job, long sequence, Operation action, Map<String, Long> items, long eu, int x, int y,
            int z) {
            this.job = Objects.requireNonNull(job);
            this.sequence = sequence;
            this.action = Objects.requireNonNull(action);
            this.items = Collections.unmodifiableMap(new LinkedHashMap<>(items));
            this.eu = eu;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public boolean matches(Receipt other) {
            return other != null && job.equals(other.job)
                && sequence == other.sequence
                && action == other.action
                && x == other.x
                && y == other.y
                && z == other.z
                && items.equals(other.items)
                && eu == other.eu;
        }
    }

    /** All observations must be freshly authorized by the caller. false from apply guarantees no mutation. */
    public interface Site {

        Receipt read();

        Cell inspect(Step step);

        SiteBudget.Stock stock();

        SiteBudget.Power power();

        boolean apply(Receipt intent);

        void checkpoint();
    }

    public final BuildPlan plan;
    private State state = State.RUNNING;
    private final StringBuilder journal = new StringBuilder();
    private final Map<String, Long> taken = new LinkedHashMap<>(), refunded = new LinkedHashMap<>();
    private Receipt last, pending;
    private int cursor, placed;
    private boolean holding, inside;
    private long revision = 1, lastTick = -1;

    public BuildOrder(BuildPlan plan) {
        this.plan = Objects.requireNonNull(plan);
        last = atPort(Operation.BIND, Collections.emptyMap(), 0);
        skipExisting();
        if (next() == null) state = State.INSPECTION;
    }

    public State state() {
        return state;
    }

    public long revision() {
        return revision;
    }

    public int cursor() {
        return cursor;
    }

    public int placed() {
        return placed;
    }

    public long spentEU() {
        return plan.stepEU * placed;
    }

    /** One successful placement per active tick. Reservations, admin operations and waiting do not count. */
    public int activeTicks() {
        return placed;
    }

    public Receipt last() {
        return last;
    }

    public Receipt pending() {
        return pending;
    }

    public Step next() {
        return cursor == plan.steps.size() ? null : plan.steps.get(cursor);
    }

    public Map<String, Long> required() {
        return plan.remaining(cursor, true);
    }

    public Map<String, Long> taken() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(taken));
    }

    public Map<String, Long> refunded() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(refunded));
    }

    public Map<String, Long> escrow() {
        return holding && state != State.REVIEW ? required() : Collections.emptyMap();
    }

    /** Disputed custody is never simultaneously available for installation or refund. */
    public Map<String, Long> disputed() {
        return holding && state == State.REVIEW ? required() : Collections.emptyMap();
    }

    public boolean closed() {
        return state == State.ACCEPTED || state == State.CANCELLED;
    }

    private boolean adjustable() {
        return pending == null && !inside && (state == State.RUNNING || state == State.PAUSED);
    }

    public boolean toggle() {
        if (!adjustable()) return false;
        change(state == State.RUNNING ? State.PAUSED : State.RUNNING);
        return true;
    }

    public boolean giveBack(boolean cancel) {
        if (!adjustable()
            && !(cancel && !inside && pending == null && (state == State.RETURNING || state == State.INSPECTION)))
            return false;
        if (cancel) change(holding ? State.CANCELLING : State.CANCELLED);
        else change(holding ? State.RETURNING : State.PAUSED);
        return true;
    }

    /** Only the platform may certify the assembled structure or an explicitly non-producing sample. */
    public boolean accept(boolean verified) {
        if (!verified || inside || pending != null || state != State.INSPECTION) return false;
        change(State.ACCEPTED);
        return true;
    }

    private void change(State next) {
        revision = Math.addExact(revision, 1);
        state = next;
    }

    private void skipExisting() {
        while (next() != null && plan.existing(cursor)) ++cursor;
    }

    private Receipt atPort(Operation op, Map<String, Long> items, long sequence) {
        return new Receipt(plan.job, sequence, op, items, 0, plan.x, plan.y, plan.z);
    }

    private Receipt prepare(Operation op) {
        if (next() == null) throw new IllegalStateException("Drawing exhausted");
        switch (op) {
            case TAKE:
                if (holding) throw new IllegalStateException("Already holding this pack");
                return atPort(op, required(), last.sequence + 1);
            case REFUND:
                if (!holding) throw new IllegalStateException("No stock in custody");
                return atPort(op, required(), last.sequence + 1);
            case PAY:
                if (!holding) throw new IllegalStateException("Unpaid pack");
                Step cell = next();
                return new Receipt(
                    plan.job,
                    last.sequence + 1,
                    op,
                    Collections.emptyMap(),
                    plan.stepEU,
                    cell.x,
                    cell.y,
                    cell.z);
            default:
                throw new IllegalArgumentException("Unexpected operation");
        }
    }

    private void record(Receipt receipt) {
        switch (receipt.action) {
            case TAKE:
                receipt.items.forEach((key, n) -> taken.merge(key, n, Math::addExact));
                holding = true;
                journal.append('T');
                break;
            case PAY:
                int pack = next().pack;
                ++placed;
                ++cursor;
                skipExisting();
                holding = next() != null && next().pack == pack;
                journal.append('P');
                break;
            case REFUND:
                receipt.items.forEach((key, n) -> refunded.merge(key, n, Math::addExact));
                holding = false;
                journal.append('R');
                break;
            default:
                throw new IllegalArgumentException("Not a transaction");
        }
        last = receipt;
        pending = null;
    }

    private void commit() {
        record(pending);
        State updated = state;
        if (last.action == Operation.REFUND) updated = state == State.CANCELLING ? State.CANCELLED : State.PAUSED;
        if (next() == null) updated = State.INSPECTION;
        else if (last.action == Operation.PAY && !holding && !plan.automatic) updated = State.PAUSED;
        change(updated);
    }

    /** Both endpoints were observed online but their durable records disagree. Never unlock or replay them. */
    public boolean quarantine() {
        if (inside || closed() || state == State.REVIEW) return false;
        freeze();
        return true;
    }

    private Reason freeze() {
        change(State.REVIEW);
        return Reason.CONFLICT;
    }

    private boolean transact(Site site, Operation operation) {
        pending = prepare(operation);
        site.checkpoint();
        boolean applied = site.apply(pending);
        Receipt actual = site.read();
        if (!applied && last.matches(actual)) {
            pending = null;
            site.checkpoint();
            return false;
        }
        if (!applied || !pending.matches(actual)
            || (operation == Operation.PAY && site.inspect(next()) != Cell.MATCH)) {
            freeze();
            return false;
        }
        commit();
        return true;
    }

    private static Reason obstruction(Cell actual) {
        if (actual == Cell.DENIED) return Reason.DENIED;
        if (actual == Cell.UNLOADED) return Reason.UNLOADED;
        return Reason.CHANGED;
    }

    /** Resolve an interrupted intent without invoking a second world mutation. Absence of proof is not a retry. */
    private Reason recover(Site site, Receipt actual) {
        if (!pending.matches(actual)) return freeze();
        if (pending.action == Operation.PAY) {
            Cell cell = site.inspect(next());
            if (cell == Cell.UNLOADED || cell == Cell.DENIED) return obstruction(cell);
            if (cell != Cell.MATCH) return freeze();
        }
        commit();
        return Reason.READY;
    }

    /** Execute at most one stock transfer or one paid placement. The server supplies a monotonic session tick. */
    public Reason advance(Site site, SiteBudget budget, long tick) {
        if (inside || tick < 0 || tick <= lastTick) return Reason.STALE;
        if (state == State.REVIEW) return Reason.CONFLICT;
        if (closed()) return Reason.STALE;
        inside = true;
        lastTick = tick;
        long before = revision;
        try {
            Receipt actual = site.read();
            if (actual == null) return Reason.OFFLINE;
            if (pending != null) return recover(site, actual);
            if (!last.matches(actual)) return freeze();
            if (state == State.RETURNING || state == State.CANCELLING) {
                if (transact(site, Operation.REFUND)) return Reason.READY;
                return state == State.REVIEW ? Reason.CONFLICT : Reason.CHANGED;
            }
            if (state != State.RUNNING) return Reason.EMPTY;
            for (int i = 0; i < cursor; ++i) {
                Cell checked = site.inspect(plan.steps.get(i));
                if (checked != Cell.MATCH) return obstruction(checked);
            }
            Cell target = site.inspect(next());
            if (target != Cell.EMPTY) return obstruction(target);
            if (!holding) {
                // Leave room for an entire final pack and its refund even after repeated manual withdrawal cycles.
                if (journal.length() >= 8192) {
                    change(State.PAUSED);
                    return Reason.STORAGE;
                }
                Map<String, Long> need = required();
                SiteBudget.Stock stock = site.stock();
                if (stock == null || !plan.store.equals(stock.store)) return Reason.UNKNOWN_STOCK;
                // Synchronous reservation and take: an unclaimed hold never survives a tick or a restart.
                SiteBudget.Plan reserved = budget
                    .reserve(plan.job, revision, plan.version, need, stock, tick, Math.addExact(tick, 1));
                if (!reserved.ready()) {
                    if (reserved.reason == Reason.EXPIRED || reserved.reason == Reason.STALE) change(state);
                    return reserved.reason;
                }
                try {
                    SiteBudget.Plan result = budget.take(
                        plan.job,
                        before,
                        plan.version,
                        need,
                        stock,
                        tick,
                        items -> transact(site, Operation.TAKE));
                    return state == State.REVIEW ? Reason.CONFLICT : result.reason;
                } finally {
                    budget.release(plan.job, before);
                    if (revision == before && pending == null) change(state);
                }
            }
            SiteBudget.Usage use = budget.draw(
                plan.network,
                tick,
                site.power(),
                plan.stepEU,
                // An unconfirmed debit quarantines the full step allowance for this tick.
                eu -> transact(site, Operation.PAY) || state == State.REVIEW ? eu : 0L);
            return state == State.REVIEW ? Reason.CONFLICT : use.reason;
        } finally {
            try {
                if (before != revision || pending != null) site.checkpoint();
            } finally {
                inside = false;
            }
        }
    }

    /**
     * Persist the decision log, not mutable totals. Replaying a journal only updates local accounting and
     * reproduces each exact expected receipt, including the contents of a partly spent refund.
     */
    public String save() {
        String body = "1:" + plan.digest
            + ":"
            + revision
            + ":"
            + state.name()
            + ":"
            + (pending == null ? "-" : pending.action.name())
            + ":"
            + journal;
        return body + ":" + BuildPlan.fingerprint(body);
    }

    public static BuildOrder restore(BuildPlan plan, String saved) {
        if (saved == null || saved.length() > 9000) throw new IllegalArgumentException("Invalid construction log");
        String[] parts = saved.split(":", -1);
        if (parts.length != 7 || !"1".equals(parts[0])
            || !plan.digest.equals(parts[1])
            || parts[5].length() > 8192 + plan.steps.size() + 1) throw new IllegalArgumentException("Unknown order");
        BuildOrder order = new BuildOrder(plan);
        for (char entry : parts[5].toCharArray()) {
            Operation op;
            switch (entry) {
                case 'T':
                    op = Operation.TAKE;
                    break;
                case 'R':
                    op = Operation.REFUND;
                    break;
                case 'P':
                    op = Operation.PAY;
                    break;
                default:
                    throw new IllegalArgumentException("Unknown receipt");
            }
            order.record(order.prepare(op));
        }
        order.revision = Long.parseLong(parts[2]);
        order.state = State.valueOf(parts[3]);
        if (!"-".equals(parts[4])) order.pending = order.prepare(Operation.valueOf(parts[4]));
        if (!order.valid() || !order.save()
            .equals(saved)) throw new IllegalArgumentException("Inconsistent order");
        return order;
    }

    private boolean valid() {
        if (revision <= last.sequence || revision == Long.MAX_VALUE) return false;
        if (state == State.REVIEW) return true;
        if (pending != null
            && (pending.action == Operation.REFUND ? state != State.RETURNING && state != State.CANCELLING
                : state != State.RUNNING))
            return false;
        switch (state) {
            case ACCEPTED:
            case INSPECTION:
                return next() == null;
            case CANCELLED:
                return !holding;
            case RETURNING:
            case CANCELLING:
                return holding;
            default:
                return next() != null;
        }
    }
}
