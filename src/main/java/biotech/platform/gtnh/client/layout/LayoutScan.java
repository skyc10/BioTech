package biotech.platform.gtnh.client.layout;

import static biotech.content.plan.LayoutView.State.BLOCKED;
import static biotech.content.plan.LayoutView.State.CLEAR;
import static biotech.content.plan.LayoutView.State.MATCH;
import static biotech.content.plan.LayoutView.State.MISSING;
import static biotech.content.plan.LayoutView.State.REFERENCE;
import static biotech.content.plan.LayoutView.State.UNKNOWN;
import static biotech.content.plan.LayoutView.State.WRONG;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.client.multiplayer.ChunkProviderClient;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.bill.BillStructures;
import biotech.content.plan.AssemblyFaces;
import biotech.content.plan.AssemblyPlan;
import biotech.content.plan.AssemblyPlan.Cell;
import biotech.content.plan.LayoutView.Face;
import biotech.content.plan.LayoutView.Mark;
import biotech.content.plan.LayoutView.State;
import biotech.content.plan.StructureKit;
import biotech.content.plan.StructureKit.Piece;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;

/** Client-side placement hints only. Keep neither the client world nor any of its chunks or machines. */
@SideOnly(Side.CLIENT)
public final class LayoutScan {

    // Machine IDs do not sort by voltage. Only these regular GT hatches share the supported interface.
    private static final MetaTileEntityIDs[] ENERGY = { MetaTileEntityIDs.ENERGY_HATCH_ULV,
        MetaTileEntityIDs.ENERGY_HATCH_LV, MetaTileEntityIDs.ENERGY_HATCH_MV, MetaTileEntityIDs.ENERGY_HATCH_HV,
        MetaTileEntityIDs.ENERGY_HATCH_EV, MetaTileEntityIDs.ENERGY_HATCH_IV, MetaTileEntityIDs.ENERGY_HATCH_LuV,
        MetaTileEntityIDs.ENERGY_HATCH_ZPM, MetaTileEntityIDs.ENERGY_HATCH_UV, MetaTileEntityIDs.ENERGY_HATCH_UHV,
        MetaTileEntityIDs.ENERGY_HATCH_UEV, MetaTileEntityIDs.ENERGY_HATCH_UIV, MetaTileEntityIDs.ENERGY_HATCH_UMV,
        MetaTileEntityIDs.ENERGY_HATCH_UXV };
    private static final MetaTileEntityIDs[] INPUTS = { MetaTileEntityIDs.INPUT_BUS_ULV, MetaTileEntityIDs.INPUT_BUS_LV,
        MetaTileEntityIDs.INPUT_BUS_MV, MetaTileEntityIDs.INPUT_BUS_HV, MetaTileEntityIDs.INPUT_BUS_EV,
        MetaTileEntityIDs.INPUT_BUS_IV, MetaTileEntityIDs.INPUT_BUS_LuV, MetaTileEntityIDs.INPUT_BUS_ZPM,
        MetaTileEntityIDs.INPUT_BUS_UV, MetaTileEntityIDs.INPUT_BUS_UHV };
    private static final MetaTileEntityIDs[] OUTPUTS = { MetaTileEntityIDs.OUTPUT_BUS_ULV,
        MetaTileEntityIDs.OUTPUT_BUS_LV, MetaTileEntityIDs.OUTPUT_BUS_MV, MetaTileEntityIDs.OUTPUT_BUS_HV,
        MetaTileEntityIDs.OUTPUT_BUS_EV, MetaTileEntityIDs.OUTPUT_BUS_IV, MetaTileEntityIDs.OUTPUT_BUS_LuV,
        MetaTileEntityIDs.OUTPUT_BUS_ZPM, MetaTileEntityIDs.OUTPUT_BUS_UV, MetaTileEntityIDs.OUTPUT_BUS_UHV };

    private final AssemblyPlan plan;
    private final Map<Piece, ItemStack> samples = new EnumMap<>(Piece.class);

