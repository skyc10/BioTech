package biotech.platform.gtnh.minerals;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.minerals.MineralPort;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.machine.ShiftManager;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.TierEU;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.recipe.RecipeMaps;

/** Pin equipment, never its stock. Recheck each exact tile and owner before and after every hand-off. */
final class MineralSite {

    private final WorldServer world;
    private final int x, y, z;
    private final EntityPlayerMP owner;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final Chunk chunk;
    private final ItemStack station;
    private ItemStack held;
    private boolean pinned;
    private final Map<MineralPort, Supplier<MetaTileEntity>> attached = new EnumMap<>(MineralPort.class);

    MineralSite(String name, WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team,
        FlytrapLedger ledger) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.owner = owner;
        this.team = team;
        this.ledger = ledger;
        chunk = loaded();
        station = Works.stack("biotech:" + name);
        held = ItemStack.copyItemStack(owner.getHeldItem());
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean editable(int wx, int wy, int wz) {
        double reach = owner.theItemInWorldManager.getBlockReachDistance();
        double distance = owner.getDistanceSq(wx + 0.5, wy + 0.5, wz + 0.5);
        return chunk != null && loaded() == chunk
            && chunk.isChunkLoaded
            && chunk.worldObj == world
            && (wx >> 4) == chunk.xPosition
            && (wz >> 4) == chunk.zPosition
            && wy >= 0
            && wy < world.getActualHeight()
            && reach > 0
            && distance <= reach * reach
            && distance < 64
            && InteractionAccess.editable(world, owner, wx, wy, wz);
    }

    /** After the torch check, all work requires an empty hand and the same set of real ports. */
    void pin() {
        held = null;
        pinned = true;
    }

    boolean waitingForOperator() {
        return owner.getHeldItem() != null || owner.openContainer != owner.inventoryContainer;
    }

