package biotech.platform.gtnh.bamboo;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.bamboo.BambooParts;
import biotech.content.gtnh.bamboo.BambooRecipes;
import biotech.content.gtnh.bamboo.BambooRecipes.Gas;
import biotech.content.gtnh.bamboo.BambooRecipes.Water;
import biotech.content.gtnh.bamboo.BambooSupply;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.bamboo.BambooDispatch.Reading;
import biotech.core.industry.bamboo.BambooHarvest.Outlet;
import biotech.core.industry.bamboo.BambooTillers;
import biotech.core.structure.BambooShape;
import biotech.core.structure.BambooShape.Cell;
import biotech.core.structure.BambooShape.Part;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.platinum.BusPlan;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.enums.TierEU;
import gregtech.api.interfaces.IHeatingCoil;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaPipeEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicBatteryBuffer;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTECable;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTUtility;
import gregtech.common.tileentities.machines.multi.MTEElectricBlastFurnace;

/** A synchronous transfer between existing inventories. No synthesis, reservation or energy withdrawal here. */
final class BambooLine {

    private final BambooTile desk;
    private final EntityPlayerMP actor;
    private final WorldServer world;
    private final Chunk chunk;
    private final int x, y, z;
    private final List<IMetaTileEntity> devices = new ArrayList<>();
    private final List<BusPlan> changes = new ArrayList<>();
    private final MTEHatchInputBus[] feed = new MTEHatchInputBus[3];
    private MTEHatchOutputBus store, product;
    private MTEHatchInputBus input;
    private MTEHatchInput gas;
    private MTEHatchEnergy energy;
    private MTEElectricBlastFurnace furnace;
    private MTEBasicMachine cutter;
    private IMetaTileEntity direct;
    private boolean formed, slice;
    private Reading reading;
    private String condition;

