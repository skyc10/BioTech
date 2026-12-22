package biotech.core.industry.corridor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.LongUnaryOperator;

import biotech.core.construction.SiteBudget;
import biotech.core.industry.DispatchQueue;
import biotech.core.industry.DispatchQueue.Batch;
import biotech.core.industry.IndustryLedger;
import biotech.core.industry.IndustryLedger.Job;
import biotech.core.industry.IndustryLedger.Node;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.industry.corridor.BatchPath.Request;
import biotech.core.industry.corridor.OutputMembrane.Split;
import biotech.core.industry.corridor.ToolWall.Tool;

/**
 * Two local requests, one real gauge. The owner thread alone may mutate a session. The adapter verifies its
 * player, physical tool and slots before calling, and saves the tool, inventory and this session together.
 */
public final class CorridorSession {

    public enum Bin {
        MAIN,
        SIDE,
        OVERFLOW,
        REFERENCE,
        FEED,
        FINES,
        TOOL
    }

    public enum Status {
        IDLE,
        STALE,
        OFFLINE,
        DENIED,
        TOOL,
        INPUT,
        POWER,
        WORKING,
        BLOCKED,
        CHANGING,
        DELIVERED,
        REVIEW
    }

    /** Per-tick observations. Access, power and connectivity are deliberately not restored from storage. */
    public static final class Link {

        public final long tick, voltage, stored;
        public final boolean authorized, connected, outlet;
        public final int length;
        public final UUID tool;

        public Link(long tick, boolean authorized, boolean connected, int length, boolean outlet, UUID tool,
            long voltage, long stored) {
            if (tick < 0 || voltage < 0 || stored < 0 || length < 1)
                throw new IllegalArgumentException("Invalid corridor observation");
            this.tick = tick;
            this.authorized = authorized;
            this.connected = connected;
            this.length = length;
            this.outlet = outlet;
            this.tool = tool;
            this.voltage = voltage;
            this.stored = stored;
        }
    }

    /** Read-only annual-ring window and one-use server quote. A renderer never receives the pool or the tool. */
    public static final class Window {

        private final Object session;
        private final boolean offer;
        public final long revision, signature, delivered, energy, pending, unresolved;
        public final int main, side, overflow, reference, feed, fines, heldFeed, heldSmall, progress, duration;
        public final String port, lastBlocked;
        public final boolean mounted, waitingTool, paired, changing;
        public final Status status;
        public final Bin next;
        public final int amount;

        private Window(CorridorSession owner, Status report) {
            this(owner, report, false);
        }

        private Window(CorridorSession owner, Status report, boolean offer) {
            session = owner.identity;
            this.offer = offer;
            CorridorState data = owner.data;
            CorridorPlan plan = owner.plan;
            Job job = data.active();
            revision = data.revision;
            signature = data.pairs;
            pending = data.outstanding();
            delivered = data.delivered;
            energy = data.energy;
            unresolved = data.unresolved;
            main = data.main;
            side = data.side;
            overflow = data.overflow;
            reference = Math.toIntExact(data.ledger.stock(plan.reference));
            feed = Math.toIntExact(data.ledger.stock(plan.feed));
            fines = Math.toIntExact(data.ledger.stock(plan.fines));
            heldFeed = job == null ? 0 : Math.toIntExact(job.route.startup.get(plan.feed));
            heldSmall = job == null ? 0
                : Math.toIntExact(job.route.startup.get(plan.fines) + job.route.startup.get(plan.reference));
            progress = job == null ? 0 : job.paidTicks;
            duration = plan.route.ticks;
            port = job == null ? null : job.node;
            lastBlocked = data.lastBlocked;
            mounted = data.mounted(plan) != null;
            waitingTool = job != null && pending > 1;
            paired = CorridorState.PAIR.equals(data.valve.active());
            changing = data.changing;
            status = data.review ? Status.REVIEW : report;
            next = main > 0 ? Bin.MAIN
                : side > 0 ? Bin.SIDE
                    : overflow > 0 ? Bin.OVERFLOW
                        : pending > 0 || changing ? null
                            : reference > 0 ? Bin.REFERENCE
                                : feed > 0 ? Bin.FEED : fines > 0 ? Bin.FINES : mounted ? Bin.TOOL : null;
            amount = next == null ? 0
                : next == Bin.MAIN ? main
                    : next == Bin.SIDE ? side
                        : next == Bin.OVERFLOW ? overflow : next == Bin.FEED ? feed : next == Bin.FINES ? fines : 1;
        }
    }

    private final Object identity = new Object();
    private final CorridorState data;
    private final CorridorPlan plan;
    private long observed = -1;
    private Status status = Status.STALE;

