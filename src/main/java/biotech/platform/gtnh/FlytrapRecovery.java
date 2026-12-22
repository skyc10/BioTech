package biotech.platform.gtnh;

import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.storage.MapStorage;

import biotech.platform.gtnh.order.ItemStackTag;

/**
 * Evidence for forced removals or cancelled item spawns, stored under world/data. Never automatically replay a
 * cancelled spawn: a different mod might already have routed its contents elsewhere.
 */
public final class FlytrapRecovery extends WorldSavedData {

    private NBTTagCompound record = new NBTTagCompound();

    public FlytrapRecovery(String name) {
        super(name);
    }

    static String retain(MapStorage storage, String location, String batch, FlytrapState controller,
        ItemStack refused) {
        String key = "biotech_recovery_" + UUID.randomUUID();
        FlytrapRecovery file = new FlytrapRecovery(key);
        file.record.setInteger("version", 1);
        file.record.setString("location", location);
        file.record.setString("batchId", batch);
        if (controller.team != null) file.record.setString("team", controller.team.toString());
        if (refused == null) {
            // An invalid controller cannot be processed or dropped as new items.
            controller.write(file.record);
        } else {
            // Record just this stack, never earlier successful transfers or a new copy of the input order.
            file.record.setTag("unconfirmedDrop", ItemStackTag.save(refused));
        }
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
        for (String key : record.func_150296_c()) {
            tag.setTag(
                key,
                record.getTag(key)
                    .copy());
        }
    }
}