    boolean connected() {
        if (station == null || !InteractionAccess.online(world, owner)
            || owner.isSneaking()
            || pinned && (owner.capabilities.isCreativeMode || waitingForOperator())
            || !ItemStack.areItemStacksEqual(held, owner.getHeldItem())
            || !editable(x, y, z)
            || chunk.getBlock(x & 15, y, z & 15) != Block.getBlockFromItem(station.getItem())
            || chunk.getBlockMetadata(x & 15, y, z & 15) != station.getItemDamage()
            || chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15))
            || SitePorts.locked(world, x, y, z)
            || ledger != FlytrapLedger.get(world)
            || !ledger.available()
            || !team.equals(ledger.resolve(team))
            || !team.equals(FlytrapTile.teamOf(owner))) return false;
        for (Supplier<MetaTileEntity> port : attached.values()) if (port.get() == null) return false;
        return !pinned || ShiftManager.current(world, x, y, z, owner);
    }

    <T extends MetaTileEntity> T at(MineralPort port, Class<T> type) {
        Supplier<MetaTileEntity> captured = attached.get(port);
        if (captured != null) return type.cast(captured.get());
        if (pinned) return null;
        T device = read(port, type);
        if (device != null) {
            BaseMetaTileEntity base = (BaseMetaTileEntity) device.getBaseMetaTileEntity();
            BooleanSupplier settings = settings(device);
            attached.put(
                port,
                () -> read(port, type) == device && device.getBaseMetaTileEntity() == base && settings.getAsBoolean()
                    ? device
                    : null);
        }
        return device;
    }

    /** The main panel can be turned independently of GT's item/fluid output face. */
    private static BooleanSupplier settings(MetaTileEntity device) {
        if (device instanceof MTEBasicMachineWithRecipe) {
            MTEBasicMachineWithRecipe machine = (MTEBasicMachineWithRecipe) device;
            ForgeDirection panel = machine.mMainFacing;
            boolean items = machine.doesAutoOutput(), fluids = machine.doesAutoOutputFluids();
            boolean filter = machine.mDisableFilter, stack = machine.mDisableMultiStack;
            boolean shared = machine.mAllowInputFromOutputSide;
            return () -> machine.mMainFacing == panel && machine.doesAutoOutput() == items
                && machine.doesAutoOutputFluids() == fluids
                && machine.mDisableFilter == filter
                && machine.mDisableMultiStack == stack
                && machine.mAllowInputFromOutputSide == shared;
        }
        if (device instanceof MTEHatchInputBus) {
            MTEHatchInputBus bus = (MTEHatchInputBus) device;
            boolean sort = bus.disableSort, filter = bus.disableFilter, limited = bus.disableLimited;
            return () -> bus.disableSort == sort && bus.disableFilter == filter && bus.disableLimited == limited;
        }
        if (device instanceof MTEHatchInput) {
            MTEHatchInput tank = (MTEHatchInput) device;
            boolean filter = tank.disableFilter;
            return () -> tank.disableFilter == filter;
        }
        if (device instanceof MTEHatchOutput) {
            MTEHatchOutput tank = (MTEHatchOutput) device;
            byte mode = tank.getMode();
            return () -> tank.getMode() == mode;
        }
        return () -> true;
    }

    private <T extends MetaTileEntity> T read(MineralPort port, Class<T> type) {
        int wx = x + port.x, wy = y + port.y, wz = z + port.z;
        if (!editable(wx, wy, wz) || chunk.getBlock(wx & 15, wy, wz & 15) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(wx & 15, wy, wz & 15));
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != wx
            || tile.yCoord != wy
            || tile.zCoord != wz) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (!HatchAccess.available(base) || base.getTimer() <= 5
            || base.privateAccess()
            || base.getFrontFacing() != port.face
            || !owner.getUniqueID()
                .equals(base.getOwnerUuid())
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != type)
            return null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(side)) return null;
        T device = type.cast(base.getMetaTileEntity());
        if (device.getBaseMetaTileEntity() != base || !device.isValid()
            || !device.isAccessAllowed(owner)
            || device.getTileEntityBaseType() != chunk.getBlockMetadata(wx & 15, wy, wz & 15)) return null;
        if (device instanceof MTEHatch) {
            if (((MTEHatch) device).getMachineCraftingIcon() != null) return null;
            if (device instanceof MTEHatchInputBus) {
                MTEHatchInputBus input = (MTEHatchInputBus) device;
                if (input.mRecipeMap != null || input.getStackInSlot(input.getCircuitSlot()) != null) return null;
            }
            if (device instanceof MTEHatchInput && ((MTEHatchInput) device).mRecipeMap != null) return null;
            if (device instanceof MTEHatchOutputBus && ((MTEHatchOutputBus) device).isLocked()) return null;
            if (device instanceof MTEHatchOutput && ((MTEHatchOutput) device).isFluidLocked()) return null;
        } else
            if (!(device instanceof MTEBasicMachineWithRecipe) || !supported((MTEBasicMachineWithRecipe) device, port))
                return null;
        return device;
    }

    private static boolean supported(MTEBasicMachineWithRecipe machine, MineralPort port) {
        ItemStack sample = port.stack();
        boolean reactor = port == MineralPort.REACTOR;
        return sample != null && sample.getItemDamage() == machine.getBaseMetaTileEntity()
            .getMetaTileID()
            && machine.mTier == (reactor ? 1 : 4)
            && machine.maxEUInput() == (reactor ? TierEU.LV : TierEU.EV)
            && machine.getRecipeMap() == (reactor ? RecipeMaps.chemicalReactorRecipes : RecipeMaps.autoclaveRecipes)
            && machine.mInputSlotCount == 2
            && machine.mOutputItems.length == (reactor ? 2 : 3)
            && (machine.mMainFacing == ForgeDirection.NORTH || machine.mMainFacing == ForgeDirection.SOUTH)
            && machine.allowSelectCircuit()
            && machine.getStackInSlot(machine.getCircuitSlot()) == null
            && machine.getStackInSlot(machine.getSpecialSlotIndex()) == null;
    }
}
