package biotech.core.power;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * One server-owned book for all hubs that can reach the same devices. The scheduler supplies disjoint branch limits
 * and verified team identities. A ticket reserves one tick of a particular batch, never its materials or outputs.
 */
public final class StationBook {

    public static final String ID = "biotech:swarm_power";
    public static final int VERSION = 1;

    public static final class Station {

        public final UUID team;
        public final long limit;

        public Station(UUID team, long limit) {
            if (limit <= 0) throw new IllegalArgumentException("Invalid device limit");
            this.team = Objects.requireNonNull(team);
            this.limit = limit;
        }
    }

    private static final class Hub {

        final UUID team;
        long tick = -1;
        long baseLeft, extraLeft, heldVp;
        int ceiling, carry;

        Hub(UUID team) {
            this.team = team;
        }

        Hub(Budget source) {
            this(source.team);
            tick = source.tick;
            baseLeft = source.baseLeft;
            extraLeft = source.extraLeft;
            heldVp = source.heldVp;
            ceiling = source.ceiling;
            carry = source.carry;
        }
    }

    public static final class Budget {

        public final UUID team;
        public final long tick, baseLeft, extraLeft, heldVp;
        public final int ceiling, carry;

        public Budget(UUID team, long tick, long baseLeft, long extraLeft, long heldVp, int ceiling, int carry) {
            this.team = Objects.requireNonNull(team);
            this.tick = tick;
            this.baseLeft = baseLeft;
            this.extraLeft = extraLeft;
            this.heldVp = heldVp;
            this.ceiling = ceiling;
            this.carry = carry;
        }
    }

    public static final class Job {

        public final UUID batch, station;
        public final Resonance.Line line;
        public final int ceiling;

        public Job(UUID batch, UUID station, Resonance.Line line, int ceiling) {
            this.batch = Objects.requireNonNull(batch);
            this.station = Objects.requireNonNull(station);
            this.line = Objects.requireNonNull(line);
            if (!Resonance.level(ceiling)) throw new IllegalArgumentException("Invalid requested speed");
            this.ceiling = ceiling;
        }
    }

    public static final class Ticket {

        public final UUID id, hub, order, batch, station;
        public final long tick, base, vp;
        public final int speed;

        public Ticket(UUID id, UUID hub, UUID order, UUID batch, UUID station, long tick, long base, long vp,
            int speed) {
            if (tick < 0 || base <= 0
                || vp < 0
                || !Resonance.level(speed)
                || Math.multiplyExact(base, speed * speed - 1L) != vp) {
                throw new IllegalArgumentException("Invalid station ticket");
            }
            this.id = Objects.requireNonNull(id);
            this.hub = Objects.requireNonNull(hub);
            this.order = Objects.requireNonNull(order);
            this.batch = Objects.requireNonNull(batch);
            this.station = Objects.requireNonNull(station);
            this.tick = tick;
            this.base = base;
            this.vp = vp;
            this.speed = speed;
        }
    }

    private final int efficiency;
    private UUID team;
    private PowerGrid grid;
    private ResonanceGuard guard;
    private final Map<UUID, Station> stations = new HashMap<>();
    private final Map<UUID, Hub> hubs = new HashMap<>();
    private final Map<UUID, UUID> claims = new HashMap<>();
    private final Map<UUID, Ticket> pending = new HashMap<>();
    private final Set<UUID> batches = new HashSet<>();
    private final Map<UUID, Ticket> paidStations = new HashMap<>();
    private final Set<UUID> meteredBranches = new HashSet<>();
    private long tick = -1;

    public StationBook(int efficiency) {
        this.efficiency = Conversion.efficiency(efficiency);
    }

    /** Registration cannot overwrite another team's station. The limit includes the converter's input power. */
    public boolean authorize(UUID station, UUID team, long limit) {
        if (station == null || team == null || limit <= 0 || (this.team != null && !this.team.equals(team)))
            return false;
        return stations.putIfAbsent(station, new Station(team, limit)) == null;
    }

