package biotech.platform.gtnh.archipelago;

import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.Locale;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.archipelago.PearlRecipes;
import biotech.content.gtnh.archipelago.RefitRecipes;
import biotech.platform.gtnh.archipelago.RefitTransfer.Status;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import biotech.platform.gtnh.platinum.PlatinumGarden;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;

/** Manual shore logistics only. No vessel, first weave, voyage or campaign receipt is inferred from a physical kit. */
public final class RefitStation {

    private static boolean busy;
    private final String id;
    private final World world;
    private final int x, y, z;
    private final EntityPlayerMP owner;
    private final UUID team;
    private final FlytrapLedger ledger;

    private RefitStation(String name, World world, int x, int y, int z, EntityPlayerMP owner, UUID team,
        FlytrapLedger ledger) {
        id = "biotech:" + name;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.owner = owner;
        this.team = team;
        this.ledger = ledger;
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        boolean dock = RefitRecipes.DOCK.equals(name);
        if (!dock && !RefitRecipes.CONCH.equals(name)) return false;
        if (busy || !(world instanceof WorldServer) || world.isRemote || !(player instanceof EntityPlayerMP))
            return true;
        busy = true;
        try {
            RefitStation station = new RefitStation(name, world, x, y, z, (EntityPlayerMP) player, team, ledger);
            String message;
            try {
                message = station.use(dock);
            } catch (RuntimeException failure) {
                LogManager.getLogger("biotech")
                    .error(
                        "Refit stopped at {},{},{} with {}. Review the local buses.",
                        x,
                        y,
                        z,
                        failure.getClass()
                            .getName());
                message = "review";
            }
            player.addChatMessage(new ChatComponentTranslation("biotech.refit." + message));
            return true;
        } finally {
            busy = false;
        }
    }

    private boolean accessible() {
        return TwinPearls.allowed(id, world, x, y, z, owner, team, ledger);
    }

    private MTEHatchInputBus input(ForgeDirection side) {
        return PlatinumGarden.port(world, x, y, z, owner, side, MTEHatchInputBus.class);
    }

    private MTEHatchOutputBus output() {
        return PlatinumGarden.port(world, x, y, z, owner, EAST, MTEHatchOutputBus.class);
    }

    private String use(boolean dock) {
        if (!accessible()) return "denied";
        String layout = dock ? "dock" : "conch";
        if (owner.getHeldItem() != null) return layout;
        if ((x & 15) == 0 || (x & 15) == 15 || dock && (z & 15) == 0) return "chunk";
        MTEHatchInputBus supply = input(WEST);
        MTEHatchOutputBus target = output();
        if (supply == null || target == null) return layout;
        ItemStack frame = PearlRecipes.frame();
        if (frame == null || frame.stackSize != 1 || frame.hasTagCompound()) return "mapping";
        BusPlan west = new BusPlan(supply, supply::isValidSlot);
        BusPlan east = new BusPlan(target, target::isValidSlot);
        Status status;
        if (dock) {
            MTEHatchInputBus berth = input(NORTH);
            if (berth == null) return layout;
            ItemStack fresh = single(supply);
            ItemStack old = single(berth);
            if (fresh == null || old == null) return "kits";
            int seat = emptySeat(berth, fresh);
            status = RefitTransfer.exchange(
                west,
                new BusPlan(berth, berth::isValidSlot),
                east,
                fresh,
                old,
                frame,
                seat,
                i -> capacity(target, i, old),
                () -> ready(supply, target, old) && input(NORTH) == berth
                    && extractable(berth, NORTH)
                    && emptySeat(berth, fresh) == seat);
        } else {
            status = RefitTransfer
                .release(west, east, frame, i -> capacity(target, i, frame), () -> ready(supply, target, frame));
        }
        return status.name()
            .toLowerCase(Locale.ROOT);
    }

    private boolean ready(MTEHatchInputBus supply, MTEHatchOutputBus target, ItemStack outgoing) {
        return accessible() && owner.getHeldItem() == null
            && input(WEST) == supply
            && output() == target
            && extractable(supply, WEST)
            && accepts(target, outgoing);
    }

    private static boolean extractable(MTEHatchInputBus bus, ForgeDirection face) {
        for (int i = 0; i < bus.getSizeInventory(); i++) {
            if (!bus.isValidSlot(i)) continue;
            ItemStack stack = bus.getStackInSlot(i);
            if (stack != null && (stack.stackSize < 1 || stack.stackSize > bus.getStackSizeLimit(i, stack)
                || !bus.getBaseMetaTileEntity()
                    .canExtractItem(i, stack, face.ordinal())))
                return false;
        }
        return true;
    }

    /** Require an unambiguous single load and exclude the virtual circuit. */
    private static ItemStack single(MTEHatchInputBus bus) {
        ItemStack found = null;
        for (int i = 0; i < bus.getSizeInventory(); i++) {
            if (!bus.isValidSlot(i) || bus.getStackInSlot(i) == null) continue;
            if (found != null) return null;
            ItemStack stack = bus.getStackInSlot(i);
            if (stack.stackSize != 1 || !stack.isItemEqual(PearlRecipes.shell()) || !stack.hasTagCompound())
                return null;
            found = stack.copy();
        }
        return found;
    }

    private static int emptySeat(MTEHatchInputBus berth, ItemStack kit) {
        for (int i = 0; i < berth.getSizeInventory(); i++) {
            if (berth.isValidSlot(i) && berth.getStackInSlot(i) == null
                && berth.getStackSizeLimit(i, kit) > 0
                && berth.getBaseMetaTileEntity()
                    .canInsertItem(i, kit, NORTH.ordinal()))
                return i;
        }
        return -1;
    }

    private static int capacity(MTEHatchOutputBus target, int index, ItemStack outgoing) {
        return accepts(target, outgoing) ? target.getStackSizeLimit(index, outgoing) : 0;
    }

    private static boolean accepts(MTEHatchOutputBus target, ItemStack outgoing) {
        ItemStack lock = target.getLockedItem();
        return lock == null || lock.isItemEqual(outgoing) && ItemStack.areItemStackTagsEqual(lock, outgoing);
    }
}
