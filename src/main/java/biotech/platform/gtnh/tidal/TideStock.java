package biotech.platform.gtnh.tidal;

import static biotech.content.gtnh.tidal.TideRecipes.TOWERS;
import static biotech.content.gtnh.tidal.TowerBill.BUSES;
import static biotech.content.gtnh.tidal.TowerBill.FRAMES;
import static biotech.content.gtnh.tidal.TowerBill.STACK;
import static biotech.content.gtnh.tidal.TowerBill.TAIL_BUSES;
import static biotech.content.gtnh.tidal.TowerBill.TAIL_FRAMES;
import static biotech.platform.gtnh.platinum.PlatinumGarden.port;
import static biotech.platform.gtnh.tidal.TideStation.tell;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.ToLongBiFunction;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import biotech.content.gtnh.tidal.TowerBill;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;

/** Moves only owned, loose facade parts. It never credits a theoretical dismantling or creates a charged cell. */
final class TideStock {

    private TideStock() {}

    static void use(World world, int x, int y, int z, EntityPlayer player, UUID team, FlytrapLedger ledger) {
        ItemStack held = player.getHeldItem();
        ItemStack hand = ItemStack.copyItemStack(held);
        if (held == null) {
            tell(player, "classic", TowerBill.CLASSIC_FRAMES, TowerBill.CLASSIC_BUSES, TowerBill.CLASSIC_GLASS);
            tell(player, "leaves", TowerBill.LEAF_FRAMES, TowerBill.LEAF_BUSES, TowerBill.LEAF_GLASS);
            tell(player, "difference", FRAMES, BUSES, TowerBill.RETURNED);
        } else if (!(held.getItem() == Items.paper && held.stackSize <= STACK)
            && !(held.getItem() == Items.shears && held.stackSize == 1)) {
                tell(player, "controls." + TOWERS);
                return;
            }
        if ((x & 15) == 0 || (x & 15) == 15) {
            tell(player, "buses");
            return;
        }
        MTEHatchInputBus source = port(world, x, y, z, player, WEST, MTEHatchInputBus.class);
        MTEHatchOutputBus output = port(world, x, y, z, player, EAST, MTEHatchOutputBus.class);
        if (source == null || output == null || output.isLocked() || output.getLockedItem() != null) {
            tell(player, "buses");
            return;
        }
        ItemStack frame = Works.stack("biotech:frame_lung");
        ItemStack bus = Works.stack("biotech:bus_lung");
        if (frame == null || bus == null || frame.isItemEqual(bus)) {
            tell(player, "fault");
            return;
        }
        BusPlan in = new BusPlan(source, i -> {
            ItemStack stack = source.getStackInSlot(i);
            return source.isValidSlot(i) && stack != null
                && stack.stackSize > 0
                && stack.stackSize <= source.getStackSizeLimit(i, stack)
                && source.getBaseMetaTileEntity()
                    .canExtractItem(i, stack, WEST.ordinal());
        });
        if (held == null) {
            long frames = in.count(frame), buses = in.count(bus);
            tell(player, "count", frames, buses, Math.max(0, FRAMES - frames), Math.max(0, BUSES - buses));
            tell(player, "controls." + TOWERS);
            return;
        }
        int slot = player.inventory.currentItem;
        boolean tail = hand.getItem() == Items.shears;
        int frames = tail ? TAIL_FRAMES : STACK * hand.stackSize, buses = tail ? TAIL_BUSES : STACK * hand.stackSize;
        BusPlan out = new BusPlan(output, output::isValidSlot);
        if (!stage(in, out, frame, bus, frames, buses, output::getStackSizeLimit)) {
            tell(player, "short", frames, buses);
            return;
        }
        BooleanSupplier ready = () -> TideStation.allowed(TOWERS, world, x, y, z, player, team, ledger)
            && player.inventory.currentItem == slot
            && player.getHeldItem() == held
            && ItemStack.areItemStacksEqual(hand, held)
            && port(world, x, y, z, player, WEST, MTEHatchInputBus.class) == source
            && port(world, x, y, z, player, EAST, MTEHatchOutputBus.class) == output
            && !output.isLocked()
            && output.getLockedItem() == null;
        if (BusPlan.commitChecked(ready, ready, () -> true, in, out)) tell(player, "moved", frames, buses);
        else tell(player, "buses");
    }

    /** Discard both detached plans if either member of a pair is short or has no destination. */
    static boolean stage(BusPlan in, BusPlan out, ItemStack frame, ItemStack bus, int frames, int buses,
        ToLongBiFunction<Integer, ItemStack> limit) {
        return in.move(out, frame, frames, i -> limit.applyAsLong(i, frame))
            && in.move(out, bus, buses, i -> limit.applyAsLong(i, bus));
    }
}