    public LayoutScan(AssemblyPlan plan) {
        this.plan = plan;
    }

    private ItemStack sample(Piece piece) {
        if (!samples.containsKey(piece)) {
            try {
                samples.put(piece, BillStructures.sample(plan.kit, piece));
            } catch (RuntimeException | LinkageError unavailable) {
                samples.put(piece, null);
            }
        }
        return samples.get(piece);
    }

    public List<Mark> scan(WorldClient world, int x, int y, int z) {
        List<Mark> marks = new ArrayList<>(plan.cells.size());
        for (Cell cell : plan.cells) {
            Face face = AssemblyFaces.front(plan, cell);
            State state;
            try {
                state = inspect(world, (long) x + cell.x, (long) y + cell.y, (long) z + cell.z, cell, face);
            } catch (RuntimeException | LinkageError unavailable) {
                state = UNKNOWN;
            }
            marks.add(new Mark(cell, state, face));
        }
        return marks;
    }

    private State inspect(WorldClient world, long x, long y, long z, Cell cell, Face face) {
        if (cell.piece == null && !cell.air) return REFERENCE;
        if (world == null || !world.isRemote || !inside(x, y, z, world.getActualHeight())) return UNKNOWN;
        Chunk chunk = cached(world, (int) x, (int) z);
        if (chunk == null) return UNKNOWN;
        int east = (int) x & 15, up = (int) y, south = (int) z & 15;
        Block actual = chunk.getBlock(east, up, south);
        if (actual == null) return UNKNOWN;
        if (cell.air) return actual == Blocks.air ? CLEAR : BLOCKED;
        ItemStack sample = sample(cell.piece);
        if (sample == null) return UNKNOWN;
        Block expected = Block.getBlockFromItem(sample.getItem());
        if (expected == null || expected == Blocks.air) return UNKNOWN;
        if (actual == Blocks.air) return MISSING;
        if (actual != expected) return WRONG;
        int wanted = sample.getItemDamage();
        if (actual != GregTechAPI.sBlockMachines) {
            int meta = chunk.getBlockMetadata(east, up, south);
            return block(cell.piece, wanted, meta, face);
        }

        // World and Chunk tile getters can create a tile on demand. Only inspect an already synced entry.
        Object tile = chunk.chunkTileEntityMap.get(new ChunkPosition(east, up, south));
        if (!(tile instanceof BaseMetaTileEntity)) return UNKNOWN;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (base.isInvalid() || base.getWorldObj() != world || base.xCoord != x || base.yCoord != y || base.zCoord != z)
            return UNKNOWN;
        IMetaTileEntity machine = base.getMetaTileEntity();
        if (machine == null) return UNKNOWN;
        ForgeDirection main = machine instanceof MTEBasicMachine ? ((MTEBasicMachine) machine).mMainFacing : null;
        return machine(
            plan.kit,
            cell.piece,
            wanted,
            base.getMetaTileID(),
            machine.getClass(),
            face,
            base.getFrontFacing(),
            main);
    }

    static Chunk cached(WorldClient world, int x, int z) {
        IChunkProvider provider = world.getChunkProvider();
        // In 1.7.10 chunkExists always returns true on the client. Only the ordinary client provider's
        // provideChunk is a cache lookup with a shared EmptyChunk fallback, including at the origin.
        if (provider == null || provider.getClass() != ChunkProviderClient.class) return null;
        int cx = x >> 4, cz = z >> 4;
        Chunk chunk = provider.provideChunk(cx, cz);
        if (chunk == null || chunk instanceof EmptyChunk
            || !chunk.isChunkLoaded
            || chunk.worldObj != world
            || chunk.xPosition != cx
            || chunk.zPosition != cz) return null;
        return chunk;
    }

    static boolean inside(long x, long y, long z, int height) {
        return x >= -30000000 && x < 30000000 && z >= -30000000 && z < 30000000 && y >= 0 && y < Math.min(256, height);
    }

