package biotech.platform.gtnh.construction;

import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IIcon;
import net.minecraft.util.MathHelper;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.factory.GuiFactories;

import biotech.platform.gtnh.client.SiteClient;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Metadata keeps the horizontal front and an independent lamp bit. Neither contains economic state. */
public final class SiteBlock extends BlockContainer {

    private static final ForgeDirection[] FACES = { ForgeDirection.NORTH, ForgeDirection.EAST, ForgeDirection.SOUTH,
        ForgeDirection.WEST };

    final boolean nursery;

    public SiteBlock(boolean nursery) {
        super(Material.iron);
        this.nursery = nursery;
    }

    @Override
    public TileEntity createNewTileEntity(World world, int metadata) {
        return new SiteTile();
    }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
        if (world.isRemote || !(placer instanceof EntityPlayerMP)) return;
        ForgeDirection front = FACES[MathHelper.floor_double(placer.rotationYaw * 4.0 / 360.0 + 0.5) & 3];
        world.setBlockMetadataWithNotify(x, y, z, front.ordinal(), 2);
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile instanceof SiteTile) ((SiteTile) tile).placed((EntityPlayerMP) placer, front);
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX,
        float hitY, float hitZ) {
        if (world.isRemote || !(player instanceof EntityPlayerMP)) return true;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile instanceof SiteTile && ((SiteTile) tile).authorized(player, true)) {
            if (player.isSneaking() && player.getCurrentEquippedItem() == null) {
                int[] cells = ((SiteTile) tile).projection(player);
                SiteProjectionPacket.send((EntityPlayerMP) player, cells);
                player.addChatMessage(
                    new ChatComponentTranslation(cells.length == 0 ? "biotech.site.denied" : "biotech.site.preview"));
            } else GuiFactories.tileEntity()
                .open(player, (SiteTile) tile);
        } else player.addChatMessage(new ChatComponentTranslation("biotech.site.denied"));
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean removedByPlayer(World world, EntityPlayer player, int x, int y, int z) {
        if (!world.isRemote) {
            TileEntity tile = world.getTileEntity(x, y, z);
            if (!(tile instanceof SiteTile) || !((SiteTile) tile).canRemove(player)) {
                player.addChatMessage(new ChatComponentTranslation("biotech.site.locked"));
                return false;
            }
        }
        return super.removedByPlayer(world, player, x, y, z);
    }

    @Override
    public void harvestBlock(World world, EntityPlayer player, int x, int y, int z, int meta) {
        if (world.getBlock(x, y, z) != this) super.harvestBlock(world, player, x, y, z, meta);
    }

    @Override
    public int getMobilityFlag() {
        return 2;
    }

    @Override
    public boolean canEntityDestroy(IBlockAccess world, int x, int y, int z, Entity entity) {
        return false;
    }

    @Override
    public int getLightValue(IBlockAccess world, int x, int y, int z) {
        return (world.getBlockMetadata(x, y, z) & 8) == 0 ? 0 : 11;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int meta) {
        int front = meta & 7;
        boolean active = (meta & 8) != 0;
        boolean lateral = side != (front < 2 ? 3 : front);
        IIcon icon = lateral || active ? SiteClient.icon(nursery, lateral) : null;
        return icon == null ? super.getIcon(side, meta) : icon;
    }
}
