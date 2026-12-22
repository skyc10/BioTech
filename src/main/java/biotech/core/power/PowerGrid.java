package biotech.core.power;

import java.math.BigInteger;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * One authoritative network. Each physical bank owns its balance and its two conversion residues. All power limits
 * are per logical tick. The adapter verifies loaded paths and permissions and persists both sides of each transfer.
 */
public final class PowerGrid {

    public static final String ID = "biotech:tidal_lungs";
    public static final int VERSION = 1;

    public enum Flow {

        CHARGE("biotech:charge"),
        SUPPLY("biotech:supply"),
        ESSENTIAL("biotech:reserve_line"),
        BLACK_START("biotech:black_start");

        public final String id;

        Flow(String id) {
            this.id = id;
        }

        public static Flow fromId(String id) {
            for (Flow candidate : values()) {
                if (candidate.id.equals(id)) return candidate;
            }
            throw new IllegalArgumentException("Unknown energy flow " + id);
        }
    }

    /** Source power is measured before conversion. The bus and receiving end see the actual wire quantity. */
    public static final class Route {

        public final UUID port;
        public final long source, bus, receiver;
        private final PowerGrid owner;
        private final WireLimit limit;

        private Route(UUID port, long source, long bus, long receiver) {
            this(port, source, bus, receiver, null, null);
        }

        private Route(UUID port, long source, long bus, long receiver, PowerGrid owner, WireLimit limit) {
            this.port = Objects.requireNonNull(port);
            if (source < 0 || bus < 0 || receiver < 0) throw new IllegalArgumentException("Invalid route");
            this.source = source;
            this.bus = bus;
            this.receiver = receiver;
            this.owner = owner;
            this.limit = limit;
        }

        /** For a loaded, authorized branch with voltage already checked by the server. No storage on the port. */
        public static Route wired(UUID port, long source, long bus, long receiver) {
            return new Route(port, source, bus, receiver);
        }

        public static Route checked(UUID port, boolean connected, long voltage, long amps, long rating, long bus,
            long receiver) {
            if (!connected || voltage <= 0 || voltage > rating || amps <= 0) return wired(port, 0, 0, 0);
            return wired(port, Math.multiplyExact(voltage, amps), bus, receiver);
        }
    }

    /** Live deployment checks are repeated on use, including cached routes held by a collector or a night shift. */
    interface WireLimit {

        long allowed(long tick, UUID bank, Flow flow);
    }

    private boolean managed, attached;
    private UUID team;
    private StationBook stations;

    public boolean requiresWiring() {
        return managed;
    }

    void attachWiring(UUID owner, boolean restoring) {
        if (attached || managed != restoring || stations != null) {
            throw new IllegalStateException("Network requires its own dispatcher");
        }
        verifyOwner(owner, null);
        team = owner;
        managed = true;
        attached = true;
    }

    void verifyOwner(UUID owner, StationBook book) {
        if ((team != null && !team.equals(owner)) || (stations != null && stations != book)) {
            throw new IllegalArgumentException("Foreign grid or station book");
        }
    }

    void bind(UUID owner, StationBook book) {
        if (managed && !attached) throw new IllegalStateException("Missing wiring");
        verifyOwner(owner, book);
        team = owner;
        stations = book;
    }

    Route authorizeRoute(Route path, WireLimit limit) {
        return new Route(path.port, path.source, path.bus, path.receiver, this, Objects.requireNonNull(limit));
    }

    long wireUsed(UUID port, long at) {
        Meter meter = ports.get(port);
        return tick == at && meter != null ? meter.wire : 0;
    }

    boolean connected(UUID id) {
        return bank(id).online;
    }

    /**
     * Durable ID = network plus sequence. offered is intake from a supplier or delivery to a consumer.
     * debit is already in escrow. A negative received value means the actual wire quantity is still unknown.
     */
    public static final class Transfer {

        public final UUID network, bank, port;
        public final long sequence, tick, debit, offered, received;
        public final Flow flow;

