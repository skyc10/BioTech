package biotech.platform.gtnh.gallery;

import static net.minecraftforge.common.util.ForgeDirection.DOWN;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.UP;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.EnumMap;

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

import biotech.content.gtnh.gallery.GalleryParts;
import biotech.core.industry.gallery.GallerySpan;
import biotech.core.industry.gallery.GallerySpan.Cell;
import biotech.core.industry.gallery.GallerySpan.Part;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.machine.HatchAccess;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.TierEU;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.recipe.RecipeMaps;

/** One server-thread visit. The gallery never adopts the colony's buses or looks inside them. */
final class GalleryMount {

    private static final Part[] EQUIPMENT = { Part.FEED, Part.IN_BUS, Part.OUT_BUS, Part.RETURN, Part.BUFFER,
        Part.MIXER, Part.RECEIVER };

    private final WorldServer world;
    private final EntityPlayerMP owner;
    private final int x, y, z;
    private final Chunk chunk;
    private final EnumMap<Part, BaseMetaTileEntity> bases = new EnumMap<>(Part.class);
    private final EnumMap<Part, MetaTileEntity> devices = new EnumMap<>(Part.class);
    private final EnumMap<Part, ItemStack> samples = new EnumMap<>(Part.class);
    Cell fault;

    GalleryMount(WorldServer world, EntityPlayerMP owner, int x, int y, int z) {
        this.world = world;
        this.owner = owner;
        this.x = x;
        this.y = y;
        this.z = z;
        chunk = loaded();
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    MTEHatchInput tank(Part part) {
        return (MTEHatchInput) devices.get(part);
    }

    MTEBasicMachineWithRecipe mixer() {
        return (MTEBasicMachineWithRecipe) devices.get(Part.MIXER);
    }

    /** In a running shift a GT base, its meta tile and the chunk must all be the original instances. */
    Object[] endpoints() {
        Object[] result = new Object[1 + 2 * EQUIPMENT.length];
        result[0] = chunk;
        int i = 1;
        for (Part part : EQUIPMENT) {
            result[i++] = bases.get(part);
            result[i++] = devices.get(part);
        }
        return result;
    }

    boolean check() {
        fault = null;
        if (chunk == null || !GallerySpan.fits(x, y, z, world.getActualHeight())
            || chunk.xPosition != (x >> 4)
            || chunk.zPosition != (z >> 4)
            || chunk.worldObj != world) return false;
        for (Cell cell : GallerySpan.BLOCKS) if (!check(cell)) return false;
        for (Cell cell : GallerySpan.AISLE) if (!check(cell)) return false;
        for (Cell cell : GallerySpan.COLONY) if (!check(cell)) return false;
        fault = null;
        return true;
    }

    private boolean check(Cell cell) {
        fault = cell;
        int wx = x + cell.x, wy = y + cell.y, wz = z + cell.z;
        if (chunk != loaded() || !chunk.isChunkLoaded
            || !InteractionAccess.editable(world, owner, wx, wy, wz)
            || SitePorts.locked(world, wx, wy, wz)) return false;
        Block block = chunk.getBlock(wx & 15, wy, wz & 15);
        ChunkPosition pos = new ChunkPosition(wx & 15, wy, wz & 15);
        if (cell.part == Part.AISLE) return block == Blocks.air && !chunk.chunkTileEntityMap.containsKey(pos);
        int meta = chunk.getBlockMetadata(wx & 15, wy, wz & 15);
        ItemStack sample = samples.computeIfAbsent(cell.part, GalleryParts::stack);
        if (sample == null || block != Block.getBlockFromItem(sample.getItem())) return false;
        if (block != GregTechAPI.sBlockMachines) {
            return meta == sample.getItemDamage() && !chunk.chunkTileEntityMap.containsKey(pos);
        }
        double reach = Math.min(8, owner.theItemInWorldManager.getBlockReachDistance());
        if (!(reach > 0 && owner.getDistanceSq(wx + 0.5, wy + 0.5, wz + 0.5) <= reach * reach)) return false;
        // Never call a helper that assigns ownership to an unclaimed tile during a probe.
        TileEntity tile = chunk.chunkTileEntityMap.get(pos);
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != wx
            || tile.yCoord != wy
            || tile.zCoord != wz) return false;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (!HatchAccess.available(base) || base.getTimer() <= 5
            || base.privateAccess()
            || !owner.getUniqueID()
                .equals(base.getOwnerUuid())
            || !(base.getMetaTileEntity() instanceof MetaTileEntity)) return false;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(side)) return false;
        MetaTileEntity device = (MetaTileEntity) base.getMetaTileEntity();
        if (device.getBaseMetaTileEntity() != base || device.getTileEntityBaseType() != meta
            || !device.isValid()
            || !device.isAccessAllowed(owner)
            || !port(cell.part, base, device, sample)) return false;
        if (devices.containsKey(cell.part)) {
            return devices.get(cell.part) == device && bases.get(cell.part) == base;
        }
        devices.put(cell.part, device);
        bases.put(cell.part, base);
        return true;
    }

    private static boolean port(Part part, BaseMetaTileEntity base, MetaTileEntity device, ItemStack sample) {
        ForgeDirection face = base.getFrontFacing();
        if (part == Part.MIXER) {
            if (device.getClass() != MTEBasicMachineWithRecipe.class || base.getMetaTileID() != sample.getItemDamage())
                return false;
            MTEBasicMachineWithRecipe machine = (MTEBasicMachineWithRecipe) device;
            return face == UP && machine.mMainFacing == SOUTH
                && machine.mTier == 1
                && machine.maxEUInput() == TierEU.LV
                && machine.getRecipeMap() == RecipeMaps.mixerRecipes
                && machine.allowSelectCircuit()
                && machine.isDrainableStackSeparate()
                && machine.mInputSlotCount == 6
                && machine.mOutputItems.length == 1
                && machine.doesAutoOutputFluids()
                && !machine.doesAutoOutput();
        }
        if (!(device instanceof MTEHatch) || ((MTEHatch) device).getMachineCraftingIcon() != null) return false;
        if (part == Part.IN_BUS) {
            return face == WEST && device.getClass() == MTEHatchInputBus.class
                && ((MTEHatchInputBus) device).mRecipeMap == null;
        }
        if (part == Part.OUT_BUS) return face == EAST && device.getClass() == MTEHatchOutputBus.class;
        if (device.getClass() != MTEHatchInput.class || ((MTEHatchInput) device).mRecipeMap != null) return false;
        if (part == Part.FEED) return face == NORTH;
        if (part == Part.RETURN) return face == SOUTH;
        return base.getMetaTileID() == sample.getItemDamage()
            && (part == Part.BUFFER && face == WEST || part == Part.RECEIVER && face == DOWN);
    }
}
