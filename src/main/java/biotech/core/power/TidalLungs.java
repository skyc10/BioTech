package biotech.core.power;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import biotech.core.power.PowerGrid.Flow;
import biotech.core.power.PowerGrid.Route;
import biotech.core.power.PowerGrid.Transfer;

/**
 * One team's verified physical wiring. Topology owns controller authority and limits. PowerGrid alone owns energy,
 * transfer IDs and receipts. The adapter verifies loaded wired paths, local switch access and team membership.
 */
public final class TidalLungs {

    public static final int VERSION = 1;
    public static final String POD = "biotech:alveolus";
    public static final String PILOT = "biotech:lung_pilot";
    public static final String TOWER = "biotech:tidal_lung";
    public static final String BACKUP = "biotech:black_start_cell";

    /** Cell capacity is a content parameter. Raising a pod never raises bus current or port voltage. */
    public static final class Rack {

        public final String kind;
        public final int sections, cells;
        public final long perCell, capacity;

        public Rack(String kind, int sections, long perCell) {
            if (perCell <= 0) throw new IllegalArgumentException("Invalid cell capacity");
            this.kind = kind;
            this.sections = sections;
            this.perCell = perCell;
            if (POD.equals(kind) && sections >= 1 && sections <= 8) cells = sections * 9;
            else if (PILOT.equals(kind) && sections == 1) cells = 200;
            else if (TOWER.equals(kind) && sections == 4) cells = 5832;
            else if (BACKUP.equals(kind) && sections == 1) cells = 1;
            else throw new IllegalArgumentException("Unknown rack or invalid section count");
            capacity = Math.multiplyExact(perCell, cells);
        }

        public static Rack pod(int sections, long perCell) {
            return new Rack(POD, sections, perCell);
        }

        public static Rack pilot(long perCell) {
            return new Rack(PILOT, 1, perCell);
        }

        public static Rack tower(long perCell) {
            return new Rack(TOWER, 4, perCell);
        }

        public static Rack backup(long perCell) {
            return new Rack(BACKUP, 1, perCell);
        }
    }

    /** Ports have no inventory. The emergency flag is set by a verified physical circuit, never by a load request. */
    public static final class Port {

        public final UUID relay;
        public final long voltage, rate;
        public final boolean emergency;

        public Port(UUID relay, long voltage, long rate, boolean emergency) {
            this.relay = Objects.requireNonNull(relay);
            if (voltage <= 0 || rate <= 0) throw new IllegalArgumentException("Invalid port rating");
            this.voltage = voltage;
            this.rate = rate;
            this.emergency = emergency;
        }
    }

    /** A retired or reloaded controller cannot reuse a previously authorized route, even with the same relay ID. */
    public static final class Lease {

        public final UUID controller;
        public final long generation;

        private Lease(UUID controller, long generation) {
            this.controller = controller;
            this.generation = generation;
        }
    }

    public final UUID team;
    private final PowerGrid grid;
    private final Map<UUID, Rack> racks = new LinkedHashMap<>();
    private final Map<UUID, Long> relays = new LinkedHashMap<>();
    private final Map<UUID, Port> ports = new LinkedHashMap<>();
    private final Set<UUID> linked = new HashSet<>();
    private UUID controller, previousBank;
    private Lease active;
    private long generation;
    private boolean paused, saving;

    public TidalLungs(UUID team, PowerGrid grid) {
        this(team, grid, Collections.emptyMap());
    }

    /** Attach an existing ledger only with a matching hardware inventory. No balance is copied into a rack. */
    public TidalLungs(UUID team, PowerGrid grid, Map<UUID, Rack> inventory) {
        this(team, grid, inventory, false);
    }

    private TidalLungs(UUID team, PowerGrid grid, Map<UUID, Rack> inventory, boolean restoring) {
        this.team = Objects.requireNonNull(team);
        this.grid = Objects.requireNonNull(grid);
        PowerGrid.Snapshot saved = grid.snapshot();
        if (!inventory.keySet()
            .equals(saved.banks.keySet())) throw new IllegalArgumentException("Unmatched banks");
        inventory.forEach((id, rack) -> {
            PowerGrid.Balance balance = saved.banks.get(id);
            if (rack.capacity != balance.capacity || BACKUP.equals(rack.kind) != balance.backup) {
                throw new IllegalArgumentException("Bank identity or capacity mismatch");
            }
            racks.put(id, rack);
        });
        grid.attachWiring(team, restoring);
    }

