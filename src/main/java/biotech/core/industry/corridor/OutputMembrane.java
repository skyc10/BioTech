package biotech.core.industry.corridor;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import biotech.core.industry.IndustryLedger;
import biotech.core.industry.ProcessRoute.Resource;

/** Preview one whole transfer using the receiving pool's actual outstanding demand. */
public final class OutputMembrane {

    private OutputMembrane() {}

    public enum Port {
        MAIN,
        BYPRODUCT
    }

    /** Space must be independently usable for this exact material at each destination. Zero closes a branch. */
    public static final class Rule {

        public final Port port;
        public final long minimum;
        public final long transit;
        public final long loopRoom;
        public final long portRoom;
        public final long overflowRoom;

        public Rule(Port port, long minimum, long transit, long loopRoom, long portRoom, long overflowRoom) {
            if (minimum < 0 || transit < 0 || loopRoom < 0 || portRoom < 0 || overflowRoom < 0) {
                throw new IllegalArgumentException("Invalid output rule");
            }
            this.port = Objects.requireNonNull(port);
            this.minimum = minimum;
            this.transit = transit;
            this.loopRoom = loopRoom;
            this.portRoom = portRoom;
            this.overflowRoom = overflowRoom;
        }
    }

    public static final class Split {

        public final long recycle;
        public final long main;
        public final long byproduct;
        public final long overflow;

        private Split(long recycle, Port port, long accepted, long overflow) {
            this.recycle = recycle;
            main = port == Port.MAIN ? accepted : 0;
            byproduct = port == Port.BYPRODUCT ? accepted : 0;
            this.overflow = overflow;
        }
    }

    public static final class Plan {

        /** The controller keeps its entire output and signals a blockage when this key is present. */
        public final Resource blocked;
        public final Map<Resource, Split> routes;

        private Plan(Resource blocked, Map<Resource, Split> routes) {
            this.blocked = blocked;
            this.routes = Collections.unmodifiableMap(routes);
        }
    }

    /**
     * The receiving ledger and external transit must exclude this offered batch. The caller rechecks actual space
     * and commits the transfer once using the existing shipment receipt.
     */
    public static Plan plan(IndustryLedger receiver, Map<Resource, Long> outputs, Map<Resource, Rule> rules) {
        Map<Resource, Split> routes = new LinkedHashMap<>();
        for (Map.Entry<Resource, Long> entry : outputs.entrySet()) {
            Resource resource = Objects.requireNonNull(entry.getKey());
            long amount = entry.getValue();
            if (amount < 1) throw new IllegalArgumentException("Invalid output quantity");
            Rule rule = rules.get(resource);
            if (rule == null) return new Plan(resource, Collections.emptyMap());
            long recycle = Math.min(amount, receiver.needed(resource, rule.minimum, rule.transit));
            long accepted = Math.min(amount - recycle, rule.portRoom);
            long overflow = amount - recycle - accepted;
            if (recycle > rule.loopRoom || overflow > rule.overflowRoom) {
                return new Plan(resource, Collections.emptyMap());
            }
            routes.put(resource, new Split(recycle, rule.port, accepted, overflow));
        }
        return new Plan(null, routes);
    }
}
