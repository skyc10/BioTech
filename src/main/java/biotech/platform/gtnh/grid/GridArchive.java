package biotech.platform.gtnh.grid;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import net.minecraft.nbt.NBTTagCompound;

import biotech.core.power.PowerGrid;
import biotech.core.power.Resonance;
import biotech.core.power.ResonanceGuard;
import biotech.core.power.StationBook;
import biotech.core.power.TidalLungs;

/**
 * An atomic save boundary for one team's network. Never infer ownership from a copied tag. The caller must pass the
 * server's expected team and network and verify loaded routes before resuming transfers. Unknown data freezes only
 * this network. A frozen archive always writes an untouched copy of its original compound.
 */
public final class GridArchive {

    private static final int STANDALONE = 1;
    private static final int DEPLOYED = 2;
    private static final String KIND = "biotech:team_power";
    private final UUID team;
    private final PowerGrid grid;
    private final StationBook stations;
    private final ResonanceGuard guard;
    private final TidalLungs lungs;
    private final NBTTagCompound original;
    public final String fault;

    private GridArchive(UUID team, PowerGrid grid, StationBook stations, ResonanceGuard guard, TidalLungs lungs) {
        this.team = team;
        this.grid = grid;
        this.stations = stations;
        this.guard = guard;
        this.lungs = lungs;
        original = null;
        fault = "";
    }

    private GridArchive(NBTTagCompound original, RuntimeException error) {
        this.original = (NBTTagCompound) original.copy();
        fault = error.toString();
        team = null;
        grid = null;
        stations = null;
        guard = null;
        lungs = null;
    }

    public boolean available() {
        return original == null;
    }

    private void requireAvailable() {
        if (!available()) throw new IllegalStateException(fault);
    }

    public PowerGrid grid() {
        requireAvailable();
        return grid;
    }

    public StationBook stations() {
        requireAvailable();
        return stations;
    }

    public ResonanceGuard guard() {
        requireAvailable();
        return guard;
    }

    public boolean deployed() {
        return lungs != null;
    }

    public TidalLungs lungs() {
        requireAvailable();
        if (lungs == null) throw new IllegalStateException("Standalone power ledger");
        return lungs;
    }

    public NBTTagCompound write() {
        if (!available()) return (NBTTagCompound) original.copy();
        return deployed() ? saveDeployed(team, grid, stations, guard, lungs) : save(team, grid, stations, guard);
    }

    /** Preserve V1 for unattached ledgers. A live or not-yet-reconnected deployment must never downgrade. */
    public static NBTTagCompound save(UUID team, PowerGrid grid, StationBook stations, ResonanceGuard guard) {
        if (grid.requiresWiring()) throw new IllegalStateException("Missing deployment topology");
        return encode(team, grid, stations, guard, null);
    }

    public static NBTTagCompound saveDeployed(UUID team, PowerGrid grid, StationBook stations, ResonanceGuard guard,
        TidalLungs lungs) {
        if (!lungs.manages(grid) || !lungs.team.equals(team)) throw new IllegalArgumentException("Foreign topology");
        return encode(team, grid, stations, guard, lungs.snapshot());
    }

