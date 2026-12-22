package biotech.platform.gtnh.water;

import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.water.WaterParts;
import biotech.core.industry.water.WaterLayout;
import biotech.core.industry.water.WaterLayout.Cell;
import biotech.core.industry.water.WaterLayout.Part;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.machine.ShiftManager;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.enums.TierEU;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.recipe.RecipeMaps;

/** Only the local row and explicitly requested external cutters are examined. No chunk loads or tile creation. */
final class WaterMount {

    private final WorldServer world;
    private final EntityPlayerMP owner;
    private final int x, y, z;
    private final Chunk chunk;
    private final List<Cell> row;
    private final Map<Integer, BoundHatch> tanks = new HashMap<>();
    private final Map<MetaTileEntity, BaseMetaTileEntity> bases = new IdentityHashMap<>();
    int fault;

    WaterMount(WorldServer world, EntityPlayerMP owner, int x, int y, int z, boolean paired) {
        this.world = world;
        this.owner = owner;
        this.x = x;
        this.y = y;
        this.z = z;
        chunk = loaded();
        row = paired ? WaterLayout.KIDNEY : WaterLayout.POOL;
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean accessible(int wx, int wz) {
        double reach = Math.min(8, owner.theItemInWorldManager.getBlockReachDistance());
        return chunk != null && chunk == loaded()
            && chunk.isChunkLoaded
            && chunk.worldObj == world
            && chunk.xPosition == (wx >> 4)
            && chunk.zPosition == (wz >> 4)
            && y >= 0
            && y < world.getActualHeight()
            && reach > 0
            && owner.getDistanceSq(wx + 0.5, y + 0.5, wz + 0.5) <= reach * reach
            && InteractionAccess.editable(world, owner, wx, y, wz)
            && !SitePorts.locked(world, wx, y, wz);
    }

    MTEHatchInput tank(int offset) {
        return tanks.get(offset).tank;
    }

    /** Keep the physical port and its configuration, never a fluid balance. */
    private static final class BoundHatch {

        final MTEHatchInput tank;
        final boolean disableFilter;
        final int capacity;

        BoundHatch(MTEHatchInput tank) {
            this.tank = tank;
            disableFilter = tank.disableFilter;
            capacity = tank.getCapacity();
        }

        boolean matches(MTEHatchInput other) {
            return tank == other && disableFilter == other.disableFilter && capacity == other.getCapacity();
        }
    }

    boolean current() {
        return ShiftManager.current(world, x, y, z, owner);
    }

    boolean occupied(boolean paired) {
        return WaterWatch.overlaps(paired, this::claimed);
    }

    /** A valid competing row has to occupy this same chunk. Never probe a neighbour by loading it. */
    private boolean claimed(int offset, Part part) {
        int wx = x + offset;
        if (chunk == null || chunk.xPosition != (wx >> 4) || !ShiftManager.active(world, wx, y, z)) return false;
        ItemStack expected = WaterParts.stack(part);
        return expected != null && chunk.getBlock(wx & 15, y, z & 15) == Block.getBlockFromItem(expected.getItem())
            && chunk.getBlockMetadata(wx & 15, y, z & 15) == expected.getItemDamage();
    }

    boolean check() {
        for (Cell cell : row) {
            int wx = x + cell.x;
            fault = wx;
            ItemStack expected = WaterParts.stack(cell.part);
            if (expected == null) return false;
            if (cell.part == Part.SOURCE || cell.part == Part.BUFFER) {
                MTEHatchInput tank = device(wx, z, MTEHatchInput.class);
                if (tank == null || tank.getBaseMetaTileEntity()
                    .getMetaTileID() != expected.getItemDamage()
                    || tank.getBaseMetaTileEntity()
                        .getFrontFacing() != (cell.part == Part.SOURCE ? NORTH : SOUTH)
                    || tank.mRecipeMap != null
                    || tank.getMachineCraftingIcon() != null) return false;
                if (!tanks.computeIfAbsent(cell.x, key -> new BoundHatch(tank))
                    .matches(tank)) return false;
            } else if (!accessible(wx, z)
                || chunk.getBlock(wx & 15, y, z & 15) != Block.getBlockFromItem(expected.getItem())
                || chunk.getBlockMetadata(wx & 15, y, z & 15) != expected.getItemDamage()
                || chunk.chunkTileEntityMap.containsKey(new ChunkPosition(wx & 15, y, z & 15))) return false;
        }
        return true;
    }

    MTEBasicMachineWithRecipe cutter(int poolX) {
        MTEBasicMachineWithRecipe machine = device(
            x + poolX,
            z + WaterLayout.CUTTER_Z,
            MTEBasicMachineWithRecipe.class);
        return machine != null && machine.getRecipeMap() == RecipeMaps.cutterRecipes
            && machine.getBaseMetaTileEntity()
                .getMetaTileID() == MetaTileEntityIDs.CUTTING_MACHINE_EV.ID
            && machine.mTier == 4
            && machine.maxEUInput() == TierEU.EV
            && machine.mInputSlotCount == 2
            && machine.mOutputItems.length == 4
            && machine.isLiquidInput(NORTH) ? machine : null;
    }

    private <T extends MetaTileEntity> T device(int wx, int wz, Class<T> type) {
        if (!accessible(wx, wz) || chunk.getBlock(wx & 15, y, wz & 15) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(wx & 15, y, wz & 15));
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != wx
            || tile.yCoord != y
            || tile.zCoord != wz) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (!HatchAccess.available(base) || base.getTimer() <= 5
            || base.privateAccess()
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
            || device.getTileEntityBaseType() != chunk.getBlockMetadata(wx & 15, y, wz & 15)) return null;
        BaseMetaTileEntity bound = bases.putIfAbsent(device, base);
        return bound == null || bound == base ? device : null;
    }
}
