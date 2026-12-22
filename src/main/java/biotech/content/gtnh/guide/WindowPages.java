package biotech.content.gtnh.guide;

import static biotech.content.gtnh.foundry.FoundryRecipes.WINDOW;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.corridor.CorridorParts;
import biotech.content.gtnh.district.WindowBill;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.TierEU;

/** No product pages here. R still points to GT, and U shows the real hand-offs. */
final class WindowPages {

    private WindowPages() {}

    static void add(GuideBook book) {
        ItemStack station = book.part(WINDOW);
        ItemStack compass = new ItemStack(Items.compass);
        ItemStack ring = book.part("ring_window");
        book.page("window.journal", ring)
            .operation()
            .related(new ItemStack(Items.book), station, compass)
            .line("read")
            .line("steps")
            .line("scope")
            .line("empty")
            .end();
        WindowBill bill = new WindowBill(ring);
        if (!bill.matches(TierEU.LV, TierEU.EV, null, null)) return;
        ItemStack bus = ItemList.Hatch_Input_Bus_LV.get(1);
        ItemStack cutter = ItemList.Machine_LV_Cutter.get(1);
        ItemStack maker = ItemList.Machine_EV_Assembler.get(1);
        book.page("window.line", station)
            .operation()
            .at(0, 0, station)
            .at(-1, 0, bus)
            .at(0, -1, cutter)
            .at(0, 1, maker)
            .at(1, 0, bus)
            .related(compass, bill.window)
            .line("touch")
            .line("buses")
            .line("machines")
            .line("setup")
            .end();
        book.page("window.cut", station)
            .transfer()
            .inputs(bill.glass)
            .outputs(bill.glass)
            .related(compass, bus, cutter, book.fluid(bill.water), bill.plates)
            .line("stock")
            .line("tank", bill.water.amount)
            .line("send")
            .line("wait", bill.plates.stackSize)
            .end();
        book.page("window.join", station)
            .transfer()
            .inputs(bill.parts())
            .outputs(bill.parts())
            .circuit(WindowBill.DIAL)
            .related(compass, bus, cutter, maker, book.fluid(bill.solder), bill.window)
            .line("stock")
            .line("tank", bill.solder.amount)
            .line("send")
            .line("wait")
            .end();
        book.page("window.receive", station)
            .transfer()
            .inputs(bill.window)
            .outputs(bill.window)
            .related(compass, maker, bus, book.part(CorridorParts.KEY))
            .line("send")
            .line("block")
            .line("again")
            .line("use")
            .end();
    }
}
