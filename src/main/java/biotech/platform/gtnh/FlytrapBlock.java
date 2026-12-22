package biotech.platform.gtnh;

import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.factory.GuiFactories;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The Forge controller uses ordinary GT ports, without reserving or renumbering GregTech machines. */
final class FlytrapBlock extends BlockContainer {

    private static final ForgeDirection[] TOWARDS_PLAYER = { ForgeDirection.NORTH, ForgeDirection.EAST,
        ForgeDirection.SOUTH, ForgeDirection.WEST };

    FlytrapBlock() {
        super(Material.iron);
    }

    @Override
    public TileEntity createNewTileEntity(World world, int metadata) {
        return new FlytrapTile();
    }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
        if (world.isRemote) return;
        ForgeDirection front = TOWARDS_PLAYER[MathHelper.floor_double(placer.rotationYaw * 4.0 / 360.0 + 0.5) & 3];
        world.setBlockMetadataWithNotify(x, y, z, front.ordinal(), 2);
        // Forge can replace a mod tile when its metadata changes. Bind only the surviving tile.
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile instanceof FlytrapTile && placer instanceof EntityPlayerMP) {
            ((FlytrapTile) tile).placed((EntityPlayerMP) placer, front);
        }
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX,
        float hitY, float hitZ) {
        if (world.isRemote) return true;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile instanceof FlytrapTile && player instanceof EntityPlayerMP) {
            FlytrapTile machine = (FlytrapTile) tile;
            if (player.isSneaking() && player.getHeldItem() == null) machine.showLineage(player);
            else if (machine.open(player)) GuiFactories.tileEntity()
                .open(player, machine);
        }
        return true;
    }

    // Forge 1.7.10 delegates the six-argument hook to this one. Older area tools call it directly.
    @Override
    @SuppressWarnings("deprecation")
    public boolean removedByPlayer(World world, EntityPlayer player, int x, int y, int z) {
        if (!world.isRemote) {
            TileEntity tile = world.getTileEntity(x, y, z);
            if (!(tile instanceof FlytrapTile) || !((FlytrapTile) tile).canDismantle(player)) return false;
        }
        return super.removedByPlayer(world, player, x, y, z);
    }

    @Override
    public void harvestBlock(World world, EntityPlayer player, int x, int y, int z, int meta) {
        // Some area tools still call harvestBlock after removal was denied.
        if (world.getBlock(x, y, z) != this) super.harvestBlock(world, player, x, y, z, meta);
    }

    @Override
    public void breakBlock(World world, int x, int y, int z, Block oldBlock, int oldMeta) {
        if (!world.isRemote) {
            TileEntity tile = world.getTileEntity(x, y, z);
            if (tile instanceof FlytrapTile) ((FlytrapTile) tile).dismantle();
        }
        super.breakBlock(world, x, y, z, oldBlock, oldMeta);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int meta) {
        return meta < 2 || side == meta ? super.getIcon(side, meta) : BioTech.frame.getIcon(side, 0);
    }
}
