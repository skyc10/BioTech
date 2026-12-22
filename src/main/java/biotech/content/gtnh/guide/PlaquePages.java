package biotech.content.gtnh.guide;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.street.SplitMaterials;
import biotech.core.industry.street.SplitPlan;
import gregtech.api.enums.ItemList;

/** One compact, buildable demonstration. Only the two operating stations need to share a bus. */
final class PlaquePages {

    private PlaquePages() {}

    static void add(GuideBook book) {
        ItemStack sign = book.part("district_sign");
        ItemStack nest = book.part(SplitMaterials.NEST), prism = book.part(SplitMaterials.PRISM);
        ItemStack bus = ItemList.Hatch_Input_Bus_LV.get(1);
        book.page("plaque", sign)
            .operation()
            .at(0, 0, sign)
            .at(-2, -1, bus)
            .at(-1, -1, nest)
            .at(0, -1, bus)
            .at(1, -1, prism)
            .at(2, -1, bus)
            .at(-1, -2, bus)
            .at(1, -2, bus)
            .related(new ItemStack(Blocks.glass))
            .line("station")
            .line("nest", SplitPlan.LOT)
            .line("prism", SplitPlan.SHARE)
            .line("read")
            .end();
        book.page("plaque_link", sign)
            .operation()
            .related(nest, prism, book.part("tide_wharf"), new ItemStack(Items.book))
            .line("public")
            .line("last")
            .line("shared")
            .line("scope")
            .end();
    }
}
