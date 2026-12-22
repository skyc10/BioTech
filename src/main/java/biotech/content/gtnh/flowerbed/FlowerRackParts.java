package biotech.content.gtnh.flowerbed;

import net.minecraft.item.ItemStack;

import biotech.content.gtnh.PlatinumRecipe;
import biotech.core.industry.flowerbed.FlowerRackShape.Part;
import gregtech.api.enums.ItemList;

/** Site block keys and physical salt are resolved against the shipped pack. No recipe or output roll is added. */
public final class FlowerRackParts {

    public static final String KEY = "flower_rack";

    private FlowerRackParts() {}

    public static String material(Part part) {
        switch (part) {
            case DESK:
                return KEY;
            case FRAME:
                return "frame_grove";
            case RIB:
                return "rib_grove";
            case GLASS:
                return "glass_grove";
            case LAMP:
                return "lamp_grove";
            default:
                throw new IllegalArgumentException("Expected a flower rack block");
        }
    }

    /** LV is the guide's example. Runtime accepts an ordinary independent bus with enough physical slots. */
    public static ItemStack bus(Part part) {
        switch (part) {
            case LEFT:
            case RIGHT:
                return ItemList.Hatch_Input_Bus_LV.hasBeenSet() ? ItemList.Hatch_Input_Bus_LV.get(1) : null;
            case SAMPLE:
            case RECOVERY:
                return ItemList.Hatch_Output_Bus_LV.hasBeenSet() ? ItemList.Hatch_Output_Bus_LV.get(1) : null;
            default:
                throw new IllegalArgumentException("Expected a flower rack bus");
        }
    }

    public static ItemStack salt() {
        PlatinumRecipe recipe = PlatinumRecipe.discover();
        return recipe.error == null ? recipe.output.copy() : null;
    }
}
