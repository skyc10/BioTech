package biotech.platform.gtnh.bamboo;

import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import biotech.content.gtnh.bamboo.BambooParts;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.Works;
import cpw.mods.fml.common.registry.GameRegistry;

/** No inventory in this block. Breaking it leaves all live materials and paid work in the original GT machines. */
public final class BambooStation extends BlockContainer {

    static BambooStation block;

    private BambooStation() {
        super(Material.iron);
        setBlockName(BioTech.ID + "." + BambooParts.KEY);
        setBlockTextureName(BioTech.ID + ":" + BambooParts.KEY);
        setStepSound(soundTypeMetal);
        setHardness(4F);
        setResistance(10F);
        setHarvestLevel("pickaxe", 1);
        setCreativeTab(CreativeTabs.tabBlock);
    }

    public static void register() {
        block = new BambooStation();
        GameRegistry.registerBlock(block, BambooParts.KEY);
        GameRegistry.registerTileEntity(BambooTile.class, BioTech.ID + ":" + BambooParts.KEY);
    }

    public static void recipes() {
        BambooParts.register(block, Works::stack);
    }

    @Override
    public TileEntity createNewTileEntity(World world, int metadata) {
        return new BambooTile();
    }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
        if (!world.isRemote && placer instanceof EntityPlayerMP) {
            TileEntity tile = world.getTileEntity(x, y, z);
            if (tile instanceof BambooTile) ((BambooTile) tile).placed((EntityPlayerMP) placer);
        }
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX,
        float hitY, float hitZ) {
        if (!world.isRemote && player instanceof EntityPlayerMP) {
            TileEntity tile = world.getTileEntity(x, y, z);
            if (tile instanceof BambooTile) ((BambooTile) tile).use((EntityPlayerMP) player);
        }
        return true;
    }

    @Override
    public int getMobilityFlag() {
        return 2;
    }
}
