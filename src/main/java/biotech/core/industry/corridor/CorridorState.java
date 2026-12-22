package biotech.core.industry.corridor;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import biotech.core.industry.DispatchQueue;
import biotech.core.industry.DispatchQueue.Batch;
import biotech.core.industry.DispatchQueue.Request;
import biotech.core.industry.IndustryLedger;
import biotech.core.industry.IndustryLedger.Job;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.corridor.ToolWall.Tool;

/** Detached storage value. The existing industrial archive owns the only inventory, custody and order records. */
public final class CorridorState {

    public static final int VERSION = 2;
    static final String SINGLE = "biotech:corridor/feed/single", PAIR = "biotech:corridor/feed/pair";
    public int version = VERSION;
    public String profile, lastPort, lastBlocked;
    public UUID station;
    public long revision, pairs, delivered, cancelled, withdrawals, lastPaidTick = -1, lastHandoff = -1, energy;
    public long enteredMain, enteredSmall, takenMain, takenSmall, unresolved;
    public int main, side, overflow;
    public boolean review;
    public SeasonValve valve = new SeasonValve(SINGLE, PAIR);
    public boolean changing;
    public IndustryLedger ledger;
    public final Map<String, DispatchQueue> lanes = new LinkedHashMap<>();

    static CorridorState create(UUID station, CorridorPlan plan) {
        CorridorState state = new CorridorState();
        state.station = Objects.requireNonNull(station);
        state.profile = plan.key;
        for (String id : plan.branches) state.lanes.put(id, new DispatchQueue(1, false));
        IndustryLedger ledger = state.ledger = new IndustryLedger(plan.route.peakPower);
        new ToolWall(ledger);
        ledger.capacity(plan.feed, plan.inputLimit);
        ledger.capacity(plan.fines, plan.inputLimit);
        ledger.capacity(plan.reference, plan.pieces + 1L);
        ledger.capacity(plan.product, 1);
        ledger.floor(plan.reference, 1);
        return state;
    }

    CorridorState copy(CorridorPlan plan) {
        CorridorState copy = new CorridorState();
        copy.version = version;
        copy.profile = profile;
        copy.station = station;
        copy.lastPort = lastPort;
        copy.lastBlocked = lastBlocked;
        copy.revision = revision;
        copy.pairs = pairs;
        copy.delivered = delivered;
        copy.cancelled = cancelled;
        copy.withdrawals = withdrawals;
        copy.energy = energy;
        copy.unresolved = unresolved;
        copy.lastPaidTick = lastPaidTick;
        copy.lastHandoff = lastHandoff;
        copy.enteredMain = enteredMain;
        copy.enteredSmall = enteredSmall;
        copy.takenMain = takenMain;
        copy.takenSmall = takenSmall;
        copy.main = main;
        copy.side = side;
        copy.overflow = overflow;
        copy.review = review;
        require(valve != null);
        copy.valve = SeasonValve.restore(SeasonValve.VERSION, valve.active(), valve.standby(), valve.revision());
        copy.changing = changing;
        copy.ledger = IndustryLedger.restore(ledger.snapshot(), plan::matches);
        if (ledger.toolWall() == null) throw new IllegalArgumentException("Absent tool wall");
        ToolWall.restore(
            ToolWall.VERSION,
            copy.ledger,
            ledger.toolWall()
                .snapshot());
        lanes.forEach((id, queue) -> copy.lanes.put(id, DispatchQueue.restore(queue.snapshot(), copy.ledger)));
        return copy;
    }

    UUID key(String action, long sequence) {
        return UUID.nameUUIDFromBytes(
            (profile + "/" + station + "/" + action + "/" + sequence).getBytes(StandardCharsets.UTF_8));
    }

    UUID shipment(UUID batch) {
        return key("ship/" + batch, 0);
    }

    long outstanding() {
        return Math.subtractExact(Math.subtractExact(Math.multiplyExact(pairs, 2), delivered), cancelled);
    }

    Tool mounted(CorridorPlan plan) {
        return ledger.toolWall()
            .snapshot()
            .get(plan.slot);
    }

    Job active() {
        for (DispatchQueue queue : lanes.values()) {
            Batch batch = queue.current();
            if (batch != null) return ledger.active(batch.id);
        }
        return null;
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Inconsistent corridor receipt");
    }