        public Transfer(UUID network, UUID bank, UUID port, long sequence, long tick, Flow flow, long debit,
            long offered, long received) {
            if (sequence <= 0 || tick < 0
                || debit < 0
                || offered < 0
                || received < -1
                || received > offered
                || (flow == Flow.CHARGE ? debit != 0 || offered == 0 : debit == 0)) {
                throw new IllegalArgumentException("Invalid power transfer");
            }
            this.network = Objects.requireNonNull(network);
            this.bank = Objects.requireNonNull(bank);
            this.port = Objects.requireNonNull(port);
            this.sequence = sequence;
            this.tick = tick;
            this.flow = Objects.requireNonNull(flow);
            this.debit = debit;
            this.offered = offered;
            this.received = received;
        }
    }

    private static final class Bank {

        long capacity, stored, reserve, intake, discharge, charged, spent, pendingId;
        int inCarry, outCarry;
        boolean backup, online, armed;
        UUID seal;

        Bank(long capacity, long stored, long reserve, long intake, long discharge, boolean backup) {
            if (capacity < 1 || stored < 0
                || stored > capacity
                || reserve < 0
                || reserve > capacity
                || intake < 0
                || discharge < 0
                || (backup && reserve != 0)) {
                throw new IllegalArgumentException("Invalid bank limits");
            }
            this.capacity = capacity;
            this.stored = stored;
            this.reserve = reserve;
            this.intake = intake;
            this.discharge = discharge;
            this.backup = backup;
            online = true;
        }

        Bank(Balance original) {
            this(
                original.capacity,
                original.stored,
                original.reserve,
                original.intake,
                original.discharge,
                original.backup);
            if (original.inCarry < 0 || original.inCarry >= 1000
                || original.outCarry < 0
                || original.outCarry >= 1000
                || original.charged < 0
                || original.charged > intake
                || original.spent < 0
                || original.spent > discharge
                || original.pendingId < 0
                || (original.armed && (!backup || !original.online))
                || (original.online && original.seal != null)) {
                throw new IllegalArgumentException("Inconsistent power balance");
            }
            inCarry = original.inCarry;
            outCarry = original.outCarry;
            charged = original.charged;
            spent = original.spent;
            pendingId = original.pendingId;
            online = original.online;
            armed = original.armed;
            seal = original.seal;
        }
    }

    /** Immutable bank record, independent of any particular save encoding. */
    public static final class Balance {

        public final long capacity, stored, reserve, intake, discharge, charged, spent, pendingId;
        public final int inCarry, outCarry;
        public final boolean backup, online, armed;
        public final UUID seal;

        public Balance(long capacity, long stored, long reserve, long intake, long discharge, long charged, long spent,
            int inCarry, int outCarry, boolean backup, boolean online, boolean armed, UUID seal, long pendingId) {
            this.capacity = capacity;
            this.stored = stored;
            this.reserve = reserve;
            this.intake = intake;
            this.discharge = discharge;
            this.charged = charged;
            this.spent = spent;
            this.inCarry = inCarry;
            this.outCarry = outCarry;
            this.backup = backup;
            this.online = online;
            this.armed = armed;
            this.seal = seal;
            this.pendingId = pendingId;
        }
    }

    public static final class Meter {

        public final boolean charging;
        public final long source, wire;

        public Meter(boolean charging, long source, long wire) {
            if (source < 0 || wire < 0 || wire > source || (charging && source != wire)) {
                throw new IllegalArgumentException("Invalid meter");
            }
            this.charging = charging;
            this.source = source;
            this.wire = wire;
        }
    }

    public final UUID network;
    private final int efficiencyIn, efficiencyOut;
    private final Map<UUID, Bank> banks = new HashMap<>();
    private final Map<UUID, Meter> ports = new HashMap<>();
    private final Map<Long, Transfer> pending = new HashMap<>();
    private long tick = -1;
    private long lastSequence;