    public CorridorSession(UUID id, CorridorPlan plan) {
        this(plan, CorridorState.create(id, plan));
    }

    private CorridorSession(CorridorPlan plan, CorridorState data) {
        this.data = data;
        this.plan = plan;
    }

    public static CorridorSession restore(CorridorPlan plan, CorridorState saved) {
        CorridorState detached = saved.copy(plan);
        detached.validate(plan);
        return new CorridorSession(plan, detached);
    }

    public CorridorState snapshot() {
        return data.copy(plan);
    }

    public Window window(long tick) {
        boolean stale = observed < 0 || tick < observed || tick - observed > 1;
        return new Window(this, stale ? Status.STALE : status);
    }

    /** A local inspection can verify an idle station but cannot turn an old production sample into a new one. */
    public Window preview(Link link) {
        if (!link.authorized) return new Window(this, Status.DENIED);
        if (!link.connected || link.length > BatchPath.MAX_LENGTH) return new Window(this, Status.OFFLINE);
        Tool tool = data.mounted(plan);
        if (tool == null || !tool.id.equals(link.tool)) return new Window(this, Status.TOOL);
        if (data.changing && data.active() == null) return new Window(this, Status.CHANGING);
        if (!busy()) return new Window(this, Status.IDLE, true);
        return window(link.tick);
    }

    public boolean busy() {
        return data.outstanding() > 0;
    }

    /** A one-use quote for an adjacent wall. Nothing is reserved across ticks or restored from a save. */
    public static final class Parcel {

        private final Object session;
        private final long revision;
        public final boolean incoming;
        public final int main, small;

        private Parcel(CorridorSession owner, boolean incoming, int main, int small) {
            session = owner.identity;
            revision = owner.revision();
            this.incoming = incoming;
            this.main = main;
            this.small = small;
        }
    }

    /**
     * The bud accepts exactly one complete successor into empty input bins. A reference in an active batch
     * already covers the next one. The membrane can remove finished bins only, even after a manual pickup.
     */
    public Parcel parcel(boolean incoming) {
        if (incoming) return supply(1);
        if (data.review || data.revision >= Long.MAX_VALUE - 1) return null;
        long small = (long) data.side + data.overflow;
        if (small > Integer.MAX_VALUE || (data.main == 0 && small == 0)) return null;
        return new Parcel(this, false, data.main, (int) small);
    }

    /** The valve changes staging quantities only. Production still requires the station's own confirmation. */
    public Parcel seasonParcel() {
        return supply(CorridorState.PAIR.equals(data.valve.active()) ? 2 : 1);
    }

    private Parcel supply(int batches) {
        if (data.review || data.changing || data.revision >= Long.MAX_VALUE - 1) return null;
        IndustryLedger book = data.ledger;
        if (data.mounted(plan) == null || book.stock(plan.feed) != 0
            || book.stock(plan.fines) != 0
            || (busy() && data.outstanding() < batches + (data.active() == null ? 0 : 1))) return null;
        int small = batches * plan.pieces + Math.toIntExact(book.needed(plan.reference, 1, 0));
        if (data.enteredMain > Long.MAX_VALUE - batches || data.enteredSmall > Long.MAX_VALUE - small) return null;
        return new Parcel(this, true, batches, small);
    }

    /** Apply only after the external inventories have accepted the entire parcel. A rejection requires rollback. */
    public Result exchange(Parcel offered, boolean authorized) {
        if (!authorized || data.review) return Result.DENIED;
        if (offered == null || offered.session != identity || offered.revision != data.revision)
            return Result.DUPLICATE;
        if (offered.incoming) {
            data.enteredMain += offered.main;
            data.enteredSmall += offered.small;
            data.ledger.supply(plan.feed, offered.main);
            int fines = offered.main * plan.pieces;
            data.ledger.supply(plan.fines, fines);
            if (offered.small > fines) data.ledger.supply(plan.reference, 1);
        } else {
            data.takenMain += offered.main;
            data.takenSmall += offered.small;
            data.main = data.side = data.overflow = 0;
        }
        changed();
        return Result.OK;
    }

    public long revision() {
        return data.revision;
    }

    /** Freeze unopened work. An active batch retains its die and may still finish or wait at the outlet. */
    public Result requestSeason(Window seen, boolean paired, boolean authorized) {
        if (!authorized || data.review) return Result.DENIED;
        if (!current(seen) || seen.paired == paired || data.changing) return Result.DUPLICATE;
        if (!seen.mounted) return Result.MOLD_MISSING;
        if (data.revision >= Long.MAX_VALUE - 2) return Result.NOT_ALLOWED;
        data.version = CorridorState.VERSION;
        data.changing = true;
        changed();
        return Result.OK;
    }

