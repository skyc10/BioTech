package biotech.platform.gtnh.industry;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.zip.CRC32;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants.NBT;

import biotech.core.industry.DispatchQueue;
import biotech.core.industry.IndustryLedger;
import biotech.core.industry.IndustryLedger.Node;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.industry.corridor.SeasonValve;
import biotech.core.industry.corridor.ToolWall;

/** Save a single owner's local ledger together with every zone that may have an unacknowledged delivery. */
public final class IndustryArchive {

    public static final int VERSION = 2;

    /** Each selector owns a separate input buffer. Returned material goes into the archive's main ledger. */
    public static final class Valve {

        public final SeasonValve selector;
        public final IndustryLedger input;

        public Valve(SeasonValve selector, IndustryLedger input) {
            this.selector = Objects.requireNonNull(selector);
            this.input = Objects.requireNonNull(input);
        }
    }

    private final UUID owner;
    private final IndustryLedger ledger;
    private final Map<String, DispatchQueue> zones;
    private final ToolWall wall;
    private final Map<String, Valve> valves;
    private final NBTTagCompound original;
    private final String problem;

    private IndustryArchive(UUID owner, IndustryLedger ledger, Map<String, DispatchQueue> zones, ToolWall wall,
        Map<String, Valve> valves) {
        this.owner = Objects.requireNonNull(owner);
        this.ledger = Objects.requireNonNull(ledger);
        this.zones = indexed(zones);
        this.wall = wall;
        this.valves = indexed(valves);
        original = null;
        problem = null;
        if (ledger.toolWall() != wall) throw new IllegalArgumentException("Unrelated tool pool");
        if (new HashSet<>(this.zones.values()).size() != this.zones.size()) {
            throw new IllegalArgumentException("Shared dispatch queue");
        }
        Set<IndustryLedger> pools = new HashSet<>();
        Set<SeasonValve> selectors = new HashSet<>();
        pools.add(ledger);
        for (Valve valve : this.valves.values()) {
            if (valve.input.toolWall() != null || !pools.add(valve.input) || !selectors.add(valve.selector)) {
                throw new IllegalArgumentException("Shared valve or input buffer");
            }
        }
    }

    private IndustryArchive(NBTTagCompound failed, RuntimeException error) {
        owner = null;
        ledger = null;
        zones = null;
        wall = null;
        valves = null;
        original = (NBTTagCompound) failed.copy();
        problem = error.toString();
    }

    private static <T> Map<String, T> indexed(Map<String, T> supplied) {
        Map<String, T> copy = new LinkedHashMap<>();
        supplied.forEach((id, value) -> {
            if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException("Invalid device key");
            copy.put(id, Objects.requireNonNull(value));
        });
        return Collections.unmodifiableMap(copy);
    }

    /** Create only for a new pool. A failed read must never fall back to an empty archive. */
    public static IndustryArchive create(UUID owner, IndustryLedger book, Map<String, DispatchQueue> zones) {
        return create(owner, book, zones, book.toolWall(), Collections.emptyMap());
    }

    public static IndustryArchive create(UUID owner, IndustryLedger book, Map<String, DispatchQueue> zones,
        ToolWall wall, Map<String, Valve> valves) {
        return new IndustryArchive(owner, book, zones, wall, valves);
    }

    public boolean available() {
        return original == null;
    }

    public String problem() {
        return problem;
    }

    public IndustryLedger ledger() {
        if (!available()) throw new IllegalStateException(problem);
        return ledger;
    }

    public Map<String, DispatchQueue> zones() {
        if (!available()) throw new IllegalStateException(problem);
        return zones;
    }

    /** An archive without a physical wall (including format 1) has no tool identities to invent on load. */
    public ToolWall wall() {
        if (!available()) throw new IllegalStateException(problem);
        return wall;
    }

    public Map<String, Valve> valves() {
        if (!available()) throw new IllegalStateException(problem);
        return valves;
    }

    /** A request belongs to one zone, even when a retry proposes a different product or batch limit. */
    public Result offer(String zone, UUID order, Resource product, long units, boolean urgent, boolean authorized) {
        DispatchQueue queue = zones().get(zone);
        if (!authorized) return Result.DENIED;
        if (queue == null) return Result.NOT_ALLOWED;
        if (claimedElsewhere(queue, order)) return Result.DUPLICATE;
        return queue.offer(order, product, units, urgent, true);
    }

    private boolean claimedElsewhere(DispatchQueue queue, UUID order) {
        for (DispatchQueue other : zones.values()) {
            if (queue != other && other.request(order) != null) return true;
        }
        return false;
    }

    public Result start(String zone, UUID batch, ProcessRoute route, Node node) {
        DispatchQueue queue = zones().get(zone);
        if (!node.authorized()) return Result.DENIED;
        if (queue == null) return Result.NOT_ALLOWED;
        DispatchQueue.Batch next = queue.next();
        if (next != null && claimedElsewhere(queue, next.order)) return Result.DUPLICATE;
        return queue.start(ledger, batch, route, node, wall);
    }

    public Result flip(String id, long revision, UUID transfer, boolean authorized) {
        Valve valve = valves().get(id);
        if (valve == null) return Result.NOT_ALLOWED;
        return valve.selector.flip(revision, transfer, valve.input, ledger, authorized);
    }