    private static NBTTagCompound encode(UUID team, PowerGrid grid, StationBook stations, ResonanceGuard guard,
        TidalLungs.Snapshot wiring) {
        PowerGrid.Snapshot power = grid.snapshot();
        StationBook.Snapshot work = stations.snapshot();
        ResonanceGuard.Snapshot protection = guard.snapshot();
        stations.verifyArchive(team, grid, guard);
        NBTTagCompound root = header(KIND, wiring == null ? STANDALONE : DEPLOYED, team, power.network);
        NBTTagCompound storage = header(PowerGrid.ID, power.version, team, power.network);
        if (wiring != null) {
            storage.setBoolean("wired", true);
            storage.setLong("generation", wiring.generation);
            storage.setString("controller", wiring.controller == null ? "" : wiring.controller.toString());
            storage.setBoolean("paused", wiring.paused);
            root.setTag("wiring", WiringTag.write(wiring, power));
        }
        storage.setInteger("inRate", power.efficiencyIn);
        storage.setInteger("outRate", power.efficiencyOut);
        storage.setLong("tick", power.tick);
        storage.setLong("sequence", power.lastSequence);
        table(storage, "banks", power.banks, b -> balance(b, wiring == null));
        table(storage, "ports", power.ports, GridArchive::meter);
        table(storage, "transfers", power.pending, GridArchive::transfer);
        root.setTag("storage", storage);

        NBTTagCompound book = header(StationBook.ID, work.version, team, power.network);
        book.setInteger("rate", work.efficiency);
        book.setLong("tick", work.tick);
        table(book, "stations", work.stations, GridArchive::station);
        table(book, "hubs", work.hubs, GridArchive::budget);
        table(book, "claims", work.claims, hub -> reference("hub", hub));
        table(book, "pending", work.pending, GridArchive::ticket);
        table(book, "paid", work.paid, GridArchive::ticket);
        NBTTagCompound branches = new NBTTagCompound();
        for (UUID branch : work.branches) branches.setBoolean(branch.toString(), true);
        book.setTag("branches", branches);
        book.setInteger("branchCount", work.branches.size());
        root.setTag("work", book);

        NBTTagCompound safety = header(Resonance.ID, protection.version, team, power.network);
        safety.setString("branch", protection.branch.toString());
        safety.setInteger("stop", protection.stopPermille);
        safety.setInteger("resume", protection.resumePermille);
        safety.setInteger("stableTicks", protection.stableTicks);
        safety.setInteger("ceiling", protection.ceiling);
        safety.setInteger("streak", protection.streak);
        safety.setLong("tick", protection.lastTick);
        root.setTag("guard", safety);
        return root;
    }

    public static GridArchive read(UUID team, UUID network, NBTTagCompound root) {
        return read(team, network, root, false);
    }

    /** Controllers known to be deployed must never fall back to a standalone V1 record. */
    public static GridArchive readDeployed(UUID team, UUID network, NBTTagCompound root) {
        return read(team, network, root, true);
    }

    private static GridArchive read(UUID team, UUID network, NBTTagCompound root, boolean requireWiring) {
        Objects.requireNonNull(root);
        try {
            int version = root.getInteger("version");
            if (version != DEPLOYED && (requireWiring || version != STANDALONE)) {
                throw new IllegalArgumentException("Unexpected power archive version " + version);
            }
            verify(root, KIND, version, team, network);
            NBTTagCompound storage = root.getCompoundTag("storage");
            NBTTagCompound book = root.getCompoundTag("work");
            NBTTagCompound guard = root.getCompoundTag("guard");
            verify(storage, PowerGrid.ID, PowerGrid.VERSION, team, network);
            verify(book, StationBook.ID, StationBook.VERSION, team, network);
            verify(guard, Resonance.ID, ResonanceGuard.VERSION, team, network);
            PowerGrid.Snapshot power = readPower(network, storage);
            if (power.wired != (version == DEPLOYED)) throw new IllegalArgumentException("Missing wiring marker");
            StationBook.Snapshot work = readWork(book);
            ResonanceGuard.Snapshot protection = new ResonanceGuard.Snapshot(
                guard.getInteger("version"),
                uuid(guard.getString("branch")),
                guard.getInteger("stop"),
                guard.getInteger("resume"),
                guard.getInteger("stableTicks"),
                guard.getInteger("ceiling"),
                guard.getInteger("streak"),
                guard.getLong("tick"));
            PowerGrid grid = PowerGrid.restore(power);
            TidalLungs lungs = null;
            if (power.wired) {
                TidalLungs.Snapshot wiring = WiringTag.read(root.getCompoundTag("wiring"), team, power);
                if (wiring.generation != storage.getLong("generation")) {
                    throw new IllegalArgumentException("Controller generation changed");
                }
                lungs = TidalLungs.restore(team, grid, wiring);
            }
            ResonanceGuard meter = ResonanceGuard.restore(protection);
            GridArchive restored = new GridArchive(
                team,
                grid,
                StationBook.restore(work, team, grid, meter),
                meter,
                lungs);
            // Vanilla getters can coerce types or silently supply zero. Full typed equality also protects empty
            // and optional fields, missing entries, future keys, non-canonical IDs and invalid boolean values.
            if (!root.equals(restored.write())) throw new IllegalArgumentException("Unrecognized grid data");
            return restored;
        } catch (RuntimeException error) {
            return new GridArchive(root, error);
        }
    }