    public boolean revoke(UUID station, UUID team) {
        Station device = stations.get(station);
        if (device == null || !device.team.equals(team)) return false;
        cancel(pending.get(station));
        stations.remove(station);
        return true;
    }

    /**
     * Open each hub once per tick. Uncommitted holds expire on the next tick. Base power is already included in
     * the measured base load. A missing, stale or disabled optional converter cannot increase this budget.
     */
    public boolean open(UUID hub, UUID team, long now, long baseLimit, ResonanceGuard.Window window) {
        if (hub == null || team == null || now < 0 || now < tick || baseLimit < 0) return false;
        if (this.team != null && !this.team.equals(team)) return false;
        if (guard != null && window != null && !guard.issued(window)) return false;
        Hub owner = hubs.get(hub);
        if (owner != null && (!owner.team.equals(team) || owner.tick == now)) return false;
        if (now > tick) {
            tick = now;
            claims.clear();
            pending.clear();
            batches.clear();
            paidStations.clear();
            meteredBranches.clear();
        }
        boolean fresh = window != null && window.tick == now && window.fresh;
        if (fresh && !meteredBranches.add(window.branch)) return false;
        if (owner == null) {
            owner = new Hub(team);
            hubs.put(hub, owner);
        }
        owner.tick = now;
        owner.baseLeft = fresh && window.deficit ? 0 : baseLimit;
        owner.extraLeft = fresh ? window.budget : 0;
        owner.ceiling = fresh ? window.ceiling : 1;
        owner.heldVp = 0;
        return true;
    }

    /** Reserve in the caller's priority order, dropping individual devices to an affordable power level. */
    public List<Ticket> allocate(UUID hub, UUID order, List<Job> jobs) {
        List<Ticket> result = new ArrayList<>();
        for (Job job : jobs) {
            for (int speed = job.ceiling; speed > 0; speed /= 2) {
                Ticket ticket = reserve(hub, order, job.batch, job.station, job.line, speed);
                if (ticket != null) {
                    result.add(ticket);
                    break;
                }
            }
        }
        return Collections.unmodifiableList(result);
    }

    /** Exactly the requested speed, or no reservation. The same batch cannot be advanced by a second device. */
    public Ticket reserve(UUID hub, UUID order, UUID batch, UUID station, Resonance.Line line, int speed) {
        Hub owner = hubs.get(hub);
        Station device = stations.get(station);
        if (owner == null || owner.tick != tick
            || device == null
            || !owner.team.equals(device.team)
            || order == null
            || batch == null
            || line == null
            || !line.allows(speed)
            || speed > owner.ceiling
            || line.power > device.limit
            || line.power > owner.baseLeft
            || paidStations.containsKey(station)
            || pending.containsKey(station)
            || batches.contains(batch)
            || !claims.getOrDefault(station, hub)
                .equals(hub))
            return null;

        long available = Conversion.output(owner.extraLeft, efficiency, owner.carry) - owner.heldVp;
        long stationLimit = Conversion.output(device.limit - line.power, efficiency, 0);
        long vp = line.cost(speed, Math.min(available, stationLimit));
        if (vp < 0) return null;
        Ticket ticket = new Ticket(UUID.randomUUID(), hub, order, batch, station, tick, line.power, vp, speed);
        owner.baseLeft -= line.power;
        owner.heldVp += vp;
        claims.put(station, hub);
        pending.put(station, ticket);
        batches.add(batch);
        return ticket;
    }

    public Ticket pending(UUID station) {
        return pending.get(station);
    }

    public boolean cancel(Ticket ticket) {
        if (!live(ticket)) return false;
        Hub owner = hubs.get(ticket.hub);
        owner.baseLeft = Math.addExact(owner.baseLeft, ticket.base);
        owner.heldVp -= ticket.vp;
        pending.remove(ticket.station);
        batches.remove(ticket.batch);
        return true;
    }

    private boolean live(Ticket ticket) {
        if (ticket == null || ticket.tick != tick) return false;
        return pending.get(ticket.station) == ticket;
    }

