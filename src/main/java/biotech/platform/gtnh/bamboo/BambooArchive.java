package biotech.platform.gtnh.bamboo;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import biotech.core.industry.IndustryLedger;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.industry.bamboo.BambooHarvest;
import biotech.core.industry.bamboo.BambooLayout;
import biotech.core.industry.bamboo.BambooWorkshop;
import biotech.core.industry.bamboo.BambooWorkshop.Snapshot;
import biotech.platform.gtnh.industry.IndustryArchive;
import biotech.platform.gtnh.industry.IndustryCodec;

/** One workshop per record. A bridge owns no stock, work, or energy and must be inspected again after load. */
public final class BambooArchive {

    public static final int VERSION = 1;
    private static final String KIND = "biotech:crystal_bamboo";
    private final BambooWorkshop workshop;
    private final NBTTagCompound original;
    private final String problem;

    private BambooArchive(BambooWorkshop workshop) {
        this.workshop = Objects.requireNonNull(workshop);
        original = null;
        problem = null;
    }

    private BambooArchive(NBTTagCompound original, RuntimeException failure) {
        workshop = null;
        this.original = (NBTTagCompound) original.copy();
        problem = failure.toString();
    }

    public static BambooArchive create(BambooWorkshop workshop) {
        return new BambooArchive(workshop);
    }

    public boolean available() {
        return original == null;
    }

    public String problem() {
        return problem;
    }

    public BambooWorkshop workshop() {
        if (!available()) throw new IllegalStateException(problem);
        return workshop;
    }

    public NBTTagCompound write() {
        if (!available()) return (NBTTagCompound) original.copy();
        Snapshot saved = workshop.snapshot();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", VERSION);
        tag.setString("kind", KIND);
        tag.setInteger("workshopVersion", saved.version);
        tag.setString("workshop", saved.id.toString());
        tag.setTag("layout", layout(saved.layout));
        tag.setTag("catalog", catalog(saved.catalog.values()));
        tag.setInteger("stalks", saved.stalks);
        tag.setBoolean("slicer", saved.slicer);
        tag.setLong("revision", saved.revision);
        tag.setLong("energy", saved.energy);
        tag.setLong("tick", saved.tick);
        tag.setLong("spent", saved.spent);
        if (saved.uncertain != null) tag.setString("uncertain", saved.uncertain.toString());
        tag.setTag("intake", amounts(saved.intake));
        tag.setTag("limits", amounts(saved.limits));
        NBTTagCompound credit = new NBTTagCompound();
        saved.credit.forEach((job, amount) -> credit.setLong(job.toString(), amount));
        tag.setTag("credit", credit);
        NBTTagCompound worked = new NBTTagCompound();
        for (String node : saved.worked) worked.setBoolean(node, true);
        tag.setTag("worked", worked);
        tag.setTag("ledger", IndustryCodec.writeLedger(saved.inventory()));
        IndustryArchive.seal(tag);
        return tag;
    }

    /** Supply the server's verified catalog, identity, layout and power limit. All restored bays start offline. */
    public static BambooArchive read(NBTTagCompound tag, UUID expected, BambooLayout verified, long peak,
        BambooHarvest... harvests) {
        Objects.requireNonNull(tag);
        try {
            if (tag.getInteger("version") != VERSION || !KIND.equals(tag.getString("kind"))
                || tag.getInteger("workshopVersion") != BambooWorkshop.VERSION)
                throw new IllegalArgumentException("Unknown crystal workshop format");
            if (!expected.toString()
                .equals(tag.getString("workshop")) || !layout(verified).equals(tag.getCompoundTag("layout")))
                throw new IllegalArgumentException("Foreign crystal workshop");
            if (!catalog(Arrays.asList(harvests)).equals(tag.getCompoundTag("catalog")))
                throw new IllegalArgumentException("Unverified crystal harvest");
            IndustryLedger.Snapshot inventory = IndustryCodec.readSnapshot(tag.getCompoundTag("ledger"));
            if (inventory.peakLimit != peak) throw new IllegalArgumentException("Changed crystal power limit");
            NBTTagCompound credit = tag.getCompoundTag("credit");
            Map<UUID, Long> partial = new HashMap<>();
            for (String job : credit.func_150296_c()) {
                if (partial.put(UUID.fromString(job), credit.getLong(job)) != null)
                    throw new IllegalArgumentException("Repeated crystal payment");
            }
            Snapshot saved = new Snapshot(
                tag.getInteger("workshopVersion"),
                expected,
                verified,
                tag.getInteger("stalks"),
                tag.getBoolean("slicer"),
                tag.getLong("revision"),
                tag.getLong("energy"),
                tag.getLong("tick"),
                tag.getLong("spent"),
                IndustryCodec.readAmounts(tag, "intake"),
                IndustryCodec.readAmounts(tag, "limits"),
                partial,
                tag.hasKey("uncertain") ? UUID.fromString(tag.getString("uncertain")) : null,
                new HashSet<>(
                    tag.getCompoundTag("worked")
                        .func_150296_c()),
                inventory,
                Arrays.asList(harvests));
            BambooArchive restored = create(BambooWorkshop.restore(saved, harvests));
            // Typed equality also rejects missing zeroes, extra fields and vanilla numeric coercions.
            if (!restored.write()
                .equals(tag)) throw new IllegalArgumentException("Corrupt crystal archive");
            return restored;
        } catch (RuntimeException failure) {
            return new BambooArchive(tag, failure);
        }
    }

    private static NBTTagCompound layout(BambooLayout plan) {
        NBTTagCompound layout = new NBTTagCompound();
        layout.setInteger("bench", plan.bench);
        layout.setInteger("first", plan.first);
        layout.setInteger("extra", plan.extra);
        layout.setInteger("maximum", plan.maximum);
        layout.setInteger("slicer", plan.slicer);
        layout.setInteger("bridge", plan.bridge);
        return layout;
    }

    /** Include idle programs. A matching route key cannot substitute a different selector, cost or byproduct. */
    private static NBTTagCompound catalog(Iterable<BambooHarvest> harvests) {
        NBTTagCompound program = new NBTTagCompound();
        for (BambooHarvest harvest : harvests) {
            if (program.hasKey(harvest.id)) throw new IllegalArgumentException("Duplicate crystal harvest");
            NBTTagCompound entry = new NBTTagCompound();
            entry.setString("timing", harvest.timing.name());
            entry.setTag("grow", IndustryCodec.operation(harvest.whole.operations.get(0)));
            if (harvest.sliced != null) {
                entry.setString("wafer", harvest.wafer.id);
                entry.setTag("cut", IndustryCodec.operation(harvest.sliced.operations.get(1)));
            }
            program.setTag(harvest.id, entry);
        }
        return program;
    }

    private static NBTTagList amounts(Map<Resource, Long> source) {
        Map<Resource, Long> ordered = new TreeMap<>(
            Comparator.comparing((Resource r) -> r.id)
                .thenComparing(r -> r.fluid));
        ordered.putAll(source);
        return IndustryCodec.quantities(ordered);
    }
}