    public NBTTagCompound write() {
        if (!available()) return (NBTTagCompound) original.copy();
        return encode(VERSION);
    }

    private NBTTagCompound encode(int version) {
        if (ledger.toolWall() != wall) throw new IllegalArgumentException("Tool wall changed after archive creation");
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger("version", version);
        root.setString("owner", owner.toString());
        IndustryLedger.Snapshot primary = ledger.snapshot();
        root.setTag("ledger", IndustryCodec.writeLedger(primary));
        NBTTagCompound areas = new NBTTagCompound();
        Set<UUID> requests = new HashSet<>();
        Map<UUID, String> dispatch = new LinkedHashMap<>();
        zones.forEach((id, queue) -> {
            DispatchQueue.Snapshot saved = queue.snapshot();
            for (UUID request : saved.requests.keySet()) {
                if (!requests.add(request)) throw new IllegalArgumentException("Request shared by multiple zones");
            }
            DispatchQueue.Batch batch = queue.current();
            if (batch != null && dispatch.put(batch.id, id) != null) {
                throw new IllegalArgumentException("Batch shared by multiple zones");
            }
            areas.setTag(id, IndustryCodec.writeQueue(saved));
        });
        root.setTag("zones", areas);
        if (version >= 2) {
            root.setBoolean("hasWall", wall != null);
            if (wall != null) root.setTag("wall", IndustryCodec.writeWall(owner, wall, dispatch));
            root.setTag("valves", IndustryCodec.writeValves(owner, valves, primary));
        }
        seal(root);
        return root;
    }

    /** Stamp a fresh, canonical compound for an accidental-corruption check. Only compound lists are supported. */
    public static void seal(NBTTagCompound root) {
        root.removeTag("crc32");
        CRC32 checksum = new CRC32();
        update(checksum, root);
        root.setLong("crc32", checksum.getValue());
    }

    /**
     * The server supplies the expected owner and a catalog of known logical keys. Keys are checked for presence
     * only. The original signed-off operations, prices, selectors and outputs come exclusively from the snapshot.
     * Live network connectivity and permissions must be observed again after restoration.
     */
    public static IndustryArchive read(NBTTagCompound root, UUID expectedOwner, BiPredicate<String, String> known) {
        Objects.requireNonNull(root);
        try {
            int version = root.getInteger("version");
            if (version < 1 || version > VERSION) throw new IllegalArgumentException("Unknown archive version");
            if (!expectedOwner.toString()
                .equals(root.getString("owner"))) {
                throw new IllegalArgumentException("Wrong archive owner");
            }
            IndustryCodec codec = new IndustryCodec(known);
            IndustryLedger book = codec.readLedger(root.getCompoundTag("ledger"));
            NBTTagCompound areas = root.getCompoundTag("zones");
            Map<String, DispatchQueue> queues = new LinkedHashMap<>();
            for (String id : areas.func_150296_c()) {
                if (!known.test("zone", id)) throw new IllegalArgumentException("Unknown zone " + id);
                queues.put(id, codec.readQueue(areas.getCompoundTag(id), book));
            }
            ToolWall wall = version >= 2 && root.getBoolean("hasWall")
                ? codec.readWall(root.getCompoundTag("wall"), expectedOwner, book, queues)
                : null;
            Map<String, Valve> valves = version >= 2 ? codec.readValves(root.getCompoundTag("valves"), expectedOwner)
                : Collections.emptyMap();
            IndustryArchive archive = create(expectedOwner, book, queues, wall, valves);
            // Typed equality also rejects unknown fields, missing zero-valued fields and coercing vanilla getters.
            if (!archive.encode(version)
                .equals(root)) {
                throw new IllegalArgumentException("Invalid archive or checksum");
            }
            return archive;
        } catch (RuntimeException error) {
            return new IndustryArchive(root, error);
        }
    }

    /** Accidental corruption check over the canonical fields. Compound iteration order is unspecified in 1.7.10. */
    private static void update(CRC32 checksum, NBTTagCompound data) {
        checksum.update(NBT.TAG_COMPOUND);
        for (String key : new TreeSet<>(data.func_150296_c())) {
            field(checksum, key);
            byte type = data.getTag(key)
                .getId();
            checksum.update(type);
            switch (type) {
                case NBT.TAG_COMPOUND:
                    update(checksum, data.getCompoundTag(key));
                    break;
                case NBT.TAG_LIST:
                    NBTTagList list = data.getTagList(key, NBT.TAG_COMPOUND);
                    if (list != data.getTag(key)) throw new IllegalArgumentException("Expected compound list " + key);
                    for (int i = 0; i < list.tagCount(); ++i) update(checksum, list.getCompoundTagAt(i));
                    checksum.update(NBT.TAG_END);
                    break;
                case NBT.TAG_STRING:
                    field(checksum, data.getString(key));
                    break;
                case NBT.TAG_BYTE:
                case NBT.TAG_INT:
                case NBT.TAG_LONG:
                    field(checksum, Long.toString(data.getLong(key)));
                    break;
                default:
                    throw new IllegalArgumentException("Unsupported archive field " + key);
            }
        }
        checksum.update(NBT.TAG_END);
    }

    private static void field(CRC32 checksum, String value) {
        checksum.update(value.getBytes(StandardCharsets.UTF_8));
        checksum.update(0);
    }
}
