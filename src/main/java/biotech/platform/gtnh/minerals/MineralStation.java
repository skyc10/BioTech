package biotech.platform.gtnh.minerals;

import static biotech.content.gtnh.minerals.MineralPort.COLLECT;
import static biotech.content.gtnh.minerals.MineralPort.FEED;
import static biotech.content.gtnh.minerals.MineralPort.LIQUID;
import static biotech.content.gtnh.minerals.MineralPort.MAIN;
import static biotech.content.gtnh.minerals.MineralPort.REACTOR;
import static biotech.content.gtnh.minerals.MineralPort.SALT;
import static biotech.content.gtnh.minerals.MineralPort.SIDE;
import static biotech.content.gtnh.minerals.MineralPort.STOCK;
import static biotech.content.gtnh.minerals.MineralPort.SUPPLY;
import static biotech.content.gtnh.minerals.MineralPort.WASTE_IN;
import static biotech.content.gtnh.minerals.MineralPort.WASTE_OUT;
import static biotech.content.gtnh.minerals.MineralRecipes.ABYSS;
import static biotech.content.gtnh.minerals.MineralRecipes.GAIA;
import static biotech.content.gtnh.minerals.MineralRecipes.LEACHES;
import static biotech.content.gtnh.minerals.MineralRecipes.NEST;
import static biotech.content.gtnh.minerals.MineralRecipes.RECOVERIES;
import static biotech.content.gtnh.minerals.MineralRecipes.VINE;
import static biotech.content.gtnh.minerals.MineralRecipes.WORLD;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.minerals.ActivationLot;
import biotech.content.gtnh.minerals.MineralRecipes.Step;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.machine.AttendedJob;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.util.GTRecipe;

/** Physical hand-offs only. GT performs every transformation, including energy, overclocks and neutron failures. */
public final class MineralStation {

    private static boolean editing;

    private enum Mode {
        BIND,
        PREVIEW,
        HANDOFF
    }

    private final MineralSite site;
    private final Mode mode;
    private final List<BusPlan> plans = new ArrayList<>();
    private final List<MineralLiquid> fluids = new ArrayList<>();
    private BooleanSupplier machineReady = () -> true;

    private MineralStation(MineralSite site, Mode mode) {
        this.site = site;
        this.mode = mode;
    }

    private static boolean supported(String name) {
        return VINE.equals(name) || GAIA.equals(name) || NEST.equals(name) || WORLD.equals(name) || ABYSS.equals(name);
    }

    /** Read-only commissioning. The job retains only the checked site, never this attempt's plans or recipe. */
    public static AttendedJob prepare(String name, WorldServer world, int x, int y, int z, EntityPlayerMP owner,
        UUID team, FlytrapLedger ledger) {
        if (!supported(name) || editing
            || team == null
            || ledger == null
            || !InteractionAccess.online(world, owner)
            || owner.capabilities.isCreativeMode
            || owner.openContainer != owner.inventoryContainer) return null;
        ItemStack torch = owner.getHeldItem();
        if (torch == null || torch.getItem() != Item.getItemFromBlock(Blocks.redstone_torch)
            || torch.getItemDamage() != 0
            || torch.hasTagCompound()
            || torch.stackSize < 1
            || torch.stackSize > 64) return null;
        editing = true;
        try {
            MineralSite site = new MineralSite(name, world, x, y, z, owner, team, ledger);
            if (!site.connected() || !"bound".equals(new MineralStation(site, Mode.BIND).operate(name))
                || !site.connected()) return null;
            site.pin();
            return () -> attempt(name, site);
        } catch (RuntimeException | LinkageError failure) {
            LogManager.getLogger("biotech")
                .error("Could not bind mineral station {}", name, failure);
            return null;
        } finally {
            editing = false;
        }
    }

