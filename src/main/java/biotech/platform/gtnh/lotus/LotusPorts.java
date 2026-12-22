package biotech.platform.gtnh.lotus;

import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import biotech.content.gtnh.lotus.LotusRecipes.Contract;
import biotech.core.industry.lotus.LotusBuffer;
import biotech.core.industry.lotus.LotusResearch;
import biotech.core.industry.lotus.LotusResearch.Proof;
import biotech.core.structure.LotusShape;
import biotech.core.structure.LotusShape.Cell;
import biotech.core.structure.LotusShape.SeatPart;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.platinum.BusPlan;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEExtendedPowerMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.check.SingleRecipeCheck;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.api.util.VoidProtectionHelper;
import gregtech.common.tileentities.machines.multi.MTEElectricBlastFurnace;
import gregtech.common.tileentities.machines.multi.MTEVacuumFreezer;

/** One local bench between two independent GT machines and an optional upward-facing output bus. */
final class LotusPorts {

    final MTEElectricBlastFurnace furnace;
    final MTEVacuumFreezer freezer;
    final MTEHatchOutputBus hot, cold;
    final MTEHatchInputBus inlet;
    private final LotusTile tile;
    private final Chunk chunk;
    private final EntityPlayerMP owner;

    static LotusPorts find(LotusTile tile, EntityPlayerMP owner) {
        return find(tile, owner, false);
    }

    static LotusPorts find(LotusTile tile, EntityPlayerMP owner, boolean buffer) {
        if (!tile.allowed(owner) || (tile.xCoord & 15) < 3
            || (tile.xCoord & 15) > 12
            || (tile.zCoord & 15) < 2
            || tile.yCoord < 1
            || tile.yCoord > 252) return null;
        LotusPorts ports = new LotusPorts(tile, owner, buffer);
        return ports.valid() ? ports : null;
    }

    private LotusPorts(LotusTile tile, EntityPlayerMP owner, boolean buffer) {
        this.tile = tile;
        this.owner = owner;
        chunk = tile.getWorldObj()
            .getChunkFromBlockCoords(tile.xCoord, tile.zCoord);
        furnace = get(LotusShape.FURNACE, ForgeDirection.SOUTH, MTEElectricBlastFurnace.class);
        freezer = get(LotusShape.FREEZER, ForgeDirection.SOUTH, MTEVacuumFreezer.class, buffer);
        hot = get(LotusShape.HOT_BUS, ForgeDirection.EAST, MTEHatchOutputBus.class);
        inlet = get(LotusShape.COOLING_INLET, ForgeDirection.WEST, MTEHatchInputBus.class);
        cold = get(LotusShape.COLD_BUS, ForgeDirection.SOUTH, MTEHatchOutputBus.class);
    }

    private boolean valid() {
        return furnace != null && freezer != null
            && hot != null
            && cold != null
            && inlet != null
            && machine(furnace, hot, true)
            && machine(freezer, cold, false)
            && freezer.mInputBusses.get(0) == inlet
            && inlet.mRecipeMap == freezer.getRecipeMap()
            && furnace.mInputBusses.get(0).mRecipeMap == furnace.getRecipeMap()
            && furnace.mInputHatches.size() <= 1
            && freezer.mInputHatches.isEmpty()
            && furnace.mOutputHatches.isEmpty()
            && freezer.mOutputHatches.isEmpty();
    }

    private boolean machine(MTEExtendedPowerMultiBlockBase<?> machine, MTEHatchOutputBus bus, boolean fire) {
        // GT leaves mMachine true for up to 50 ticks after a casing update.
        if (!machine.mMachine || machine.mStructureChanged
            || machine.mUpdated
            || machine.mUpdate > 0
            || machine.mStartUpCheck >= 0
            || !machine.isRecipeLockingEnabled()
            || !machine.protectsExcessItem()
            || machine.isBatchModeEnabled()
            || machine.getRepairStatus() != machine.getIdealStatus()
            || machine.getControllerSlot() != null
            || machine.isDebugEnergyPresent()
            || !machine.getExoticEnergyHatches()
                .isEmpty()
            || machine.mEnergyHatches.size() != 1
            || machine.mEnergyHatches.get(0)
                .getClass() != MTEHatchEnergy.class
            || !machine.mDualInputHatches.isEmpty()
            || machine.mInputBusses.size() != 1
            || machine.mInputBusses.get(0)
                .getClass() != MTEHatchInputBus.class
            || machine.mOutputBusses.size() != 1
            || machine.mOutputBusses.get(0) != bus
            || !owned(machine.mEnergyHatches.get(0), fire)
            || !owned(machine.mInputBusses.get(0), fire)) return false;
        for (MTEHatchInput tank : machine.mInputHatches)
            if (tank.getClass() != MTEHatchInput.class || !owned(tank, fire)) return false;
        for (MTEHatch hatch : machine.mMaintenanceHatches) if (!owned(hatch, fire)) return false;
        for (MTEHatch hatch : machine.mMufflerHatches) if (!owned(hatch, fire)) return false;
        return true;
    }

