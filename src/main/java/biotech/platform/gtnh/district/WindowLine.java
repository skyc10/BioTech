package biotech.platform.gtnh.district;

import static biotech.content.gtnh.foundry.FoundryRecipes.WINDOW;
import static biotech.platform.gtnh.district.WindowPorts.capacity;
import static biotech.platform.gtnh.district.WindowPorts.extractable;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.district.WindowBill;
import biotech.core.industry.district.WindowOrder;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/** A compass asks for one physical transfer. The two GT machines keep their own progress, fluids and power. */
public final class WindowLine {

    private static boolean busy;
    private final WindowPorts ports;
    private final WindowBill bill = new WindowBill(Works.stack("biotech:ring_window"));
    private final MTEBasicMachineWithRecipe cutter, maker;
    private final FluidStack water, solder;

    private WindowLine(WindowPorts ports) {
        this.ports = ports;
        cutter = ports.cutter;
        maker = ports.maker;
        water = tank(cutter);
        solder = tank(maker);
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!WINDOW.equals(name) || player == null
            || player.getHeldItem() == null
            || player.getHeldItem()
                .getItem() != Items.compass)
            return false;
        if (busy || !InteractionAccess.online(world, player)) return true;
        busy = true;
        try {
            WindowPorts ports = new WindowPorts((WorldServer) world, x, y, z, (EntityPlayerMP) player, team, ledger);
            String issue = ports.open();
            player.addChatMessage(issue != null ? message(issue) : new WindowLine(ports).operate());
        } catch (RuntimeException | LinkageError failure) {
            LogManager.getLogger("biotech")
                .error("Check both GT machines and both window buses at {},{},{}", x, y, z, failure);
            player.addChatMessage(message("review"));
        } finally {
            busy = false;
        }
        return true;
    }

    private static ChatComponentTranslation message(String key, Object... args) {
        return new ChatComponentTranslation("biotech.window." + key, args);
    }

    private static FluidStack tank(MTEBasicMachineWithRecipe machine) {
        return machine.getFillableStack() == null ? null
            : machine.getFillableStack()
                .copy();
    }

    private static boolean correct(FluidStack fluid, FluidStack type, int capacity) {
        return fluid == null
            || fluid.tag == null && type.isFluidEqual(fluid) && fluid.amount > 0 && fluid.amount <= capacity;
    }

    private static boolean idle(MTEBasicMachineWithRecipe machine, FluidStack fluid) {
        if (machine.mProgresstime != 0 || machine.mMaxProgresstime != 0
            || machine.mEUt != 0
            || machine.mStuttering
            || machine.getBaseMetaTileEntity()
                .isActive()
            || machine.mOutputFluid != null
            || machine.getDrainableStack() != null
            || machine.getStackInSlot(machine.getSpecialSlotIndex()) != null) return false;
        for (ItemStack pending : machine.mOutputItems) if (pending != null) return false;
        return fluid == null ? machine.getFillableStack() == null
            : fluid.isFluidStackIdentical(machine.getFillableStack());
    }

    private static boolean empty(MTEBasicMachineWithRecipe machine) {
        for (int i = 0; i < machine.mInputSlotCount; ++i)
            if (machine.getStackInSlot(machine.getInputSlot() + i) != null) return false;
        return true;
    }

    private static boolean plain(MetaTileEntity device, int slot, ItemStack item) {
        return item.getItem() != null && item.stackSize > 0
            && !item.hasTagCompound()
            && item.stackSize <= Math.min(item.getMaxStackSize(), device.getStackSizeLimit(slot, item));
    }

    /** Reject unexpected contents even in the extra output slots of higher-tier cutters. */
    private static int output(MTEBasicMachineWithRecipe machine, ItemStack expected) {
        int count = 0;
        for (int i = 0; i < machine.mOutputItems.length; i++) {
            int slot = machine.getOutputSlot() + i;
            ItemStack item = machine.getStackInSlot(slot);
            if (item == null) continue;
            if (!plain(machine, slot, item) || !expected.isItemEqual(item) || !extractable(machine, slot, item, EAST))
                return -1;
            count = Math.addExact(count, item.stackSize);
        }
        return count;
    }

    private static boolean bus(MTEHatchInputBus bus, ForgeDirection face, ItemStack... allowed) {
        for (int i = 0; i < bus.getSizeInventory(); i++) {
            ItemStack item = bus.getStackInSlot(i);
            if (item == null) continue;
            if (!bus.isValidSlot(i) || !plain(bus, i, item) || !extractable(bus, i, item, face)) return false;
            boolean found = false;
            for (ItemStack sample : allowed) if (sample.isItemEqual(item)) found = true;
            if (!found) return false;
        }
        return true;
    }

    private boolean clean() {
        return bus(ports.stock, WEST, bill.glass, bill.frame, bill.sensor, bill.screen)
            && bus(ports.receiver, EAST, bill.window);
    }

    private int destination() {
        MTEHatchInputBus receiver = ports.receiver;
        for (int i = 0; i < receiver.getSizeInventory(); ++i) {
            if (!receiver.isValidSlot(i)) continue;
            ItemStack item = receiver.getStackInSlot(i);
            if (extractable(receiver, i, bill.window, EAST)
                && capacity(receiver, i, bill.window, EAST) > (item == null ? 0 : item.stackSize)) return i;
        }
        return -1;
    }

    private static BusPlan slots(MTEBasicMachineWithRecipe machine) {
        int end = machine.getOutputSlot() + machine.mOutputItems.length;
        return new BusPlan(machine, slot -> slot >= machine.getInputSlot() && slot < end);
    }

    private boolean recipes(WindowOrder step) {
        return bill.matches(
            cutter.maxEUInput(),
            maker.maxEUInput(),
            step == WindowOrder.CUT ? water : null,
            step == WindowOrder.ASSEMBLE ? solder : null);
    }

    private static boolean accepts(MTEBasicMachineWithRecipe machine, ItemStack result, ItemStack... inputs) {
        for (int i = 0; i < inputs.length; ++i)
            if (capacity(machine, machine.getInputSlot() + i, inputs[i], WEST) < inputs[i].stackSize) return false;
        return result.stackSize <= machine.getStackSizeLimit(machine.getOutputSlot(), result)
            && result.stackSize <= result.getMaxStackSize()
            && extractable(machine, machine.getOutputSlot(), result, EAST);
    }

    private boolean linked(WindowOrder step) {
        return ports.connected() && idle(cutter, water) && idle(maker, solder) && clean() && recipes(step);
    }

    private WindowOrder order(int slot) {
        return WindowOrder.next(
            idle(cutter, water) && idle(maker, solder) && empty(cutter) && empty(maker),
            output(cutter, bill.plates),
            bill.plates.stackSize,
            output(maker, bill.window),
            slot >= 0);
    }

    private boolean ready(WindowOrder step, int slot) {
        if (!linked(step) || destination() != slot || order(slot) != step) return false;
        if (step == WindowOrder.CUT) return accepts(cutter, bill.plates, bill.glass);
        return step != WindowOrder.ASSEMBLE || accepts(maker, bill.window, bill.parts());
    }

    private ChatComponentTranslation operate() {
        if (!bill.available()) return message("recipe");
        if (!correct(water, bill.water, cutter.getCapacity()) || !correct(solder, bill.solder, maker.getCapacity()))
            return message("fluid");
        if (!clean()) return message("mixed");
        int slot = destination();
        WindowOrder step = order(slot);
        if (step == WindowOrder.BUSY) return message("busy");
        if (step == WindowOrder.MIXED) return message("mixed");
        if (step == WindowOrder.BLOCKED) return message("blocked");
        if (step == WindowOrder.CUT && (water == null || water.amount < bill.water.amount))
            return message("water", bill.water.amount);
        if (step == WindowOrder.ASSEMBLE && (solder == null || solder.amount < bill.solder.amount))
            return message("solder", bill.solder.amount);
        if (!recipes(step)) return message("recipe");

        BusPlan stock = new BusPlan(ports.stock, ports.stock::isValidSlot);
        BusPlan receiver = new BusPlan(ports.receiver, ports.receiver::isValidSlot);
        WindowTransfer tx = new WindowTransfer(stock, slots(cutter), slots(maker), receiver);
        ChatComponentTranslation done;
        switch (step) {
            case CUT:
                if (!tx.cut(bill.glass, cutter.getInputSlot(), (i, item) -> capacity(cutter, i, item, WEST)))
                    return message("glass");
                done = message("cut", bill.plates.stackSize);
                break;
            case ASSEMBLE:
                if (!tx.assemble(
                    bill.plates,
                    bill.parts(),
                    maker.getInputSlot(),
                    (i, item) -> capacity(maker, i, item, WEST))) return message("parts");
                done = message("assemble");
                break;
            case DELIVER:
                if (!tx.deliver(bill.window, slot, (i, item) -> capacity(ports.receiver, i, item, EAST)))
                    return message("blocked");
                done = message("delivered", receiver.count(bill.window));
                break;
            default:
                return message("busy");
        }
        if (!tx.commit(() -> ready(step, slot), () -> linked(step))) return message("changed");
        ports.remember(step);
        return done;
    }
}
