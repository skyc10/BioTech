package biotech.platform.gtnh.construction;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.plan.FlytrapDrawing;
import biotech.content.plan.FlytrapDrawing.Type;
import biotech.content.plan.FlytrapStrain;
import biotech.core.construction.BuildOrder;
import biotech.core.construction.BuildPlan;
import biotech.core.construction.BuildReceipt;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.presentation.construction.CompletionView;

/** One single-chunk site. The saved version and digest select an exact production bill of materials. */
final class SiteData {

    static final String KEY = "BioTechSite";
    private static final int BASE = 1, WITH_RECEIPT = 2;
    private static final int MAX_PAID_CELLS = 47;
    private static final int[] FLOORS = { 0, 1, 4, 16, 64, 500, 1000 };
    private static final int[] CAPS = { 0, 32, 64, 128 };

    final UUID owner, team;
    final ForgeDirection front;
    final int dimension, x, y, z;
    UUID job = UUID.randomUUID(), completed;
    int floorIndex, powerIndex;
    boolean automatic = true, released, nursery;
    ForgeDirection face;
    Type type = Type.CROWN;
    long controls = 1, count;
    BuildOrder order;
    FlytrapStrain strain;
    String fault = "";
    private FlytrapDrawing cachedDrawing;
    private BuildReceipt latest;
    private NBTTagCompound archived;
    private boolean read;

