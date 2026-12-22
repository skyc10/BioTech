package biotech.platform.gtnh.corridor;

import java.util.UUID;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.storage.MapStorage;

/** Evidence only. No running station consults this record, including at the old location. */
public final class CorridorRecovery extends WorldSavedData {

    private NBTTagCompound record = new NBTTagCompound();

    public CorridorRecovery(String name) {
        super(name);
    }

    static String retain(MapStorage storage, String location, NBTBase contents) {
        String key = "biotech_corridor_recovery_" + UUID.randomUUID();
        CorridorRecovery file = new CorridorRecovery(key);
        file.record.setInteger("version", 1);
        file.record.setString("location", location);
        file.record.setTag(CorridorTile.KEY, contents.copy());
        storage.setData(key, file);
        file.markDirty();
        return key;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        record = (NBTTagCompound) tag.copy();
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        for (String id : record.func_150296_c()) tag.setTag(
            id,
            record.getTag(id)
                .copy());
    }
}