    /** A matching UUID alone cannot authorize saving topology from another copy of a ledger. */
    public boolean manages(PowerGrid candidate) {
        return grid == candidate;
    }

    /** Newly verified racks are empty. A relocated rack uses the grid's single-use seal instead of reinstallation. */
    public boolean install(UUID bank, Rack rack, long reserve, long intake, long discharge) {
        if (paused || occupied(bank)
            || !grid.addBank(bank, rack.capacity, 0, reserve, intake, discharge, BACKUP.equals(rack.kind)))
            return false;
        racks.put(bank, rack);
        return true;
    }

    public void online(UUID bank, boolean loaded) {
        if (!racks.containsKey(bank)) throw new IllegalArgumentException("Unknown bank");
        grid.online(bank, loaded);
    }

    public boolean expand(UUID bank, Rack rack) {
        Rack previous = racks.get(bank);
        if (paused || previous == null
            || !previous.kind.equals(rack.kind)
            || rack.sections < previous.sections
            || rack.capacity <= previous.capacity
            || !grid.resizeBank(bank, rack.capacity)) return false;
        racks.put(bank, rack);
        return true;
    }

    private boolean occupied(UUID id) {
        return id == null || racks.containsKey(id) || relays.containsKey(id) || ports.containsKey(id);
    }

    public boolean relay(UUID id, long busLimit) {
        if (paused || occupied(id) || busLimit <= 0) return false;
        relays.put(id, busLimit);
        return true;
    }

    public boolean port(UUID id, UUID relay, long voltage, long rate, boolean emergency) {
        if (paused || occupied(id) || !relays.containsKey(relay)) return false;
        ports.put(id, new Port(relay, voltage, rate, emergency));
        return true;
    }

    /** A disconnected branch may upgrade conductors without resizing storage or rerouting emergency loads. */
    public boolean upgrade(UUID id, long voltage, long rate) {
        Port port = ports.get(id);
        if (paused || linked.contains(id)
            || port == null
            || voltage < port.voltage
            || rate < port.rate
            || (voltage == port.voltage && rate == port.rate)) return false;
        ports.put(id, new Port(port.relay, voltage, rate, port.emergency));
        return true;
    }

    public boolean upgradeRelay(UUID id, long rate) {
        Long previous = relays.get(id);
        if (paused || linked.contains(id) || previous == null || rate <= previous) return false;
        relays.put(id, rate);
        return true;
    }

    /** The relay's branch connection is separate from the controller's scheduling function. */
    public void link(UUID id, boolean wired) {
        if (!ports.containsKey(id) && !relays.containsKey(id)) throw new IllegalArgumentException("Unknown link");
        if (wired) linked.add(id);
        else linked.remove(id);
    }

    public Lease elect(UUID relay) {
        if (active != null || !relays.containsKey(relay)
            || !linked.contains(relay)
            || (controller != null && !controller.equals(relay))) return null;
        generation = Math.incrementExact(generation);
        controller = relay;
        active = new Lease(relay, generation);
        return active;
    }

    public boolean pause(Lease lease) {
        if (lease == null || lease != active || paused) return false;
        paused = true;
        return true;
    }

    public boolean resume(Lease lease) {
        if (lease == null || lease != active || !paused || saving) return false;
        paused = false;
        return true;
    }

    /**
     * While stopped, reconcile receipts and wait for every ordinary bank to be available for saving or sealed.
     * The server must confirm a durable write of all bank records before the old relay can relinquish authority.
     */
    public boolean retire(Lease lease, Predicate<PowerGrid.Snapshot> writeAll) {
        if (lease == null || lease != active || !paused || saving) return false;
        PowerGrid.Snapshot state = grid.snapshot();
        if (!state.pending.isEmpty()) return false;
        for (PowerGrid.Balance bank : state.banks.values()) {
            if (!bank.backup && !bank.online && bank.seal == null) return false;
        }
        saving = true;
        try {
            if (!writeAll.test(state) || grid.lastSequence() != state.lastSequence) return false;
            // The local switch, connection and packing seal can change without an energy transaction.
            PowerGrid.Snapshot current = grid.snapshot();
            for (Map.Entry<UUID, PowerGrid.Balance> entry : state.banks.entrySet()) {
                PowerGrid.Balance before = entry.getValue(), after = current.banks.get(entry.getKey());
                if (before.online != after.online || before.armed != after.armed
                    || !Objects.equals(before.seal, after.seal)) return false;
            }
        } finally {
            saving = false;
        }
        active = null;
        controller = null;
        paused = false;
        return true;
    }