    private static AttendedJob.Step attempt(String name, MineralSite site) {
        if (editing) return AttendedJob.Step.STOP;
        editing = true;
        try {
            if (site.waitingForOperator()) return AttendedJob.Step.WAIT;
            if (!site.connected()) return AttendedJob.Step.STOP;
            String result = new MineralStation(site, Mode.HANDOFF).operate(name);
            if (result == null) return AttendedJob.Step.SENT;
            switch (result) {
                case "busy":
                case "stock":
                case "space":
                case "liquid":
                case "waste":
                    return site.connected() ? AttendedJob.Step.WAIT : AttendedJob.Step.STOP;
                default:
                    return AttendedJob.Step.STOP;
            }
        } catch (RuntimeException | LinkageError failure) {
            LogManager.getLogger("biotech")
                .error("Stopping mineral station {}", name, failure);
            return AttendedJob.Step.STOP;
        } finally {
            editing = false;
        }
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!supported(name)) return false;
        if (editing || !(world instanceof WorldServer)
            || !(player instanceof EntityPlayerMP)
            || team == null
            || ledger == null
            || !InteractionAccess.online(world, player)) return true;
        ItemStack held = player.getHeldItem();
        if (held != null && (held.getItem() != Items.paper || held.getItemDamage() != 0
            || held.hasTagCompound()
            || held.stackSize < 1
            || held.stackSize > held.getMaxStackSize())) return notice(player, "hand");
        editing = true;
        try {
            MineralSite site = new MineralSite(
                name,
                (WorldServer) world,
                x,
                y,
                z,
                (EntityPlayerMP) player,
                team,
                ledger);
            MineralStation station = new MineralStation(site, held != null ? Mode.PREVIEW : Mode.HANDOFF);
            String result = site.connected() ? station.operate(name) : "access";
            return notice(player, result == null ? "done." + name : result);
        } catch (RuntimeException | LinkageError failure) {
            LogManager.getLogger("biotech")
                .error("Mineral transfer failed at {},{},{}", x, y, z, failure);
            return notice(player, "failed");
        } finally {
            editing = false;
        }
    }

    private static boolean notice(EntityPlayer player, String key) {
        player.addChatMessage(new ChatComponentTranslation("biotech.minerals." + key));
        return true;
    }

    private String operate(String name) {
        switch (name) {
            case GAIA:
                return leach();
            case VINE:
                return feed(false);
            case NEST:
                return collect();
            case WORLD:
                return separate();
            case ABYSS:
                return feed(true);
            default:
                throw new AssertionError(name);
        }
    }

    private BusPlan plan(MetaTileEntity device) {
        BusPlan plan = new BusPlan(device, device::isValidSlot);
        plans.add(plan);
        return plan;
    }

    private BusPlan stock(MTEHatchInputBus bus) {
        BusPlan plan = new BusPlan(bus, slot -> {
            ItemStack item = bus.getStackInSlot(slot);
            return bus.isValidSlot(slot) && item != null
                && item.getItem() != null
                && item.stackSize > 0
                && item.stackSize <= bus.getStackSizeLimit(slot, item)
                && extractable(bus, slot, item, WEST);
        });
        plans.add(plan);
        return plan;
    }

    private static boolean exposed(IGregTechTileEntity base, int slot, ForgeDirection face) {
        for (int i : base.getAccessibleSlotsFromSide(face.ordinal())) if (slot == i) return true;
        return false;
    }

    private static boolean extractable(MetaTileEntity bus, int slot, ItemStack stack, ForgeDirection face) {
        IGregTechTileEntity base = bus.getBaseMetaTileEntity();
        return exposed(base, slot, face) && base.canExtractItem(slot, stack, face.ordinal());
    }

    private static boolean move(BusPlan source, BusPlan target, MTEHatchOutputBus bus, ItemStack item, int lots) {
        return source.move(
            target,
            item,
            Math.multiplyExact(item.stackSize, lots),
            slot -> Math.min(item.getMaxStackSize(), bus.getStackSizeLimit(slot, item)));
    }

    /** Keep all four LCR coproducts together. No rich solution is released if the waste branch is full. */
    private String leach() {
        GTRecipe recipe = Step.LEACH.inspect();
        if (recipe == null) return "recipe";
        MTEHatchInputBus in = site.at(STOCK, MTEHatchInputBus.class);
        MTEHatchOutputBus out = site.at(MAIN, MTEHatchOutputBus.class);
        MTEHatchInput rich = site.at(SUPPLY, MTEHatchInput.class);
        MTEHatchOutput solution = site.at(LIQUID, MTEHatchOutput.class);
        MTEHatchInput waste = site.at(WASTE_IN, MTEHatchInput.class);
        MTEHatchOutput drain = site.at(WASTE_OUT, MTEHatchOutput.class);
        if (in == null || out == null || rich == null || solution == null || waste == null || drain == null)
            return "ports";
        if (mode == Mode.BIND) {
            int feed = recipe.mFluidOutputs[0].amount * LEACHES, residue = recipe.mFluidOutputs[1].amount * LEACHES;
            return fits(rich, solution, feed) && fits(waste, drain, residue)
                && slots(out, recipe.mOutputs.length)
                && slots(in, recipe.mOutputs.length) ? "bound" : "ports";
        }
        BusPlan source = stock(in), target = plan(out);
        for (ItemStack item : recipe.mOutputs) {
            if (source.count(item) < item.stackSize * LEACHES) return "stock";
            if (!move(source, target, out, item, LEACHES)) return "space";
        }
        fluids.add(new MineralLiquid(rich, SUPPLY.face, solution, recipe.mFluidOutputs[0], LEACHES));
        fluids.add(new MineralLiquid(waste, WASTE_IN.face, drain, recipe.mFluidOutputs[1], LEACHES));
        return commit();
    }

    /** Both feed operations use the west face of an idle GT machine. Never edit a hidden output buffer. */
    private String feed(boolean recover) {
        GTRecipe recipe = (recover ? Step.RECOVER : Step.PRECIPITATE).inspect();
        if (recipe == null) return "recipe";
        GTRecipe furnace = recover ? Step.SMELT.inspect() : null;
        ItemStack ingredient = recipe.mInputs[0].copy();
        int runs = recover ? RECOVERIES : 1;
        ingredient.stackSize = Math.multiplyExact(ingredient.stackSize, runs);
        if (recover && (furnace == null || !ItemStack.areItemStacksEqual(ingredient, furnace.mOutputs[1])))
            return "recipe";
        MTEHatchInputBus input = site.at(STOCK, MTEHatchInputBus.class);
        MTEHatchInput tank = site.at(SUPPLY, MTEHatchInput.class);
        MTEHatchOutputBus hot = recover ? site.at(SIDE, MTEHatchOutputBus.class) : null;
        if (input == null || tank == null || recover && hot == null) return "ports";
        MTEBasicMachineWithRecipe machine = site.at(recover ? REACTOR : FEED, MTEBasicMachineWithRecipe.class);
        if (machine == null) return "machine";
        if (mode == Mode.BIND) {
            int amount = recipe.mFluidInputs[0].amount * runs;
            return tank.getCapacity() >= amount && machine.getCapacity() >= amount
                && slots(input, recover ? furnace.mOutputs.length : 1)
                && (!recover || slots(hot, 1)) ? "bound" : "ports";
        }
        machineReady = () -> idle(machine) && machine.getDrainableStack() == null;
        if (!machineReady.getAsBoolean() || machine.getFillableStack() != null || !empty(machine, true)) return "busy";
        BusPlan source = stock(input);
        if (source.count(ingredient) < ingredient.stackSize) return "stock";
        if (recover) {
            ItemStack ingot = furnace.mOutputs[0];
            if (source.count(ingot) < ingot.stackSize) return "stock";
            if (!move(source, plan(hot), hot, ingot, 1)) return "space";
        }
        int slot = machine.getInputSlot();
        IGregTechTileEntity base = machine.getBaseMetaTileEntity();
        if (!exposed(base, slot, WEST) || !base.isItemValidForSlot(slot, ingredient)
            || !base.canInsertItem(slot, ingredient, WEST.ordinal())
            || !source.move(
                plan(machine),
                ingredient,
                ingredient.stackSize,
                i -> i == slot ? Math.min(ingredient.getMaxStackSize(), machine.getStackSizeLimit(i, ingredient)) : 0))
            return "input";
        fluids.add(new MineralLiquid(tank, SUPPLY.face, machine, recipe.mFluidInputs[0], runs));
        return commit();
    }

    private static boolean idle(MTEBasicMachineWithRecipe machine) {
        if (machine.mProgresstime != 0 || machine.mMaxProgresstime != 0
            || machine.mEUt != 0
            || machine.mStuttering
            || machine.mOutputFluid != null
            || machine.getBaseMetaTileEntity()
                .isActive())
            return false;
        for (ItemStack pending : machine.mOutputItems) if (pending != null) return false;
        return true;
    }

    private static boolean empty(MTEBasicMachineWithRecipe machine, boolean outputs) {
        for (int i = 0; i < machine.mInputSlotCount; i++)
            if (machine.getStackInSlot(machine.getInputSlot() + i) != null) return false;
        if (outputs) for (int i = 0; i < machine.mOutputItems.length; i++)
            if (machine.getStackInSlot(machine.getOutputSlot() + i) != null) return false;
        return true;
    }

    private String collect() {
        GTRecipe recipe = Step.PRECIPITATE.inspect();
        if (recipe == null) return "recipe";
        MTEBasicMachineWithRecipe machine = site.at(COLLECT, MTEBasicMachineWithRecipe.class);
        if (machine == null) return "machine";
        MTEHatchOutputBus out = site.at(MAIN, MTEHatchOutputBus.class);
        MTEHatchOutput solvent = site.at(LIQUID, MTEHatchOutput.class);
        if (out == null || solvent == null) return "ports";
        if (mode == Mode.BIND)
            return solvent.getCapacity() >= recipe.mFluidOutputs[0].amount && solvent.outputsLiquids() && slots(out, 1)
                ? "bound"
                : "ports";
        machineReady = () -> idle(machine) && machine.getFillableStack() == null && empty(machine, false);
        if (!machineReady.getAsBoolean()) return "busy";
        ItemStack sludge = recipe.mOutputs[0];
        BusPlan source = new BusPlan(machine, slot -> {
            ItemStack item = machine.getStackInSlot(slot);
            return slot >= machine.getOutputSlot() && slot < machine.getOutputSlot() + machine.mOutputItems.length
                && item != null
                && item.stackSize > 0
                && item.stackSize <= item.getMaxStackSize()
                && extractable(machine, slot, item, EAST);
        });
        plans.add(source);
        if (source.count(sludge) < sludge.stackSize) return "stock";
        if (!move(source, plan(out), out, sludge, 1)) return "space";
        fluids.add(new MineralLiquid(machine, EAST, solvent, recipe.mFluidOutputs[0], 1));
        return commit();
    }

    /** The activator may give radioactive waste instead. Only its three successful physical products qualify. */
    private String separate() {
        GTRecipe recipe = Step.ACTIVATE.inspect();
        if (recipe == null) return "recipe";
        MTEHatchInputBus in = site.at(STOCK, MTEHatchInputBus.class);
        MTEHatchOutputBus main = site.at(MAIN, MTEHatchOutputBus.class);
        MTEHatchOutputBus salt = site.at(SALT, MTEHatchOutputBus.class);
        MTEHatchOutputBus side = site.at(SIDE, MTEHatchOutputBus.class);
        if (in == null || main == null || salt == null || side == null) return "ports";
        if (mode == Mode.BIND) {
            return slots(in, recipe.mOutputs.length) && slots(main, 3) && slots(salt, 3) && slots(side, 1) ? "bound"
                : "ports";
        }
        BusPlan source = stock(in);
        MTEHatchOutputBus[] outlets = { main, salt, side };
        ItemStack[] goods = ActivationLot.groups(recipe.mOutputs);
        for (int i = 0; i < goods.length; i++) {
            ItemStack item = goods[i];
            if (source.count(item) < item.stackSize) return "stock";
            if (!move(source, plan(outlets[i]), outlets[i], item, 1)) return "space";
        }
        return commit();
    }

    private boolean ready(boolean placed) {
        if (!site.connected() || !machineReady.getAsBoolean()) return false;
        for (BusPlan plan : plans) if (!plan.matches(placed)) return false;
        return true;
    }

    private static boolean fits(MTEHatchInput input, MTEHatchOutput output, int amount) {
        return input.getCapacity() >= amount && output.getCapacity() >= amount && output.outputsLiquids();
    }

    /** Check permanently available positions without reading stock or counting a virtual circuit slot. */
    private static boolean slots(MetaTileEntity device, int required) {
        for (int i = 0; i < device.getSizeInventory(); i++) {
            if (device.isValidSlot(i) && --required == 0) return true;
        }
        return false;
    }

    private String commit() {
        if (mode == Mode.BIND) return "changed";
        for (int i = 0; i < fluids.size(); i++) if (!fluids.get(i)
            .ready()) return i == 0 ? "liquid" : "waste";
        if (!ready(false)) return "changed";
        if (mode == Mode.PREVIEW) return "ready";
        boolean accepted = BusPlan.commitChecked(
            () -> ready(false),
            () -> ready(true),
            () -> MineralLiquid.settle(() -> ready(true), fluids.toArray(new MineralLiquid[0])),
            plans.toArray(new BusPlan[0]));
        return accepted ? null : "changed";
    }
}
