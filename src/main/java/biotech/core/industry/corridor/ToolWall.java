package biotech.core.industry.corridor;

import static biotech.core.industry.corridor.BatchPath.logicalId;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import biotech.core.industry.IndustryLedger;
import biotech.core.industry.IndustryLedger.Job;
import biotech.core.industry.IndustryLedger.Node;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.ProcessRoute;

/**
 * One wall per shared tool pool. All requests for its slots go through this wall. The ledger continues to own
 * order state, material reservations and durability. The wall records only physical identity and custody.
 */
public final class ToolWall {

    public static final int VERSION = 1;

    public static final class Tool {

        public final UUID id;
        public final UUID order;
        public final String borrower;

        public Tool(UUID id, UUID order, String borrower) {
            this.id = Objects.requireNonNull(id);
            if ((order == null) != (borrower == null)) throw new IllegalArgumentException("Incomplete loan");
            this.order = order;
            this.borrower = borrower == null ? null : logicalId(borrower);
        }
    }

    /** Only the wall itself can supply this handle when changing the ledger's physical tool slots. */
    public final class Custody {

        private Custody() {}

        public ToolWall wall() {
            return ToolWall.this;
        }
    }

    private final Custody custody = new Custody();
    private final IndustryLedger book;
    private final Map<String, Tool> slots = new LinkedHashMap<>();

    public ToolWall(IndustryLedger book) {
        this(book, Collections.emptyMap());
    }

    private ToolWall(IndustryLedger book, Map<String, Tool> saved) {
        this.book = Objects.requireNonNull(book);
        slots.putAll(saved);
        validate();
        book.attach(custody);
    }

    /** A wall may lend tools only against the exact ledger that owns their durability and reservations. */
    public boolean belongsTo(IndustryLedger ledger) {
        return book == ledger;
    }

    /** The server verifies the real tool matches this slot before transferring it into the pool. */
    public Result install(String slot, UUID tool, long durability) {
        logicalId(slot);
        if (durability < 1) return Result.MOLD_MISSING;
        if (slots.containsKey(slot) || book.durability(slot) > 0) return Result.MOLD_BUSY;
        for (Tool existing : slots.values()) {
            if (existing.id.equals(tool)) return Result.DUPLICATE;
        }
        Tool mounted = new Tool(tool, null, null);
        Result result = book.loadMold(slot, durability, custody);
        if (result == Result.OK) slots.put(slot, mounted);
        return result;
    }

    /** Read this from the ledger before removing the physical tool. A zero balance means the tool is spent. */
    public long remaining(String slot, UUID tool) {
        Tool mounted = slots.get(slot);
        if (mounted == null || !mounted.id.equals(tool)) throw new IllegalArgumentException("Unknown tool");
        return book.durability(slot);
    }

    public Result unmount(String slot, UUID tool, long expectedDurability) {
        Tool mounted = slots.get(slot);
        if (mounted == null || !mounted.id.equals(tool)) return Result.MOLD_MISSING;
        if (mounted.order != null) return Result.MOLD_BUSY;
        if (book.durability(slot) != expectedDurability) return Result.WRONG_STAGE;
        Result result = book.loadMold(slot, 0, custody);
        if (result == Result.OK) slots.remove(slot);
        return result;
    }

    /**
     * Check every physical tool before asking for materials. A failed reservation takes nothing.
     * Start through the ledger exactly once. To change borrower, cancel the unpaid order and return its tools first.
     */
    public Result borrow(UUID order, ProcessRoute route, Node node, boolean stageNext) {
        if (!node.authorized()) return Result.DENIED;
        if (book.stage(order) != null) return Result.DUPLICATE;
        if (route.moldWear.isEmpty()) return Result.MOLD_MISSING;
        for (String slot : route.moldWear.keySet()) {
            Tool tool = slots.get(slot);
            if (tool == null) return Result.MOLD_MISSING;
            if (tool.order != null) return Result.MOLD_BUSY;
        }
        Result granted = book.reserve(order, route, node, stageNext, custody);
        if (granted != Result.OK) return granted;
        for (String slot : route.moldWear.keySet()) {
            slots.put(slot, new Tool(slots.get(slot).id, order, node.id));
        }
        return Result.OK;
    }

    /** A completed job can release tools even when output space is blocked. No damage is charged on return. */
    public Result giveBack(String slot, UUID tool, UUID order, String borrower) {
        Tool mounted = slots.get(slot);
        if (mounted == null || !mounted.id.equals(tool)) return Result.MOLD_MISSING;
        if (mounted.order == null || !mounted.order.equals(order) || !mounted.borrower.equals(borrower)) {
            return Result.DENIED;
        }
        String stage = book.stage(order);
        if (!IndustryLedger.OUTPUT.equals(stage) && !book.produced(order) && !IndustryLedger.CANCELLED.equals(stage))
            return Result.WRONG_STAGE;
        slots.put(slot, new Tool(tool, null, null));
        return Result.OK;
    }

    public Map<String, Tool> snapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(slots));
    }

    /** Persist together with the corresponding ledger, never in a machine blueprint. */
    public static ToolWall restore(int version, IndustryLedger book, Map<String, Tool> saved) {
        if (version != VERSION) throw new IllegalArgumentException("Unknown tool wall version");
        return new ToolWall(book, saved);
    }

    public void validate() {
        Set<UUID> identities = new HashSet<>();
        IndustryLedger.Snapshot pool = book.snapshot();
        slots.forEach((slot, tool) -> {
            if (!pool.molds.containsKey(logicalId(slot)) || !identities.add(tool.id)) {
                throw new IllegalArgumentException("Unknown slot or duplicate tool");
            }
            if (tool.order != null) {
                Job job = book.active(tool.order);
                boolean valid = job == null
                    ? book.produced(tool.order) || IndustryLedger.CANCELLED.equals(book.stage(tool.order))
                    : job.node.equals(tool.borrower) && job.route.moldWear.containsKey(slot);
                if (!valid) {
                    throw new IllegalArgumentException("Unmatched borrower");
                }
            }
        });
        pool.molds.forEach(
            (slot, remaining) -> {
                if (remaining > 0 && !slots.containsKey(slot))
                    throw new IllegalArgumentException("Missing physical tool");
            });
        for (Job job : pool.active.values()) {
            if (IndustryLedger.OUTPUT.equals(job.stage)) continue;
            for (String slot : job.route.moldWear.keySet()) {
                Tool tool = slots.get(slot);
                if (tool == null || !job.id.equals(tool.order)) throw new IllegalArgumentException("Missing loan");
            }
        }
    }
}
