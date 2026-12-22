package biotech.platform.gtnh.resonance;

import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

final class ResonanceHub extends BlockContainer {

    ResonanceHub() {
        super(Material.iron);
    }

    @Override
    public TileEntity createNewTileEntity(World world, int metadata) {
        return new ResonanceTile();
    }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
        if (world.isRemote || !(placer instanceof EntityPlayer)) return;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile instanceof ResonanceTile) ((ResonanceTile) tile).placed((EntityPlayer) placer);
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX,
        float hitY, float hitZ) {
        if (world.isRemote) return true;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile instanceof ResonanceTile) ((ResonanceTile) tile).interact(player);
        return true;
    }
}
