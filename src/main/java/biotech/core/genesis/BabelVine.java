package biotech.core.genesis;

import java.util.Collections;
import java.util.Objects;
import java.util.UUID;

import biotech.core.campaign.Progression;
import biotech.core.campaign.ProjectGate.Site;
import biotech.core.genesis.Genesis.Role;
import biotech.core.genesis.WorldSerpent.Cargo;
import biotech.core.genesis.WorldSerpent.Path;

/** Current assembly port facts. The content adapter maps an existing transport entitlement and cabin limit. */
public final class BabelVine {

    public final UUID id;
    public final long capacity;
    public final long sectionsPerCabin;
    private final Site port;
    private final String permit;

    public BabelVine(UUID id, Site port, String permit, long capacity, long sectionsPerCabin) {
        this.id = Objects.requireNonNull(id);
        this.port = Objects.requireNonNull(port);
        this.permit = Progression.key(permit);
        if (capacity < 1 || sectionsPerCabin < 1) throw new IllegalArgumentException("Invalid lift capacity");
        this.capacity = capacity;
        this.sectionsPerCabin = sectionsPerCabin;
    }

    /** One indivisible beam OR a whole number of small cabins. A proposal is never a delivery. */
    public static final class Trip {

        public final UUID order;
        public final long beams;
        public final long cabins;

        private Trip(UUID order, long beams, long cabins) {
            this.order = order;
            this.beams = beams;
            this.cabins = cabins;
        }
    }

    private boolean operating(UUID owner) {
        return port.team.equals(owner) && Role.VINE.id
            .equals(port.machine) && port.authorized && port.loaded && port.formed && port.evidence.contains(permit);
    }

    public Trip plan(UUID owner, UUID order, long beams, long cabins) {
        if (!operating(owner) || !port.outputReady || order == null) return null;
        if ((beams == 1 && cabins == 0) || (beams == 0 && cabins > 0 && cabins <= capacity)) {
            return new Trip(order, beams, cabins);
        }
        return null;
    }

    /** Current route evidence for Genesis.Checks. A missing path and an unconfirmed arrival are separate gaps. */
    public static final class SailRoute {

        public final Path freight;
        public final Path startup;
        public final Trip lift;
        public final boolean received;

        private SailRoute(Path freight, Path startup, Trip lift, boolean received) {
            this.freight = freight;
            this.startup = startup;
            this.lift = lift;
            this.received = received;
        }

        public boolean ready() {
            return freight != null && startup != null && lift != null && received;
        }
    }

    /**
     * Re-evaluate against fresh ground observations at every rehearsal and ignition. The sail order identifies
     * the paid weaving lot. The port authorizes only its own receipt lookup, measured in accepted sail sections.
     */
    public SailRoute sailRoute(Genesis ark, WorldSerpent line, UUID loom, UUID backup, UUID order,
        WorksiteTrace arrivals, long now, long maxAge) {
        if (ark == null || line == null
            || !operating(ark.team)
            || !line.operating(ark.team)
            || ark.civilization() != null
            || ark.arkSections() < ark.fullSailSections) {
            return new SailRoute(null, null, null, false);
        }
        Genesis.Module serpent = ark.module(Role.SERPENT);
        Genesis.Module vine = ark.module(Role.VINE);
        if (serpent == null || !line.id.equals(serpent.id) || vine == null || !id.equals(vine.id)) {
            return new SailRoute(null, null, null, false);
        }
        long builtAt = Math.max(serpent.builtAt, vine.builtAt);
        long cabins = 1 + (ark.fullSailSections - 1) / sectionsPerCabin;
        Trip lift = plan(ark.team, order, 0, cabins);
        Path freight = line.route(ark.team, loom, id, Cargo.BULK, 1);
        Path startup = line.route(ark.team, backup, id, Cargo.BLACK_START, 1);
        boolean received = lift != null && arrivals != null
            && accepted(lift, arrivals, ark.fullSailSections, builtAt, now, maxAge);
        return new SailRoute(freight, startup, lift, received);
    }

    private boolean accepted(Trip lift, WorksiteTrace arrivals, long sections, long builtAt, long now, long maxAge) {
        WorksiteTrace.Access access = new WorksiteTrace.Access(port.team, lift.order, Collections.singleton(id));
        WorksiteTrace.Frame view = arrivals.query(access, now, maxAge);
        if (view == null || !view.clear() || view.lastDelivery == null) return false;
        WorksiteTrace.Delivery delivery = view.lastDelivery;
        WorksiteTrace.Site current = view.sites.get(id);
        return id.equals(delivery.site) && Role.VINE.id.equals(delivery.machine)
            && current != null
            && delivery.machine.equals(current.machine)
            && delivery.location.equals(current.location)
            && delivery.tick >= builtAt
            && now - delivery.tick <= maxAge
            && delivery.accepted == sections;
    }
}
