package biotech.platform.gtnh.foundry;

import static biotech.content.gtnh.foundry.FoundryRecipes.AMBER;
import static biotech.content.gtnh.foundry.FoundryRecipes.SPINE;
import static biotech.content.gtnh.foundry.FoundryRecipes.WINDOW;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.Locale;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fluids.FluidStack;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.foundry.FoundryMaterial;
import biotech.content.plan.FlytrapDrawing;
import biotech.core.industry.foundry.StockRun;
import biotech.core.industry.foundry.StockRun.Supply;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.machine.AttendedJob;
import biotech.platform.gtnh.machine.AttendedJob.Step;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;

/** One click moves existing materials in one direction. GT alone owns progress, energy and all production. */
public final class FoundryStation {

    private enum Transfer {

        MOVED,
        INPUT,
        CHANGED,
        OUTPUT,
        SURPLUS,
        BLOCKED;

        ChatComponentTranslation issue() {
            return message(name().toLowerCase(Locale.ROOT));
        }
    }

    private static boolean busy;

    private final FoundryLine line;
    private final FoundryMaterial bill;
    private final MTEBasicMachineWithRecipe maker;
    private final BusPlan stock, machine, receiver;
    private final FluidStack tank;
    private final int missing;
    private int destination = -1;

    private FoundryStation(FoundryLine line, FoundryMaterial bill) {
        this.line = line;
        this.bill = bill;
        maker = line.maker;
        stock = new BusPlan(line.stock, line.stock::isValidSlot);
        machine = new BusPlan(
            maker,
            i -> i == maker.getOutputSlot()
                || i >= maker.getInputSlot() && i < maker.getInputSlot() + maker.mInputSlotCount);
        receiver = new BusPlan(line.receiver, line.receiver::isValidSlot);
        tank = maker.getFillableStack() == null ? null
            : maker.getFillableStack()
                .copy();
        missing = line.sample == null ? Math.toIntExact(line.demand.estimate.topUp.getOrDefault(bill.id, 0L))
            : Math
                .max(0, line.sample.stackSize * bill.product.stackSize - Math.toIntExact(receiver.count(bill.product)));
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!AMBER.equals(name) && !SPINE.equals(name) && !WINDOW.equals(name)) return false;
        if (busy || !InteractionAccess.online(world, player)) return true;
        busy = true;
        try {
            FoundryLine line = new FoundryLine(
                name,
                (WorldServer) world,
                x,
                y,
                z,
                (EntityPlayerMP) player,
                team,
                ledger);
            String issue = line.open(false);
            if (issue != null) {
                player.addChatMessage(message(issue));
                return true;
            }
            FoundryMaterial bill = FoundryMaterial.select(line.circuit, line.sample);
            boolean window = WINDOW.equals(name);
            if (bill == null || !window && !name.equals(bill.station)) {
                player.addChatMessage(new ChatComponentTranslation("biotech.project." + name + ".hint"));
            } else if (!bill.matches(line.maker.maxEUInput(), 0, null)) {
                player.addChatMessage(message("recipe"));
            } else {
                player.addChatMessage(new FoundryStation(line, bill).operate(player, window));
            }
        } catch (RuntimeException failure) {
            LogManager.getLogger("biotech")
                .error("Check foundry inventories at {},{},{}", x, y, z, failure);
            player.addChatMessage(message("review"));
        } finally {
            busy = false;
        }
        return true;
    }

    /** Only an empty, unbound construction line can be entrusted. Facades always require a held sample. */
    public static AttendedJob prepare(String name, WorldServer world, int x, int y, int z, EntityPlayerMP owner,
        UUID team, FlytrapLedger ledger) {
        if (busy || !AMBER.equals(name) && !SPINE.equals(name) || !InteractionAccess.online(world, owner)) return null;
        busy = true;
        try {
            FoundryLine line = new FoundryLine(name, world, x, y, z, owner, team, ledger);
            ItemStack torch = line.sample;
            if (torch == null || torch.getItem() != Item.getItemFromBlock(Blocks.redstone_torch)
                || torch.getItemDamage() != 0
                || torch.hasTagCompound()
                || torch.stackSize < 1
                || torch.stackSize > 64
                || line.open(true) != null
                || !line.idle()
                || !line.emptyInputs()
                || line.maker.getStackInSlot(line.maker.getOutputSlot()) != null) return null;
            FoundryMaterial material = component(name, line);
            if (material == null) return null;
            long missing = line.demand.estimate.topUp.getOrDefault(material.id, 0L);
            if (missing < 1 || !line.connected(material.id, 0)) return null;
            FoundryLine.Binding binding = new FoundryLine.Binding(line);
            // Emptying the receiver cannot silently increase the approved number of runs.
            int limit = Math.toIntExact(1 + (missing - 1) / material.product.stackSize);
            return new AttendedJob() {

                private int allowance = limit, pending;

                @Override
                public Step tryOnce() {
                    if (busy) return Step.WAIT;
                    busy = true;
                    try {
                        FoundryLine current = new FoundryLine(name, world, x, y, z, owner, team, ledger);
                        if (!current.resume(binding)) return Step.STOP;
                        FoundryMaterial part = component(name, current);
                        if (part == null) return Step.STOP;
                        if (current.demand.estimate.topUp.getOrDefault(part.id, 0L) == 0) return Step.DONE;
                        if (!current.idle() || !current.emptyInputs()) return Step.WAIT;
                        FoundryStation station = new FoundryStation(current, part);
                        ItemStack ready = current.maker.getStackInSlot(current.maker.getOutputSlot());
                        if (pending > 0) {
                            if (ready == null || ready.stackSize != pending * part.product.stackSize) return Step.STOP;
                            Transfer receipt = station.collect(ready);
                            if (receipt == Transfer.BLOCKED) return Step.WAIT;
                            if (receipt != Transfer.MOVED) return Step.STOP;
                            pending = 0;
                            return Step.SENT;
                        }
                        if (ready != null || allowance == 0) return Step.STOP;
                        StockRun run = station.plan(station.room());
                        if (run.needed > allowance) return Step.STOP;
                        if (run.runs == 0) return Step.WAIT;
                        if (!part.matches(current.maker.maxEUInput(), run.runs, station.tank)
                            || station.feed(run.runs) != Transfer.MOVED) return Step.STOP;
                        pending = run.runs;
                        allowance -= run.runs;
                        return Step.SENT;
                    } catch (RuntimeException failure) {
                        LogManager.getLogger("biotech")
                            .error("Check attended foundry at {},{},{}", x, y, z, failure);
                        return Step.STOP;
                    } finally {
                        busy = false;
                    }
                }
            };
        } catch (RuntimeException failure) {
            LogManager.getLogger("biotech")
                .warn("Cannot inspect foundry at {},{},{}", x, y, z, failure);
            return null;
        } finally {
            busy = false;
        }
    }

    private static FoundryMaterial component(String name, FoundryLine line) {
        FoundryMaterial material = FoundryMaterial.select(line.circuit, null);
        return material != null && name.equals(material.station)
            && material.binder != null
            && validTank(material, line.maker)
            && material.matches(line.maker.maxEUInput(), 0, null) ? material : null;
    }

    private ChatComponentTranslation operate(EntityPlayer player, boolean window) {
        if (window && line.demand != null) player.addChatMessage(
            message(
                "demand",
                line.demand.estimate.topUp.getOrDefault(FlytrapDrawing.FRAME, 0L),
                line.demand.estimate.topUp.getOrDefault(FlytrapDrawing.GLASS, 0L),
                line.demand.estimate.topUp.getOrDefault(FlytrapDrawing.STEM, 0L),
                line.demand.floor));
        ItemStack output = maker.getStackInSlot(maker.getOutputSlot());
        if (output != null) {
            int amount = output.stackSize;
            Transfer move = collect(output);
            return move == Transfer.MOVED
                ? message("received", label(bill.product), amount, Math.max(0, missing - amount))
                : move.issue();
        }
        if (missing == 0) return message("full");
        if (!validTank(bill, maker)) return message("tank");
        int room = room();
        StockRun run = plan(room);
        if (run.limiting >= 0) {
            player.addChatMessage(
                run.limiting == bill.parts.length ? message("binder", run.shortfall)
                    : message("missing", label(bill.parts[run.limiting]), run.shortfall, line.reserve));
        }
        if (room < bill.product.stackSize) return message("blocked");
        if (run.runs == 0 && run.limiting < 0) return message("input");
        if (run.runs > 0 && !bill.matches(maker.maxEUInput(), run.runs, tank)) return message("recipe");
        if (run.runs == 0 || window) return message("plan", label(bill.product), missing, run.needed, run.runs);
        Transfer move = feed(run.runs);
        return move == Transfer.MOVED
            ? message("loaded", run.runs, label(bill.product), bill.product.stackSize * run.runs)
            : move.issue();
    }

    private static boolean validTank(FoundryMaterial material, MTEBasicMachineWithRecipe machine) {
        FluidStack fluid = machine.getFillableStack();
        return fluid == null || material.binder != null && material.binder.isFluidEqual(fluid)
            && fluid.tag == null
            && fluid.amount > 0
            && fluid.amount <= machine.getCapacity();
    }

    private StockRun plan(int room) {
        Supply[] inputs = new Supply[bill.parts.length + (bill.binder == null ? 0 : 1)];
        for (int i = 0; i < bill.parts.length; i++) {
            ItemStack item = bill.parts[i];
            inputs[i] = new Supply(
                item.stackSize,
                Math.toIntExact(stock.count(item)),
                line.reserve,
                FoundryLine.capacity(maker, maker.getInputSlot() + i, item));
        }
        if (bill.binder != null) inputs[bill.parts.length] = new Supply(
            bill.binder.amount,
            tank == null ? 0 : tank.amount,
            0,
            maker.getCapacity());
        return new StockRun(missing, bill.product.stackSize, room, inputs);
    }

    /** Require one usable output slot. In limited mode GT itself disallows spreading an item over extra slots. */
    private int room() {
        int room = 0;
        for (int i = 0; i < line.receiver.getSizeInventory(); i++) {
            if (!line.receiver.isValidSlot(i)) continue;
            ItemStack current = line.receiver.getStackInSlot(i);
            if (current != null && !bill.product.isItemEqual(current)) continue;
            int free = FoundryLine.capacity(line.receiver, i, bill.product) - (current == null ? 0 : current.stackSize);
            if (free > room && FoundryLine.extractable(line.receiver, i, bill.product, WEST)) {
                destination = i;
                room = free;
            }
        }
        int output = Math
            .min(bill.product.getMaxStackSize(), maker.getStackSizeLimit(maker.getOutputSlot(), bill.product));
        return Math.min(room, output);
    }

    private Transfer feed(int runs) {
        for (int i = 0; i < bill.parts.length; i++) {
            ItemStack part = bill.parts[i];
            int slot = maker.getInputSlot() + i;
            if (!stock.move(
                machine,
                part,
                part.stackSize * runs,
                index -> index == slot ? FoundryLine.capacity(maker, slot, part) : 0)
                || stock.count(part) < line.reserve) return Transfer.INPUT;
        }
        int total = bill.product.stackSize * runs;
        boolean sent = BusPlan.commitChecked(
            () -> connected(0) && line.emptyInputs() && fits(total) && accepts(runs),
            () -> connected(0) && fits(total),
            () -> true,
            stock,
            machine,
            receiver);
        return sent ? Transfer.MOVED : Transfer.CHANGED;
    }

    private boolean accepts(int runs) {
        for (int i = 0; i < bill.parts.length; i++) {
            ItemStack batch = bill.parts[i].copy();
            batch.stackSize *= runs;
            if (FoundryLine.capacity(maker, maker.getInputSlot() + i, batch) < batch.stackSize) return false;
        }
        return true;
    }

    private Transfer collect(ItemStack output) {
        if (!bill.product.isItemEqual(output) || !FoundryLine.plain(maker, maker.getOutputSlot(), output))
            return Transfer.OUTPUT;
        int quantity = output.stackSize;
        if (missing == 0 || quantity - missing >= bill.product.stackSize) return Transfer.SURPLUS;
        if (room() < quantity || !machine.move(
            receiver,
            bill.product,
            quantity,
            slot -> slot == destination ? FoundryLine.capacity(line.receiver, slot, bill.product) : 0))
            return Transfer.BLOCKED;
        boolean moved = BusPlan.commitChecked(
            () -> connected(0) && line.emptyInputs() && fits(quantity),
            () -> connected(quantity) && line.emptyInputs(),
            () -> true,
            machine,
            receiver,
            stock);
        return moved ? Transfer.MOVED : Transfer.CHANGED;
    }

    private boolean fits(int amount) {
        ItemStack stack = bill.product.copy();
        stack.stackSize = amount;
        ItemStack stored = line.receiver.getStackInSlot(destination);
        return FoundryLine.extractable(maker, maker.getOutputSlot(), stack, EAST)
            && FoundryLine.extractable(line.receiver, destination, stack, WEST)
            && FoundryLine.capacity(line.receiver, destination, stack)
                >= amount + (stored == null ? 0 : stored.stackSize);
    }

    private boolean connected(int received) {
        return line.connected(bill.id, received)
            && (tank == null ? maker.getFillableStack() == null : tank.isFluidStackIdentical(maker.getFillableStack()));
    }

    private static ChatComponentTranslation label(ItemStack stack) {
        return new ChatComponentTranslation(stack.getUnlocalizedName() + ".name");
    }

    private static ChatComponentTranslation message(String key, Object... args) {
        return new ChatComponentTranslation("biotech.foundry." + key, args);
    }
}
