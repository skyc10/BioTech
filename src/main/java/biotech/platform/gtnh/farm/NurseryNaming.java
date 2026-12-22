package biotech.platform.gtnh.farm;

import java.util.UUID;
import java.util.regex.Pattern;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.common.util.FakePlayer;

import biotech.core.farm.NamedLot;
import biotech.platform.gtnh.farm.NurseryView.Group;

/** Reads the acting player's own inventory. The team ledger separately requires a matching first harvest. */
public final class NurseryNaming {

    // At most 36 seed stacks: 36 vanilla slots + one Backhand slot - the held name tag.
    private static final long MAX_SEEDS = 36L * 64;
    private static final Pattern ANVIL_COLOR = Pattern.compile("(?i)&[0-9a-fklmnorqzvu#]");

    public enum Failure {
        SURVIVAL,
        TAG,
        NAME,
        UNKNOWN,
        EMPTY,
        MULTIPLE,
        SMALL
    }

    public static final class Result {

        public final NamedLot lot;
        public final Failure failure;

        private Result(NamedLot lot, Failure failure) {
            this.lot = lot;
            this.failure = failure;
        }
    }

    private NurseryNaming() {}

    public static NamedLot inspect(EntityPlayer player) {
        return examine(player).lot;
    }

    public static Result examine(EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP) || player instanceof FakePlayer
            || player.worldObj == null
            || player.worldObj.isRemote
            || !player.isEntityAlive()
            || player.capabilities.isCreativeMode
            || ((EntityPlayerMP) player).theItemInWorldManager.getGameType() != GameType.SURVIVAL) {
            return new Result(null, Failure.SURVIVAL);
        }
        int slot = player.inventory.currentItem;
        ItemStack[] inventory = player.inventory.mainInventory;
        if (slot < 0 || slot >= inventory.length || player.getHeldItem() != inventory[slot]) {
            return new Result(null, Failure.TAG);
        }
        return examine(player.getUniqueID(), slot, inventory, player.inventory.getInventoryStackLimit());
    }

    static Result examine(UUID author, int slot, ItemStack[] inventory, int limit) {
        if (author == null || inventory == null || slot < 0 || slot >= inventory.length || limit < 1) {
            return new Result(null, Failure.TAG);
        }
        ItemStack held = inventory[slot];
        if (held == null || held.getItem() == null
            || held.stackSize < 1
            || held.stackSize > limit
            || !"minecraft:name_tag".equals(Item.itemRegistry.getNameForObject(held.getItem()))
            || held.getItemDamage() != 0
            || held.stackSize > held.getMaxStackSize()) {
            return new Result(null, Failure.TAG);
        }
        // A 1.7.10 ContainerRepair rename writes exactly display.Name and the integer RepairCost.
        NBTTagCompound tag = held.getTagCompound();
        if (tag == null || tag.func_150296_c()
            .size() != 2
            || !tag.hasKey("display", NBT.TAG_COMPOUND)
            || !tag.hasKey("RepairCost", NBT.TAG_INT)
            || tag.getInteger("RepairCost") != 2) {
            return new Result(null, Failure.TAG);
        }
        NBTTagCompound display = tag.getCompoundTag("display");
        if (display.func_150296_c()
            .size() != 1 || !display.hasKey("Name", NBT.TAG_STRING)) {
            return new Result(null, Failure.TAG);
        }
        String name = display.getString("Name");
        if (!validName(name)) return new Result(null, Failure.NAME);
        NurseryView view = Nursery.inspect(inventory, limit);
        if (view == null || view.unscanned > 0) return new Result(null, Failure.UNKNOWN);
        if (view.groups.isEmpty()) return new Result(null, Failure.EMPTY);
        if (view.groups.size() > 1) return new Result(null, Failure.MULTIPLE);
        Group group = view.groups.get(0);
        if (group.count < 2) return new Result(null, Failure.SMALL);
        if (group.count > MAX_SEEDS) return new Result(null, Failure.UNKNOWN);
        NamedLot lot = new NamedLot(
            author,
            group.species,
            name,
            group.count,
            group.scanned,
            group.gr,
            group.ga,
            group.re);
        return new Result(lot, null);
    }

    private static boolean validName(String name) {
        return NamedLot.validName(name) && !ANVIL_COLOR.matcher(name)
            .find();
    }

    public static NBTTagCompound write(NamedLot lot) {
        if (lot == null || !validName(lot.name) || lot.count > MAX_SEEDS || lot.gr > 31 || lot.ga > 31 || lot.re > 31) {
            throw new IllegalArgumentException("Invalid GTNH nursery sample");
        }
        NBTTagCompound data = new NBTTagCompound();
        data.setInteger("version", NamedLot.VERSION);
        data.setString("author", lot.author.toString());
        data.setString("species", lot.species);
        data.setString("name", lot.name);
        data.setLong("count", lot.count);
        data.setBoolean("scanned", lot.scanned);
        data.setInteger("gr", lot.gr);
        data.setInteger("ga", lot.ga);
        data.setInteger("re", lot.re);
        return data;
    }

    /** The caller retains the original journal if the version or any field fails validation. */
    public static NamedLot read(NBTTagCompound data) {
        if (data == null || !data.hasKey("version", NBT.TAG_INT) || data.getInteger("version") != NamedLot.VERSION) {
            throw new IllegalArgumentException("Unsupported nursery record");
        }
        NamedLot lot = new NamedLot(
            UUID.fromString(data.getString("author")),
            data.getString("species"),
            data.getString("name"),
            data.getLong("count"),
            data.getBoolean("scanned"),
            data.getInteger("gr"),
            data.getInteger("ga"),
            data.getInteger("re"));
        if (!data.equals(write(lot))) throw new IllegalArgumentException("Unexpected or incomplete nursery fields");
        return lot;
    }
}