    /**
     * The adapter has staged exactly the two displayed unused inputs in one return bus. On rejection it
     * must roll back that entire write. Unopened orders survive until the whole change succeeds.
     */
    public Result finishSeason(Window seen, boolean authorized) {
        if (!authorized || data.review) return Result.DENIED;
        if (!current(seen)) return Result.DUPLICATE;
        if (!data.changing) return Result.WRONG_STAGE;
        if (data.active() != null) return Result.BUSY;
        if (data.revision >= Long.MAX_VALUE - 1) return Result.NOT_ALLOWED;
        Result result = data.valve.flip(data.valve.revision(), () -> releaseFeed(seen));
        if (result != Result.OK) return result;
        cancelQueued();
        data.changing = false;
        changed();
        return Result.OK;
    }

    private Result releaseFeed(Window seen) {
        if (seen.feed == 0 && seen.fines == 0) return Result.OK;
        Map<Resource, Long> unused = new LinkedHashMap<>();
        if (seen.feed > 0) unused.put(plan.feed, (long) seen.feed);
        if (seen.fines > 0) unused.put(plan.fines, (long) seen.fines);
        data.ledger.connected(true);
        Result result = data.ledger.ship(data.key("return", data.withdrawals + 1), unused, true);
        if (result == Result.OK) {
            data.withdrawals++;
            data.takenMain += seen.feed;
            data.takenSmall += seen.fines;
        }
        return result;
    }

    /** The station's shears also work after a valve or its return bus has been removed. */
    public Result abortSeason(Window seen, boolean authorized) {
        if (!authorized || data.review) return Result.DENIED;
        if (!current(seen)) return Result.DUPLICATE;
        if (!data.changing) return Result.WRONG_STAGE;
        data.changing = false;
        changed();
        return Result.OK;
    }

    private boolean current(Window seen) {
        return seen != null && seen.session == identity && seen.revision == data.revision;
    }

    private void changed() {
        data.revision = Math.incrementExact(data.revision);
        observed = -1;
    }

    /** The fixture and production adapter both surrender the single, non-wearing shape gauge on success. */
    public Result mount(UUID tool, boolean authorized) {
        if (!authorized || data.review) return Result.DENIED;
        Result result = data.ledger.toolWall()
            .install(plan.slot, tool, 1);
        if (result == Result.OK) changed();
        return result;
    }

    /**
     * Move the non-wearing gauge between two local sorters. The wall has no inventory. The adapter holds
     * both stations for this call and moves the physical stack immediately on success. A pending queue or
     * uncollected product pins its gauge, but untouched inputs and the loop reference stay at their own site.
     */
    public Result handoff(CorridorSession target, UUID gauge, long tick, boolean authorized) {
        if (!authorized || data.review || target == null || target.data.review) return Result.DENIED;
        if (data.station.equals(target.data.station) || !plan.key.equals(target.plan.key)
            || !plan.slot.equals(target.plan.slot)
            || !plan.matches(target.plan.route)
            || tick < 0
            || tick == Long.MAX_VALUE
            || data.revision >= Long.MAX_VALUE - 1
            || target.data.revision >= Long.MAX_VALUE - 1) return Result.NOT_ALLOWED;
        Tool mounted = data.mounted(plan);
        if (mounted == null || !mounted.id.equals(gauge)) return Result.MOLD_MISSING;
        if (busy() || target.busy() || data.changing || target.data.changing || mounted.order != null)
            return Result.BUSY;
        if (target.data.mounted(target.plan) != null) return Result.MOLD_BUSY;
        if (hasProducts() || target.hasProducts()) return Result.OUTPUT_BLOCKED;
        if (tick <= data.lastPaidTick || tick <= target.data.lastPaidTick
            || tick <= data.lastHandoff
            || tick <= target.data.lastHandoff) return Result.DUPLICATE;

        ToolWall source = data.ledger.toolWall();
        long remaining = source.remaining(plan.slot, gauge);
        if (remaining != 1) return Result.WRONG_STAGE;
        require(source.unmount(plan.slot, gauge, remaining));
        Result accepted = target.data.ledger.toolWall()
            .install(plan.slot, gauge, remaining);
        if (accepted != Result.OK) {
            require(source.install(plan.slot, gauge, remaining));
            return accepted;
        }
        data.lastHandoff = target.data.lastHandoff = tick;
        changed();
        target.changed();
        return Result.OK;
    }

    private boolean hasProducts() {
        return data.main > 0 || data.side > 0 || data.overflow > 0;
    }

