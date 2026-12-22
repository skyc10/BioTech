package biotech.platform.gtnh.lotus;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import biotech.core.industry.IndustryLedger;
import biotech.core.industry.lotus.LotusPair;
import biotech.core.industry.lotus.TwinLotus;
import biotech.core.industry.lotus.TwinLotus.History;
import biotech.core.industry.lotus.TwinLotus.Organ;
import biotech.core.industry.lotus.TwinLotus.Snapshot;
import biotech.platform.gtnh.industry.IndustryArchive;
import biotech.platform.gtnh.industry.IndustryCodec;

/** One offline recovery boundary for the two organs, shared hot stock, payments and delivery receipts. */
public final class LotusArchive {

    public static final int VERSION = 1;
    private static final String KIND = "biotech:twin_lotus";

    private final TwinLotus lotus;
    private final NBTTagCompound original;
    private final String problem;

    private LotusArchive(TwinLotus lotus) {
        this.lotus = Objects.requireNonNull(lotus);
        original = null;
        problem = null;
    }

    private LotusArchive(NBTTagCompound original, RuntimeException error) {
        lotus = null;
        this.original = (NBTTagCompound) original.copy();
        problem = error.toString();
    }

    public static LotusArchive create(TwinLotus lotus) {
        return new LotusArchive(lotus);
    }

    public boolean available() {
        return original == null;
    }

    public String problem() {
        return problem;
    }

    public TwinLotus lotus() {
        if (!available()) throw new IllegalStateException(problem);
        return lotus;
    }

    public NBTTagCompound write() {
        if (!available()) return (NBTTagCompound) original.copy();
        Snapshot state = lotus.snapshot();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("kind", KIND);
        tag.setInteger("version", VERSION);
        tag.setInteger("snapshotVersion", state.version);
        tag.setString("team", state.team.toString());
        tag.setTag("contract", contract(state.pair));
        tag.setTag("furnace", organ(state.furnace));
        tag.setTag("freezer", organ(state.freezer));
        tag.setTag("ledger", IndustryCodec.writeLedger(state.pool()));
        tag.setLong("capacity", state.capacity);
        tag.setLong("energy", state.energy);
        tag.setLong("tick", state.tick);
        tag.setLong("spent", state.spent);
        tag.setBoolean("uncertain", state.uncertain);
        NBTTagCompound credit = new NBTTagCompound();
        state.credit.forEach((job, amount) -> credit.setLong(job.toString(), amount));
        tag.setTag("credit", credit);
        NBTTagCompound worked = new NBTTagCompound();
        for (String node : state.worked) worked.setBoolean(node, true);
        tag.setTag("worked", worked);
        IndustryArchive.seal(tag);
        return tag;
    }

    /** Pin both operations even when no batch is active. Never build a catalog or grant research from this tag. */
    static NBTTagCompound contract(LotusPair pair) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("pair", pair.id);
        tag.setInteger("heat", pair.minimumHeat);
        tag.setString("hot", pair.hot.id);
        tag.setString("cooled", pair.cooled.id);
        tag.setTag("furnace", IndustryCodec.operation(pair.furnace.operations.get(0)));
        tag.setTag("freezer", IndustryCodec.operation(pair.freezer.operations.get(0)));
        return tag;
    }

    private static NBTTagCompound organ(Organ organ) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("machine", organ.machine.toString());
        tag.setString("receipt", organ.receipt.toString());
        return tag;
    }

    private static Organ readOrgan(NBTTagCompound tag) {
        return new Organ(UUID.fromString(tag.getString("machine")), UUID.fromString(tag.getString("receipt")));
    }

    /**
     * The server supplies a freshly verified pair, site limits and original-machine history. Even on success the
     * recovered pair stays disconnected until the caller checks the actual site. Failed records are read-only.
     */
    public static LotusArchive read(NBTTagCompound root, UUID expectedTeam, LotusPair verified, History history,
        long expectedPeak, long expectedCapacity) {
        Objects.requireNonNull(root);
        try {
            if (!KIND.equals(root.getString("kind")) || root.getInteger("version") != VERSION
                || root.getInteger("snapshotVersion") != TwinLotus.VERSION) {
                throw new IllegalArgumentException("Unknown lotus archive");
            }
            if (!expectedTeam.toString()
                .equals(root.getString("team")) || verified == null
                || !contract(verified).equals(root.getCompoundTag("contract"))) {
                throw new IllegalArgumentException("Wrong team or unverified lotus pair");
            }
            IndustryLedger.Snapshot pool = IndustryCodec.readSnapshot(root.getCompoundTag("ledger"));
            if (pool.peakLimit != expectedPeak || root.getLong("capacity") != expectedCapacity) {
                throw new IllegalArgumentException("Changed lotus site limits");
            }
            NBTTagCompound amounts = root.getCompoundTag("credit");
            Map<UUID, Long> credit = new HashMap<>();
            for (String key : amounts.func_150296_c()) {
                if (credit.put(UUID.fromString(key), amounts.getLong(key)) != null)
                    throw new IllegalArgumentException("Repeated partial debit");
            }
            Set<String> worked = new HashSet<>(
                root.getCompoundTag("worked")
                    .func_150296_c());
            Snapshot saved = new Snapshot(
                verified,
                expectedTeam,
                readOrgan(root.getCompoundTag("furnace")),
                readOrgan(root.getCompoundTag("freezer")),
                pool,
                credit,
                worked,
                expectedCapacity,
                root.getLong("energy"),
                root.getLong("tick"),
                root.getLong("spent"),
                root.getBoolean("uncertain"));
            LotusArchive restored = create(TwinLotus.restore(saved, verified, history));
            // Reject coerced types, missing default fields, extra data and corruption without updating the source.
            if (!root.equals(restored.write())) throw new IllegalArgumentException("Damaged or unknown lotus record");
            return restored;
        } catch (RuntimeException error) {
            return new LotusArchive(root, error);
        }
    }
}