    public PowerGrid(UUID network, int efficiencyIn, int efficiencyOut) {
        this.network = Objects.requireNonNull(network);
        this.efficiencyIn = Conversion.efficiency(efficiencyIn);
        this.efficiencyOut = Conversion.efficiency(efficiencyOut);
    }

    public boolean add(UUID id, long capacity, long stored, long reserve, long intake, long discharge, boolean backup) {
        if (managed) return false;
        return addBank(id, capacity, stored, reserve, intake, discharge, backup);
    }

    boolean addBank(UUID id, long capacity, long stored, long reserve, long intake, long discharge, boolean backup) {
        return banks
            .putIfAbsent(Objects.requireNonNull(id), new Bank(capacity, stored, reserve, intake, discharge, backup))
            == null;
    }

    public void online(UUID id, boolean connected) {
        if (managed && !attached) throw new IllegalStateException("Missing wiring");
        Bank bank = bank(id);
        if (connected && bank.seal != null) throw new IllegalStateException("Bank is packed");
        bank.online = connected;
        if (!connected) bank.armed = false;
    }

    /** The physical switch is independent of the main grid and any digital logistics network. */
    public void arm(UUID id, boolean enabled) {
        if (managed && !attached) throw new IllegalStateException("Missing wiring");
        Bank bank = bank(id);
        if (!bank.online || !bank.backup) throw new IllegalStateException("No local black-start cell");
        bank.armed = enabled;
    }

    /** Isolate one bank before building. The port limits do not change with capacity. */
    public boolean resize(UUID id, long capacity) {
        return !managed && resizeBank(id, capacity);
    }

    boolean resizeBank(UUID id, long capacity) {
        Bank bank = bank(id);
        if (bank.online || bank.seal != null
            || pending(id) != null
            || capacity < 1
            || capacity < bank.stored
            || capacity < bank.reserve) return false;
        bank.capacity = capacity;
        return true;
    }

    /** The portable item contains a token, never a second copy of the balance. */
    public UUID seal(UUID id) {
        if (managed && !attached) return null;
        Bank bank = bank(id);
        if (bank.online || bank.seal != null || pending(id) != null) return null;
        bank.seal = UUID.randomUUID();
        return bank.seal;
    }

    public boolean unseal(UUID id, UUID token) {
        if (managed && !attached) return false;
        Bank bank = bank(id);
        if (token == null || !token.equals(bank.seal)) return false;
        bank.seal = null;
        return true;
    }

    public long stored(UUID id) {
        return bank(id).stored;
    }

    /** Stock available to ordinary work before transfer losses and per-tick limits. */
    public long available(UUID id) {
        Bank bank = bank(id);
        if ((managed && !attached) || !bank.online || bank.backup || bank.pendingId != 0) return 0;
        return Math.max(0, bank.stored - bank.reserve);
    }

    public long onlineEnergy() {
        return total(true, false);
    }

    public long onlineCapacity() {
        return total(true, true);
    }

    public long availableEnergy() {
        long total = 0;
        for (UUID id : banks.keySet()) total = Math.addExact(total, available(id));
        return total;
    }

    public long offlineEnergy() {
        return total(false, false);
    }

    private long total(boolean online, boolean capacity) {
        long total = 0;
        for (Bank bank : banks.values()) {
            if (!bank.backup && bank.seal == null && bank.online == online) {
                total = Math.addExact(total, capacity ? bank.capacity : bank.stored);
            }
        }
        return total;
    }

    public Transfer pending(UUID id) {
        return pending.get(bank(id).pendingId);
    }

    public long lastSequence() {
        return lastSequence;
    }

    /**
     * Reserve before touching the other endpoint. Persist this escrow first. An unloaded or uncertain bank
     * cannot start another transfer, but the rest of the grid keeps working. Replayed IDs never yield an offer.
     */
    public Transfer prepare(long sequence, long now, UUID id, Route path, Flow flow, long requested) {
        return prepare(sequence, now, id, path, flow, requested, false);
    }

