package biotech.platform.gtnh.farm;

import net.minecraft.block.Block;
import net.minecraft.block.BlockLadder;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.WorkbenchRecipe;
import cpw.mods.fml.common.registry.GameRegistry;

public final class Ambervine {

    public static WildPlant plant;
    public static net.minecraft.item.Item seed, resin;

    private static Block ladder;

    private Ambervine() {}

    public static void register() {
        plant = new WildPlant("ambervine", WildPlants.AMBERVINE, WildPlant.Habitat.WOOD, 1, 8, false);
        plant.register();
        seed = plant.seed;
        resin = plant.product;
        ladder = new BlockLadder() {}.setBlockName("biotech.amber_ladder")
            .setBlockTextureName("biotech:amber_ladder")
            .setHardness(0.5F)
            .setStepSound(Block.soundTypeWood);
        GameRegistry.registerBlock(ladder, "amber_ladder");
    }

    public static void recipes() {
        WorkbenchRecipe.add(
            new ItemStack(seed),
            "LSL",
            "SWS",
            " L ",
            'L',
            new ItemStack(Blocks.sapling, 1, 0),
            'S',
            Items.wheat_seeds,
            'W',
            Items.stick);
        WorkbenchRecipe.add(new ItemStack(ladder, 2), "SRS", "SSS", "SRS", 'S', Items.stick, 'R', resin);
    }
}
