package biotech.core.genesis;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Read-only evidence for a single order. The server supplies a current network grant at every query,
 * including replays. No order, inventory, world or actuator is accessible from a frame.
 */
public final class WorksiteTrace {

    public static final String LIVE = "biotech:reporting";
    public static final String OFFLINE = "biotech:offline";
    public static final String BLIND = "biotech:unobserved";

    /** The adapter grants access to one authenticated team member's order and explicit set of sites. */
    public static final class Access {

        private final UUID team;
        private final UUID order;
        private final Set<UUID> sites;

        public Access(UUID team, UUID order, Collection<UUID> sites) {
            this.team = Objects.requireNonNull(team, "team");
            this.order = Objects.requireNonNull(order, "order");
            this.sites = new LinkedHashSet<>(sites);
        }
    }

    /** All quantities measured in the same report. Accepted counts only a real transfer at this event. */
    public static final class Reading {

        public final long stock;
        public final long supply;
        public final long progress;
        public final long target;
        public final long accepted;
        public final String incident;

        public Reading(long stock, long supply, long progress, long target, long accepted, String incident) {
            if (stock < 0 || supply < 0 || progress < 0 || target <= 0 || progress > target || accepted < 0) {
                throw new IllegalArgumentException("Invalid measured worksite quantities");
            }
            this.stock = stock;
            this.supply = supply;
            this.progress = progress;
            this.target = target;
            this.accepted = accepted;
            this.incident = incident == null ? "" : incident;
        }
    }

    /** Trusted server event. Sequence is unique within an order. An absent reading is an explicit disconnect. */
    public static final class Report {

        private final UUID team;
        private final UUID order;
        private final UUID site;
        private final long tick;
        private final long sequence;
        private final UUID actor;
        private final String machine;
        private final String location;
        private final Set<UUID> upstream;
        private final Reading reading;

        public Report(UUID team, UUID order, UUID site, long tick, long sequence, UUID actor, String machine,
            String location, Collection<UUID> upstream, Reading reading) {
            this.team = Objects.requireNonNull(team, "team");
            this.order = Objects.requireNonNull(order, "order");
            this.site = Objects.requireNonNull(site, "site");
            if (tick < 0 || sequence <= 0) throw new IllegalArgumentException("Invalid report tick or sequence");
            this.tick = tick;
            this.sequence = sequence;
            this.actor = actor;
            this.machine = Objects.requireNonNull(machine, "machine");
            this.location = Objects.requireNonNull(location, "location");
            this.upstream = new LinkedHashSet<>(upstream);
            if (this.upstream.contains(null)) throw new IllegalArgumentException("Missing upstream ID");
            this.reading = reading;
        }

        public static Report offline(UUID team, UUID order, UUID site, long tick, long sequence) {
            return new Report(team, order, site, tick, sequence, null, "", "", Collections.emptySet(), null);
        }
    }

    /** Latest known successful transfer. A later plan, stall, disconnect or zero accepted never replaces it. */
    public static final class Delivery {

        public final UUID site;
        public final UUID actor;
        public final String machine;
        public final String location;
        public final long tick;
        public final long accepted;

        private Delivery(Report event) {
            site = event.site;
            actor = event.actor;
            machine = event.machine;
            location = event.location;
            tick = event.tick;
            accepted = event.reading.accepted;
        }
    }

    public static final class Site {

        public final String status;
        /** Null means the network has never observed this site. A report at tick zero is real. */
        public final Long lastSeen;
        public final UUID actor;
        public final String machine;
        public final String location;
        public final Reading measured;
        public final Set<UUID> upstream;
        /** Missing authorization is a single gap. Never return the IDs or names of hidden suppliers. */
        public final boolean gap;

        private Site(History history, Access access, long now, long maxAge) {
            Report last = history == null ? null : history.latest;
            lastSeen = history == null ? null : history.lastSeen;
            if (last == null || last.reading == null || now - last.tick > maxAge) {
                status = last != null && last.reading == null ? OFFLINE : BLIND;
                actor = null;
                measured = null;
                machine = "";
                location = "";
                upstream = Collections.emptySet();
                gap = true;
            } else {
                status = LIVE;
                actor = last.actor;
                measured = last.reading;
                machine = last.machine;
                location = last.location;
                Set<UUID> visible = new LinkedHashSet<>(last.upstream);
                gap = visible.retainAll(access.sites);
                upstream = Collections.unmodifiableSet(visible);
            }
        }

        /** A read-only counterfactual in the recorded supply units. Absent observations have no estimate. */
        public Long estimatedShortfall(long demand) {
            if (demand < 0) throw new IllegalArgumentException("Invalid demand");
            return measured == null ? null : Math.max(0, demand - measured.supply);
        }
    }

    /** One active alert per cause across reported sites. A successful recovery closes that site's episode. */
    public static final class Alert {

        public final long firstTick;
        public final long lastTick;
        public final long reports;
        public final Set<UUID> sites;

        private Alert(List<History> group) {
            long first = Long.MAX_VALUE;
            long last = 0;
            long count = 0;
            Set<UUID> affected = new LinkedHashSet<>();
            for (History entry : group) {
                first = Math.min(first, entry.since);
                last = Math.max(last, entry.latest.tick);
                count += entry.repeats;
                affected.add(entry.latest.site);
            }
            firstTick = first;
            lastTick = last;
            reports = count;
            sites = Collections.unmodifiableSet(affected);
        }
    }

    public static final class Frame {

        public final UUID order;
        public final long tick;
        public final Map<UUID, Site> sites;
        public final Delivery lastDelivery;
        public final Map<String, Alert> alerts;
        public final boolean cycle;
        public final boolean gap;