    /**
     * Quote immediately before committing on the server thread. Fractional VP belongs to the hub, so the exact
     * integer draw may depend on the previous station's commit. An expired or already used ticket quotes zero.
     */
    public long price(Ticket ticket) {
        if (!live(ticket)) return 0;
        return ticket.base + Conversion.input(ticket.vp, efficiency, hubs.get(ticket.hub).carry);
    }

    /** External receipts are only valid for a standalone scheduler. A bound book must debit its own network. */
    public boolean commit(Ticket ticket, long paid) {
        if (grid != null || paid <= 0 || paid != price(ticket)) return false;
        return finish(ticket, paid);
    }

    /**
     * Pay once on the server thread, in the same archive as the ticket. An ordinary load never taps emergency
     * reserves. Shortfalls leave the reservation available for cancellation or a different connected route.
     */
    public boolean pay(Ticket ticket, long now, UUID bank, PowerGrid.Route route) {
        if (grid == null || now != tick || !live(ticket)) return false;
        long due = price(ticket);
        if (!grid.supplyExact(now, bank, route, PowerGrid.Flow.SUPPLY, due)) return false;
        return finish(ticket, due);
    }

    private boolean finish(Ticket ticket, long paid) {
        Hub owner = hubs.get(ticket.hub);
        long extra = paid - ticket.base;
        owner.carry = Conversion.remainder(extra, efficiency, owner.carry);
        owner.extraLeft -= extra;
        owner.heldVp -= ticket.vp;
        pending.remove(ticket.station);
        paidStations.put(ticket.station, ticket);
        return true;
    }

    public long availableBase(UUID hub) {
        Hub owner = hubs.get(hub);
        return owner == null || owner.tick != tick ? 0 : owner.baseLeft;
    }

    public long availableExtra(UUID hub) {
        Hub owner = hubs.get(hub);
        if (owner == null || owner.tick != tick) return 0;
        return owner.extraLeft - Conversion.input(owner.heldVp, efficiency, owner.carry);
    }

    public Ticket paid(UUID station) {
        return paidStations.get(station);
    }

    public static final class Snapshot {

        public final int version, efficiency;
        public final long tick;
        public final Map<UUID, Station> stations;
        public final Map<UUID, Budget> hubs;
        public final Map<UUID, UUID> claims;
        public final Map<UUID, Ticket> pending, paid;
        public final Set<UUID> branches;

        public Snapshot(int version, int efficiency, long tick, Map<UUID, Station> stations, Map<UUID, Budget> hubs,
            Map<UUID, UUID> claims, Map<UUID, Ticket> pending, Map<UUID, Ticket> paid, Set<UUID> branches) {
            this.version = version;
            this.efficiency = efficiency;
            this.tick = tick;
            this.stations = Collections.unmodifiableMap(new HashMap<>(stations));
            this.hubs = Collections.unmodifiableMap(new HashMap<>(hubs));
            this.claims = Collections.unmodifiableMap(new HashMap<>(claims));
            this.pending = Collections.unmodifiableMap(new HashMap<>(pending));
            this.paid = Collections.unmodifiableMap(new HashMap<>(paid));
            this.branches = Collections.unmodifiableSet(new HashSet<>(branches));
        }
    }

    public Snapshot snapshot() {
        Map<UUID, Budget> balances = new HashMap<>();
        hubs.forEach(
            (id, h) -> balances
                .put(id, new Budget(h.team, h.tick, h.baseLeft, h.extraLeft, h.heldVp, h.ceiling, h.carry)));
        return new Snapshot(
            VERSION,
            efficiency,
            tick,
            stations,
            balances,
            claims,
            pending,
            paidStations,
            meteredBranches);
    }

    /** A loaded team archive keeps its original grid, scheduler and protection meter as one accounting unit. */
    public void verifyArchive(UUID owner, PowerGrid power, ResonanceGuard protection) {
        Objects.requireNonNull(owner);
        Objects.requireNonNull(protection);
        if (team != null && (!team.equals(owner) || grid != power || guard != protection)) {
            throw new IllegalArgumentException("Unmatched station ledger");
        }
        power.verifyOwner(owner, this);
        for (Station station : stations.values()) {
            if (!owner.equals(station.team)) throw new IllegalArgumentException("Foreign station");
        }
        for (Hub hub : hubs.values()) {
            if (!owner.equals(hub.team)) throw new IllegalArgumentException("Foreign hub");
        }
    }

