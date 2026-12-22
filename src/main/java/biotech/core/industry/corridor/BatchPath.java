package biotech.core.industry.corridor;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import biotech.core.industry.ProcessRoute.Resource;

/** A controller consults cached branch observations on demand. No per-block polling and no local stock copy. */
public final class BatchPath {

    public static final int VERSION = 1;
    public static final int MAX_LENGTH = 16;

    public final Resource material;
    public final String lastPort;

    public BatchPath(Resource material) {
        this(material, null);
    }

    private BatchPath(Resource material, String lastPort) {
        this.material = Objects.requireNonNull(material);
        this.lastPort = lastPort;
    }

    public static BatchPath restore(int version, Resource material, String lastPort) {
        if (version != VERSION) throw new IllegalArgumentException("Unknown path version");
        return new BatchPath(material, lastPort == null ? null : logicalId(lastPort));
    }

    static String logicalId(String id) {
        if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException("Invalid ID");
        return id;
    }

    public static final class Request {

        public final String port;
        public final Resource material;
        public final long batch;
        public final long space;
        public final int length;
        /** The controller confirmed every segment is loaded and both interfaces are usable and authorized. */
        public final boolean connected;

        public Request(String port, Resource material, long batch, long space, int length, boolean connected) {
            this.port = logicalId(port);
            this.material = Objects.requireNonNull(material);
            if (batch < 1 || space < 0 || length < 1) throw new IllegalArgumentException("Invalid branch");
            this.batch = batch;
            this.space = space;
            this.length = length;
            this.connected = connected;
        }

        private boolean accepts(Resource selected) {
            return connected && material.equals(selected) && space >= batch;
        }
    }

    /** Preview only. Persist the cursor returned by accepted with the actual transfer. */
    public Request next(long available, List<Request> branches) {
        if (available < 0) throw new IllegalArgumentException("Negative supply");
        Request first = null;
        Request after = null;
        Set<String> ports = new HashSet<>();
        for (Request branch : branches) {
            if (!ports.add(branch.port)) throw new IllegalArgumentException("Duplicate branch " + branch.port);
            if (branch.length > MAX_LENGTH || !branch.accepts(material) || available < branch.batch) continue;
            if (first == null) first = branch;
            if (lastPort != null && ports.contains(lastPort) && !branch.port.equals(lastPort) && after == null) {
                after = branch;
            }
        }
        return after == null ? first : after;
    }

    public BatchPath accepted(Request branch, long units) {
        if (branch.length > MAX_LENGTH || !branch.accepts(material) || branch.batch != units) {
            throw new IllegalArgumentException("Incomplete transfer");
        }
        return new BatchPath(material, branch.port);
    }

    public enum Destination {
        DOWNSTREAM,
        SOURCE_OUTPUT,
        HOLD
    }

    /** A graft is one-way. An interrupted or mismatched batch stays at the source even when its bin is full. */
    public static Destination graft(Resource selected, Request downstream, long sourceRoom) {
        if (sourceRoom < 0) throw new IllegalArgumentException("Negative return space");
        if (downstream.accepts(Objects.requireNonNull(selected))) return Destination.DOWNSTREAM;
        return downstream.batch <= sourceRoom ? Destination.SOURCE_OUTPUT : Destination.HOLD;
    }

    public enum Changeover {
        FINISH_CURRENT,
        RETURN_BLOCKED,
        RETURN_UNUSED,
        SWITCH
    }

    /** Re-evaluate after the adapter returns unused inputs. Only an empty old buffer permits switching selectors. */
    public static Changeover changeover(boolean running, Map<Resource, Long> unused, Map<Resource, Long> returnSpace) {
        if (running) return Changeover.FINISH_CURRENT;
        boolean returning = false;
        for (Map.Entry<Resource, Long> entry : unused.entrySet()) {
            long quantity = entry.getValue();
            long room = returnSpace.getOrDefault(Objects.requireNonNull(entry.getKey()), 0L);
            if (quantity < 0 || room < 0) throw new IllegalArgumentException("Negative changeover quantity");
            if (quantity > room) return Changeover.RETURN_BLOCKED;
            returning |= quantity > 0;
        }
        return returning ? Changeover.RETURN_UNUSED : Changeover.SWITCH;
    }
}
