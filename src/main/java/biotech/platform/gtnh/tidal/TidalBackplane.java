package biotech.platform.gtnh.tidal;

import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

final class TidalBackplane extends BlockContainer {

    private static final ForgeDirection[] TOWARDS_PLAYER = { ForgeDirection.NORTH, ForgeDirection.EAST,
        ForgeDirection.SOUTH, ForgeDirection.WEST };

    TidalBackplane() {
        super(Material.iron);
    }

    @Override
    public TileEntity createNewTileEntity(World world, int metadata) {
        return new TidalTile();
    }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
        if (world.isRemote) return;
        ForgeDirection front = TOWARDS_PLAYER[MathHelper.floor_double(placer.rotationYaw * 4.0 / 360.0 + 0.5) & 3];
        world.setBlockMetadataWithNotify(x, y, z, front.ordinal(), 2);
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile instanceof TidalTile && placer instanceof EntityPlayer)
            ((TidalTile) tile).placed((EntityPlayer) placer);
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX,
        float hitY, float hitZ) {
        if (world.isRemote) return true;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile instanceof TidalTile) ((TidalTile) tile).interact(player);
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean removedByPlayer(World world, EntityPlayer player, int x, int y, int z) {
        if (world.isRemote) return super.removedByPlayer(world, player, x, y, z);
        TileEntity tile = world.getTileEntity(x, y, z);
        if (!(tile instanceof TidalTile) || !((TidalTile) tile).allowRemoval(player)) return false;
        boolean removed = false;
        try {
            removed = super.removedByPlayer(world, player, x, y, z);
            return removed;
        } finally {
            ((TidalTile) tile).finishRemoval(removed);
        }
    }

    @Override
    public void harvestBlock(World world, EntityPlayer player, int x, int y, int z, int meta) {
        if (world.getBlock(x, y, z) != this) super.harvestBlock(world, player, x, y, z, meta);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int meta) {
        return meta < 2 || side == meta ? super.getIcon(side, meta) : TidalModule.bus.getIcon(side, 0);
    }
}