    SiteData(UUID owner, UUID team, ForgeDirection front, int dimension, int x, int y, int z) {
        this.owner = owner;
        this.team = team;
        this.front = this.face = horizontal(front);
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    private static ForgeDirection horizontal(ForgeDirection f) {
        if (f == ForgeDirection.UNKNOWN || f.offsetY != 0) throw new IllegalArgumentException("Invalid front");
        return f;
    }

    int floor() {
        return FLOORS[floorIndex];
    }

    int cap() {
        return CAPS[powerIndex];
    }

    void nextFloor() {
        floorIndex = (floorIndex + 1) % FLOORS.length;
    }

    void nextPower() {
        powerIndex = (powerIndex + 1) % CAPS.length;
    }

    /** Check counters before certifying a child, since that operation can also write to the new controller. */
    boolean canAccept() {
        return order != null && order.state() == BuildOrder.State.INSPECTION
            && count < Long.MAX_VALUE - 1
            && !job.equals(completed)
            && (latest == null || latest.totalEU <= Long.MAX_VALUE - order.spentEU());
    }

    boolean acceptVerified() {
        if (!canAccept() || !order.accept(true)) return false;
        latest = BuildReceipt.after(order, latest);
        archived = null;
        read = false;
        completed = job;
        ++count;
        return true;
    }

    CompletionView completion() {
        if (!fault.isEmpty() || order != null
            && (order.pending() != null || order.state() == BuildOrder.State.REVIEW || order.closed() && !released))
            return null;
        return new CompletionView(count, latest, latest != null && job.equals(latest.job), latest != null && !read);
    }

    boolean acknowledge(UUID expected) {
        CompletionView view = completion();
        if (view == null || !view.unread || !view.latest.job.equals(expected)) return false;
        read = true;
        return true;
    }

    void reset() {
        if (order == null || !released || !order.closed()) throw new IllegalStateException("Plan still active");
        // Keep one verified journal, not a chain of previous saves. Cancellation cannot replace it.
        if (latest != null && latest.job.equals(job)) archived = base();
        job = UUID.randomUUID();
        floorIndex = powerIndex = 0;
        automatic = true;
        released = false;
        face = front;
        type = Type.CROWN;
        order = null;
        strain = null;
    }

    FlytrapDrawing drawing() {
        Facing orientation = Facing.valueOf(face.name());
        // Cache immutable geometry only. World, warehouse and permission observations must always be fresh.
        if (cachedDrawing == null || cachedDrawing.type != type || cachedDrawing.facing != orientation)
            cachedDrawing = new FlytrapDrawing(type, orientation, x - 5 * front.offsetX, y, z - 5 * front.offsetZ);
        return cachedDrawing;
    }

    Map<String, Long> floors() {
        Map<String, Long> floors = new LinkedHashMap<>();
        floors.put(FlytrapDrawing.FRAME, (long) floor());
        floors.put(FlytrapDrawing.GLASS, (long) floor());
        floors.put(FlytrapDrawing.STEM, (long) floor());
        return floors;
    }

    BuildPlan plan(FlytrapDrawing drawing, UUID store, UUID network, long reused, FlytrapStrain mother) {
        if ((type == Type.CHILD) != (mother != null) || (mother != null && (!nursery || !mother.facing()
            .name()
            .equals(
                front.getOpposite()
                    .name())))) {
            throw new IllegalArgumentException("Drawing does not match the mother");
        }
        return new BuildPlan(
            job,
            team,
            owner,
            store,
            network,
            dimension,
            x,
            y,
            z,
            type.key,
            FlytrapDrawing.VERSION,
            drawing.facing.name()
                .toLowerCase(Locale.ROOT),
            drawing.steps,
            reused,
            FlytrapDrawing.STEP_EU,
            cap(),
            floors(),
            automatic,
            front.name() + "/" + nursery + "/" + (mother == null ? "-" : mother.profile()));
    }

    NBTTagCompound save() {
        NBTTagCompound tag = base();
        if (latest != null) {
            tag.setInteger("version", WITH_RECEIPT);
            tag.setBoolean("receiptRead", read);
            tag.setLong("tracked", latest.tracked);
            tag.setLong("activeTicks", latest.totalTicks);
            tag.setLong("spentEU", latest.totalEU);
            if (archived != null) tag.setTag("accepted", archived.copy());
        }
        return tag;
    }

    private NBTTagCompound base() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", BASE);
        tag.setInteger("dimension", dimension);
        tag.setInteger("x", x);
        tag.setInteger("y", y);
        tag.setInteger("z", z);
        tag.setString("owner", owner.toString());
        tag.setString("team", team.toString());
        tag.setString("front", front.name());
        tag.setString("face", face.name());
        tag.setString("drawing", type.key);
        tag.setInteger("drawingVersion", FlytrapDrawing.VERSION);
        tag.setInteger("floor", floor());
        tag.setInteger("power", cap());
        tag.setBoolean("automatic", automatic);
        tag.setBoolean("nursery", nursery);
        tag.setLong("controls", controls);
        tag.setString("job", job.toString());
        tag.setLong("completions", count);
        if (completed != null) tag.setString("lastCompleted", completed.toString());
        tag.setString("fault", fault);
        tag.setBoolean("hasOrder", order != null);
        if (order != null) {
            tag.setString("store", order.plan.store.toString());
            tag.setString("network", order.plan.network.toString());
            tag.setLong("reused", order.plan.reused);
            tag.setString("digest", order.plan.digest);
            tag.setString("ledger", order.save());
            tag.setBoolean("released", released);
            if (strain != null) {
                tag.setString("mother", strain.parent.toString());
                tag.setString("delivery", strain.delivery.toString());
                tag.setBoolean("leaves", strain.leaves());
                tag.setBoolean("spare", strain.spare());
            }
        }
        return tag;
    }

    private static int option(int[] values, int n) {
        for (int i = 0; i < values.length; i++) if (values[i] == n) return i;
        throw new IllegalArgumentException("Unknown construction budget");
    }

    static SiteData readAt(NBTBase raw, int x, int y, int z) {
        SiteData restored = read(raw);
        if (restored.x != x || restored.y != y || restored.z != z) throw new IllegalArgumentException("Moved site");
        return restored;
    }

    static SiteData read(NBTBase raw) {
        return read(raw, true);
    }

