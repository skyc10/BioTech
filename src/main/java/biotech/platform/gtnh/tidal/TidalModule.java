package biotech.platform.gtnh.tidal;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraftforge.common.MinecraftForge;

import biotech.content.gtnh.tidal.TidalParts;
import biotech.platform.gtnh.BioTech;
import cpw.mods.fml.common.registry.GameRegistry;

/** Only the backplane ticks. A relay is a physical connection, never an automatically elected controller. */
public final class TidalModule {

    static Block backplane, relay, bus;

    private TidalModule() {}

    public static void register() {
        backplane = register("tidal_backplane", new TidalBackplane());
        relay = register("tidal_relay", new Block(Material.iron) {});
        bus = register("tidal_bus", new Block(Material.iron) {});
        GameRegistry.registerTileEntity(TidalTile.class, BioTech.ID + ":tidal_backplane");
        MinecraftForge.EVENT_BUS.register(new TidalClaims());
    }

    private static Block register(String id, Block block) {
        block.setBlockName(BioTech.ID + "." + id)
            .setBlockTextureName(BioTech.ID + ":" + id)
            .setHardness(4F)
            .setResistance(10F)
            .setCreativeTab(CreativeTabs.tabBlock);
        block.setHarvestLevel("pickaxe", 1);
        GameRegistry.registerBlock(block, id);
        return block;
    }

    public static void recipes() {
        TidalParts.register(backplane, relay, bus);
    }
}