    /**
     * Synchronous, indivisible load in this ledger. A shortfall must not consume a conversion fraction, reserve
     * port current or advance the sequence. External endpoints still require a separately persisted receipt.
     */
    boolean supplyExact(long now, UUID id, Route path, Flow flow, long requested) {
        if (lastSequence == Long.MAX_VALUE || path == null
            || !banks.containsKey(id)
            || (flow != Flow.SUPPLY && flow != Flow.ESSENTIAL)) return false;
        Transfer bill = prepare(lastSequence + 1, now, id, path, flow, requested, true);
        if (bill == null) return false;
        if (!settle(bill.sequence, requested)) throw new IllegalStateException("Unreconciled internal power bill");
        return true;
    }

    private Transfer prepare(long sequence, long now, UUID id, Route path, Flow flow, long requested, boolean exact) {
        Objects.requireNonNull(flow);
        if (managed ? !attached || path.owner != this : path.owner != null) return null;
        long bus = managed ? Math.min(path.bus, path.limit.allowed(now, id, flow)) : path.bus;
        if (bus <= 0) return null;
        Bank bank = bank(id);
        if (sequence <= lastSequence || now < 0 || now < tick || requested <= 0 || !bank.online || pending(id) != null)
            return null;
        boolean charging = flow == Flow.CHARGE;
        if (!charging && (bank.backup != (flow == Flow.BLACK_START) || (bank.backup && !bank.armed))) return null;
        Meter used = now == tick ? ports.get(path.port) : null;
        if (used == null) used = new Meter(charging, 0, 0);
        if (used.charging != charging) return null;
        long source = path.source - used.source;
        long wire = Math.min(requested, Math.min(bus, path.receiver) - used.wire);
        if (source <= 0 || wire <= 0) return null;

        long offered, debit;
        if (charging) {
            long room = bank.capacity - bank.stored;
            offered = Math.min(wire, Math.min(source, bank.intake - (now == tick ? bank.charged : 0)));
            if (offered <= 0 || room == 0) return null;
            if (Conversion.output(offered, efficiencyIn, bank.inCarry) >= room) {
                offered = Conversion.input(room, efficiencyIn, bank.inCarry);
            }
            debit = 0;
        } else {
            long spendable = bank.stored - (flow == Flow.SUPPLY ? bank.reserve : 0);
            long limit = Math.min(source, Math.min(spendable, bank.discharge - (now == tick ? bank.spent : 0)));
            if (limit <= 0) return null;
            offered = Math.min(wire, Conversion.output(limit, efficiencyOut, bank.outCarry));
            if (exact && offered != requested) return null;
            // A one-unit source can advance a sub-unit conversion without inventing a whole unit at the sink.
            debit = offered == 0 ? limit : Conversion.input(offered, efficiencyOut, bank.outCarry);
        }
        if (now > tick) {
            tick = now;
            ports.clear();
            for (Bank current : banks.values()) current.spent = current.charged = 0;
        }
        if (charging) {
            bank.charged += offered;
        } else {
            bank.stored -= debit;
            bank.spent += debit;
        }
        ports.put(path.port, new Meter(charging, used.source + (charging ? offered : debit), used.wire + offered));
        lastSequence = sequence;
        Transfer transfer = new Transfer(network, id, path.port, sequence, now, flow, debit, offered, -1);
        pending.put(sequence, transfer);
        bank.pendingId = sequence;
        return transfer;
    }

    /** Record a verified external receipt. Never infer success or retry the wire operation from elapsed time. */
    public boolean receipt(long sequence, long accepted) {
        if (managed && !attached) return false;
        Transfer t = pending.get(sequence);
        if (t == null || t.received >= 0 || accepted < 0 || accepted > t.offered) return false;
        pending.put(
            sequence,
            new Transfer(network, t.bank, t.port, sequence, t.tick, t.flow, t.debit, t.offered, accepted));
        return true;
    }