    static State block(Piece piece, int wanted, int actual, Face face) {
        if (piece == Piece.CONTROLLER) return facing(face, ForgeDirection.getOrientation(actual));
        return actual == wanted ? MATCH : WRONG;
    }

    private static State facing(Face required, ForgeDirection actual) {
        if (required == Face.ANY) return MATCH;
        if (actual == null || actual == ForgeDirection.UNKNOWN) return UNKNOWN;
        return required.name()
            .equals(actual.name()) ? MATCH : WRONG;
    }

    /** GT single machines sync their panel separately from the output face used for pipes. */
    static State machine(StructureKit kit, Piece piece, int wanted, int actual, Class<?> type, Face required,
        ForgeDirection front, ForgeDirection main) {
        if (actual <= 0 || wanted <= 0 || type == null) return UNKNOWN;
        if (!supported(kit, piece, wanted, actual, type)) return WRONG;
        if (piece == Piece.MIXER) {
            State panel = facing(required, main), outlet = facing(Face.UP, front);
            if (panel == WRONG || outlet == WRONG) return WRONG;
            return panel == MATCH && outlet == MATCH ? MATCH : UNKNOWN;
        }
        if (piece == Piece.LV_CUTTER || piece == Piece.EV_ASSEMBLER) return facing(required, main);
        return facing(required, front);
    }

    private static int tier(MetaTileEntityIDs[] models, int id) {
        for (int i = 0; i < models.length; ++i) if (models[i].ID == id) return i;
        return -1;
    }

    /** A placement sample is an example bus, but a minimum power tier for the campaign stations. */
    private static boolean supported(StructureKit kit, Piece piece, int wanted, int actual, Class<?> type) {
        switch (piece) {
            case INPUT:
                return type == MTEHatchInputBus.class && tier(INPUTS, actual) >= 0;
            case OUTPUT:
            case RODS:
                return type == MTEHatchOutputBus.class && tier(OUTPUTS, actual) >= 0
                    && (kit != StructureKit.LOTUS_SEAT || actual == wanted);
            case ENERGY:
                return kit == StructureKit.T02 && type == MTEHatchEnergy.class && tier(ENERGY, actual) >= 0;
            case HV_ENERGY:
            case ZPM_ENERGY:
            case UV_ENERGY:
            case UHV_ENERGY:
            case UEV_ENERGY:
            case UIV_ENERGY:
            case UXV_ENERGY:
                int minimum = tier(ENERGY, wanted);
                return type == MTEHatchEnergy.class && minimum >= 0 && tier(ENERGY, actual) >= minimum;
            default:
                return actual == wanted || alternative(kit, piece, actual, type);
        }
    }

    private static boolean alternative(StructureKit kit, Piece piece, int actual, Class<?> type) {
        switch (piece) {
            case FLUID_INPUT:
                return (kit == StructureKit.METAL_GARDEN || kit == StructureKit.PLATINUM_COLONY)
                    && type == MTEHatchInput.class;
            case FLUID_OUTPUT:
                return kit == StructureKit.METAL_GARDEN && type == MTEHatchOutput.class;
            case LV_CUTTER:
                return kit == StructureKit.WINDOW && type == MTEBasicMachineWithRecipe.class
                    && (actual == MetaTileEntityIDs.CUTTING_MACHINE_MV.ID
                        || actual == MetaTileEntityIDs.CUTTING_MACHINE_HV.ID
                        || actual == MetaTileEntityIDs.CUTTING_MACHINE_EV.ID
                        || actual == MetaTileEntityIDs.CUTTING_MACHINE_IV.ID);
            case EV_ASSEMBLER:
                return kit == StructureKit.WINDOW && type == MTEBasicMachineWithRecipe.class
                    && actual == MetaTileEntityIDs.ASSEMBLER_IV.ID;
            default:
                return false;
        }
    }
}
