package biotech.platform.gtnh.planter;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.Action;

import biotech.content.plan.Era;
import biotech.integrations.cropsnh.PlanterLeaves;
import biotech.platform.gtnh.planter.SproutPot.Status;

/** One single chest west of the planter. The player's parcel owns only the remainder that did not enter it. */
final class LeafDelivery {

    private LeafDelivery() {}

    static boolean pending(SproutPot pot, boolean localOnly) {
        NBTTagCompound parcel = pot.player.getEntityData()
            .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
            .getCompoundTag(LeafParcel.KEY);
        if (!parcel.hasKey("held")) return false;
        if (!localOnly) return true;
        // Route by owner and address even if the team or item changed. Only run() may validate and deliver.
        NBTTagCompound held = parcel.getCompoundTag("held");
        return pot.player.getUniqueID()
            .toString()
            .equals(parcel.getString("owner")) && held.getInteger("dimension") == pot.world.provider.dimensionId
            && held.getInteger("x") == pot.x
            && held.getInteger("y") == pot.y
            && held.getInteger("z") == pot.z;
    }

    /** Recovery is personal and needs neither the original field, dimension, chest nor team. Never grant a receipt. */
    static Status recover(SproutPot pot) {
        LeafParcel parcel = LeafParcel.read(pot.player);
        if (parcel == null) return Status.FROZEN;
        if (parcel.remaining == null) return Status.NO_PARCEL;
        ItemStack[] slots = pot.player.inventory.mainInventory;
        for (int i = 0; i < 36; i++) {
            if (slots[i] != null) continue;
            ItemStack actual = parcel.remaining;
            parcel.remaining = null;
            parcel.save(pot.player);
            slots[i] = actual;
            pot.player.inventory.markDirty();
            return Status.RECOVERED;
        }
        return Status.NO_ROOM;
    }

    static Status run(SproutPot pot) {
        LeafParcel parcel = LeafParcel.read(pot.player);
        if (parcel == null) return Status.FROZEN;
        boolean retry = parcel.remaining != null;
        if (retry && !parcel.here(pot)) return Status.ELSEWHERE;
        if (pot.ledger.evidence(pot.team, Era.LV.goal) == null) return Status.FIRST;
        if (!access(pot, retry)) return Status.PROTECTED;
        if (pot.world.getBlock(pot.x - 1, pot.y, pot.z) != Blocks.chest) return Status.RECEIVER;
        if (!pot.clicked(pot.x - 1, Action.RIGHT_CLICK_BLOCK)) return Status.PROTECTED;
        if (pot.station(false) != null || !access(pot, retry)) return Status.CHANGED;
        if (!retry && (!PlanterLeaves.sticks(pot.world.getBlock(pot.x + 1, pot.y, pot.z))
            || !pot.clicked(pot.x + 1, Action.RIGHT_CLICK_BLOCK))) return Status.PROTECTED;
        if (pot.station(false) != null || !access(pot, retry) || !same(pot, parcel)) return Status.CHANGED;
        TileEntityChest chest = receiver(pot);
        if (chest == null) return Status.RECEIVER;

        if (!retry) {
            if (!PlanterLeaves.sticks(pot.world.getBlock(pot.x + 1, pot.y, pot.z))) return Status.CHANGED;
            TileEntity tile = pot.world.getTileEntity(pot.x + 1, pot.y, pot.z);
            PlanterLeaves crop = PlanterLeaves.ready(tile);
            if (crop == null) return Status.LEAVES;
            List<ItemStack> drops = crop.collect();
            if (drops.isEmpty()) return Status.EMPTY;
            if (drops.size() != 1 || !PlanterLeaves.leaf(drops.get(0))
                || pot.station(false) != null
                || !access(pot, false)
                || receiver(pot) != chest
                || !same(pot, parcel)) {
                // Unexpected extension response or a changed field. Preserve actual drops without a story receipt.
                for (ItemStack drop : drops) {
                    pot.player.inventory.addItemStackToInventory(drop);
                    if (drop.stackSize > 0) pot.player.dropPlayerItemWithRandomChoice(drop, false);
                }
                return Status.CHANGED;
            }
            parcel.begin(pot, drops.get(0));
        }

        insert(pot, chest, parcel, retry);
        if (parcel.remaining != null) return Status.BLOCKED;
        return retry ? Status.RETRY : Status.DELIVERED;
    }

    private static boolean same(SproutPot pot, LeafParcel parcel) {
        NBTTagCompound persisted = pot.player.getEntityData()
            .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        return parcel.team == null ? !persisted.hasKey(LeafParcel.KEY)
            : persisted.getCompoundTag(LeafParcel.KEY)
                .equals(parcel.encode());
    }

    private static boolean access(SproutPot pot, boolean retry) {
        return pot.x >= -29999998
            && pot.world.checkChunksExist(pot.x - 2, pot.y, pot.z - 1, pot.x, pot.y + 1, pot.z + 1)
            && pot.editable(pot.x - 1, pot.y)
            && (retry || pot.y >= 2 && pot.editable(pot.x + 1, pot.y - 2));
    }

    private static TileEntityChest receiver(SproutPot pot) {
        int x = pot.x - 1, y = pot.y, z = pot.z;
        if (pot.world.getBlock(x, y, z) != Blocks.chest) return null;
        TileEntity tile = pot.world.getTileEntity(x, y, z);
        if (tile == null || tile.getClass() != TileEntityChest.class || tile.isInvalid()) return null;
        TileEntityChest chest = (TileEntityChest) tile;
        return chest.isUseableByPlayer(pot.player) && Blocks.chest.func_149951_m(pot.world, x, y, z) == chest ? chest
            : null;
    }

    /** Accept only an accessible vanilla chest and verify every written stack before reporting delivery. */
    private static void insert(SproutPot pot, TileEntityChest chest, LeafParcel parcel, boolean retry) {
        ItemStack actual = parcel.remaining;
        int limit = Math.min(chest.getInventoryStackLimit(), actual.getMaxStackSize());
        for (int i = 0; i < chest.getSizeInventory() && parcel.remaining != null; i++) {
            ItemStack existing = chest.getStackInSlot(i);
            if (existing != null && !PlanterLeaves.leaf(existing)) continue;
            int before = existing == null ? 0 : existing.stackSize;
            int delta = Math.min(actual.stackSize, limit - before);
            if (delta <= 0 || !chest.isItemValidForSlot(i, actual)) continue;
            ItemStack output = actual.copy();
            output.stackSize = before + delta;
            // This exact vanilla chest stores the stack before notifying neighbours. Retire that amount even
            // if a notification moves it immediately, but never claim an unverifiable story delivery.
            boolean eighth = parcel.accepted(delta, retry);
            try {
                chest.setInventorySlotContents(i, output);
            } finally {
                parcel.save(pot.player);
            }
            if (chest.isInvalid() || chest.getStackInSlot(i) != output || output.stackSize != before + delta) return;
            if (eighth) pot.ledger.aside(pot.team, Era.LV, parcel.receipt, pot.world.getTotalWorldTime());
        }
        if (parcel.remaining != null) parcel.save(pot.player);
    }
}
