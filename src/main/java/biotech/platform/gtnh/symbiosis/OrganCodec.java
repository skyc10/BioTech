package biotech.platform.gtnh.symbiosis;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraftforge.common.util.Constants.NBT;

import biotech.core.symbiosis.OrganGrowth.State;

/** Supplement to one MachineRegistry plate. Ownership, work, sequence and binding remain in the plate record. */
public final class OrganCodec {

    private OrganCodec() {}

    public static NBTTagCompound write(State value) {
        if (value == null) throw new IllegalArgumentException("Missing organ growth");
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", value.version);
        tag.setString("plate", value.plate.toString());
        tag.setString("family", value.family);
        tag.setString("frame", value.frame);
        tag.setString("stage", value.stage);
        NBTTagList achievements = new NBTTagList();
        for (String id : value.achievements) {
            achievements.appendTag(new NBTTagString(id));
        }
        tag.setInteger("achievementCount", value.achievements.size());
        tag.setTag("achievements", achievements);
        tag.setBoolean("hasDisplay", value.display != null);
        if (value.display != null) tag.setString("display", value.display.toString());
        return tag;
    }

    /**
     * Call growth.restore(read(plateId, tag)) after restoring the machine registry. The registry checks the
     * display binding. Unknown logical keys round-trip unchanged and the growth rules withhold their effects.
     * An incompatible layout raises IllegalArgumentException so the ledger can retain the untouched record.
     */
    public static State read(UUID plate, NBTTagCompound data) {
        if (plate == null || data == null
            || !data.hasKey("plate", NBT.TAG_STRING)
            || !plate.toString()
                .equals(data.getString("plate"))
            || !data.hasKey("version", NBT.TAG_INT)
            || !data.hasKey("family", NBT.TAG_STRING)
            || !data.hasKey("frame", NBT.TAG_STRING)
            || !data.hasKey("stage", NBT.TAG_STRING)
            || !data.hasKey("achievementCount", NBT.TAG_INT)
            || !data.hasKey("achievements", NBT.TAG_LIST)
            || !data.hasKey("hasDisplay", NBT.TAG_BYTE)
            || (data.hasKey("display") && !data.hasKey("display", NBT.TAG_STRING))) {
            throw new IllegalArgumentException("Missing or mismatched organ growth record");
        }
        NBTTagList list = data.getTagList("achievements", NBT.TAG_STRING);
        if (list.tagCount() != data.getInteger("achievementCount")) {
            throw new IllegalArgumentException("Incomplete organ achievement list");
        }
        List<String> achievements = new ArrayList<>();
        for (int i = 0; i < list.tagCount(); ++i) {
            achievements.add(list.getStringTagAt(i));
        }
        State result = new State(
            data.getInteger("version"),
            plate,
            data.getString("family"),
            data.getString("frame"),
            data.getString("stage"),
            achievements,
            data.hasKey("display") ? UUID.fromString(data.getString("display")) : null);
        // Fail closed on missing display flags, duplicate achievement keys and other lossy reads.
        if (!data.equals(write(result))) throw new IllegalArgumentException("Incompatible organ growth fields");
        return result;
    }
}