    /** Exact whole-stack deposit. A reference already committed to an active job still counts toward the floor. */
    public Result load(boolean small, int count, boolean authorized) {
        if (!authorized || data.review) return Result.DENIED;
        if (data.changing) return Result.BUSY;
        if (count < 1) throw new IllegalArgumentException("Empty deposit");
        IndustryLedger book = data.ledger;
        Resource bin = small ? plan.fines : plan.feed;
        long keep = small ? book.needed(plan.reference, 1, 0) : 0;
        if (count - keep > plan.inputLimit - book.stock(bin)) return Result.OUTPUT_BLOCKED;
        if (small) data.enteredSmall = Math.addExact(data.enteredSmall, count);
        else data.enteredMain = Math.addExact(data.enteredMain, count);
        if (keep > 0) book.supply(plan.reference, keep);
        if (count > keep) book.supply(bin, count - keep);
        changed();
        return Result.OK;
    }

    /** Enqueue both once. Neither is entitled to any materials before winning the tool. */
    public Result confirm(Window seen, boolean authorized) {
        if (!authorized || data.review) return Result.DENIED;
        if (!current(seen)) return Result.DUPLICATE;
        if (busy() || data.changing) return Result.BUSY;
        if (!seen.mounted || seen.status == Status.TOOL) return Result.MOLD_MISSING;
        if (!seen.offer) return Result.WRONG_STAGE;
        if (data.pairs == Integer.MAX_VALUE) return Result.NOT_ALLOWED;
        long pair = ++data.pairs;
        data.lanes.forEach((lane, queue) -> require(queue.offer(data.key(lane, pair), plan.product, 1, false, true)));
        changed();
        return Result.OK;
    }

    /** Cancel unstarted work only. A paid batch keeps its inputs and its tool until physical delivery. */
    public Result cancel(Window seen, boolean authorized) {
        if (!authorized || data.review) return Result.DENIED;
        if (!current(seen)) return Result.DUPLICATE;
        if (data.changing) return Result.BUSY;
        if (!cancelQueued()) return Result.WRONG_STAGE;
        changed();
        return Result.OK;
    }

    private boolean cancelQueued() {
        boolean removed = false;
        for (DispatchQueue queue : data.lanes.values()) {
            Batch next = queue.next();
            if (next != null) {
                require(queue.cancel(next.order, true));
                data.cancelled++;
                removed = true;
            }
        }
        return removed;
    }

    /** The adapter must have room for the whole displayed stack. Stop before debiting on an old view. */
    public Result take(Window seen, boolean authorized) {
        if (!authorized || data.review) return Result.DENIED;
        if (!current(seen)) return Result.DUPLICATE;
        if (seen.next == null) return Result.WRONG_STAGE;
        IndustryLedger book = data.ledger;
        switch (seen.next) {
            case MAIN:
                data.main = 0;
                break;
            case SIDE:
                data.side = 0;
                break;
            case OVERFLOW:
                data.overflow = 0;
                break;
            case TOOL:
                require(
                    book.toolWall()
                        .unmount(plan.slot, data.mounted(plan).id, 1));
                break;
            default:
                Resource bin = seen.next == Bin.FEED ? plan.feed : seen.next == Bin.FINES ? plan.fines : plan.reference;
                book.connected(true);
                if (bin.equals(plan.reference)) book.floor(bin, 0);
                try {
                    require(
                        book.ship(
                            data.key("return", ++data.withdrawals),
                            Collections.singletonMap(bin, (long) seen.amount),
                            true));
                } finally {
                    if (bin.equals(plan.reference)) book.floor(bin, 1);
                }
        }
        if (seen.next == Bin.MAIN || seen.next == Bin.FEED) data.takenMain += seen.amount;
        else if (seen.next != Bin.TOOL) data.takenSmall += seen.amount;
        changed();
        return Result.OK;
    }

    /** One actual server tick, never elapsed-time catch-up. A partial or interrupted energy exchange is quarantined. */
    public Status advance(Link link, SiteBudget budget, LongUnaryOperator debit) {
        Objects.requireNonNull(budget);
        Objects.requireNonNull(debit);
        if (data.review) return Status.REVIEW;
        if (link.tick < observed || link.tick < data.lastPaidTick || link.tick < data.lastHandoff) return Status.STALE;
        if (link.tick == data.lastPaidTick) return status;
        Status next = work(link, budget, debit);
        observed = link.tick;
        status = next;
        return next;
    }

