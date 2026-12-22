package biotech.platform.gtnh.swarm;

import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.UP;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.IntToLongFunction;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.swarm.FeedMachine;
import biotech.content.gtnh.swarm.SwarmRecipes;
import biotech.content.gtnh.swarm.SwarmRecipes.Kit;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.TierEU;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTUtility;

/** Split once from the overhead bus. Each actual GT machine handles its own voltage, overclocks and output. */
final class PlatinumFeed {

    private final WorldServer world;
    private final int x, y, z;
    private final EntityPlayerMP owner;
    private final UUID team;
    private final BooleanSupplier free;
    private final Chunk chunk;
    private MTEHatchInputBus top, west, east;
    private MTEHatchEnergy hub;
    private MTEBasicMachineWithRecipe press, turn;
    private ItemStack ingot;
    private Kit products;

    PlatinumFeed(WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team, BooleanSupplier free) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.owner = owner;
        this.team = team;
        this.free = free;
        chunk = loaded();
    }

    String run(int kits) {
        if (kits < 1 || kits > SwarmRecipes.MAX_KITS) return "stock";
        if ((x & 15) < 2 || (x & 15) > 13 || y < 0 || y + 1 >= world.getActualHeight()) return "chunk";
        if (!authorized()) return "access";
        top = device(0, 1, 0, MTEHatchInputBus.class);
        west = device(-1, 0, 0, MTEHatchInputBus.class);
        east = device(1, 0, 0, MTEHatchInputBus.class);
        hub = device(0, 0, -1, MTEHatchEnergy.class);
        if (top == null || west == null || east == null || hub == null || !ports()) return "ports";
        press = device(-2, 0, 0, MTEBasicMachineWithRecipe.class);
        turn = device(2, 0, 0, MTEBasicMachineWithRecipe.class);
        if (press == null || turn == null || !machines()) return "machines";
        if (!idle(press, false) || !idle(turn, false)) return "busy";
        products = SwarmRecipes.inspect(false, kits);
        if (products.error != null) return "recipe";
        ingot = SwarmRecipes.ingot();
        if (ingot == null || ingot.getItem() == null || ingot.hasTagCompound() || ingot.stackSize != 1) return "recipe";
        ingot = ingot.copy();
        ingot.stackSize = kits;
        if (!receivers()) return "space";
        if (!plainStock()) return "stock";
        return split(
            new BusPlan(top, top::isValidSlot),
            new BusPlan(press, i -> i == press.getInputSlot()),
            new BusPlan(turn, i -> i == turn.getInputSlot()),
            ingot,
            i -> capacity(press, i, UP, ingot),
            i -> capacity(turn, i, UP, ingot),
            () -> connected(false),
            () -> connected(true));
    }

    /** Both moves stay detached until the second destination also accepts its entire share. */
    static String split(BusPlan stock, BusPlan press, BusPlan turn, ItemStack share, IntToLongFunction pressRoom,
        IntToLongFunction turnRoom, BooleanSupplier before, BooleanSupplier after) {
        if (share == null || share.getItem() == null
            || share.hasTagCompound()
            || share.stackSize < 1
            || share.stackSize > SwarmRecipes.MAX_KITS
            || stock.count(share) < 2L * share.stackSize) return "stock";
        if (!stock.move(press, share, share.stackSize, pressRoom)
            || !stock.move(turn, share, share.stackSize, turnRoom)) return "input";
        return BusPlan.commitChecked(before, after, () -> true, stock, press, turn) ? null : "changed";
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean accessible(int wx, int wy, int wz) {
        double reach = Math.min(8, owner.theItemInWorldManager.getBlockReachDistance());
        double distance = owner.getDistanceSq(wx + 0.5, wy + 0.5, wz + 0.5);
        return chunk != null && loaded() == chunk
            && chunk.isChunkLoaded
            && chunk.worldObj == world
            && (wx >> 4) == chunk.xPosition
            && (wz >> 4) == chunk.zPosition
            && reach > 0
            && distance <= reach * reach
            && distance < 64
            && InteractionAccess.editable(world, owner, wx, wy, wz);
    }

    private boolean authorized() {
        if (!free.getAsBoolean() || !accessible(x, y, z)
            || chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15))
            || SitePorts.locked(world, x, y, z)) return false;
        FlytrapLedger ledger = FlytrapLedger.get(world);
        return ledger.available() && team.equals(ledger.resolve(team));
    }

    /** Inspect loaded tiles without asking GT to create a tile or assign the player as owner. */
    private <T extends MetaTileEntity> T device(int dx, int dy, int dz, Class<T> type) {
        int wx = x + dx, wy = y + dy, wz = z + dz;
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
            || !owner.getUniqueID()
                .equals(base.getOwnerUuid())
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != type)
            return null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(side)) return null;
        T device = type.cast(base.getMetaTileEntity());
        return device.getBaseMetaTileEntity() == base && device.isValid()
            && device.isAccessAllowed(owner)
            && device.getTileEntityBaseType() == chunk.getBlockMetadata(wx & 15, wy, wz & 15) ? device : null;
    }

    private boolean ports() {
        return bus(top, UP) && bus(west, WEST)
            && bus(east, EAST)
            && hub.getMachineCraftingIcon() == null
            && hub.getBaseMetaTileEntity()
                .getFrontFacing() == NORTH
            && hub.getBaseMetaTileEntity()
                .getInputVoltage() >= TierEU.ZPM
            && hub.getBaseMetaTileEntity()
                .getInputAmperage() > 0;
    }

    private static boolean bus(MTEHatchInputBus bus, ForgeDirection face) {
        return bus.getBaseMetaTileEntity()
            .getFrontFacing() == face && bus.mRecipeMap == null
            && bus.getMachineCraftingIcon() == null
            && bus.getStackInSlot(bus.getCircuitSlot()) == null;
    }

    private boolean machines() {
        ItemStack circuit = GTUtility.getIntegratedCircuit(1);
        return circuit != null && circuit.stackSize == 0
            && supported(press, FeedMachine.BENDER)
            && press.getRecipeMap() == RecipeMaps.benderRecipes
            && press.mInputSlotCount == 2
            && press.mOutputItems.length == 1
            && automatic(press, EAST)
            && ItemStack.areItemStacksEqual(circuit, press.getStackInSlot(press.getCircuitSlot()))
            && supported(turn, FeedMachine.LATHE)
            && turn.getRecipeMap() == RecipeMaps.latheRecipes
            && turn.mInputSlotCount == 1
            && turn.mOutputItems.length == 2
            && automatic(turn, WEST)
            && turn.getStackInSlot(turn.getCircuitSlot()) == null;
    }

    private static boolean supported(MTEBasicMachineWithRecipe machine, FeedMachine type) {
        return type.supports(
            machine.getBaseMetaTileEntity()
                .getMetaTileID(),
            machine.mTier,
            machine.maxEUInput());
    }

    /** GT5U uses the base facing for automatic ejection. The separate main face is the machine panel. */
    private static boolean automatic(MTEBasicMachineWithRecipe machine, ForgeDirection output) {
        ForgeDirection panel = machine.mMainFacing;
        return panel != null && panel != ForgeDirection.UNKNOWN
            && panel.offsetY == 0
            && panel != output
            && machine.getBaseMetaTileEntity()
                .getFrontFacing() == output
            && machine.allowSelectCircuit()
            && machine.doesAutoOutput();
    }

    private boolean idle(MTEBasicMachineWithRecipe machine, boolean filled) {
        if (machine.mProgresstime != 0 || machine.mMaxProgresstime != 0
            || machine.mEUt != 0
            || machine.mStuttering
            || machine.mOutputBlocked != 0
            || machine.getBaseMetaTileEntity()
                .isActive()
            || machine.mOutputFluid != null
            || machine.getFillableStack() != null
            || machine.getDrainableStack() != null
            || machine.getStackInSlot(machine.getSpecialSlotIndex()) != null) return false;
        for (int i = 0; i < machine.mInputSlotCount; ++i) if (!ItemStack
            .areItemStacksEqual(machine.getStackInSlot(machine.getInputSlot() + i), filled && i == 0 ? ingot : null))
            return false;
        for (int i = 0; i < machine.mOutputItems.length; ++i)
            if (machine.mOutputItems[i] != null || machine.getStackInSlot(machine.getOutputSlot() + i) != null)
                return false;
        return true;
    }

    private static boolean exposed(IGregTechTileEntity base, int slot, ForgeDirection side) {
        for (int i : base.getAccessibleSlotsFromSide(side.ordinal())) if (i == slot) return true;
        return false;
    }

    private static int capacity(MetaTileEntity device, int slot, ForgeDirection side, ItemStack sample) {
        IGregTechTileEntity base = device.getBaseMetaTileEntity();
        return device.isValidSlot(slot) && exposed(base, slot, side)
            && base.isItemValidForSlot(slot, sample)
            && base.canInsertItem(slot, sample, side.ordinal())
                ? Math.min(sample.getMaxStackSize(), device.getStackSizeLimit(slot, sample))
                : 0;
    }

    private boolean plainStock() {
        IGregTechTileEntity base = top.getBaseMetaTileEntity();
        for (int i = 0; i < top.getSizeInventory(); ++i) {
            ItemStack stack = top.getStackInSlot(i);
            if (stack == null) continue;
            if (!top.isValidSlot(i) || stack.getItem() == null
                || !ingot.isItemEqual(stack)
                || stack.hasTagCompound()
                || stack.stackSize < 1
                || stack.stackSize > Math.min(stack.getMaxStackSize(), top.getStackSizeLimit(i, stack))
                || !exposed(base, i, UP)
                || !base.canExtractItem(i, stack, UP.ordinal())) return false;
        }
        return true;
    }

    private boolean receivers() {
        for (MTEHatchInputBus bus : new MTEHatchInputBus[] { west, east })
            for (int i = 0; i < bus.getSizeInventory(); ++i) if (bus.getStackInSlot(i) != null) return false;
        int rod = room(east, EAST, products.rod, -1);
        return rod >= 0 && room(east, EAST, products.trim, rod) >= 0
            && room(west, WEST, products.plate, -1) >= 0
            && release(press, EAST, 0, products.plate)
            && release(turn, WEST, 0, products.rod)
            && release(turn, WEST, 1, products.trim);
    }

    private static boolean release(MTEBasicMachineWithRecipe machine, ForgeDirection face, int index, ItemStack item) {
        int slot = machine.getOutputSlot() + index;
        IGregTechTileEntity base = machine.getBaseMetaTileEntity();
        return exposed(base, slot, face) && base.canExtractItem(slot, item, face.ordinal());
    }

    /** Probe distinct real slots for the rod and both small piles. Only GT may put products there. */
    private static int room(MTEHatchInputBus bus, ForgeDirection face, ItemStack sample, int skip) {
        for (int i = 0; i < bus.getSizeInventory(); ++i)
            if (i != skip && capacity(bus, i, face, sample) >= sample.stackSize
                && bus.getBaseMetaTileEntity()
                    .canExtractItem(i, sample, face.ordinal()))
                return i;
        return -1;
    }

    private boolean connected(boolean filled) {
        return authorized() && device(0, 1, 0, MTEHatchInputBus.class) == top
            && device(-1, 0, 0, MTEHatchInputBus.class) == west
            && device(1, 0, 0, MTEHatchInputBus.class) == east
            && device(0, 0, -1, MTEHatchEnergy.class) == hub
            && device(-2, 0, 0, MTEBasicMachineWithRecipe.class) == press
            && device(2, 0, 0, MTEBasicMachineWithRecipe.class) == turn
            && ports()
            && machines()
            && idle(press, filled)
            && idle(turn, filled)
            && receivers()
            && plainStock()
            && (filled || (capacity(press, press.getInputSlot(), UP, ingot) >= ingot.stackSize
                && capacity(turn, turn.getInputSlot(), UP, ingot) >= ingot.stackSize));
    }
}
