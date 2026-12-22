package biotech.content.gtnh.guide;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.bamboo.BambooParts;
import biotech.content.gtnh.bamboo.BambooRecipes;
import biotech.core.industry.bamboo.BambooSpan;
import biotech.core.industry.bamboo.BambooSpan.Cell;
import biotech.core.industry.bamboo.BambooTillers;
import biotech.core.structure.BambooShape.Part;
import gregtech.api.enums.ItemList;

/** The span uses the same pieces as the server. A load is a handoff, never another source for silicon. */
final class BambooBridgePages {

    private BambooBridgePages() {}

    static void add(GuideBook book) {
        ItemStack bench = book.part(BambooParts.KEY);
        if (bench == null) return;
        GuideBook.Builder plan = book.page("walkway.span", bench)
            .operation();
        for (Cell cell : BambooSpan.BLOCKS) {
            ItemStack block = bench;
            if (cell.part != Part.DESK) {
                String name = BambooParts.material(cell.part);
                block = book.part(name.substring(name.indexOf(':') + 1));
            }
            if (cell.y == 0 && Math.abs(cell.x) <= 2) plan.at(cell.x, cell.z, block);
            else plan.voxel(cell.x, cell.y, cell.z, block);
        }
        plan.line("size", BambooSpan.BLOCKS.size())
            .line("edge")
            .line("height")
            .line("air")
            .end();
        GuideBook.Builder lots = book.page("walkway.bays", bench)
            .operation()
            .at(0, 0, bench)
            .localLayout();
        for (int i = 0; i < BambooTillers.PLACES; ++i) {
            for (boolean east : new boolean[] { false, true }) {
                Cell site = BambooSpan.bench(east, i);
                lots.voxel(site.x, site.y, site.z, bench);
            }
        }
        lots.line("first")
            .line("rise")
            .line("owner")
            .line("stand")
            .end();
        book.page("walkway.select", bench)
            .operation()
            .inputs(new ItemStack(Items.book), new ItemStack(Items.feather))
            .line("manual")
            .line("book")
            .line("check")
            .line("time")
            .end();
        book.page("walkway.goal", bench)
            .operation()
            .related(ItemList.Hatch_Input_Bus_LV.get(1), ItemList.Machine_EV_Cutter.get(1))
            .line("target")
            .line("slice")
            .line("match")
            .line("failover")
            .end();
        BambooRecipes route = BambooRecipes.discover();
        if (route.error != null) return;
        book.page("walkway.deliver", bench)
            .transfer()
            .inputs(route.input(0), route.input(1), route.input(2))
            .outputs(route.input(0), route.input(1), route.input(2))
            .related(ItemList.Machine_Multi_BlastFurnace.get(1), ItemList.Battery_Buffer_2by2_IV.get(1))
            .line("local")
            .line("power")
            .line("gt")
            .line("collect")
            .end();
    }
}