    private boolean owned(MTEHatch hatch, boolean fire) {
        IGregTechTileEntity base = hatch.getBaseMetaTileEntity();
        if (!(base instanceof BaseMetaTileEntity)) return false;
        int x = base.getXCoord(), y = base.getYCoord(), z = base.getZCoord();
        return LotusShape.contains(fire, x - tile.xCoord, y - tile.yCoord, z - tile.zCoord) && access(x, y, z) == base
            && base.getMetaTileEntity() == hatch;
    }

    private <T> T get(LotusShape position, ForgeDirection facing, Class<T> type) {
        return get(position, facing, type, false);
    }

    private <T> T get(LotusShape position, ForgeDirection facing, Class<T> type, boolean allowStoppedFreezer) {
        BaseMetaTileEntity base = access(tile.xCoord + position.dx, tile.yCoord, tile.zCoord, allowStoppedFreezer);
        if (base == null || base.getFrontFacing() != facing
            || base.getMetaTileEntity()
                .getClass() != type)
            return null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(side)) return null;
        return type.cast(base.getMetaTileEntity());
    }

    private BaseMetaTileEntity access(int x, int y, int z) {
        return access(x, y, z, false);
    }

    private BaseMetaTileEntity access(int x, int y, int z, boolean allowStoppedFreezer) {
        World world = tile.getWorldObj();
        // The entire pair is in the one chunk already checked against ServerUtilities by the bench.
        if ((x >> 4) != chunk.xPosition || (z >> 4) != chunk.zPosition
            || !world.blockExists(x, y, z)
            || !world.canMineBlock(owner, x, y, z)
            || !owner.canPlayerEdit(x, y, z, 1, owner.getHeldItem())
            || world.getBlock(x, y, z) != GregTechAPI.sBlockMachines) return null;
        TileEntity te = chunk.chunkTileEntityMap.get(new ChunkPosition(x & 15, y, z & 15));
        if (!(te instanceof BaseMetaTileEntity) || te.isInvalid()
            || te.xCoord != x
            || te.yCoord != y
            || te.zCoord != z
            || te.getWorldObj() != world) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) te;
        // A stopped controller can still be witnessed. Never relax a hatch, construction or ownership check.
        boolean available = allowStoppedFreezer && base.getMetaTileEntity() instanceof MTEVacuumFreezer
            ? base.canAccessData() && !SitePorts.locked(world, x, y, z)
            : HatchAccess.available(base);
        return available && owner.getUniqueID()
            .equals(base.getOwnerUuid())
            && !base.privateAccess()
            && !base.getOwnerName()
                .isEmpty()
            && base.getMetaTileEntity() instanceof MetaTileEntity
            && ((MetaTileEntity) base.getMetaTileEntity()).isValid()
            && base.getMetaTileEntity()
                .getBaseMetaTileEntity() == base
            && base.isUseableByPlayer(owner) ? base : null;
    }

    MTEHatchOutputBus seatBus() {
        if (tile.yCoord < 3) return null;
        BaseMetaTileEntity base = access(tile.xCoord, tile.yCoord - 1, tile.zCoord);
        if (base == null || base.getFrontFacing() != ForgeDirection.UP
            || base.getMetaTileID() != MetaTileEntityIDs.OUTPUT_BUS_LV.ID
            || base.getMetaTileEntity()
                .getClass() != MTEHatchOutputBus.class)
            return null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(side)) return null;
        MTEHatchOutputBus bus = (MTEHatchOutputBus) base.getMetaTileEntity();
        return bus.getMachineCraftingIcon() == null && bus.getSizeInventory() >= LotusBuffer.CAPACITY ? bus : null;
    }

    /** Take no ownership of endpoints or casings. A seat is usable only while the whole addition is intact. */
    boolean seatPresent() {
        Block frame = GameRegistry.findBlock(BioTech.ID, "flytrap_frame");
        World world = tile.getWorldObj();
        if (frame == null || tile.yCoord < 3) return false;
        for (Cell cell : LotusShape.SEAT) {
            if (cell.part == SeatPart.OUTPUT) continue;
            int x = tile.xCoord + cell.x, y = tile.yCoord + cell.y, z = tile.zCoord + cell.z;
            if ((x >> 4) != chunk.xPosition || (z >> 4) != chunk.zPosition
                || !world.blockExists(x, y, z)
                || !world.canMineBlock(owner, x, y, z)
                || !owner.canPlayerEdit(x, y, z, 1, owner.getHeldItem())
                || chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15))) return false;
            Block block = chunk.getBlock(x & 15, y, z & 15);
            int meta = chunk.getBlockMetadata(x & 15, y, z & 15);
            if (cell.part == SeatPart.HOT_SHELL && (block != GregTechAPI.sBlockCasings1 || meta != 11)
                || cell.part == SeatPart.COLD_SHELL && (block != GregTechAPI.sBlockCasings2 || meta != 1)
                || cell.part == SeatPart.FRAME && (block != frame || meta != 0)) return false;
        }
        return true;
    }

    boolean connected() {
        return same(find(tile, owner, true));
    }

    boolean same(LotusPorts other) {
        return other != null && other.owner == owner
            && other.tile == tile
            && other.furnace == furnace
            && other.freezer == freezer
            && other.hot == hot
            && other.inlet == inlet
            && other.cold == cold
            && other.chunk == chunk;
    }

    static GTRecipe locked(MTEMultiBlockBase machine) {
        SingleRecipeCheck lock = machine.getSingleRecipeCheck();
        return machine.isRecipeLockingEnabled() && lock != null
            && lock.getRecipeMap() == machine.getRecipeMap()
            && exact(lock) ? lock.getRecipe() : null;
    }

    /** A GT lock also stores the actual stock debited on its first operation, including item NBT. */
    static boolean exact(SingleRecipeCheck lock) {
        GTRecipe recipe = lock.getRecipe();
        ItemStack[] items = new ItemStack[recipe.mInputs.length];
        FluidStack[] fluids = new FluidStack[recipe.mFluidInputs.length];
        for (int i = 0; i < items.length; i++) {
            if (recipe.mInputs[i] == null) return false;
            items[i] = recipe.mInputs[i].copy();
        }
        for (int i = 0; i < fluids.length; i++) {
            if (recipe.mFluidInputs[i] == null) return false;
            fluids[i] = recipe.mFluidInputs[i].copy();
        }
        if (lock.checkRecipeInputs(true, 1, items, fluids) != 1) return false;
        for (ItemStack item : items) if (item.stackSize != 0) return false;
        for (FluidStack fluid : fluids) if (fluid.amount != 0) return false;
        return true;
    }

    UUID identity(boolean fire, boolean assign) {
        MTEMultiBlockBase machine = fire ? furnace : freezer;
        return LotusIdentity.INSTANCE.id(chunk, (BaseMetaTileEntity) machine.getBaseMetaTileEntity(), assign);
    }

    boolean current(LotusResearch research, Contract catalog) {
        return research != null && catalog != null
            && research.pair.furnace.same(catalog.pair.furnace)
            && research.pair.freezer.same(catalog.pair.freezer)
            && research.hot.current(identity(true, false), furnace.recipesDone, furnace.getTotalRunTime())
            && locked(furnace) == catalog.blast
            && eligible(catalog)
            && (research.cold == null
                || research.cold.current(identity(false, false), freezer.recipesDone, freezer.getTotalRunTime())
                    && locked(freezer) == catalog.cool
                    && research.cold.voltage == freezer.getMaxInputVoltage());
    }

    int heat() {
        if (furnace.getCoilLevel() == null) return 0;
        return (int) furnace.getCoilLevel()
            .getHeat()
            + MTEElectricBlastFurnace.HEAT_PER_VOLTAGE_TIER * (GTUtility.getTier(furnace.getMaxInputVoltage())
                - MTEElectricBlastFurnace.BASE_TIER_FOR_HEAT_INCREASE);
    }

    boolean eligible(Contract catalog) {
        if (catalog == null || heat() < catalog.pair.minimumHeat
            || furnace.getMaxInputVoltage() < catalog.pair.furnace.operations.get(0).voltage
            || freezer.getMaxInputVoltage() < catalog.pair.freezer.operations.get(0).voltage) return false;
        MTEHatchInputBus feed = furnace.mInputBusses.get(0);
        ItemStack selector = feed.getStackInSlot(feed.getCircuitSlot());
        if (inlet.getStackInSlot(inlet.getCircuitSlot()) != null) return false;
        return catalog.blast.mFluidInputs.length == 0
            ? selector != null && !selector.hasTagCompound() && selector.isItemEqual(GTUtility.getIntegratedCircuit(1))
            : selector == null && furnace.mInputHatches.size() == 1;
    }

    /** Fail closed on nonempty or mixed outputs. Only the unit delivered by this completed run can move. */
    static int units(MTEHatch bus, ItemStack unit) {
        int count = 0;
        for (int i = 0; i < bus.getSizeInventory(); ++i) {
            ItemStack stack = bus.getStackInSlot(i);
            if (stack == null) continue;
            if (unit == null || count != 0 || !bus.isValidSlot(i) || !ItemStack.areItemStacksEqual(stack, unit))
                return -1;
            count++;
        }
        return count;
    }

    boolean canCool(LotusResearch research, Contract catalog) {
        // The observed draw includes the freezer's overclock. Later power delivery remains GT's responsibility.
        return freezer.isAllowedToWork() && freezer.mMaxProgresstime == 0
            && units(inlet, null) == 0
            && units(cold, null) == 0
            && freezer.mEnergyHatches.get(0)
                .getBaseMetaTileEntity()
                .getStoredEU() >= research.cold.power
            && new VoidProtectionHelper().setMachine(freezer)
                .setItemOutputs(catalog.cool.mOutputs)
                .setFluidOutputs(catalog.cool.mFluidOutputs)
                .build()
                .getMaxParallel() > 0;
    }

    BusPlan hotOutlet(ItemStack unit) {
        return new BusPlan(
            hot,
            slot -> hot.isValidSlot(slot) && hot.getStackInSlot(slot) != null
                && hot.getBaseMetaTileEntity()
                    .canExtractItem(slot, unit, ForgeDirection.EAST.ordinal()));
    }

    BusPlan coldInlet(ItemStack unit) {
        return new BusPlan(
            inlet,
            slot -> inlet.isValidSlot(slot) && inlet.getBaseMetaTileEntity()
                .canInsertItem(slot, unit, ForgeDirection.WEST.ordinal()));
    }

    boolean forward(LotusResearch research, Contract catalog, Proof delivery) {
        if (!current(research, catalog) || !research.canForward(tile.team(), identity(false, false), delivery)
            || delivery.clock != furnace.getTotalRunTime()
            || delivery.count != furnace.recipesDone
            || !canCool(research, catalog)) return false;
        ItemStack unit = catalog.blast.getOutput(0)
            .copy();
        if (units(hot, unit) != 1) return false;
        BusPlan source = hotOutlet(unit);
        BusPlan destination = coldInlet(unit);
        if (!source.move(destination, unit, 1, slot -> inlet.getStackSizeLimit(slot, unit))) return false;
        return BusPlan.commit(
            () -> same(find(tile, owner)) && current(research, catalog)
                && delivery.clock == furnace.getTotalRunTime()
                && delivery.count == furnace.recipesDone
                && freezer.mMaxProgresstime == 0
                && units(inlet, null) == 0
                && units(cold, null) == 0
                && freezer.mEnergyHatches.get(0)
                    .getBaseMetaTileEntity()
                    .getStoredEU() >= research.cold.power,
            source,
            destination);
    }
}