    static NBTTagCompound header(String kind, int version, UUID team, UUID network) {
        NBTTagCompound tag = reference("team", team);
        tag.setString("network", network.toString());
        tag.setString("kind", kind);
        tag.setInteger("version", version);
        return tag;
    }

    static void verify(NBTTagCompound tag, String kind, int version, UUID team, UUID network) {
        if (!kind.equals(tag.getString("kind")) || version != tag.getInteger("version")
            || !team.equals(uuid(tag.getString("team")))
            || !network.equals(uuid(tag.getString("network")))) {
            throw new IllegalArgumentException("Unknown version or wrong team/network in " + kind);
        }
    }

    private static PowerGrid.Snapshot readPower(UUID network, NBTTagCompound tag) {
        return new PowerGrid.Snapshot(
            tag.getInteger("version"),
            network,
            tag.getInteger("inRate"),
            tag.getInteger("outRate"),
            tag.getLong("tick"),
            tag.getLong("sequence"),
            records(tag, "banks", GridArchive::uuid, GridArchive::readBalance),
            records(
                tag,
                "ports",
                GridArchive::uuid,
                t -> new PowerGrid.Meter(t.getBoolean("charging"), t.getLong("source"), t.getLong("wire"))),
            records(tag, "transfers", Long::valueOf, GridArchive::readTransfer),
            tag.getBoolean("wired"));
    }

    private static StationBook.Snapshot readWork(NBTTagCompound tag) {
        Set<UUID> branches = new HashSet<>();
        for (String id : tag.getCompoundTag("branches")
            .func_150296_c()) branches.add(uuid(id));
        return new StationBook.Snapshot(
            tag.getInteger("version"),
            tag.getInteger("rate"),
            tag.getLong("tick"),
            records(
                tag,
                "stations",
                GridArchive::uuid,
                t -> new StationBook.Station(uuid(t.getString("team")), t.getLong("limit"))),
            records(tag, "hubs", GridArchive::uuid, GridArchive::readBudget),
            records(tag, "claims", GridArchive::uuid, t -> uuid(t.getString("hub"))),
            records(tag, "pending", GridArchive::uuid, GridArchive::readTicket),
            records(tag, "paid", GridArchive::uuid, GridArchive::readTicket),
            branches);
    }

