package biotech.integrations.structurepreview;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.structurelib.alignment.constructable.IMultiblockInfoContainer;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;

import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Cell;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.platform.gtnh.FlytrapTile;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** StructureLib's client registry feeds both the BlockRenderer6343 index and its NEI viewer. */
@SideOnly(Side.CLIENT)
public final class FlytrapPreview implements IMultiblockInfoContainer<FlytrapTile> {

    // Both virtual worlds can have isRemote == false. Never accept a real world or another mod's preview world.
    private static final String INDEX = "blockrenderer6343.client.world.ObserverWorld";
    private static final String VIEW = "blockrenderer6343.client.world.TrackedDummyWorld";
    private final Block controller, frame, glass, stem;

    private FlytrapPreview(Block controller, Block frame, Block glass, Block stem) {
        this.controller = controller;
        this.frame = frame;
        this.glass = glass;
        this.stem = stem;
    }

    public static void register(Block controller, Block frame, Block glass, Block stem) {
        if (!IMultiblockInfoContainer.contains(FlytrapTile.class)) {
            IMultiblockInfoContainer
                .registerTileClass(FlytrapTile.class, new FlytrapPreview(controller, frame, glass, stem));
        }
    }

    private static World previewWorld(FlytrapTile tile) {
        World world = tile == null ? null : tile.getWorldObj();
        if (world == null) return null;
        String type = world.getClass()
            .getName();
        return INDEX.equals(type) || VIEW.equals(type) ? world : null;
    }

    @Override
    public ISurvivalConstructable toConstructable(FlytrapTile tile, ExtendedFacing facing) {
        // The registry is shared with the integrated server. Leave real controller clicks to BioTech.
        if (previewWorld(tile) == null) return null;
        return IMultiblockInfoContainer.super.toConstructable(tile, facing);
    }

    @Override
    public int survivalConstruct(ItemStack trigger, int budget, ISurvivalBuildEnvironment env, FlytrapTile tile,
        ExtendedFacing facing) {
        // BlockRenderer6343 1.4.26 uses -2 to request one call to construct() instead of repeated survival placement.
        return previewWorld(tile) == null ? 0 : -2;
    }

    @Override
    public void construct(ItemStack trigger, boolean hintsOnly, FlytrapTile tile, ExtendedFacing facing) {
        World world = previewWorld(tile);
        if (world == null || hintsOnly) return;
        boolean index = INDEX.equals(
            world.getClass()
                .getName());
        // The viewer is a fixed south-facing example, matching the assembly guide and the server's 125 checks.
        for (Cell cell : FlytrapShape.cells(Facing.SOUTH)) {
            int x = tile.xCoord + cell.dx;
            int y = tile.yCoord + cell.dy;
            int z = tile.zCoord + cell.dz;
            switch (cell.role) {
                case AIR:
                    break;
                case CONTROLLER:
                    // The index starts with just a tile. It obtains the result stack from the block at this position.
                    world.setBlock(x, y, z, controller, index ? 0 : ForgeDirection.SOUTH.ordinal(), 2);
                    // The viewer ticks every tile once after construction. Keep the display controller inert.
                    TileEntity display = world.getTileEntity(x, y, z);
                    if (display instanceof FlytrapTile) display.invalidate();
                    break;
                case FRAME:
                    world.setBlock(x, y, z, frame, 0, 2);
                    break;
                case GLASS:
                    world.setBlock(x, y, z, glass, 0, 2);
                    break;
                case STEM:
                    world.setBlock(x, y, z, stem, 0, 2);
                    break;
                case INPUT:
                    hatch(world, x, y, z, MetaTileEntityIDs.INPUT_BUS_LV, ForgeDirection.NORTH, index);
                    break;
                case LEAF:
                    hatch(world, x, y, z, MetaTileEntityIDs.INPUT_BUS_LV, ForgeDirection.SOUTH, index);
                    break;
                case OUTPUT:
                    hatch(world, x, y, z, MetaTileEntityIDs.OUTPUT_BUS_LV, ForgeDirection.SOUTH, index);
                    break;
                case ENERGY:
                    hatch(world, x, y, z, MetaTileEntityIDs.ENERGY_HATCH_EV, ForgeDirection.WEST, index);
                    break;
                case MAINTENANCE:
                    hatch(world, x, y, z, MetaTileEntityIDs.MAINTENANCE_HATCH, ForgeDirection.EAST, index);
                    break;
            }
        }
    }

    private static void hatch(World world, int x, int y, int z, MetaTileEntityIDs type, ForgeDirection front,
        boolean index) {
        Block machines = GregTechAPI.sBlockMachines;
        short id = (short) type.ID;
        IMetaTileEntity prototype = GregTechAPI.METATILEENTITIES[id];
        if (machines == null || prototype == null) return;
        int meta = prototype.getTileEntityBaseType();
        if (index) {
            // ObserverWorld hashes the block before creating its tile. Supply the item ID without starting the MTE.
            if (world.getBlock(x, y, z) == machines) return;
            TileEntity marker = machines.createTileEntity(world, meta);
            if (!(marker instanceof IGregTechTileEntity)) return;
            ((IGregTechTileEntity) marker).setMetaTileID(id);
            world.setTileEntity(x, y, z, marker);
            world.setBlock(x, y, z, machines, meta, 2);
            return;
        }
        world.setBlock(x, y, z, machines, meta, 2);
        TileEntity display = world.getTileEntity(x, y, z);
        if (display instanceof IGregTechTileEntity) {
            IGregTechTileEntity port = (IGregTechTileEntity) display;
            port.setInitialValuesAsNBT(null, id);
            port.setFrontFacing(front);
        }
    }

    @Override
    public String[] getDescription(ItemStack trigger) {
        return new String[] { StatCollector.translateToLocal("biotech.preview.flytrap.front"),
            StatCollector.translateToLocal("biotech.preview.flytrap.sides"),
            StatCollector.translateToLocal("biotech.preview.flytrap.leaf") };
    }
}
