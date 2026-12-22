package biotech.content.gtnh.guide;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.bamboo.BambooParts;
import biotech.content.gtnh.bamboo.BambooRecipes.Water;
import biotech.content.gtnh.water.WaterParts;
import biotech.content.gtnh.water.WaterRecipe;
import biotech.core.industry.water.WaterLayout;
import biotech.core.industry.water.WaterLayout.Cell;
import biotech.core.industry.water.WaterLayout.Part;
import biotech.core.industry.water.WaterPlan;
import gregtech.api.enums.ItemList;

/** Only existing water changes location. The wafer recipe remains on the original bamboo process pages. */
final class WaterPages {

    private WaterPages() {}

    static void add(GuideBook book) {
        ItemStack pool = WaterParts.stack(Part.POOL);
        ItemStack kidney = WaterParts.stack(Part.KIDNEY);
        ItemStack cutter = ItemList.Machine_EV_Cutter.hasBeenSet() ? ItemList.Machine_EV_Cutter.get(1) : null;
        GuideBook.Builder single = book.page("water.pool", pool)
            .operation();
        for (Cell cell : WaterLayout.POOL) single.at(cell.x, cell.z, WaterParts.stack(cell.part));
        single.line("source")
            .line("buffer")
            .line("store")
            .line("paper")
            .end();

        GuideBook.Builder pair = book.page("water.kidney", kidney)
            .operation();
        for (Cell cell : WaterLayout.KIDNEY) {
            ItemStack piece = WaterParts.stack(cell.part);
            if (Math.abs(cell.x) <= 2) pair.at(cell.x, cell.z, piece);
            else pair.voxel(cell.x, cell.y, cell.z, piece);
        }
        pair.line("row", WaterLayout.KIDNEY.size())
            .line("pool", WaterLayout.PITCH)
            .line("grade")
            .line("access")
            .end();

        book.page("water.balance", kidney)
            .operation()
            .inputs(new ItemStack(Items.redstone), new ItemStack(Items.stick), new ItemStack(Items.paper))
            .related(pool)
            .line("target", WaterPlan.DEFAULT_TARGET, WaterPlan.MAX_TARGET)
            .line("order", WaterPlan.BUDGET)
            .line("keep", WaterPlan.RESERVE)
            .line("send", WaterPlan.RESERVE)
            .end();

        book.page("water.feed", pool)
            .operation()
            .at(0, 0, pool)
            .at(0, WaterLayout.CUTTER_Z, cutter)
            .localLayout()
            .related(kidney, new ItemStack(Items.stick), cutter, book.part(BambooParts.KEY))
            .line("place", -WaterLayout.CUTTER_Z)
            .line("north")
            .line("idle")
            .line("rod")
            .end();

        for (Water selected : Water.values()) {
            WaterRecipe route = WaterRecipe.discover(selected);
            if (route == null) continue;
            ItemStack fluid = book.fluid(route.charge());
            book.page("water.cut" + route.grade, pool)
                .transfer()
                .inputs(fluid)
                .outputs(fluid)
                .related(kidney, cutter, route.rod())
                .line("unit", route.grade, route.unit)
                .line("hand")
                .line("stick")
                .baseCost("work", route.power, route.ticks)
                .end();
        }
    }
}
