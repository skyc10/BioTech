package biotech.platform.gtnh.industry;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants.NBT;

import biotech.core.industry.DispatchQueue;
import biotech.core.industry.DispatchQueue.Request;
import biotech.core.industry.IndustryLedger;
import biotech.core.industry.IndustryLedger.Job;
import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Operation;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.industry.ProcessRoute.Step;
import biotech.core.industry.corridor.SeasonValve;
import biotech.core.industry.corridor.ToolWall;
import biotech.core.industry.corridor.ToolWall.Tool;
import biotech.platform.gtnh.industry.IndustryArchive.Valve;

/** The original ledger and queue records remain unchanged in format 2. */
public final class IndustryCodec {

    private final BiPredicate<String, String> known;

    IndustryCodec(BiPredicate<String, String> known) {
        this.known = Objects.requireNonNull(known);
    }

    private String mapped(String kind, String id) {
        if (!known.test(kind, id)) throw new IllegalArgumentException("Unmapped " + kind + " " + id);
        return id;
    }

    static NBTTagCompound writeValves(UUID owner, Map<String, Valve> valves, IndustryLedger.Snapshot primary) {
        Set<UUID> transfers = new HashSet<>();
        primary.receipts.forEach((id, stage) -> { if (IndustryLedger.TRANSFERRED.equals(stage)) transfers.add(id); });
        NBTTagCompound lines = new NBTTagCompound();
        valves.forEach((id, valve) -> {
            if (valve.input.toolWall() != null) throw new IllegalArgumentException("Unexpected tools on input buffer");
            IndustryLedger.Snapshot input = valve.input.snapshot();
            input.receipts.forEach((receipt, stage) -> {
                if (IndustryLedger.TRANSFERRED.equals(stage) && !transfers.remove(receipt)) {
                    throw new IllegalArgumentException("Unmatched valve transfer " + receipt);
                }
            });
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger("version", SeasonValve.VERSION);
            tag.setString("owner", owner.toString());
            tag.setString("active", valve.selector.active());
            tag.setString("standby", valve.selector.standby());
            tag.setLong("revision", valve.selector.revision());
            tag.setTag("input", writeLedger(input));
            lines.setTag(id, tag);
        });
        if (!transfers.isEmpty()) throw new IllegalArgumentException("Missing input buffer receipts");
        return lines;
    }

    Map<String, Valve> readValves(NBTTagCompound lines, UUID owner) {
        Map<String, Valve> result = new LinkedHashMap<>();
        for (String id : lines.func_150296_c()) {
            NBTTagCompound tag = lines.getCompoundTag(mapped("valve", id));
            checkOwner(tag, owner);
            SeasonValve selector = SeasonValve.restore(
                tag.getInteger("version"),
                mapped("rule", tag.getString("active")),
                mapped("rule", tag.getString("standby")),
                tag.getLong("revision"));
            result.put(id, new Valve(selector, readLedger(tag.getCompoundTag("input"))));
        }
        return result;
    }

    static NBTTagCompound writeWall(UUID owner, ToolWall wall, Map<UUID, String> dispatch) {
        Map<String, Tool> tools = wall.snapshot();
        wall.validate();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", ToolWall.VERSION);
        tag.setString("owner", owner.toString());
        NBTTagCompound slots = new NBTTagCompound();
        tools.forEach((slot, tool) -> {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setString("id", tool.id.toString());
            if (tool.order != null) {
                entry.setString("batch", tool.order.toString());
                entry.setString("borrower", tool.borrower);
                String zone = dispatch.get(tool.order);
                if (zone != null) entry.setString("zone", zone);
            }
            slots.setTag(slot, entry);
        });
        tag.setTag("slots", slots);
        return tag;
    }

    ToolWall readWall(NBTTagCompound tag, UUID owner, IndustryLedger ledger, Map<String, DispatchQueue> queues) {
        checkOwner(tag, owner);
        Map<String, Tool> tools = new LinkedHashMap<>();
        NBTTagCompound slots = tag.getCompoundTag("slots");
        for (String slot : slots.func_150296_c()) {
            NBTTagCompound entry = slots.getCompoundTag(mapped("mold", slot));
            UUID id = UUID.fromString(entry.getString("id"));
            UUID batch = entry.hasKey("batch") ? UUID.fromString(entry.getString("batch")) : null;
            String borrower = entry.hasKey("borrower") ? mapped("node", entry.getString("borrower")) : null;
            if (entry.hasKey("zone")) {
                DispatchQueue queue = queues.get(entry.getString("zone"));
                DispatchQueue.Batch active = queue == null ? null : queue.current();
                if (active == null || !active.id.equals(batch)) throw new IllegalArgumentException("Unmatched queue");
            }
            tools.put(slot, new Tool(id, batch, borrower));
        }
        // Local loans have no queue. Both local and dispatched tools must match a real order and its borrower.
        return ToolWall.restore(tag.getInteger("version"), ledger, tools);
    }

