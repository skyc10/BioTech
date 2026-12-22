package biotech.content.gtnh.street;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.plan.IntroCrops;
import biotech.core.farm.Crop;
import biotech.integrations.cropsnh.CropEvidence;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Mods;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.util.GTOreDictUnificator;

/** The same ordinary item identities serve the server checks and NEI reverse lookups. */
public final class SplitMaterials {

    public static final String NEST = "worker_nest", PRISM = "prism_bench", BED = "graft_bed";

    private SplitMaterials() {}

    public static boolean plain(ItemStack stack) {
        return stack != null && stack.getItem() != null
            && !stack.hasTagCompound()
            && stack.stackSize > 0
            && stack.stackSize <= Math.min(stack.getMaxStackSize(), 64);
    }

    /** Do not substitute similarly named glass, crystal grades or unidentified crop cards. */
    public static boolean accepts(String station, ItemStack sample) {
        if (!plain(sample)) return false;
        for (ItemStack part : examples(station)) if (plain(part) && part.isItemEqual(sample)) return true;
        return false;
    }

    public static Crop crop(ItemStack sample) {
        if (!accepts(BED, sample)) return null;
        CropEvidence.Sample variety = CropEvidence.sample(sample, false);
        return variety == null ? null : IntroCrops.byId(variety.species);
    }

    public static ItemStack plate(int count) {
        return GameRegistry.findItemStack(Mods.NewHorizonsCoreMod.ID, "ReinforcedGlassPlate", count);
    }

    public static ItemStack[] examples(String station) {
        if (BED.equals(station)) return new ItemStack[] { new ItemStack(Items.wheat_seeds), new ItemStack(Items.carrot),
            new ItemStack(Items.potato) };
        if (!NEST.equals(station) && !PRISM.equals(station)) return new ItemStack[0];
        ItemStack glass = new ItemStack(Blocks.glass);
        ItemStack panes = new ItemStack(Blocks.glass_pane);
        ItemStack reinforced = sample(ItemList.ReinforcedGlass);
        ItemStack plate = plate(1);
        if (NEST.equals(station)) return new ItemStack[] { glass, panes, reinforced, plate,
            GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.Titanium, 1), sample(ItemList.Sensor_EV),
            sample(ItemList.Cover_Screen) };
        return new ItemStack[] { glass, panes, reinforced, plate, new ItemStack(Items.quartz),
            sample(ItemList.GalliumArsenideCrystal), sample(ItemList.Circuit_Silicon_Ingot4),
            sample(ItemList.Circuit_Silicon_Wafer4) };
    }

    private static ItemStack sample(ItemList item) {
        return item.hasBeenSet() ? item.get(1) : null;
    }
}