    /** Also usable by SunflowerArray and NightShift. The relay budget is checked at each actual wire operation. */
    public Route route(Lease lease, UUID portId, long voltage, long amps, long receiver) {
        Port port = ports.get(portId);
        if (port == null) throw new IllegalArgumentException("Unknown port");
        Route path = Route.checked(portId, true, voltage, amps, port.voltage, port.rate, receiver);
        return grid.authorizeRoute(path, (tick, bank, flow) -> {
            if (ports.get(portId) != port || !racks.containsKey(bank)
                || !linked.contains(portId)
                || !linked.contains(port.relay)) return 0;
            if ((flow == Flow.ESSENTIAL || flow == Flow.BLACK_START) && !port.emergency) return 0;
            // Black start remains local. PowerGrid independently checks the manual switch and separate cell.
            if (flow == Flow.BLACK_START && lease != null) return 0;
            if (flow != Flow.BLACK_START && (lease == null || lease != active || paused)) return 0;
            long left = relays.get(port.relay);
            for (Map.Entry<UUID, Port> other : ports.entrySet()) {
                if (!other.getKey()
                    .equals(portId) && port.relay.equals(other.getValue().relay)) {
                    left -= grid.wireUsed(other.getKey(), tick);
                    if (left <= 0) return 0;
                }
            }
            // PowerGrid subtracts this port's own previous wire usage exactly once.
            return left;
        });
    }

    public Transfer prepare(Lease lease, long sequence, long tick, UUID bank, UUID port, Flow flow, long voltage,
        long amps, long receiver, long requested) {
        if (!ports.containsKey(port)) return null;
        return grid.prepare(sequence, tick, bank, route(lease, port, voltage, amps, receiver), flow, requested);
    }

    /** An online pilot or full tower enables automatic rotation. One offer uses one bank and one receipt. */
    public Transfer rotate(Lease lease, long sequence, long tick, UUID port, long voltage, long amps, long receiver,
        long requested) {
        boolean enabled = false;
        for (Map.Entry<UUID, Rack> entry : racks.entrySet()) {
            String kind = entry.getValue().kind;
            if ((PILOT.equals(kind) || TOWER.equals(kind)) && grid.connected(entry.getKey())) enabled = true;
        }
        if (!enabled) return null;
        List<UUID> ids = new ArrayList<>(racks.keySet());
        int from = ids.indexOf(previousBank) + 1;
        for (int i = 0; i < ids.size(); i++) {
            UUID id = ids.get((from + i) % ids.size());
            if (grid.available(id) == 0) continue;
            Transfer transfer = prepare(
                lease,
                sequence,
                tick,
                id,
                port,
                Flow.SUPPLY,
                voltage,
                amps,
                receiver,
                requested);
            if (transfer == null) continue;
            previousBank = id;
            return transfer;
        }
        return null;
    }

    public static final class Dial {

        public final long stored, capacity, available, offline;
        /** Complementary fill and headroom. Both are unknown (-1) if no main storage is online. */
        public final int leftPermille, rightPermille;

        private Dial(PowerGrid grid) {
            stored = grid.onlineEnergy();
            capacity = grid.onlineCapacity();
            available = grid.availableEnergy();
            offline = grid.offlineEnergy();
            leftPermille = capacity == 0 ? -1
                : BigInteger.valueOf(stored)
                    .multiply(BigInteger.valueOf(1000))
                    .divide(BigInteger.valueOf(capacity))
                    .intValueExact();
            rightPermille = capacity == 0 ? -1 : 1000 - leftPermille;
        }
    }

    public Dial dial() {
        return new Dial(grid);
    }