    private static NBTTagCompound balance(PowerGrid.Balance b, boolean standalone) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setLong("capacity", b.capacity);
        tag.setLong("stored", b.stored);
        tag.setLong("reserve", b.reserve);
        tag.setLong("intake", b.intake);
        tag.setLong("discharge", b.discharge);
        tag.setLong("charged", b.charged);
        tag.setLong("spent", b.spent);
        tag.setInteger("inCarry", b.inCarry);
        tag.setInteger("outCarry", b.outCarry);
        tag.setBoolean("backup", b.backup);
        // A deployed record never confers proof of a loaded bank or a live local black-start switch.
        tag.setBoolean("online", standalone && b.online);
        tag.setBoolean("armed", standalone && b.armed);
        tag.setString("seal", b.seal == null ? "" : b.seal.toString());
        tag.setLong("pending", b.pendingId);
        return tag;
    }

    private static PowerGrid.Balance readBalance(NBTTagCompound tag) {
        String seal = tag.getString("seal");
        return new PowerGrid.Balance(
            tag.getLong("capacity"),
            tag.getLong("stored"),
            tag.getLong("reserve"),
            tag.getLong("intake"),
            tag.getLong("discharge"),
            tag.getLong("charged"),
            tag.getLong("spent"),
            tag.getInteger("inCarry"),
            tag.getInteger("outCarry"),
            tag.getBoolean("backup"),
            tag.getBoolean("online"),
            tag.getBoolean("armed"),
            seal.isEmpty() ? null : uuid(seal),
            tag.getLong("pending"));
    }

    private static NBTTagCompound meter(PowerGrid.Meter meter) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean("charging", meter.charging);
        tag.setLong("source", meter.source);
        tag.setLong("wire", meter.wire);
        return tag;
    }

    private static NBTTagCompound transfer(PowerGrid.Transfer t) {
        NBTTagCompound tag = reference("network", t.network);
        tag.setString("bank", t.bank.toString());
        tag.setString("port", t.port.toString());
        tag.setLong("sequence", t.sequence);
        tag.setLong("tick", t.tick);
        tag.setString("flow", t.flow.id);
        tag.setLong("debit", t.debit);
        tag.setLong("offered", t.offered);
        tag.setLong("received", t.received);
        return tag;
    }

    private static PowerGrid.Transfer readTransfer(NBTTagCompound tag) {
        return new PowerGrid.Transfer(
            uuid(tag.getString("network")),
            uuid(tag.getString("bank")),
            uuid(tag.getString("port")),
            tag.getLong("sequence"),
            tag.getLong("tick"),
            PowerGrid.Flow.fromId(tag.getString("flow")),
            tag.getLong("debit"),
            tag.getLong("offered"),
            tag.getLong("received"));
    }

    private static NBTTagCompound station(StationBook.Station station) {
        NBTTagCompound tag = reference("team", station.team);
        tag.setLong("limit", station.limit);
        return tag;
    }

    private static NBTTagCompound budget(StationBook.Budget b) {
        NBTTagCompound tag = reference("team", b.team);
        tag.setLong("tick", b.tick);
        tag.setLong("baseLeft", b.baseLeft);
        tag.setLong("extraLeft", b.extraLeft);
        tag.setLong("heldVp", b.heldVp);
        tag.setInteger("ceiling", b.ceiling);
        tag.setInteger("carry", b.carry);
        return tag;
    }

    private static StationBook.Budget readBudget(NBTTagCompound tag) {
        return new StationBook.Budget(
            uuid(tag.getString("team")),
            tag.getLong("tick"),
            tag.getLong("baseLeft"),
            tag.getLong("extraLeft"),
            tag.getLong("heldVp"),
            tag.getInteger("ceiling"),
            tag.getInteger("carry"));
    }

    private static NBTTagCompound ticket(StationBook.Ticket t) {
        NBTTagCompound tag = reference("id", t.id);
        tag.setString("hub", t.hub.toString());
        tag.setString("order", t.order.toString());
        tag.setString("batch", t.batch.toString());
        tag.setString("station", t.station.toString());
        tag.setLong("tick", t.tick);
        tag.setLong("base", t.base);
        tag.setLong("vp", t.vp);
        tag.setInteger("speed", t.speed);
        return tag;
    }

    private static StationBook.Ticket readTicket(NBTTagCompound tag) {
        return new StationBook.Ticket(
            uuid(tag.getString("id")),
            uuid(tag.getString("hub")),
            uuid(tag.getString("order")),
            uuid(tag.getString("batch")),
            uuid(tag.getString("station")),
            tag.getLong("tick"),
            tag.getLong("base"),
            tag.getLong("vp"),
            tag.getInteger("speed"));
    }

    private static NBTTagCompound reference(String key, UUID id) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString(key, id.toString());
        return tag;
    }

    static UUID uuid(String key) {
        UUID id = UUID.fromString(key);
        if (!id.toString()
            .equals(key)) throw new IllegalArgumentException("Non-canonical identity " + key);
        return id;
    }

    static <K, V> void table(NBTTagCompound tag, String name, Map<K, V> values, Function<V, NBTTagCompound> encode) {
        NBTTagCompound records = new NBTTagCompound();
        values.forEach((key, value) -> records.setTag(key.toString(), encode.apply(value)));
        tag.setTag(name, records);
        tag.setInteger(name + "Count", values.size());
    }

    static <K, V> Map<K, V> records(NBTTagCompound tag, String name, Function<String, K> key,
        Function<NBTTagCompound, V> decode) {
        NBTTagCompound table = tag.getCompoundTag(name);
        Map<K, V> result = new HashMap<>();
        for (String id : table.func_150296_c()) {
            K parsed = key.apply(id);
            if (result.put(parsed, decode.apply(table.getCompoundTag(id))) != null) {
                throw new IllegalArgumentException("Duplicate entry in " + name);
            }
        }
        if (result.size() != tag.getInteger(name + "Count")) throw new IllegalArgumentException("Incomplete " + name);
        return result;
    }
}
