package biotech.content.gtnh.guide;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.EdenCrop;
import biotech.content.plan.CanopyPlan;
import biotech.content.plan.CanopyPlan.Shelf;
import biotech.content.plan.DigesterPlan;
import biotech.core.power.SunflowerArray;
import gregtech.api.enums.ItemList;

/** The array charges a real GT hatch. Restocking a bus is never an item source in recipe search. */
final class CanopyPages {

    private CanopyPages() {}

    static void add(GuideBook book) {
        ItemStack array = book.part(CanopyPlan.ARRAY);
        GuideBook.Builder plan = book.page("canopy.array", array)
            .operation()
            .at(0, 0, array)
            .at(1, 0, ItemList.Hatch_Energy_HV.get(1))
            .voxel(1, 1, 0, book.part("eden"))
            .voxel(1, 1, -1, book.part("solar_field"));
        for (int i = 0; i < CanopyPlan.PETALS; i++) {
            plan.at(CanopyPlan.east(i), CanopyPlan.south(i), book.part(CanopyPlan.mirror(i)));
        }
        plan.line("place")
            .line("reader")
            .line("panels", CanopyPlan.PETALS)
            .line("hatch")
            .end();
        book.page("canopy.charge", array)
            .operation()
            .line("unlock")
            .line("weather")
            .line("amount", CanopyPlan.PER_PETAL, EdenCrop.EU_PER_BED)
            .line("watch")
            .end();
        exposure(book, array, book.part("solar_field"), book.part("eden"), ItemList.Hatch_Energy_HV.get(1));

        ItemStack tree = book.part(CanopyPlan.TREE);
        ItemStack bus = ItemList.Hatch_Input_Bus_HV.get(1);
        book.page("canopy.tree", tree)
            .operation()
            .at(0, 0, tree)
            .at(-1, 0, bus)
            .at(1, 0, bus)
            .at(2, 0, book.part("digester"))
            .line("unlock")
            .line("place")
            .line("grain", Shelf.WHEAT.selector)
            .line("wood", Shelf.FOREST.selector)
            .end();
        ItemStack wheat = new ItemStack(Items.wheat, Shelf.WHEAT.target);
        int kept = DigesterPlan.MIX.batch;
        book.page("canopy.wheat", tree)
            .transfer()
            .circuit(Shelf.WHEAT.selector)
            .inputs(wheat)
            .outputs(wheat.copy())
            .line("first")
            .line("sample", kept, kept + wheat.stackSize)
            .line("action", kept, wheat.stackSize)
            .line("next", (wheat.stackSize - kept) / DigesterPlan.MIX.batch)
            .related(book.part("digester"))
            .end();
        ItemStack oak = new ItemStack(Blocks.log, Shelf.FOREST.target, 0);
        book.page("canopy.logs", tree)
            .transfer()
            .circuit(Shelf.FOREST.selector)
            .inputs(oak)
            .outputs(oak.copy())
            .line("sample")
            .line("reserve")
            .line("action", Shelf.FOREST.target)
            .line("protect")
            .related(
                new ItemStack(Items.apple),
                new ItemStack(Blocks.log, 1, 1),
                new ItemStack(Blocks.log, 1, 2),
                new ItemStack(Blocks.log, 1, 3),
                new ItemStack(Blocks.log2, 1, 0),
                new ItemStack(Blocks.log2, 1, 1))
            .end();
        if (ItemList.Machine_HV_Mixer.hasBeenSet() && ItemList.Machine_HV_Brewery.hasBeenSet()) {
            wheatLine(
                book,
                tree,
                bus,
                book.part("digester"),
                ItemList.Machine_HV_Mixer.get(1),
                ItemList.Machine_HV_Brewery.get(1));
        }
    }

    /** A readable sky mask is not an output stack. The GT receiver can still refuse a packet. */
    static void exposure(GuideBook book, ItemStack array, ItemStack reader, ItemStack eden, ItemStack hatch) {
        int oneRow = (1 << CanopyPlan.COLUMNS) - 1;
        book.page("canopy.exposure", array)
            .operation()
            .related(hatch, eden, reader)
            .line("sky")
            .line("row", CanopyPlan.COLUMNS, CanopyPlan.offer(oneRow, 0, EdenCrop.EU_PER_BED))
            .line("full", CanopyPlan.offer(SunflowerArray.ALL, 0, EdenCrop.EU_PER_BED))
            .line("limit")
            .end();
        book.page("canopy.read", reader)
            .operation()
            .related(eden, hatch, array)
            .line("check")
            .line("report")
            .line("array")
            .line("harvest")
            .end();
    }

    /** Optional full wheat route. The eastern shelf is the same bus that feeds the digester from the west. */
    static void wheatLine(GuideBook book, ItemStack tree, ItemStack bus, ItemStack digester, ItemStack mixer,
        ItemStack brewery) {
        book.page("canopy.line", tree)
            .operation()
            .localLayout()
            .at(0, 0, tree)
            .at(1, 0, bus)
            .at(2, 0, digester)
            .at(3, 0, mixer)
            .at(2, -1, brewery)
            .line("bus", Shelf.WHEAT.selector)
            .line("mixer")
            .line("brewery")
            .line("next")
            .end();
    }
}