    /** An explicit zero receipt refunds a rejected offer. A zero-sized offer only advances fractional conversion. */
    public boolean commit(long sequence) {
        if (managed && !attached) return false;
        Transfer t = pending.get(sequence);
        if (t == null || t.received < 0) return false;
        Bank bank = bank(t.bank);
        if (t.flow == Flow.CHARGE) {
            bank.stored += Conversion.output(t.received, efficiencyIn, bank.inCarry);
            bank.inCarry = Conversion.remainder(t.received, efficiencyIn, bank.inCarry);
        } else {
            long paid = t.offered == 0 ? t.debit : Conversion.input(t.received, efficiencyOut, bank.outCarry);
            bank.stored += t.debit - paid;
            bank.outCarry = Conversion.remainder(paid, efficiencyOut, bank.outCarry);
        }
        pending.remove(sequence);
        bank.pendingId = 0;
        return true;
    }

    /** Combined form for a synchronous endpoint with a known outcome. */
    public boolean settle(long sequence, long accepted) {
        return receipt(sequence, accepted) && commit(sequence);
    }

    private Bank bank(UUID id) {
        Bank bank = banks.get(id);
        if (bank == null) throw new IllegalArgumentException("Unknown bank " + id);
        return bank;
    }

    public static final class Snapshot {

        public final int version, efficiencyIn, efficiencyOut;
        public final UUID network, team;
        public final long tick, lastSequence;
        public final boolean wired;
        public final Map<UUID, Balance> banks;
        public final Map<UUID, Meter> ports;
        public final Map<Long, Transfer> pending;

        public Snapshot(int version, UUID network, int efficiencyIn, int efficiencyOut, long tick, long lastSequence,
            Map<UUID, Balance> banks, Map<UUID, Meter> ports, Map<Long, Transfer> pending) {
            this(version, network, efficiencyIn, efficiencyOut, tick, lastSequence, banks, ports, pending, false);
        }

        public Snapshot(int version, UUID network, int efficiencyIn, int efficiencyOut, long tick, long lastSequence,
            Map<UUID, Balance> banks, Map<UUID, Meter> ports, Map<Long, Transfer> pending, boolean wired) {
            this(version, network, efficiencyIn, efficiencyOut, tick, lastSequence, banks, ports, pending, wired, null);
        }

        private Snapshot(int version, UUID network, int efficiencyIn, int efficiencyOut, long tick, long lastSequence,
            Map<UUID, Balance> banks, Map<UUID, Meter> ports, Map<Long, Transfer> pending, boolean wired, UUID team) {
            this.version = version;
            this.team = team;
            this.wired = wired;
            this.network = network;
            this.efficiencyIn = efficiencyIn;
            this.efficiencyOut = efficiencyOut;
            this.tick = tick;
            this.lastSequence = lastSequence;
            this.banks = Collections.unmodifiableMap(new HashMap<>(banks));
            this.ports = Collections.unmodifiableMap(new HashMap<>(ports));
            this.pending = Collections.unmodifiableMap(new HashMap<>(pending));
        }
    }

    public Snapshot snapshot() {
        Map<UUID, Balance> balances = new HashMap<>();
        banks.forEach(
            (id, b) -> balances.put(
                id,
                new Balance(
                    b.capacity,
                    b.stored,
                    b.reserve,
                    b.intake,
                    b.discharge,
                    b.charged,
                    b.spent,
                    b.inCarry,
                    b.outCarry,
                    b.backup,
                    b.online,
                    b.armed,
                    b.seal,
                    b.pendingId)));
        return new Snapshot(
            VERSION,
            network,
            efficiencyIn,
            efficiencyOut,
            tick,
            lastSequence,
            balances,
            ports,
            pending,
            managed,
            team);
    }

