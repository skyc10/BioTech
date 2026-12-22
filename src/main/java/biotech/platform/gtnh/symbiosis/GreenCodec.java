package biotech.platform.gtnh.symbiosis;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraftforge.common.util.Constants.NBT;

import biotech.core.symbiosis.GreenMilestones;

/**
 * One team's introductory task evidence. The ledger owns the outer UUID key and keeps the original NBT if a
 * record cannot be read. A missing section in an older ledger is handled by that ledger's migration.
 */
public final class GreenCodec {

    private GreenCodec() {}

    public static NBTTagCompound write(GreenMilestones value) {
        if (value == null) throw new IllegalArgumentException("Missing green milestones");
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", GreenMilestones.VERSION);
        tag.setString("team", value.team.toString());

        Map<String, String> proofs = value.evidence();
        NBTTagCompound evidence = new NBTTagCompound();
        proofs.forEach(evidence::setString);
        tag.setInteger("evidenceCount", proofs.size());
        tag.setTag("evidence", evidence);

        Set<UUID> blocked = value.blockedOrders();
        NBTTagList orders = new NBTTagList();
        for (UUID id : blocked) {
            orders.appendTag(new NBTTagString(id.toString()));
        }
        tag.setInteger("blockedCount", blocked.size());
        tag.setTag("blocked", orders);
        return tag;
    }

    /** Unknown task keys are retained as inert evidence. Incompatible layouts fail before any state is published. */
    public static GreenMilestones read(UUID team, NBTTagCompound data) {
        if (team == null || data == null
            || !data.hasKey("team", NBT.TAG_STRING)
            || !team.toString()
                .equals(data.getString("team"))
            || !data.hasKey("version", NBT.TAG_INT)
            || !data.hasKey("evidenceCount", NBT.TAG_INT)
            || !data.hasKey("blockedCount", NBT.TAG_INT)
            || !data.hasKey("evidence", NBT.TAG_COMPOUND)
            || !data.hasKey("blocked", NBT.TAG_LIST)) {
            throw new IllegalArgumentException("Missing or mismatched green milestone record");
        }
        NBTTagCompound evidence = data.getCompoundTag("evidence");
        NBTTagList orders = data.getTagList("blocked", NBT.TAG_STRING);
        if (evidence.func_150296_c()
            .size() != data.getInteger("evidenceCount") || orders.tagCount() != data.getInteger("blockedCount")) {
            throw new IllegalArgumentException("Incomplete green task evidence or pending orders");
        }
        Map<String, String> proofs = new LinkedHashMap<>();
        for (String key : evidence.func_150296_c()) {
            if (!evidence.hasKey(key, NBT.TAG_STRING)) throw new IllegalArgumentException("Invalid proof: " + key);
            proofs.put(key, evidence.getString(key));
        }
        List<UUID> blocked = new ArrayList<>();
        for (int i = 0; i < orders.tagCount(); ++i) {
            blocked.add(UUID.fromString(orders.getStringTagAt(i)));
        }
        GreenMilestones result = GreenMilestones.restore(data.getInteger("version"), team, proofs, blocked);
        // Vanilla NBT getters accept some wrong types or silently return defaults. Reject any lossy read,
        // including missing zero counts, shortened collections, non-canonical IDs and unrecognized fields.
        if (!data.equals(write(result))) throw new IllegalArgumentException("Incompatible green milestone fields");
        return result;
    }
}