    /** Wiring metadata only. Persist beside the matching grid snapshot and re-observe all loaded links on restart. */
    public static final class Snapshot {

        public final int version;
        public final UUID team, network, controller, previousBank;
        public final long generation, sequence;
        public final boolean paused;
        public final Map<UUID, Rack> racks;
        public final Map<UUID, Long> relays;
        public final Map<UUID, Port> ports;

        public Snapshot(int version, UUID team, UUID network, UUID controller, UUID previousBank, long generation,
            long sequence, boolean paused, Map<UUID, Rack> racks, Map<UUID, Long> relays, Map<UUID, Port> ports) {
            this.version = version;
            this.team = team;
            this.network = network;
            this.controller = controller;
            this.previousBank = previousBank;
            this.generation = generation;
            this.sequence = sequence;
            this.paused = paused;
            this.racks = Collections.unmodifiableMap(new LinkedHashMap<>(racks));
            this.relays = Collections.unmodifiableMap(new LinkedHashMap<>(relays));
            this.ports = Collections.unmodifiableMap(new LinkedHashMap<>(ports));
        }
    }

    public Snapshot snapshot() {
        return new Snapshot(
            VERSION,
            team,
            grid.network,
            controller,
            previousBank,
            generation,
            grid.lastSequence(),
            paused,
            racks,
            relays,
            ports);
    }

    public static TidalLungs restore(UUID team, PowerGrid grid, Snapshot state) {
        verifyWiring(state, grid.snapshot());
        if (state.version != VERSION || !team.equals(state.team)
            || state.generation < 0
            || (state.paused && state.controller == null)
            || (state.controller != null && (!state.relays.containsKey(state.controller) || state.generation == 0))) {
            throw new IllegalArgumentException("Invalid controller or grid identity");
        }
        Set<UUID> ids = new HashSet<>(state.racks.keySet());
        state.relays.forEach(
            (id, limit) -> {
                if (id == null || !ids.add(id) || limit <= 0) throw new IllegalArgumentException("Invalid relay");
            });
        state.ports.forEach((id, port) -> {
            if (id == null || !ids.add(id) || !state.relays.containsKey(port.relay)) {
                throw new IllegalArgumentException("Invalid port");
            }
        });
        TidalLungs result = new TidalLungs(team, grid, state.racks, true);
        result.controller = state.controller;
        result.generation = state.generation;
        result.paused = state.paused;
        result.previousBank = state.previousBank;
        result.relays.putAll(state.relays);
        result.ports.putAll(state.ports);
        for (UUID bank : state.racks.keySet()) grid.online(bank, false);
        return result;
    }

    /** A deployment must retain every metered route and the physical capabilities behind each open receipt. */
    public static void verifyWiring(Snapshot wiring, PowerGrid.Snapshot power) {
        if (!power.wired || !wiring.network.equals(power.network)
            || (power.team != null && !power.team.equals(wiring.team))
            || wiring.sequence != power.lastSequence
            || !wiring.racks.keySet()
                .equals(power.banks.keySet())) {
            throw new IllegalArgumentException("Mismatched storage and wiring");
        }
        if (wiring.previousBank != null
            && (!power.banks.containsKey(wiring.previousBank) || power.banks.get(wiring.previousBank).backup)) {
            throw new IllegalArgumentException("Invalid rotation cursor");
        }
        Map<UUID, Long> totals = new HashMap<>();
        power.ports.forEach((id, meter) -> {
            Port port = wiring.ports.get(id);
            if (port == null || meter.wire > port.rate
                || totals.merge(port.relay, meter.wire, Math::addExact) > wiring.relays.getOrDefault(port.relay, 0L)) {
                throw new IllegalArgumentException("Missing or overloaded relay for " + id);
            }
        });
        for (Transfer transfer : power.pending.values()) {
            Port port = wiring.ports.get(transfer.port);
            boolean emergency = transfer.flow == Flow.ESSENTIAL || transfer.flow == Flow.BLACK_START;
            if (port == null || transfer.offered > port.rate
                || (emergency && !port.emergency)
                || transfer.offered > wiring.relays.getOrDefault(port.relay, 0L)) {
                throw new IllegalArgumentException("Invalid route for transfer " + transfer.sequence);
            }
        }
    }
}