    /** Re-derive each batch via DispatchQueue, including both the delivery and its subsequent physical split. */
    void validate(CorridorPlan plan) {
        require(
            (version == VERSION || (version == 1 && valve.revision() == 0 && !changing)) && station != null
                && plan.key.equals(profile)
                && revision >= 0
                && revision < Long.MAX_VALUE
                && pairs >= 0
                && pairs <= Integer.MAX_VALUE
                && delivered >= 0
                && cancelled >= 0
                && withdrawals >= 0
                && lastPaidTick >= -1
                && lastHandoff >= -1
                && lastHandoff < Long.MAX_VALUE
                && (lastHandoff < 0 || revision > 0)
                && energy >= 0
                && outstanding() >= 0
                && outstanding() <= 2
                && lanes.size() == 2
                && lanes.keySet()
                    .containsAll(plan.branches)
                && (lastPort == null || plan.branches.contains(lastPort))
                && (lastBlocked == null || plan.product.id.equals(lastBlocked)
                    || plan.reference.id.equals(lastBlocked)));
        IndustryLedger.Snapshot pool = ledger.snapshot();
        IndustryLedger.Snapshot layout = create(station, plan).ledger.snapshot();
        require(
            pool.peakLimit == layout.peakLimit && pool.capacity.equals(layout.capacity)
                && pool.floors.equals(layout.floors)
                && pool.overflow.isEmpty()
                && pool.overflowCapacity.isEmpty()
                && pool.capacity.keySet()
                    .containsAll(pool.stock.keySet())
                && pool.active.size() <= 1);
        require(
            main >= 0 && main <= plan.mainLimit
                && side >= 0
                && side <= plan.sideLimit
                && overflow >= 0
                && overflow <= plan.overflowLimit
                && ledger.stock(plan.product) == 0
                && ledger.stock(plan.feed) <= plan.inputLimit
                && ledger.stock(plan.fines) <= plan.inputLimit);
        Tool tool = mounted(plan);
        boolean paired = (valve.revision() & 1) != 0;
        require(
            (paired ? PAIR : SINGLE).equals(valve.active()) && (paired ? SINGLE : PAIR).equals(valve.standby())
                && valve.revision() <= revision / 2
                && (!changing || (tool != null && revision > 2 * valve.revision())));
        require(
            pool.molds.size() <= 1 && (pool.molds.isEmpty() || pool.molds.containsKey(plan.slot))
                && ledger.durability(plan.slot) == (tool == null ? 0 : 1)
                && ledger.toolWall()
                    .snapshot()
                    .size() == (tool == null ? 0 : 1)
                && (outstanding() == 0 || tool != null));

        int running = 0;
        long finished = 0, dropped = 0;
        for (Map.Entry<String, DispatchQueue> lane : lanes.entrySet()) {
            DispatchQueue.Snapshot queue = lane.getValue()
                .snapshot();
            require(queue.limit == 1 && !queue.rush && queue.ordinaryDue == 0 && queue.requests.size() == pairs);
            long index = 0;
            for (Map.Entry<UUID, Request> entry : queue.requests.entrySet()) {
                UUID order = entry.getKey();
                Request request = entry.getValue();
                require(
                    order.equals(key(lane.getKey(), ++index)) && request.product.equals(plan.product)
                        && request.target <= 1
                        && !request.urgent);
                if (request.target == 0) {
                    dropped++;
                    continue;
                }
                if (request.completed == 1) {
                    DispatchQueue check = new DispatchQueue(1, false);
                    require(check.offer(order, plan.product, 1, false, true) == Result.OK);
                    UUID batch = check.next().id;
                    require(ledger.produced(batch) && shipped(shipment(batch)));
                    finished++;
                } else {
                    require(index == pairs);
                    if (order.equals(queue.current)) {
                        Job job = ledger.active(
                            lane.getValue()
                                .current().id);
                        require(
                            job != null && lane.getKey()
                                .equals(job.node)
                                && job.node.equals(lastPort)
                                && tool != null
                                && job.id.equals(tool.order)
                                && job.node.equals(tool.borrower));
                        running++;
                    }
                }
            }
        }
        require(
            delivered == finished && cancelled == dropped
                && running == pool.active.size()
                && (delivered == 0 || lastPort != null)
                && (running > 0 || tool == null || tool.order == null)
                && withdrawals <= pool.receipts.size()
                && pool.receipts.size() == finished * 2 + withdrawals);
        for (long i = 1; i <= withdrawals; ++i) require(shipped(key("return", i)));
        Job job = active();
        long paid = Math.multiplyExact(delivered, plan.route.energy);
        if (job != null) paid = Math.addExact(paid, Math.multiplyExact(job.paidTicks, plan.route.peakPower));
        require(
            energy == paid && (energy == 0) == (lastPaidTick < 0)
                && unresolved >= 0
                && unresolved < plan.route.peakPower
                && (review || unresolved == 0));
        long seed = ledger.stock(plan.reference);
        require(seed <= 1 && (job == null || seed == 0));
        require(takenMain >= 0 && takenSmall >= 0 && enteredMain >= takenMain && enteredSmall >= takenSmall);
        require(enteredMain - takenMain == ledger.stock(plan.feed) + main + running);
        require(
            enteredSmall - takenSmall
                == ledger.stock(plan.fines) + seed + side + overflow + running * (plan.pieces + 1L));
    }

    private boolean shipped(UUID receipt) {
        return IndustryLedger.DELIVERED.equals(ledger.stage(receipt)) && !ledger.produced(receipt);
    }
}
