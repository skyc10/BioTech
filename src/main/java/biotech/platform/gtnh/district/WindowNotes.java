package biotech.platform.gtnh.district;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.Constants.NBT;

import biotech.core.industry.district.WindowOrder;
import biotech.core.industry.district.WindowVisit;
import biotech.core.industry.district.WindowVisit.Status;

/** One current slip and, if needed, one complete keepsake. All fields are fixed-size numbers. */
final class WindowNotes {

    static final String KEY = "biotech_window_visits";
    private static final String PERSISTED = EntityPlayer.PERSISTED_NBT_TAG;
    private static final int VERSION = 1;

    private final UUID owner;
    final WindowVisit current, keepsake;

    private WindowNotes(UUID owner, WindowVisit current, WindowVisit keepsake) {
        this.owner = owner;
        this.current = current;
        this.keepsake = keepsake;
    }

    /** Null denotes an incompatible save. Reading a blank journal does not install any tags. */
    static WindowNotes read(NBTTagCompound root, UUID owner) {
        if (owner == null || root.hasKey(PERSISTED) && !root.hasKey(PERSISTED, NBT.TAG_COMPOUND)) return null;
        NBTTagCompound persisted = root.getCompoundTag(PERSISTED);
        if (!persisted.hasKey(KEY)) return new WindowNotes(owner, null, null);
        if (!persisted.hasKey(KEY, NBT.TAG_COMPOUND)) return null;
        NBTTagCompound data = persisted.getCompoundTag(KEY);
        if (data.getInteger("version") != VERSION || !owner.equals(id(data, "owner"))) return null;
        try {
            WindowVisit current = decode(owner, data.getCompoundTag("current"));
            WindowVisit keepsake = data.hasKey("keepsake") ? decode(owner, data.getCompoundTag("keepsake")) : null;
            if (keepsake != null && (keepsake.status() != Status.COMPLETE || current.status() == Status.COMPLETE))
                return null;
            WindowNotes result = new WindowNotes(owner, current, keepsake);
            return result.encode()
                .equals(data) ? result : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    static WindowNotes append(NBTTagCompound root, UUID owner, UUID team, int dimension, int x, int y, int z, long tick,
        WindowOrder step) {
        WindowNotes prior = read(root, owner);
        if (prior == null || !inside(x, y, z) || tick < 0 || team == null) return null;
        WindowVisit next = WindowVisit.record(prior.current, owner, team, dimension, x, y, z, tick, step);
        WindowVisit old = prior.current != null && prior.current.status() == Status.COMPLETE ? prior.current
            : prior.keepsake;
        WindowNotes result = new WindowNotes(owner, next, next.status() == Status.COMPLETE ? null : old);
        NBTTagCompound persisted = root.getCompoundTag(PERSISTED);
        persisted.setTag(KEY, result.encode());
        if (!root.hasKey(PERSISTED)) root.setTag(PERSISTED, persisted);
        return result;
    }

    private static boolean inside(int x, int y, int z) {
        return x >= -30000000 && x < 30000000 && y >= 0 && y < 256 && z >= -30000000 && z < 30000000;
    }

    private static UUID id(NBTTagCompound tag, String key) {
        return new UUID(tag.getLong(key + "Most"), tag.getLong(key + "Least"));
    }

    private static void id(NBTTagCompound tag, String key, UUID id) {
        tag.setLong(key + "Most", id.getMostSignificantBits());
        tag.setLong(key + "Least", id.getLeastSignificantBits());
    }

    private static WindowVisit decode(UUID owner, NBTTagCompound tag) {
        int x = tag.getInteger("x"), y = tag.getInteger("y"), z = tag.getInteger("z");
        if (!inside(x, y, z)) throw new IllegalArgumentException("Invalid window location");
        return new WindowVisit(
            owner,
            id(tag, "team"),
            tag.getInteger("dimension"),
            x,
            y,
            z,
            tag.getLong("glass"),
            tag.getLong("plates"),
            tag.getLong("window"));
    }

    private static NBTTagCompound encode(WindowVisit visit) {
        NBTTagCompound tag = new NBTTagCompound();
        id(tag, "team", visit.team);
        tag.setInteger("dimension", visit.dimension);
        tag.setInteger("x", visit.x);
        tag.setInteger("y", visit.y);
        tag.setInteger("z", visit.z);
        tag.setLong("glass", visit.glass);
        tag.setLong("plates", visit.plates);
        tag.setLong("window", visit.window);
        return tag;
    }

    private NBTTagCompound encode() {
        NBTTagCompound data = new NBTTagCompound();
        data.setInteger("version", VERSION);
        id(data, "owner", owner);
        data.setTag("current", encode(current));
        if (keepsake != null) data.setTag("keepsake", encode(keepsake));
        return data;
    }
}
