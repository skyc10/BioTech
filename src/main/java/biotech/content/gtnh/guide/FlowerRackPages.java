package biotech.content.gtnh.guide;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.flowerbed.FlowerRackParts;
import biotech.core.industry.flowerbed.FlowerRackShape;
import biotech.core.industry.flowerbed.FlowerRackShape.Cell;
import biotech.core.industry.flowerbed.FlowerSplit;
import gregtech.api.enums.ItemList;

/** Only delivered dust can enter the rack. The transfer examples never index it as a new recipe result. */
final class FlowerRackPages {

    private FlowerRackPages() {}

    static void add(GuideBook book) {
        ItemStack rack = book.part(FlowerRackParts.KEY);
        if (!GuideBook.exists(rack)) return;
        GuideBook.Builder plan = book.page("flower_rack.layout", rack)
            .operation();
        int count = 0;
        for (Cell cell : FlowerRackShape.CELLS) {
            ItemStack block;
            switch (cell.part) {
                case AIR:
                    continue;
                case LEFT:
                case RIGHT:
                case SAMPLE:
                case RECOVERY:
                    block = FlowerRackParts.bus(cell.part);
                    break;
                default:
                    block = book.part(FlowerRackParts.material(cell.part));
            }
            if (cell.y == 0) plan.at(cell.x, cell.z, block);
            else plan.voxel(cell.x, cell.y, cell.z, block);
            count++;
        }
        plan.line("size", count)
            .line("site")
            .line("in")
            .line("out")
            .end();
        book.page("flower_rack.use", rack)
            .operation()
            .inputs(new ItemStack(Items.paper))
            .related(book.part("platinum_flytrap"))
            .line("feed")
            .line("owner")
            .line("check")
            .line("paper")
            .end();
        ItemStack salt = FlowerRackParts.salt();
        if (salt == null) return;
        route(book, rack, salt, "single", new FlowerSplit(7, 0));
        route(book, rack, salt, "pair", new FlowerSplit(5, 6));
    }

    private static void route(GuideBook book, ItemStack rack, ItemStack salt, String mode, FlowerSplit split) {
        GuideBook.Builder page = book.page("flower_rack." + mode, rack)
            .transfer();
        if (split.left > 0) page.inputs(count(salt, split.left));
        if (split.right > 0) page.inputs(count(salt, split.right));
        page.outputs(count(salt, split.samples), count(salt, split.recovery))
            .related(
                ItemList.Machine_Multi_BlastFurnace.hasBeenSet() ? ItemList.Machine_Multi_BlastFurnace.get(1) : null)
            .line("in", FlowerSplit.LIMIT)
            .line("sample", split.samples)
            .line("recover", split.recovery)
            .line("note")
            .end();
    }

    private static ItemStack count(ItemStack original, int amount) {
        ItemStack copy = original.copy();
        copy.stackSize = amount;
        return copy;
    }
}