    public static PowerGrid restore(Snapshot state) {
        if (state.version != VERSION || state.tick < -1
            || state.lastSequence < 0
            || (state.tick < 0 && state.lastSequence != 0)) {
            throw new IllegalArgumentException("Unsupported or damaged grid state");
        }
        PowerGrid grid = new PowerGrid(state.network, state.efficiencyIn, state.efficiencyOut);
        grid.team = state.team;
        grid.managed = state.wired;
        grid.tick = state.tick;
        grid.lastSequence = state.lastSequence;
        state.banks.forEach((id, b) -> grid.banks.put(Objects.requireNonNull(id), new Bank(b)));
        state.ports.forEach((id, meter) -> grid.ports.put(Objects.requireNonNull(id), Objects.requireNonNull(meter)));
        state.pending.forEach(grid::restoreTransfer);
        grid.verifyMeters();
        grid.banks.forEach((id, bank) -> {
            if (bank.pendingId > 0 && (grid.pending(id) == null || !grid.pending(id).bank.equals(id))) {
                throw new IllegalArgumentException("Unreconciled power balance " + id);
            }
            if (state.wired) {
                bank.online = false;
                bank.armed = false;
            }
        });
        return grid;
    }

    /**
     * The port and the bank both retain the original reservation for this tick, even after a partial refund.
     * An omitted settled port would otherwise regain its full current and be able to reverse direction on reload.
     */
    private void verifyMeters() {
        BigInteger charged = BigInteger.ZERO, spent = BigInteger.ZERO;
        for (Bank bank : banks.values()) {
            charged = charged.add(BigInteger.valueOf(bank.charged));
            spent = spent.add(BigInteger.valueOf(bank.spent));
        }
        for (Meter meter : ports.values()) {
            if (meter.source == 0 || (efficiencyOut == 1000 && meter.source != meter.wire)) {
                throw new IllegalArgumentException("Invalid port reservation");
            }
            if (meter.charging) charged = charged.subtract(BigInteger.valueOf(meter.source));
            else spent = spent.subtract(BigInteger.valueOf(meter.source));
        }
        if (ports.size() > lastSequence || charged.signum() != 0 || spent.signum() != 0) {
            throw new IllegalArgumentException("Unreconciled port and bank totals");
        }
        Map<UUID, Long> source = new HashMap<>();
        Map<UUID, Long> wire = new HashMap<>();
        for (Transfer transfer : pending.values()) {
            if (transfer.tick != tick) continue;
            UUID id = transfer.port;
            Meter meter = ports.get(id);
            long charge = transfer.flow == Flow.CHARGE ? transfer.offered : transfer.debit;
            if (source.merge(id, charge, Math::addExact) > meter.source
                || wire.merge(id, transfer.offered, Math::addExact) > meter.wire) {
                throw new IllegalArgumentException("Unreconciled port " + id);
            }
        }
    }

    private void restoreTransfer(long sequence, Transfer t) {
        Bank b = bank(t.bank);
        boolean charging = t.flow == Flow.CHARGE;
        boolean valid;
        if (charging) {
            long room = b.capacity - b.stored;
            long amount = Conversion.output(t.offered, efficiencyIn, b.inCarry);
            valid = t.offered <= b.intake && room > 0
                && amount <= room
                && (amount < room || Conversion.input(room, efficiencyIn, b.inCarry) == t.offered);
        } else {
            valid = (t.flow == Flow.BLACK_START) == b.backup && t.debit <= b.discharge
                && t.debit <= b.capacity - b.stored
                && (t.flow != Flow.SUPPLY || b.stored >= b.reserve)
                && Conversion.output(t.debit, efficiencyOut, b.outCarry) == t.offered
                && (t.offered == 0 || Conversion.input(t.offered, efficiencyOut, b.outCarry) == t.debit);
        }
        if (tick == t.tick) {
            Meter meter = ports.get(t.port);
            valid &= meter != null && meter.charging == charging
                && meter.wire >= t.offered
                && meter.source >= t.debit
                && (charging ? b.charged >= t.offered : b.spent >= t.debit);
        }
        if (!valid || !network.equals(t.network)
            || sequence != t.sequence
            || sequence > lastSequence
            || tick < t.tick
            || b.seal != null
            || b.pendingId != sequence) {
            throw new IllegalArgumentException("Inconsistent power transfer " + sequence);
        }
        pending.put(sequence, t);
    }
}