    private Status work(Link link, SiteBudget budget, LongUnaryOperator debit) {
        if (!link.authorized) return Status.DENIED;
        if (!link.connected || link.length > BatchPath.MAX_LENGTH) return Status.OFFLINE;
        if (!busy()) return Status.IDLE;
        Tool tool = data.mounted(plan);
        if (tool == null || !tool.id.equals(link.tool)) return Status.TOOL;
        data.ledger.connected(true);
        Job job = data.active();
        if (data.changing && job == null) return Status.CHANGING;
        if (job != null && IndustryLedger.OUTPUT.equals(job.stage)) return deliver(job, link.outlet);
        if (link.voltage < plan.voltage || link.stored < plan.route.peakPower) return Status.POWER;
        if (job == null) {
            OutputMembrane.Plan space = plan.split(data.main, data.side, data.overflow, link.outlet);
            if (space.blocked != null) return blocked(space.blocked);
            if (!start(link, budget)) return Status.INPUT;
            job = data.active();
        }
        long step = job.route.operationAt(job.paidTicks).power;
        long after = Math.addExact(data.energy, step);
        data.review = true;
        changed();
        SiteBudget.Usage usage = budget
            .draw(data.station, link.tick, SiteBudget.Power.fixed(link.voltage, step), step, debit);
        if (usage.received == 0) {
            data.review = false;
            return Status.POWER;
        }
        if (!usage.ready() || usage.received != step) {
            data.unresolved = usage.received;
            return Status.REVIEW;
        }
        data.energy = after;
        data.lastPaidTick = link.tick;
        require(data.ledger.advance(job.id, job.paidTicks + 1));
        Job updated = data.ledger.active(job.id);
        Status result = IndustryLedger.OUTPUT.equals(updated.stage) ? deliver(updated, link.outlet) : Status.WORKING;
        data.review = false;
        return result;
    }

    /** SiteBudget arbitrates whole inputs once. The seed belongs to this loop, whose ledger protects its return. */
    private boolean start(Link link, SiteBudget budget) {
        List<Request> branches = new ArrayList<>();
        for (String id : plan.branches) {
            if (data.lanes.get(id)
                .next() != null) branches.add(new Request(id, plan.feed, 1, 1, link.length, true));
        }
        BatchPath path = BatchPath.restore(BatchPath.VERSION, plan.feed, data.lastPort);
        Request target = path.next(data.ledger.stock(plan.feed), branches);
        if (target == null) return false;
        DispatchQueue lane = data.lanes.get(target.port);
        UUID id = lane.next().id;
        Node node = new Node(target.port, link.voltage, false, true, true, plan.route.operationAt(0).recipe);
        Map<String, Long> need = new LinkedHashMap<>(), stock = new LinkedHashMap<>();
        plan.route.startup.forEach((resource, amount) -> {
            need.put(resource.id, amount);
            stock.put(resource.id, data.ledger.stock(resource));
        });
        SiteBudget.Plan grant = budget.take(
            id,
            0,
            SiteBudget.VERSION,
            need,
            SiteBudget.Stock.net(data.station, stock),
            link.tick,
            wanted -> lane.start(data.ledger, id, plan.route, node, data.ledger.toolWall()) == Result.OK);
        if (!grant.ready()) return false;
        budget.forget(id);
        data.lastPort = path.accepted(target, 1).lastPort;
        changed();
        return true;
    }

    private Status blocked(Resource resource) {
        if (!resource.id.equals(data.lastBlocked)) {
            data.lastBlocked = resource.id;
            changed();
        }
        return Status.BLOCKED;
    }

    private Status deliver(Job job, boolean outlet) {
        OutputMembrane.Plan split = plan.split(data.main, data.side, data.overflow, outlet);
        if (split.blocked != null) return blocked(split.blocked);
        Split product = split.routes.get(plan.product), fines = split.routes.get(plan.reference);
        Map<Resource, Long> outbound = new LinkedHashMap<>();
        outbound.put(plan.product, product.main);
        outbound.put(plan.reference, fines.byproduct + fines.overflow);
        IndustryLedger book = data.ledger;
        require(book.deliver(job.id));
        require(book.ship(data.shipment(job.id), outbound, true));
        data.main += Math.toIntExact(product.main);
        data.side += Math.toIntExact(fines.byproduct);
        data.overflow += Math.toIntExact(fines.overflow);
        require(
            data.lanes.get(job.node)
                .finish(book, job.id));
        require(
            book.toolWall()
                .giveBack(plan.slot, data.mounted(plan).id, job.id, job.node));
        data.delivered++;
        changed();
        return Status.DELIVERED;
    }

    private static void require(Result result) {
        if (result != Result.OK) throw new IllegalStateException("Inconsistent local corridor exchange: " + result);
    }
}
