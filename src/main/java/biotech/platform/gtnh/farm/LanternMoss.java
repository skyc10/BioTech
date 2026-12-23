package biotech.platform.gtnh.farm;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.WorkbenchRecipe;
import cpw.mods.fml.common.registry.GameRegistry;

public final class LanternMoss {

    public static WildPlant plant;
    public static net.minecraft.item.Item seed, clump;

    private static Block lamp;

    private LanternMoss() {}

    public static void register() {
        plant = new WildPlant("lantern_moss", WildPlants.LANTERN_MOSS, WildPlant.Habitat.CAVE, 1, 2, true);
        plant.register();
        seed = plant.seed;
        clump = plant.product;
        lamp = new Block(Material.wood) {}.setBlockName("biotech.moss_lamp")
            .setBlockTextureName("biotech:moss_lamp")
            .setCreativeTab(CreativeTabs.tabDecorations)
            .setHardness(0.6F)
            .setLightLevel(0.94F)
            .setStepSound(Block.soundTypeWood);
        GameRegistry.registerBlock(lamp, "moss_lamp");
    }

    public static void recipes() {
        WorkbenchRecipe.add(
            new ItemStack(seed),
            " C ",
            "STS",
            " C ",
            'C',
            Blocks.cobblestone,
            'S',
            Items.wheat_seeds,
            'T',
            Blocks.torch);
        WorkbenchRecipe.add(new ItemStack(lamp), " S ", "MGM", " S ", 'S', Items.stick, 'M', clump, 'G', Blocks.glass);
    }
}
