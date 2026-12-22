package biotech.platform.gtnh.planter;

import static net.minecraftforge.common.util.Constants.NBT;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import biotech.integrations.cropsnh.PlanterLeaves;

/** At most one undelivered, actual stack in the player's Forge death-persistent data. No item entity or second copy. */
final class LeafParcel {

    static final String KEY = "biotech_planter";
    private static final int VERSION = 1;
    private static final int TARGET = 8;

    private final UUID owner;
    UUID team, receipt;
    int dimension, x, y, z, delivered;
    ItemStack remaining;

    private LeafParcel(UUID owner) {
        this.owner = owner;
    }

    /** Return null without touching the original if either the format or the optional item is unavailable. */
    static LeafParcel read(EntityPlayer player) {
        NBTTagCompound root = player.getEntityData();
        if (root.hasKey(EntityPlayer.PERSISTED_NBT_TAG)
            && !root.hasKey(EntityPlayer.PERSISTED_NBT_TAG, NBT.TAG_COMPOUND)) return null;
        return decode(root.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG), player.getUniqueID());
    }

    static LeafParcel decode(NBTTagCompound persisted, UUID owner) {
        LeafParcel result = new LeafParcel(owner);
        if (!persisted.hasKey(KEY)) return result;
        NBTTagCompound data = persisted.getCompoundTag(KEY);
        if (!data.hasKey("version", NBT.TAG_INT) || data.getInteger("version") != VERSION
            || !owner.toString()
                .equals(data.getString("owner")))
            return null;
        try {
            result.team = UUID.fromString(data.getString("team"));
            result.delivered = data.getInteger("delivered");
            if (result.delivered < 0 || result.delivered > TARGET) return null;
            if (data.hasKey("held")) {
                NBTTagCompound held = data.getCompoundTag("held");
                result.receipt = UUID.fromString(held.getString("receipt"));
                result.dimension = held.getInteger("dimension");
                result.x = held.getInteger("x");
                result.y = held.getInteger("y");
                result.z = held.getInteger("z");
                if (!PlanterLeaves.PRODUCT.equals(held.getString("product"))) return null;
                result.remaining = PlanterLeaves.decode(held.getCompoundTag("stack"));
                if (result.remaining == null) return null;
            }
            return data.equals(result.encode()) ? result : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    void begin(SproutPot pot, ItemStack actual) {
        if (remaining != null || !owner.equals(pot.player.getUniqueID()) || !PlanterLeaves.leaf(actual))
            throw new IllegalStateException("Planter parcel occupied or invalid");
        if (!pot.team.equals(team)) delivered = 0;
        team = pot.team;
        dimension = pot.world.provider.dimensionId;
        x = pot.x;
        y = pot.y;
        z = pot.z;
        remaining = actual;
        receipt = UUID.randomUUID();
    }

    boolean here(SproutPot pot) {
        return owner.equals(pot.player.getUniqueID()) && team.equals(pot.team)
            && dimension == pot.world.provider.dimensionId
            && x == pot.x
            && y == pot.y
            && z == pot.z;
    }

    /** Only the first successful transfer crossing leaf eight can count, and only on a retry after refusal. */
    boolean accepted(int count, boolean retry) {
        if (remaining == null || count < 0 || count > remaining.stackSize) throw new IllegalArgumentException("Amount");
        boolean eighth = retry && delivered < TARGET && delivered + count >= TARGET;
        delivered = Math.min(TARGET, delivered + count);
        remaining.stackSize -= count;
        if (remaining.stackSize == 0) remaining = null;
        return eighth;
    }

    void save(EntityPlayer player) {
        if (!owner.equals(player.getUniqueID())) throw new IllegalArgumentException("Wrong parcel owner");
        NBTTagCompound root = player.getEntityData();
        NBTTagCompound persisted = root.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        persisted.setTag(KEY, encode());
        root.setTag(EntityPlayer.PERSISTED_NBT_TAG, persisted);
    }

    NBTTagCompound encode() {
        NBTTagCompound data = new NBTTagCompound();
        data.setInteger("version", VERSION);
        data.setString("owner", owner.toString());
        data.setString("team", team.toString());
        data.setInteger("delivered", delivered);
        if (remaining != null) {
            NBTTagCompound held = new NBTTagCompound();
            held.setString("product", PlanterLeaves.PRODUCT);
            held.setString("receipt", receipt.toString());
            held.setInteger("dimension", dimension);
            held.setInteger("x", x);
            held.setInteger("y", y);
            held.setInteger("z", z);
            held.setTag("stack", PlanterLeaves.encode(remaining));
            data.setTag("held", held);
        }
        return data;
    }
}
