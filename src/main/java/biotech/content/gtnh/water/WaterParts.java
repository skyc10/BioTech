package biotech.content.gtnh.water;

import net.minecraft.item.ItemStack;

import biotech.core.industry.water.WaterLayout.Part;
import biotech.platform.gtnh.Works;
import gregtech.api.enums.ItemList;

public final class WaterParts {

    public static final String POOL = "clean_pool", KIDNEY = "world_kidney";

    private WaterParts() {}

    public static ItemStack stack(Part part) {
        switch (part) {
            case POOL:
                return Works.stack("biotech:" + POOL);
            case KIDNEY:
                return Works.stack("biotech:" + KIDNEY);
            case SOURCE:
            case BUFFER:
                return ItemList.Hatch_Input_LV.hasBeenSet() ? ItemList.Hatch_Input_LV.get(1) : null;
            default:
                throw new IllegalArgumentException("Invalid water station part");
        }
    }
}