    private static SiteData read(NBTBase raw, boolean allowReceipt) {
        if (!(raw instanceof NBTTagCompound)) throw new IllegalArgumentException("Unknown construction record");
        NBTTagCompound tag = (NBTTagCompound) raw;
        int version = tag.getInteger("version");
        if ((version != BASE && !(allowReceipt && version == WITH_RECEIPT))
            || tag.getInteger("drawingVersion") != FlytrapDrawing.VERSION)
            throw new IllegalArgumentException("Unknown drawing or terminal version");
        SiteData data = new SiteData(
            UUID.fromString(tag.getString("owner")),
            UUID.fromString(tag.getString("team")),
            ForgeDirection.valueOf(tag.getString("front")),
            tag.getInteger("dimension"),
            tag.getInteger("x"),
            tag.getInteger("y"),
            tag.getInteger("z"));
        data.face = horizontal(ForgeDirection.valueOf(tag.getString("face")));
        data.type = Type.of(tag.getString("drawing"));
        data.floorIndex = option(FLOORS, tag.getInteger("floor"));
        data.powerIndex = option(CAPS, tag.getInteger("power"));
        data.automatic = tag.getBoolean("automatic");
        data.nursery = tag.getBoolean("nursery");
        data.controls = tag.getLong("controls");
        data.job = UUID.fromString(tag.getString("job"));
        data.count = tag.getLong("completions");
        if (data.count > 0) data.completed = UUID.fromString(tag.getString("lastCompleted"));
        data.fault = tag.getString("fault");
        if (tag.getBoolean("hasOrder")) {
            FlytrapDrawing drawing = data.drawing();
            if (data.type == Type.CHILD) {
                data.strain = new FlytrapStrain(
                    UUID.fromString(tag.getString("mother")),
                    UUID.fromString(tag.getString("delivery")),
                    Facing.valueOf(
                        data.front.getOpposite()
                            .name()),
                    tag.getBoolean("leaves"),
                    tag.getBoolean("spare"));
            }
            BuildPlan plan = data.plan(
                drawing,
                UUID.fromString(tag.getString("store")),
                UUID.fromString(tag.getString("network")),
                tag.getLong("reused"),
                data.strain);
            if (plan.additions() == 0 || data.strain != null && plan.reused != 0)
                throw new IllegalArgumentException("Invalid bill of materials");
            data.order = BuildOrder.restore(plan, tag.getString("ledger"));
            data.released = tag.getBoolean("released");
            if (data.released && !data.order.closed()) throw new IllegalArgumentException("Released live site");
        }
        boolean finished = data.order != null && data.order.state() == BuildOrder.State.ACCEPTED;
        if (version == WITH_RECEIPT) data.restoreReceipt(tag, finished);
        if (data.count < 0 || data.count == Long.MAX_VALUE
            || data.controls <= 0
            || data.controls >= Long.MAX_VALUE - 4
            || finished != data.job.equals(data.completed)
            || !tag.equals(data.save())) {
            throw new IllegalArgumentException("Inconsistent terminal state");
        }
        return data;
    }

    private void restoreReceipt(NBTTagCompound tag, boolean current) {
        SiteData proof = current ? this : read(tag.getTag("accepted"), false);
        if (proof.order == null || !proof.job.equals(completed)
            || proof.count != count
            || !current && (!proof.released || !proof.fault.isEmpty())
            || !owner.equals(proof.owner)
            || !team.equals(proof.team)
            || front != proof.front
            || nursery != proof.nursery
            || dimension != proof.dimension
            || x != proof.x
            || y != proof.y
            || z != proof.z) throw new IllegalArgumentException("Construction receipt belongs to a different site");
        latest = BuildReceipt
            .restore(proof.order, tag.getLong("tracked"), tag.getLong("activeTicks"), tag.getLong("spentEU"));
        // All three current drawings use the same fixed energy per paid step.
        if (latest.tracked > count || latest.totalEU % FlytrapDrawing.STEP_EU != 0
            || latest.totalTicks != latest.totalEU / FlytrapDrawing.STEP_EU
            || (latest.totalTicks - latest.activeTicks + MAX_PAID_CELLS - 1) / MAX_PAID_CELLS > latest.tracked - 1)
            throw new IllegalArgumentException("Impossible construction history");
        read = tag.getBoolean("receiptRead");
        if (!current) archived = proof.base();
    }
}