        private Frame(Access access, UUID root, long now, long maxAge, Map<UUID, History> history, Delivery delivery) {
            order = access.order;
            tick = now;
            lastDelivery = delivery;
            Map<UUID, Site> graph = new LinkedHashMap<>();
            Map<String, List<History>> active = new LinkedHashMap<>();
            Queue<UUID> pending = new ArrayDeque<>();
            pending.add(root);
            boolean unknown = false;
            while (!pending.isEmpty()) {
                UUID id = pending.remove();
                if (graph.containsKey(id)) continue;
                History entry = history.get(id);
                Site site = new Site(entry, access, now, maxAge);
                graph.put(id, site);
                unknown |= site.gap;
                pending.addAll(site.upstream);
                if (site.measured != null && !site.measured.incident.isEmpty()) {
                    active.computeIfAbsent(site.measured.incident, ignored -> new ArrayList<>())
                        .add(entry);
                }
            }
            Map<String, Alert> merged = new LinkedHashMap<>();
            active.forEach((key, group) -> merged.put(key, new Alert(group)));
            alerts = Collections.unmodifiableMap(merged);
            sites = Collections.unmodifiableMap(graph);
            gap = unknown;
            cycle = cyclic(graph);
        }

        /** A successful observation check is only one part of an ark's live order verification. */
        public boolean clear() {
            return !gap && !cycle && alerts.isEmpty();
        }
    }

    private static final class History {

        private Report latest;
        private Long lastSeen;
        private long since;
        private long repeats;

        private void record(Report next, long maxAge) {
            if (next.reading != null) {
                lastSeen = next.tick;
                if (latest == null || latest.reading == null
                    || next.tick - latest.tick > maxAge
                    || !next.reading.incident.equals(latest.reading.incident)) {
                    since = next.tick;
                    repeats = 0;
                }
                repeats++;
            }
            latest = next;
        }
    }

    private final UUID team;
    private final UUID order;
    private final UUID root;
    private final List<Report> timeline;

    public WorksiteTrace(UUID team, UUID order, UUID root, Collection<Report> evidence) {
        this.team = Objects.requireNonNull(team, "team");
        this.order = Objects.requireNonNull(order, "order");
        this.root = Objects.requireNonNull(root, "root");
        timeline = new ArrayList<>();
        Set<Long> received = new LinkedHashSet<>();
        for (Report event : evidence) {
            if (team.equals(event.team) && order.equals(event.order) && received.add(event.sequence)) {
                timeline.add(event);
            }
        }
        timeline.sort(
            Comparator.comparingLong((Report event) -> event.tick)
                .thenComparingLong(event -> event.sequence));
    }

    private boolean allowed(Access access) {
        return access != null && team.equals(access.team) && order.equals(access.order) && access.sites.contains(root);
    }

    /** The same finite observer can run a slow census or focus its faster cadence on one selected order. */
    public boolean due(Access access, UUID focusedOrder, long now, long censusPeriod, long focusPeriod) {
        if (!allowed(access)) return false;
        if (now < 0 || censusPeriod <= 0 || focusPeriod <= 0 || focusPeriod > censusPeriod) {
            throw new IllegalArgumentException("Invalid observer cadence");
        }
        return now % (order.equals(focusedOrder) ? focusPeriod : censusPeriod) == 0;
    }

    /** Null for an unauthorized query, distinct from a granted view of an unobserved worksite. */
    public Frame query(Access access, long asOf, long maxAge) {
        List<Frame> result = replay(access, asOf, asOf, maxAge);
        return result == null ? null : result.get(0);
    }

    /** Inclusive endpoints and only observed change or expiry times in between. No per-tick gap simulation. */
    public List<Frame> replay(Access access, long from, long to, long maxAge) {
        if (!allowed(access)) return null;
        if (from < 0 || to < from || maxAge < 0) throw new IllegalArgumentException("Invalid observation interval");
        Set<Long> times = new TreeSet<>();
        times.add(from);
        times.add(to);
        for (Report event : timeline) {
            if (event.tick > to) break;
            if (!access.sites.contains(event.site)) continue;
            if (event.tick >= from) times.add(event.tick);
            if (event.reading != null && maxAge < to - event.tick) {
                long expired = event.tick + maxAge + 1;
                if (expired >= from) times.add(expired);
            }
        }
        int index = 0;
        Map<UUID, History> history = new HashMap<>();
        Delivery delivery = null;
        List<Frame> frames = new ArrayList<>();
        for (long tick : times) {
            while (index < timeline.size() && timeline.get(index).tick <= tick) {
                Report next = timeline.get(index++);
                if (!access.sites.contains(next.site)) continue;
                history.computeIfAbsent(next.site, ignored -> new History())
                    .record(next, maxAge);
                if (next.reading != null && next.reading.accepted > 0) delivery = new Delivery(next);
            }
            frames.add(new Frame(access, root, tick, maxAge, history, delivery));
        }
        return Collections.unmodifiableList(frames);
    }

    /** Topological removal distinguishes cyclic orders from multiple valid paths to a shared supplier. */
    private static boolean cyclic(Map<UUID, Site> graph) {
        Map<UUID, Integer> incoming = new HashMap<>();
        for (Site site : graph.values()) {
            for (UUID id : site.upstream) incoming.merge(id, 1, Integer::sum);
        }
        Queue<UUID> free = new ArrayDeque<>();
        for (UUID id : graph.keySet()) {
            if (!incoming.containsKey(id)) free.add(id);
        }
        int removed = 0;
        while (!free.isEmpty()) {
            removed++;
            for (UUID id : graph.get(free.remove()).upstream) {
                if (incoming.merge(id, -1, Integer::sum) == 0) free.add(id);
            }
        }
        return removed != graph.size();
    }
}
