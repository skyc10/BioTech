package biotech.platform.gtnh.corridor;

import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.ExplosionEvent;

import biotech.content.gtnh.corridor.CorridorParts;
import biotech.platform.gtnh.BioTech;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.registry.GameRegistry;

/** One local tool wall, its sorting lanes, and the receiving bins share a tile. */
public final class CorridorStation extends BlockContainer {

    static CorridorStation block;

    private CorridorStation() {
        super(Material.iron);
        setBlockName(BioTech.ID + "." + CorridorParts.KEY);
        setBlockTextureName(BioTech.ID + ":" + CorridorParts.KEY);
        setStepSound(soundTypeMetal);
        setHardness(4F);
        setResistance(10F);
        setCreativeTab(CreativeTabs.tabBlock);
        setHarvestLevel("pickaxe", 1);
    }

    public static void register() {
        block = new CorridorStation();
        GameRegistry.registerBlock(block, CorridorParts.KEY);
        GameRegistry.registerTileEntity(CorridorTile.class, BioTech.ID + ":" + CorridorParts.KEY);
        MinecraftForge.EVENT_BUS.register(block);
    }

    public static void recipes() {
        CorridorParts.recipe(block);
    }

    @Override
    public TileEntity createNewTileEntity(World world, int metadata) {
        return new CorridorTile();
    }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
        if (world.isRemote || !(placer instanceof EntityPlayerMP)) return;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile instanceof CorridorTile) ((CorridorTile) tile).placed((EntityPlayerMP) placer);
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX,
        float hitY, float hitZ) {
        if (world.isRemote || !(player instanceof EntityPlayerMP)) return true;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile instanceof CorridorTile) ((CorridorTile) tile).use((EntityPlayerMP) player);
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean removedByPlayer(World world, EntityPlayer player, int x, int y, int z) {
        if (!world.isRemote) {
            TileEntity tile = world.getTileEntity(x, y, z);
            if (!(tile instanceof CorridorTile) || !((CorridorTile) tile).emptyFor(player)) return false;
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

    /** Filter before vanilla creates any explosion drops. Never load a neighbouring chunk for this check. */
    @SubscribeEvent
    public void detonate(ExplosionEvent.Detonate event) {
        World world = event.world;
        if (world.isRemote) return;
        event.getAffectedBlocks()
            .removeIf(position -> {
                int x = position.chunkPosX, y = position.chunkPosY, z = position.chunkPosZ;
                if (!world.blockExists(x, y, z) || world.getBlock(x, y, z) != this) return false;
                TileEntity tile = world.getTileEntity(x, y, z);
                return !(tile instanceof CorridorTile) || ((CorridorTile) tile).protectedContents();
            });
    }

    /** Some tools fire a break event but skip removedByPlayer. */
    @SubscribeEvent
    public void breaking(BlockEvent.BreakEvent event) {
        if (event.world.isRemote || event.block != this) return;
        TileEntity tile = event.world.getTileEntity(event.x, event.y, event.z);
        if (!(tile instanceof CorridorTile) || !((CorridorTile) tile).emptyFor(event.getPlayer()))
            event.setCanceled(true);
    }

    /** PlaceEvent sees the replacement. Use the original snapshots, including those of a multi-block placement. */
    @SubscribeEvent
    public void replacing(BlockEvent.PlaceEvent event) {
        if (event.world.isRemote) return;
        if (event instanceof BlockEvent.MultiPlaceEvent) {
            for (BlockSnapshot snapshot : ((BlockEvent.MultiPlaceEvent) event).getReplacedBlockSnapshots()) {
                if (snapshot.replacedBlock == this) {
                    event.setCanceled(true);
                    return;
                }
            }
        } else if (event.blockSnapshot.replacedBlock == this) event.setCanceled(true);
    }

    @Override
    public void breakBlock(World world, int x, int y, int z, Block oldBlock, int oldMeta) {
        if (!world.isRemote) {
            TileEntity tile = world.getTileEntity(x, y, z);
            if (tile instanceof CorridorTile) ((CorridorTile) tile).removed();
        }
        super.breakBlock(world, x, y, z, oldBlock, oldMeta);
    }
}
