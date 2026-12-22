package biotech.platform.gtnh.lotus;

import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;

import biotech.content.gtnh.lotus.LotusRecipes;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.Works;
import cpw.mods.fml.common.registry.GameRegistry;

/** A bench between the original machines. Its block drop carries no history, stock or research. */
public final class LotusStation extends BlockContainer {

    static LotusStation block;

    private LotusStation() {
        super(Material.iron);
        setBlockName(BioTech.ID + "." + LotusRecipes.KEY);
        setBlockTextureName(BioTech.ID + ":" + LotusRecipes.KEY);
        setStepSound(soundTypeMetal);
        setHardness(4F);
        setResistance(10F);
        setCreativeTab(CreativeTabs.tabBlock);
        setHarvestLevel("pickaxe", 1);
    }

    public static void register() {
        block = new LotusStation();
        GameRegistry.registerBlock(block, LotusRecipes.KEY);
        GameRegistry.registerTileEntity(LotusTile.class, BioTech.ID + ":" + LotusRecipes.KEY);
        MinecraftForge.EVENT_BUS.register(LotusIdentity.INSTANCE);
    }

    public static void recipes() {
        LotusRecipes.register(Works.stack("biotech:museum"), new ItemStack(block));
    }

    @Override
    public TileEntity createNewTileEntity(World world, int metadata) {
        return new LotusTile();
    }

    @Override
    public int getMobilityFlag() {
        return 2;
    }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
        if (world.isRemote || !(placer instanceof EntityPlayerMP)) return;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile instanceof LotusTile) ((LotusTile) tile).placed((EntityPlayerMP) placer);
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX,
        float hitY, float hitZ) {
        if (world.isRemote || !(player instanceof EntityPlayerMP)) return true;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile instanceof LotusTile) ((LotusTile) tile).use((EntityPlayerMP) player);
        return true;
    }
}
