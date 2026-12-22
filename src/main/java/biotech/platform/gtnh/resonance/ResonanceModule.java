package biotech.platform.gtnh.resonance;

import java.util.UUID;
import java.util.function.BooleanSupplier;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.resonance.ResonanceParts;
import biotech.core.batch.WorkOrder;
import biotech.core.power.Resonance;
import biotech.core.structure.ResonanceShape;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.FlytrapTile;
import cpw.mods.fml.common.registry.GameRegistry;

public final class ResonanceModule {

    static Block hub, root, bud;

    private ResonanceModule() {}

    public static void register() {
        hub = register("resonance_hub", new ResonanceHub());
        root = register("resonance_root", new Block(Material.iron) {});
        bud = register("resonance_bud", new Block(Material.iron) {});
        GameRegistry.registerTileEntity(ResonanceTile.class, Resonance.ID);
    }

    private static Block register(String id, Block block) {
        // Keep registry IDs stable. Two planning consoles already use the short translation keys.
        block.setBlockName(BioTech.ID + ".component." + id)
            .setBlockTextureName(BioTech.ID + ":" + id)
            .setHardness(4F)
            .setResistance(10F)
            .setCreativeTab(CreativeTabs.tabBlock);
        block.setHarvestLevel("pickaxe", 1);
        GameRegistry.registerBlock(block, id);
        return block;
    }

    public static void recipes() {
        ResonanceParts.register(hub, root, bud);
    }

    /** Called only after the flytrap's own paid tick. An optional converter cannot freeze ordinary production. */
    public static int paidSteps(FlytrapTile processor, UUID team, UUID device, WorkOrder order, BooleanSupplier ready) {
        World world = processor.getWorldObj();
        int x = processor.xCoord, y = processor.yCoord - ResonanceShape.PROCESSOR.dy, z = processor.zCoord;
        if (world == null || world.isRemote || processor.isInvalid() || team == null || hub == null) return 0;
        try {
            if (!world.blockExists(x, y, z) || world.getBlock(x, y, z) != hub) return 0;
            TileEntity target = world.getTileEntity(x, y, z);
            return target instanceof ResonanceTile ? ((ResonanceTile) target).pay(processor, team, device, order, ready)
                : 0;
        } catch (RuntimeException failure) {
            LogManager.getLogger(BioTech.ID)
                .error("Resonance branch stopped at {},{},{}", x, y, z, failure);
            return 0;
        }
    }
}
