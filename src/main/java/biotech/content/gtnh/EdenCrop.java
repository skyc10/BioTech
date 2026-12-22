package biotech.content.gtnh;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import biotech.integrations.cropsnh.CropEvidence;

/** The hand-operated field uses vanilla growth and Forge harvests. No rates for simulated crops are implied. */
public enum EdenCrop {

    WHEAT(CropEvidence.WHEAT, Blocks.wheat, Items.wheat_seeds, Items.wheat),
    CARROT(CropEvidence.CARROT, Blocks.carrots, Items.carrot, Items.carrot),
    POTATO(CropEvidence.POTATO, Blocks.potatoes, Items.potato, Items.potato);

    public static final long EU_PER_BED = 512;
    public static final int PLANTS = 4;
    public static final int FREE_SLOTS = 2;
    public static final int MATURE = 7;
    public static final int LIGHT = 9;

    public final String species;
    public final Block plant;
    public final Item seed, produce;

    EdenCrop(String species, Block plant, Item seed, Item produce) {
        this.species = species;
        this.plant = plant;
        this.seed = seed;
        this.produce = produce;
    }

    public static EdenCrop of(Block block) {
        for (EdenCrop crop : values()) if (block == crop.plant) return crop;
        return null;
    }

    public static boolean plain(ItemStack stack, Item item) {
        return stack != null && stack.stackSize > 0
            && stack.getItem() == item
            && stack.getItemDamage() == 0
            && !stack.hasTagCompound();
    }
}
