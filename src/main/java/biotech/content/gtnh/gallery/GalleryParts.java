package biotech.content.gtnh.gallery;

import net.minecraft.item.ItemStack;

import biotech.core.industry.gallery.GallerySpan.Part;
import biotech.platform.gtnh.Works;
import gregtech.api.enums.ItemList;

/** The span uses exact LV devices. The separate colony diagram depicts examples of its own ordinary ports. */
public final class GalleryParts {

    public static final String KEY = "return_gallery";

    private GalleryParts() {}

    public static ItemStack stack(Part part) {
        switch (part) {
            case DESK:
                return Works.stack("biotech:" + KEY);
            case FRAME:
                return Works.stack("biotech:frame_grove");
            case RIB:
                return Works.stack("biotech:rib_grove");
            case GLASS:
                return Works.stack("biotech:glass_grove");
            case TRACE:
                return Works.stack("biotech:trace_grove");
            case BUS:
                return Works.stack("biotech:bus_grove");
            case LAMP:
                return Works.stack("biotech:lamp_grove");
            case SHELL:
                return Works.stack("biotech:shell_grove");
            case INLET:
                return Works.stack("biotech:inlet_grove");
            case OUTLET:
                return Works.stack("biotech:outlet_grove");
            case MIXER:
                return machine(ItemList.Machine_LV_Mixer);
            case BUFFER:
            case RECEIVER:
            case FEED:
            case RETURN:
                return machine(ItemList.Hatch_Input_LV);
            case COLONY:
                return Works.stack("biotech:platinum_colony");
            case IN_BUS:
                return machine(ItemList.Hatch_Input_Bus_LV);
            case OUT_BUS:
                return machine(ItemList.Hatch_Output_Bus_LV);
            default:
                throw new IllegalArgumentException("Aisle must remain clear");
        }
    }

    private static ItemStack machine(ItemList part) {
        return part.hasBeenSet() ? part.get(1) : null;
    }
}