    private static void checkOwner(NBTTagCompound tag, UUID owner) {
        if (!owner.toString()
            .equals(tag.getString("owner"))) throw new IllegalArgumentException("Foreign corridor");
    }

    /**
     * Decode the exact inventory representation only. The caller must still check the device, catalog, limits and
     * historical evidence before bringing any machine online. Never accept the saved operations as authorization.
     */
    public static IndustryLedger.Snapshot readSnapshot(NBTTagCompound tag) {
        IndustryLedger.Snapshot snapshot = new IndustryCodec((kind, key) -> true).readLedger(tag)
            .snapshot();
        if (!writeLedger(snapshot).equals(tag)) throw new IllegalArgumentException("Invalid industrial inventory");
        return snapshot;
    }

    public static NBTTagCompound writeLedger(IndustryLedger.Snapshot book) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", book.version);
        tag.setLong("peakLimit", book.peakLimit);
        tag.setTag("stock", quantities(book.stock));
        tag.setTag("capacity", quantities(book.capacity));
        tag.setTag("floors", quantities(book.floors));
        tag.setTag("overflow", quantities(book.overflow));
        tag.setTag("overflowCapacity", quantities(book.overflowCapacity));
        NBTTagCompound molds = new NBTTagCompound();
        book.molds.forEach(molds::setLong);
        tag.setTag("molds", molds);
        NBTTagCompound receipts = new NBTTagCompound();
        book.receipts.forEach((id, stage) -> receipts.setString(id.toString(), stage));
        tag.setTag("receipts", receipts);
        NBTTagCompound active = new NBTTagCompound();
        book.active.forEach((id, job) -> {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setString("node", job.node);
            entry.setString("stage", job.stage);
            entry.setInteger("paidTicks", job.paidTicks);
            entry.setString("route", job.route.id);
            NBTTagList operations = new NBTTagList();
            for (Operation op : job.route.operations) operations.appendTag(operation(op));
            entry.setTag("operations", operations);
            active.setTag(id.toString(), entry);
        });
        tag.setTag("active", active);
        return tag;
    }

    IndustryLedger readLedger(NBTTagCompound tag) {
        IndustryLedger.Snapshot book = new IndustryLedger.Snapshot();
        book.version = tag.getInteger("version");
        book.peakLimit = tag.getLong("peakLimit");
        book.stock.putAll(quantities(tag, "stock"));
        book.capacity.putAll(quantities(tag, "capacity"));
        book.floors.putAll(quantities(tag, "floors"));
        book.overflow.putAll(quantities(tag, "overflow"));
        book.overflowCapacity.putAll(quantities(tag, "overflowCapacity"));
        NBTTagCompound molds = tag.getCompoundTag("molds");
        for (String id : molds.func_150296_c()) book.molds.put(mapped("mold", id), molds.getLong(id));
        NBTTagCompound receipts = tag.getCompoundTag("receipts");
        for (String id : receipts.func_150296_c()) book.receipts.put(UUID.fromString(id), receipts.getString(id));
        NBTTagCompound active = tag.getCompoundTag("active");
        for (String key : active.func_150296_c()) {
            UUID id = UUID.fromString(key);
            NBTTagCompound entry = active.getCompoundTag(key);
            NBTTagList operations = entry.getTagList("operations", NBT.TAG_COMPOUND);
            Step[] steps = new Step[operations.tagCount()];
            for (int i = 0; i < steps.length; ++i) steps[i] = operation(operations.getCompoundTagAt(i));
            ProcessRoute route = new ProcessRoute(entry.getString("route"), steps);
            String node = mapped("node", entry.getString("node"));
            book.active.put(id, new Job(id, route, node, entry.getString("stage"), entry.getInteger("paidTicks")));
        }
        return IndustryLedger.restore(book, route -> known.test("route", route.id));
    }

    public static NBTTagCompound operation(Operation op) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("recipe", op.recipe);
        tag.setString("circuit", op.circuit);
        tag.setLong("voltage", op.voltage);
        tag.setLong("power", op.power);
        tag.setInteger("ticks", op.ticks);
        tag.setTag("inputs", quantities(op.inputs));
        tag.setTag("outputs", quantities(op.outputs));
        tag.setBoolean("clean", op.clean);
        if (op.research != null) tag.setString("research", op.research);
        if (op.first != null) tag.setString("first", op.first);
        if (op.mold != null) {
            tag.setString("mold", op.mold);
            tag.setLong("wear", op.wear);
        }
        return tag;
    }

    private Step operation(NBTTagCompound tag) {
        Step step = new Step(
            mapped("recipe", tag.getString("recipe")),
            mapped("circuit", tag.getString("circuit")),
            tag.getLong("voltage"),
            tag.getLong("power"),
            tag.getInteger("ticks"));
        quantities(tag, "inputs").forEach((resource, amount) -> {
            if (resource.fluid) step.fluidIn(resource.id, amount);
            else step.itemIn(resource.id, amount);
        });
        quantities(tag, "outputs").forEach((resource, amount) -> {
            if (resource.fluid) step.fluidOut(resource.id, amount);
            else step.itemOut(resource.id, amount);
        });
        if (tag.getBoolean("clean")) step.clean();
        if (tag.hasKey("research")) step.research(mapped("research", tag.getString("research")));
        if (tag.hasKey("first")) step.first(mapped("first", tag.getString("first")));
        if (tag.hasKey("mold")) step.mold(mapped("mold", tag.getString("mold")), tag.getLong("wear"));
        return step;
    }

    static NBTTagCompound writeQueue(DispatchQueue.Snapshot queue) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", queue.version);
        tag.setInteger("limit", queue.limit);
        tag.setBoolean("rush", queue.rush);
        tag.setInteger("ordinaryDue", queue.ordinaryDue);
        if (queue.current != null) tag.setString("current", queue.current.toString());
        // NBT compounds do not retain insertion order. FIFO and the chosen route both require ordered lists.
        NBTTagList requests = new NBTTagList();
        queue.requests.forEach((id, request) -> {
            NBTTagCompound entry = resource(request.product);
            entry.setString("order", id.toString());
            entry.setLong("target", request.target);
            entry.setLong("completed", request.completed);
            entry.setBoolean("urgent", request.urgent);
            requests.appendTag(entry);
        });
        tag.setTag("requests", requests);
        return tag;
    }

    DispatchQueue readQueue(NBTTagCompound tag, IndustryLedger book) {
        DispatchQueue.Snapshot queue = new DispatchQueue.Snapshot();
        queue.version = tag.getInteger("version");
        queue.limit = tag.getInteger("limit");
        queue.rush = tag.getBoolean("rush");
        queue.ordinaryDue = tag.getInteger("ordinaryDue");
        if (tag.hasKey("current")) queue.current = UUID.fromString(tag.getString("current"));
        NBTTagList requests = tag.getTagList("requests", NBT.TAG_COMPOUND);
        for (int i = 0; i < requests.tagCount(); ++i) {
            NBTTagCompound entry = requests.getCompoundTagAt(i);
            UUID id = UUID.fromString(entry.getString("order"));
            Request request = new Request(
                resource(entry),
                entry.getLong("target"),
                entry.getLong("completed"),
                entry.getBoolean("urgent"));
            if (queue.requests.put(id, request) != null) throw new IllegalArgumentException("Repeated order " + id);
        }
        return DispatchQueue.restore(queue, book);
    }

    /** Exact typed, nonnegative per-resource counts. The device supplies its own resource whitelist. */
    public static Map<Resource, Long> readAmounts(NBTTagCompound parent, String key) {
        Map<Resource, Long> amounts = new IndustryCodec((kind, id) -> true).quantities(parent, key);
        if (!quantities(amounts).equals(parent.getTag(key)) || amounts.values()
            .stream()
            .anyMatch(value -> value < 0)) throw new IllegalArgumentException("Invalid industrial quantities " + key);
        return amounts;
    }

    public static NBTTagList quantities(Map<Resource, Long> quantities) {
        NBTTagList list = new NBTTagList();
        quantities.forEach((material, value) -> {
            NBTTagCompound entry = resource(material);
            entry.setLong("amount", value);
            list.appendTag(entry);
        });
        return list;
    }

    private Map<Resource, Long> quantities(NBTTagCompound tag, String name) {
        Map<Resource, Long> values = new LinkedHashMap<>();
        NBTTagList list = tag.getTagList(name, NBT.TAG_COMPOUND);
        for (int i = 0; i < list.tagCount(); ++i) {
            NBTTagCompound entry = list.getCompoundTagAt(i);
            if (values.put(resource(entry), entry.getLong("amount")) != null) {
                throw new IllegalArgumentException("Repeated material in " + name);
            }
        }
        return values;
    }

    private static NBTTagCompound resource(Resource material) {
        NBTTagCompound entry = new NBTTagCompound();
        entry.setString("id", material.id);
        entry.setString("kind", material.fluid ? "fluid" : "item");
        return entry;
    }

    private Resource resource(NBTTagCompound entry) {
        String kind = entry.getString("kind");
        if ("item".equals(kind)) return ProcessRoute.item(mapped(kind, entry.getString("id")));
        if ("fluid".equals(kind)) return ProcessRoute.fluid(mapped(kind, entry.getString("id")));
        throw new IllegalArgumentException("Unknown material channel " + kind);
    }
}
