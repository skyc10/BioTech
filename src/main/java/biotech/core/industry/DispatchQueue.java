package biotech.core.industry;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import biotech.core.industry.IndustryLedger.Node;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.industry.corridor.ToolWall;

/**
 * One dispatch zone. The caller chooses its node and supplies a compatible route for the next batch size.
 * The queue can change priority only between paid batches. The order ledger owns all inventory.
 */
public final class DispatchQueue {

    public static final class Request {

        public final Resource product;
        public final long target;
        public final long completed;
        public final boolean urgent;

        public Request(Resource product, long target, long completed, boolean urgent) {
            this.product = Objects.requireNonNull(product);
            if (completed < 0 || target < completed) throw new IllegalArgumentException("Invalid queue balance");
            this.target = target;
            this.completed = completed;
            this.urgent = urgent;
        }
    }

    public static final class Batch {

        public final UUID order;
        public final UUID id;
        public final Resource product;
        public final int units;

        private Batch(UUID order, Request request, int limit) {
            this.order = order;
            product = request.product;
            units = (int) Math.min(limit, request.target - request.completed);
            String key = "biotech:dispatch/" + order
                + "/"
                + request.completed
                + "/"
                + units
                + "/"
                + product.fluid
                + "/"
                + product.id;
            id = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
        }

        private boolean matches(ProcessRoute route) {
            return route.netProduced(product) == units;
        }
    }

    public static final class Snapshot {

        public int version = 1;
        public int limit;
        public boolean rush;
        public int ordinaryDue;
        public UUID current;
        /** Insertion order is part of the save format. A finished request remains as a deduplication receipt. */
        public final Map<UUID, Request> requests = new LinkedHashMap<>();
    }

    private final Snapshot data = new Snapshot();

    public DispatchQueue(int limit, boolean rush) {
        if (limit < 1) throw new IllegalArgumentException("Invalid batch limit");
        data.limit = limit;
        data.rush = rush;
    }

    public Result offer(UUID order, Resource product, long units, boolean urgent, boolean authorized) {
        if (!authorized) return Result.DENIED;
        if (units < 1) throw new IllegalArgumentException("Empty order");
        Request request = new Request(product, units, 0, urgent);
        return data.requests.putIfAbsent(Objects.requireNonNull(order), request) == null ? Result.OK : Result.DUPLICATE;
    }

    public Request request(UUID order) {
        return data.requests.get(order);
    }

    public Batch current() {
        return data.current == null ? null : new Batch(data.current, request(data.current), data.limit);
    }

    public Batch next() {
        if (data.current != null) return null;
        UUID fallback = null;
        for (Map.Entry<UUID, Request> entry : data.requests.entrySet()) {
            Request request = entry.getValue();
            if (request.completed == request.target) continue;
            if (!data.rush || request.urgent == (data.ordinaryDue == 0)) {
                return new Batch(entry.getKey(), request, data.limit);
            }
            if (fallback == null) fallback = entry.getKey();
        }
        return fallback == null ? null : new Batch(fallback, request(fallback), data.limit);
    }

    /** A stale preview, unrelated recipe or cyclic return cannot be counted as newly produced goods. */
    public Result start(IndustryLedger book, UUID batchId, ProcessRoute route, Node node) {
        return start(book, batchId, route, node, null);
    }

    /** A physical tool pool must grant custody before a new order may debit materials. */
    public Result start(IndustryLedger book, UUID batchId, ProcessRoute route, Node node, ToolWall wall) {
        if (wall != null && !wall.belongsTo(book)) return Result.DENIED;
        Batch next = next();
        if (next == null || !next.id.equals(batchId)) return Result.WRONG_STAGE;
        if (!next.matches(route)) return Result.NOT_ALLOWED;
        Result reserved = wall == null || route.moldWear.isEmpty() ? book.reserve(batchId, route, node)
            : wall.borrow(batchId, route, node, false);
        if (reserved != Result.OK) return reserved;
        data.current = next.order;
        return book.start(batchId, node);
    }

    /** Only a committed delivery advances the request. Replaying a previous receipt leaves the queue unchanged. */
    public Result finish(IndustryLedger book, UUID batchId) {
        Batch batch = current();
        if (batch == null || !batch.id.equals(batchId) || !book.produced(batchId)) {
            return Result.WRONG_STAGE;
        }
        Request old = request(batch.order);
        data.requests.put(batch.order, new Request(old.product, old.target, old.completed + batch.units, old.urgent));
        data.ordinaryDue = old.urgent ? 2 : Math.max(0, data.ordinaryDue - 1);
        data.current = null;
        return Result.OK;
    }

    /** Drop only the unstarted tail. The current batch still owns its materials and must finish normally. */
    public Result cancel(UUID order, boolean authorized) {
        if (!authorized) return Result.DENIED;
        Request old = request(order);
        if (old == null || old.completed == old.target) return Result.WRONG_STAGE;
        long target = old.completed + (order.equals(data.current) ? current().units : 0L);
        if (target == old.target) return Result.WRONG_STAGE;
        data.requests.put(order, new Request(old.product, target, old.completed, old.urgent));
        return Result.OK;
    }

    public Snapshot snapshot() {
        Snapshot saved = new Snapshot();
        saved.limit = data.limit;
        saved.rush = data.rush;
        saved.ordinaryDue = data.ordinaryDue;
        saved.current = data.current;
        saved.requests.putAll(data.requests);
        return saved;
    }

    public static DispatchQueue restore(Snapshot saved, IndustryLedger book) {
        if (saved.version != 1 || saved.ordinaryDue < 0
            || saved.ordinaryDue > 2
            || saved.requests.containsKey(null)
            || saved.requests.containsValue(null)) throw new IllegalArgumentException("Invalid dispatch queue");
        DispatchQueue queue = new DispatchQueue(saved.limit, saved.rush);
        queue.data.ordinaryDue = saved.ordinaryDue;
        queue.data.requests.putAll(saved.requests);
        for (Map.Entry<UUID, Request> entry : saved.requests.entrySet()) {
            Request request = entry.getValue();
            if (request.completed == request.target) continue;
            if (request.completed % saved.limit != 0) throw new IllegalArgumentException("Invalid batch boundary");
            Batch pending = new Batch(entry.getKey(), request, saved.limit);
            if (!entry.getKey()
                .equals(saved.current) && book.stage(pending.id) != null) {
                throw new IllegalArgumentException("Unclaimed dispatch batch");
            }
        }
        if (saved.current != null) {
            Request request = queue.request(saved.current);
            if (request == null || request.completed == request.target) {
                throw new IllegalArgumentException("Missing active request");
            }
            queue.data.current = saved.current;
            Batch batch = queue.current();
            String stage = book.stage(batch.id);
            if (!IndustryLedger.RUNNING.equals(stage) && !IndustryLedger.OUTPUT.equals(stage)
                && !book.produced(batch.id)) throw new IllegalArgumentException("Missing batch");
            if (!book.produced(batch.id) && !batch.matches(book.active(batch.id).route)) {
                throw new IllegalArgumentException("Order and batch product disagree");
            }
        }
        return queue;
    }
}