    BambooLine(BambooTile desk, EntityPlayerMP actor) {
        this.desk = desk;
        this.actor = actor;
        world = (WorldServer) desk.getWorldObj();
        x = desk.xCoord;
        y = desk.yCoord;
        z = desk.zCoord;
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        chunk = (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean accessible(int wx, int wy, int wz) {
        return chunk != null && chunk.isChunkLoaded
            && chunk.worldObj == world
            && wy >= 0
            && wy < 256
            && chunk.xPosition == (wx >> 4)
            && chunk.zPosition == (wz >> 4)
            && world.theChunkProviderServer.loadedChunkHashMap
                .getValueByKey(ChunkCoordIntPair.chunkXZ2Int(wx >> 4, wz >> 4)) == chunk
            && InteractionAccess.editable(world, actor, wx, wy, wz);
    }

    /** A survey only visits the four expected sites in the already-loaded plot. Never recreate missing tiles. */
    BambooTile bench(int wy, int wz) {
        if (!accessible(x, wy, wz) || chunk.getBlock(x & 15, wy, wz & 15) != BambooStation.block) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(x & 15, wy, wz & 15));
        if (!(tile instanceof BambooTile) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != x
            || tile.yCoord != wy
            || tile.zCoord != wz) return null;
        BambooTile neighbor = (BambooTile) tile;
        return neighbor.authorized(actor) ? neighbor : null;
    }

    boolean formed() {
        return formed;
    }

    boolean slicing() {
        return slice;
    }

    /** Do not use World.getTileEntity here. A missing GT tile must never be recreated by a preview. */
    private IMetaTileEntity device(int wx, int wy, int wz) {
        if (!accessible(wx, wy, wz) || chunk.getBlock(wx & 15, wy, wz & 15) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(wx & 15, wy, wz & 15));
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != wx
            || tile.yCoord != wy
            || tile.zCoord != wz) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (!HatchAccess.available(base) || base.getTimer() <= 1
            || base.privateAccess()
            || !actor.getUniqueID()
                .equals(base.getOwnerUuid()))
            return null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(side)) return null;
        IMetaTileEntity machine = base.getMetaTileEntity();
        if (machine == null || machine.getBaseMetaTileEntity() != base
            || !machine.isAccessAllowed(actor)
            || machine.getTileEntityBaseType() != chunk.getBlockMetadata(wx & 15, wy, wz & 15)) return null;
        return machine;
    }

    boolean rack() {
        return frame(BambooShape.STALK);
    }

    private boolean frame(List<Cell> cells) {
        for (Cell cell : cells) {
            int wx = x + cell.x, wy = y + cell.y, wz = z + cell.z;
            if (cell.part == Part.CUTTER) {
                IMetaTileEntity machine = device(wx, wy, wz);
                if (!(machine instanceof MTEBasicMachine) || machine.getBaseMetaTileEntity()
                    .getMetaTileID() != MetaTileEntityIDs.CUTTING_MACHINE_EV.ID) return false;
                cutter = (MTEBasicMachine) machine;
                devices.add(cutter);
            } else {
                if (!accessible(wx, wy, wz)) return false;
                ItemStack part = Works.stack(BambooParts.material(cell.part));
                if (part == null || chunk.getBlock(wx & 15, wy, wz & 15) != Block.getBlockFromItem(part.getItem())
                    || chunk.getBlockMetadata(wx & 15, wy, wz & 15) != part.getItemDamage()
                    || chunk.chunkTileEntityMap.containsKey(new ChunkPosition(wx & 15, wy, wz & 15))) return false;
            }
        }
        return true;
    }

    private boolean ports() {
        int count = 0;
        for (Cell cell : BambooShape.DESK) {
            if (cell.part == Part.DESK) continue;
            IMetaTileEntity port = device(x + cell.x, y + cell.y, z + cell.z);
            if (!(port instanceof MTEHatch) || ((MTEHatch) port).getMachineCraftingIcon() != null
                || port.getBaseMetaTileEntity()
                    .getFrontFacing() != ForgeDirection.SOUTH)
                return false;
            if (cell.part == Part.RODS) {
                if (port.getClass() != MTEHatchOutputBus.class) return false;
                store = (MTEHatchOutputBus) port;
            } else {
                if (port.getClass() != MTEHatchInputBus.class || ((MTEHatchInputBus) port).mRecipeMap != null)
                    return false;
                feed[count++] = (MTEHatchInputBus) port;
            }
            devices.add(port);
        }
        return count == feed.length && store != null;
    }

    private boolean attached(MTEHatch port) {
        IGregTechTileEntity base = port.getBaseMetaTileEntity();
        if (base == null || base.getYCoord() != y
            || Math.abs(base.getXCoord() - x) > 1
            || base.getZCoord() > z - 2
            || base.getZCoord() < z - 4
            || device(base.getXCoord(), y, base.getZCoord()) != port) return false;
        devices.add(port);
        return true;
    }

    /** Only an already formed, single ordinary bus pair may be supplied. Never invoke a GT structure rebuild. */
    private boolean furnace() {
        IMetaTileEntity machine = device(x, y, z - 2);
        if (machine == null || machine.getClass() != MTEElectricBlastFurnace.class
            || machine.getBaseMetaTileEntity()
                .getFrontFacing() != ForgeDirection.SOUTH)
            return false;
        furnace = (MTEElectricBlastFurnace) machine;
        devices.add(furnace);
        if (!furnace.mMachine || furnace.mStructureChanged
            || furnace.mUpdated
            || furnace.mUpdate > 0
            || furnace.getmStartUpCheck() >= 0
            || furnace.getCoilLevel() == null
            || furnace.mInputBusses.size() != 1
            || furnace.mOutputBusses.size() != 1
            || furnace.mInputHatches.size() != 1
            || furnace.mEnergyHatches.size() != 1
            || !furnace.getExoticEnergyHatches()
                .isEmpty()
            || !furnace.mDualInputHatches.isEmpty()
            || furnace.mMaintenanceHatches.size() != 1
            || furnace.mMufflerHatches.size() != 1
            || !furnace.mOutputHatches.isEmpty()) return false;
        input = furnace.mInputBusses.get(0);
        product = furnace.mOutputBusses.get(0);
        gas = furnace.mInputHatches.get(0);
        energy = furnace.mEnergyHatches.get(0);
        if (input.getClass() != MTEHatchInputBus.class || product.getClass() != MTEHatchOutputBus.class
            || gas.getClass() != MTEHatchInput.class
            || energy.getClass() != MTEHatchEnergy.class
            || !attached(input)
            || !attached(product)
            || !attached(gas)
            || !attached(energy)
            || !attached(furnace.mMaintenanceHatches.get(0))
            || device(x, y + 3, z - 3) != furnace.mMufflerHatches.get(0)) return false;
        devices.add(furnace.mMufflerHatches.get(0));
        // A removed casing or coil can be visible before GT's delayed structure recheck.
        if (!air(x, y + 1, z - 3) || !air(x, y + 2, z - 3)) return false;
        for (int wx = x - 1; wx <= x + 1; wx++) {
            for (int wz = z - 4; wz <= z - 2; wz++) {
                if (!bottom(wx, wz)) return false;
                if (wx == x && wz == z - 3) continue;
                if (!casing(wx, y + 3, wz)) return false;
                for (int wy = y + 1; wy <= y + 2; wy++) {
                    if (!accessible(wx, wy, wz)) return false;
                    Block block = chunk.getBlock(wx & 15, wy, wz & 15);
                    if (!(block instanceof IHeatingCoil)
                        || ((IHeatingCoil) block).getCoilHeat(chunk.getBlockMetadata(wx & 15, wy, wz & 15))
                            != furnace.getCoilLevel())
                        return false;
                }
            }
        }
        return true;
    }

    private boolean casing(int wx, int wy, int wz) {
        return accessible(wx, wy, wz) && chunk.getBlock(wx & 15, wy, wz & 15) == GregTechAPI.sBlockCasings1
            && chunk.getBlockMetadata(wx & 15, wy, wz & 15) == 11;
    }

    private boolean bottom(int wx, int wz) {
        for (IMetaTileEntity device : devices) {
            IGregTechTileEntity base = device.getBaseMetaTileEntity();
            if (base != null && base.getXCoord() == wx && base.getYCoord() == y && base.getZCoord() == wz) return true;
        }
        return casing(wx, y, wz);
    }

    private boolean air(int wx, int wy, int wz) {
        return accessible(wx, wy, wz) && chunk.getBlock(wx & 15, wy, wz & 15) == Blocks.air;
    }

    private boolean outlet() {
        IGregTechTileEntity bus = product.getBaseMetaTileEntity();
        ForgeDirection face = bus.getFrontFacing();
        // An ordinary GT output bus pushes every eight ticks. Require its ejection path to stay clear.
        return face != ForgeDirection.UNKNOWN
            && air(bus.getXCoord() + face.offsetX, bus.getYCoord() + face.offsetY, bus.getZCoord() + face.offsetZ);
    }

    /** Inspect the adjoining face only. Do not follow a cable into another chunk or sample unrelated loads. */
    private String supply(int ticks, boolean continuous) {
        IGregTechTileEntity hatch = energy.getBaseMetaTileEntity();
        ForgeDirection face = hatch.getFrontFacing();
        int wx = hatch.getXCoord() + face.offsetX, wy = hatch.getYCoord() + face.offsetY;
        int wz = hatch.getZCoord() + face.offsetZ;
        if (!accessible(wx, wy, wz) || face == ForgeDirection.UNKNOWN || !hatch.inputEnergyFrom(face, false))
            return "link";
        ForgeDirection out = face.getOpposite();
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(wx & 15, wy, wz & 15));
        if (tile instanceof BaseMetaPipeEntity && !tile.isInvalid()
            && tile.getWorldObj() == world
            && tile.xCoord == wx
            && tile.yCoord == wy
            && tile.zCoord == wz) {
            BaseMetaPipeEntity pipe = (BaseMetaPipeEntity) tile;
            if (!(pipe.getMetaTileEntity() instanceof MTECable) || pipe.hasCoverAtSide(out)
                || (pipe.getConnections() & out.flag) == 0
                || Integer.bitCount(pipe.getConnections() & 63) < 2) return "link";
            MTECable cable = (MTECable) pipe.getMetaTileEntity();
            if (cable.mVoltage < hatch.getInputVoltage()) return "link";
            return continuous ? "reserve" : null;
        }
        IMetaTileEntity machine = device(wx, wy, wz);
        if (!(machine instanceof MetaTileEntity)) return "link";
        IGregTechTileEntity source = machine.getBaseMetaTileEntity();
        if (source.getColorization() >= 0 && hatch.getColorization() >= 0
            && source.getColorization() != hatch.getColorization()) return "link";
        if (!source.outputsEnergyTo(out, false) || source.getOutputVoltage() != hatch.getInputVoltage()
            || source.getOutputAmperage() < 1
            || source.getStoredEU() <= ((MetaTileEntity) machine).getMinimumStoredEU()) return "link";
        if (continuous && (machine.getClass() != MTEBasicBatteryBuffer.class
            || !BambooSupply.charged((MTEBasicBatteryBuffer) machine, ticks))) return "reserve";
        if (direct == null) devices.add(machine);
        else if (machine != direct) return "link";
        return null;
    }

    String step(boolean transfer, boolean continuous) {
        String error = connect(continuous);
        return error == null ? advance(transfer, continuous, null, false) : error;
    }

    private String connect(boolean continuous) {
        if (!desk.authorized(actor)) return "denied";
        if (!ports()) return "ports";
        ItemStack route = feed[2].getStackInSlot(feed[2].getCircuitSlot());
        slice = ItemStack.areItemStacksEqual(route, GTUtility.getIntegratedCircuit(2));
        if (!slice && route != null) return "route";
        if ((continuous || slice) && !rack()) return "rack";
        if (!furnace()) return "furnace";
        formed = continuous || slice;
        return null;
    }

    private boolean slicer() {
        return frame(BambooShape.SLICER) && cutter.getRecipeMap() == RecipeMaps.cutterRecipes;
    }

    private String advance(boolean transfer, boolean continuous, BambooRecipes bridge, boolean inserted) {
        if (furnace.mMaxProgresstime > 0) return "running";
        if (!outlet()) return "outlet";
        boolean grown = !empty(product);
        if (bridge != null && (grown || furnace.mProgresstime != 0 || pending())) return "bridge.pending";
        if (!grown && !inserted && !empty(input)) return "queued";
        if (slice) {
            if (bridge == null && !slicer()) return "slicer";
            if (!air(x + 4, y, z - 1)) return "slicer";
            if (cutter.mMaxProgresstime > 0 || cutter.getStackInSlot(cutter.getCircuitSlot()) != null)
                return "cut_busy";
            for (int i = 0; i < cutter.mInputSlotCount; i++) {
                if (cutter.getStackInSlot(cutter.getInputSlot() + i) != null) return "cut_busy";
            }
            for (int i = 0; i < cutter.mOutputItems.length; i++) {
                if (cutter.getStackInSlot(cutter.getOutputSlot() + i) != null) return "cut_full";
            }
            if (cutter.getBaseMetaTileEntity()
                .getStoredEU() < cutter.getMinimumStoredEU() / 2) return "cut_power";
        }
        // The second hop only needs an actual rod, never a second charge of process gas.
        BambooRecipes recipe = bridge;
        if (recipe == null) {
            Gas source = grown ? Gas.NITROGEN : Gas.supplied(gas.getFluid());
            if (source == null) return "gas";
            Water water = slice ? Water.supplied(cutter.getFillableStack()) : Water.THREE;
            if (water == null) return "water";
            recipe = BambooRecipes.discover(source, water);
        }
        if (recipe.error != null) return "recipe";
        String action;
        if (grown) {
            if (!dispatch(recipe.rod(), slice)) return "blocked";
            if (continuous && desk.automatic() && !BambooTillers.open(desk.turn(), world.getTotalWorldTime()))
                return "turn.wait";
            action = slice ? "cut" : "rods";
        } else {
            if (input.mRecipeMap != RecipeMaps.blastFurnaceRecipes || furnace.getControllerSlot() != null
                || furnace.isRecipeLockingEnabled()
                || !furnace.protectsExcessItem()
                || furnace.getRepairStatus() != furnace.getIdealStatus()
                || (input.getColor() != -1 && gas.getColor() != -1 && input.getColor() != gas.getColor()))
                return "setup";
            int heat = (int) furnace.getCoilLevel()
                .getHeat()
                + MTEElectricBlastFurnace.HEAT_PER_VOLTAGE_TIER * (GTUtility.getTier(furnace.getMaxInputVoltage())
                    - MTEElectricBlastFurnace.BASE_TIER_FOR_HEAT_INCREASE);
            Result gate = recipe.connected(
                energy.getBaseMetaTileEntity()
                    .getInputVoltage(),
                heat,
                input.getStackInSlot(input.getCircuitSlot()),
                slice ? cutter.maxEUInput() : 0,
                desk.authorized(actor),
                InteractionAccess.online(world, actor))
                .check(slice ? recipe.harvest.sliced : recipe.harvest.whole);
            if (gate == Result.CIRCUIT) return "circuit";
            if (gate != Result.OK) return "heat";
            if (energy.getBaseMetaTileEntity()
                .getStoredEU() < furnace.getMaxInputVoltage()) return "power";
            if (furnace.mMufflerHatches.get(0)
                .getBaseMetaTileEntity()
                .getFrontFacing() != ForgeDirection.UP || !air(x, y + 4, z - 3)) return "vent";
            String power = supply(recipe.harvest.whole.ticks, continuous);
            if (power != null) return power;
            if (!room(product, recipe.rod()) || !destination(recipe.rod(), slice)) return "blocked";
            if (inserted ? !loaded(recipe) : !load(recipe)) return "input";
            action = "feed";
        }
        if (!transfer) return "preview." + action;
        return commit() ? action : "changed";
    }

    private boolean pending() {
        if (furnace.mOutputItems != null) {
            for (ItemStack result : furnace.mOutputItems) if (result != null) return true;
        }
        return false;
    }

    /**
     * The bridge needs eight physically independent bays but only inspects the chosen pair's stock.
     * Keep an identity trail separate from the disposable bus plans. Replaced devices void the offer.
     */
    String bridge(boolean selected, boolean inserted, List<Object> identity) {
        String error = connect(true);
        if (error != null) return error;
        if (slice && !slicer()) return "slicer";
        IGregTechTileEntity hatch = energy.getBaseMetaTileEntity();
        ForgeDirection face = hatch.getFrontFacing();
        direct = device(
            hatch.getXCoord() + face.offsetX,
            hatch.getYCoord() + face.offsetY,
            hatch.getZCoord() + face.offsetZ);
        if (direct == null || direct.getClass() != MTEBasicBatteryBuffer.class
            || ((MTEBasicBatteryBuffer) direct).maxEUOutput() != TierEU.IV) return "reserve";
        devices.add(direct);
        identity.add(chunk);
        identity.add(desk);
        for (IMetaTileEntity machine : devices) {
            IGregTechTileEntity base = machine.getBaseMetaTileEntity();
            identity.add(base);
            identity.add(machine);
            identity.add(base.getFrontFacing());
        }
        if (!selected) return null;
        if (desk.automatic()) return "bridge.manual";
        int target = target();
        if (target == 0) return "bridge.target";
        if (!ItemStack
            .areItemStacksEqual(input.getStackInSlot(input.getCircuitSlot()), GTUtility.getIntegratedCircuit(3)))
            return "circuit";
        if (slice && cutter.getStackInSlot(cutter.getCircuitSlot()) != null) return "cut_busy";
        Gas source = Gas.present(gas.getFluid());
        if (source == null) return "gas";
        Water water = slice ? Water.present(cutter.getFillableStack()) : Water.THREE;
        if (water == null) return "water";
        BambooRecipes recipe = BambooRecipes.discover(source, water);
        if (recipe.error != null) return "recipe";
        long stock = stock(recipe);
        if (stock < 0) return "bridge.stock";
        if (Gas.supplied(gas.getFluid()) != source) condition = "gas";
        else if (slice && Water.supplied(cutter.getFillableStack()) != water) condition = "water";
        else condition = advance(false, true, recipe, inserted);
        reading = new Reading(
            recipe.harvest,
            slice ? Outlet.WAFERS : Outlet.RODS,
            target,
            stock,
            "preview.feed".equals(condition));
        return null;
    }

    private int target() {
        ItemStack setting = feed[0].getStackInSlot(feed[0].getCircuitSlot());
        if (setting == null) return 1;
        int dial = setting.getItemDamage();
        return dial >= 1 && dial <= (slice ? 1 : 24)
            && ItemStack.areItemStacksEqual(setting, GTUtility.getIntegratedCircuit(dial)) ? dial : 0;
    }

    private long stock(BambooRecipes recipe) {
        long total = 0;
        ItemStack product = slice ? recipe.wafer() : recipe.rod();
        ItemStack dust = slice ? recipe.dust() : null;
        int start = slice ? cutter.getOutputSlot() : 0;
        int end = slice ? start + cutter.mOutputItems.length : store.getSizeInventory();
        for (int i = start; i < end; i++) {
            if (!slice && !store.isValidSlot(i)) continue;
            ItemStack stack = slice ? cutter.getStackInSlot(i) : store.getStackInSlot(i);
            if (stack == null) continue;
            if (stack.getItem() == null || stack.hasTagCompound()
                || stack.stackSize <= 0
                || stack.stackSize > (slice ? cutter.getStackSizeLimit(i, stack) : store.getStackSizeLimit(i, stack)))
                return -1;
            if (stack.isItemEqual(product)) total += stack.stackSize;
            else if (!slice || !stack.isItemEqual(dust)) return -1;
        }
        return total;
    }

    Reading reading() {
        return reading;
    }

    String condition() {
        return condition;
    }

    boolean bridgeCommit(BooleanSupplier before, BooleanSupplier after) {
        return reading != null && reading.ready
            && reading.gap > 0
            && changes.size() == feed.length + 1
            && BusPlan.commitChecked(
                () -> connected() && before.getAsBoolean(),
                () -> connected() && after.getAsBoolean(),
                () -> true,
                changes.toArray(new BusPlan[0]));
    }

    /** After the bus writes there must be exactly the three new ingredients and the existing ghost setting. */
    private boolean loaded(BambooRecipes recipe) {
        if (input.getCircuitSlot() < feed.length) return false;
        for (int i = 0; i < input.getSizeInventory(); i++) {
            if (i < feed.length) {
                if (!input.isValidSlot(i) || !ItemStack.areItemStacksEqual(recipe.input(i), input.getStackInSlot(i)))
                    return false;
            } else if (input.isValidSlot(i) && input.getStackInSlot(i) != null) return false;
        }
        return true;
    }

    private static boolean empty(MTEHatch bus) {
        for (int i = 0; i < bus.getSizeInventory(); i++) {
            if (bus.isValidSlot(i) && bus.getStackInSlot(i) != null) return false;
        }
        return true;
    }

    private boolean destination(ItemStack rod, boolean slice) {
        if (slice) return cutter.getBaseMetaTileEntity()
            .canInsertItem(cutter.getInputSlot(), rod, ForgeDirection.NORTH.ordinal());
        return room(store, rod);
    }

    private static boolean room(MTEHatchOutputBus out, ItemStack rod) {
        ItemStack lock = out.getLockedItem();
        return (lock == null || (!lock.hasTagCompound() && rod.isItemEqual(lock))) && out.storePartial(rod, true);
    }

    private static BusPlan extract(MTEHatch bus) {
        IGregTechTileEntity base = bus.getBaseMetaTileEntity();
        return new BusPlan(bus, i -> {
            ItemStack stack = bus.getStackInSlot(i);
            return bus.isValidSlot(i) && stack != null
                && stack.stackSize > 0
                && stack.stackSize <= bus.getStackSizeLimit(i, stack)
                && base.canExtractItem(
                    i,
                    stack,
                    base.getFrontFacing()
                        .ordinal());
        });
    }

    private boolean load(BambooRecipes recipe) {
        if (input.getCircuitSlot() < feed.length) return false;
        IGregTechTileEntity target = input.getBaseMetaTileEntity();
        BusPlan next = new BusPlan(input, i -> i < feed.length && input.isValidSlot(i));
        for (int i = 0; i < feed.length; i++) {
            ItemStack item = recipe.input(i);
            BusPlan reserve = extract(feed[i]);
            if (!target.canInsertItem(
                i,
                item,
                target.getFrontFacing()
                    .ordinal())
                || !reserve.move(next, item, item.stackSize, slot -> input.getStackSizeLimit(slot, item))) return false;
            changes.add(reserve);
        }
        changes.add(next);
        return true;
    }

    private boolean dispatch(ItemStack rod, boolean slice) {
        if (!destination(rod.copy(), slice)) return false;
        BusPlan out = extract(product);
        BusPlan next = slice ? new BusPlan(cutter, i -> i == cutter.getInputSlot())
            : new BusPlan(store, store::isValidSlot);
        if (!out.move(next, rod, 1, i -> slice ? cutter.getStackSizeLimit(i, rod) : store.getStackSizeLimit(i, rod)))
            return false;
        changes.add(out);
        changes.add(next);
        return true;
    }

    private boolean connected() {
        if (!desk.authorized(actor)) return false;
        for (IMetaTileEntity machine : devices) {
            IGregTechTileEntity base = machine.getBaseMetaTileEntity();
            if (base == null || device(base.getXCoord(), base.getYCoord(), base.getZCoord()) != machine) return false;
        }
        return true;
    }

    private boolean commit() {
        return BusPlan.commitChecked(this::connected, this::connected, () -> true, changes.toArray(new BusPlan[0]));
    }
}