    public static StationBook restore(Snapshot state, UUID team, PowerGrid grid, ResonanceGuard guard) {
        StationBook book = restore(state);
        book.verifyArchive(team, grid, guard);
        grid.bind(team, book);
        book.team = team;
        book.grid = grid;
        book.guard = guard;
        return book;
    }

    public static StationBook restore(Snapshot state) {
        if (state.version != VERSION || state.tick < -1) throw new IllegalArgumentException("Invalid station book");
        StationBook book = new StationBook(state.efficiency);
        book.tick = state.tick;
        state.stations
            .forEach((id, station) -> book.stations.put(Objects.requireNonNull(id), Objects.requireNonNull(station)));
        state.hubs.forEach((id, b) -> {
            if (b.tick < 0 || b.tick > state.tick
                || b.baseLeft < 0
                || b.extraLeft < 0
                || b.heldVp < 0
                || b.carry < 0
                || b.carry >= state.efficiency
                || !Resonance.level(b.ceiling)
                || b.heldVp > Conversion.output(b.extraLeft, state.efficiency, b.carry)) {
                throw new IllegalArgumentException("Invalid hub budget");
            }
            book.hubs.put(Objects.requireNonNull(id), new Hub(b));
        });
        state.claims.forEach((station, hub) -> {
            if (!book.hubs.containsKey(hub) || book.hubs.get(hub).tick != state.tick) {
                throw new IllegalArgumentException("Invalid station claim");
            }
            book.claims.put(Objects.requireNonNull(station), hub);
        });
        book.meteredBranches.addAll(state.branches);
        Map<UUID, Long> holds = new HashMap<>();
        Map<UUID, Long> base = new HashMap<>();
        book.hubs.forEach((id, hub) -> base.put(id, hub.baseLeft));
        Set<UUID> ids = new HashSet<>();
        state.paid.forEach((id, ticket) -> {
            book.checkTicket(id, ticket, ids, base);
            book.paidStations.put(id, ticket);
        });
        state.pending.forEach((id, ticket) -> {
            book.checkTicket(id, ticket, ids, base);
            Station station = book.stations.get(id);
            if (book.paidStations.containsKey(id) || station == null
                || !station.team.equals(book.hubs.get(ticket.hub).team)
                || ticket.base > station.limit
                || ticket.vp > Conversion.output(station.limit - ticket.base, state.efficiency, 0)) {
                throw new IllegalArgumentException("Unauthorized or duplicate pending ticket");
            }
            holds.merge(ticket.hub, ticket.vp, Math::addExact);
            // A reference retained by the old controller cannot pay or cancel a recovered reservation.
            book.pending.put(
                id,
                new Ticket(
                    ticket.id,
                    ticket.hub,
                    ticket.order,
                    ticket.batch,
                    ticket.station,
                    ticket.tick,
                    ticket.base,
                    ticket.vp,
                    ticket.speed));
        });
        book.hubs.forEach((id, hub) -> {
            if (hub.tick == book.tick && hub.heldVp != holds.getOrDefault(id, 0L)) {
                throw new IllegalArgumentException("Inconsistent converter reservations");
            }
        });
        return book;
    }

    private void checkTicket(UUID station, Ticket ticket, Set<UUID> ids, Map<UUID, Long> base) {
        if (ticket.tick != tick || !ticket.station.equals(station)
            || !ticket.hub.equals(claims.get(station))
            || !batches.add(ticket.batch)
            || !ids.add(ticket.id)
            || ticket.speed > hubs.get(ticket.hub).ceiling
            || ticket.base > Long.MAX_VALUE - base.get(ticket.hub)) {
            throw new IllegalArgumentException("Inconsistent station ticket");
        }
        base.merge(ticket.hub, ticket.base, Math::addExact);
    }
}
