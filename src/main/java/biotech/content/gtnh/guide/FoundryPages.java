package biotech.content.gtnh.guide;

import static biotech.content.gtnh.foundry.FoundryRecipes.AMBER;
import static biotech.content.gtnh.foundry.FoundryRecipes.SPINE;
import static biotech.content.gtnh.foundry.FoundryRecipes.WINDOW;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.FlytrapRecipes.Component;
import biotech.content.gtnh.ProjectRecipes;
import biotech.content.gtnh.foundry.FoundryMaterial;
import biotech.content.gtnh.foundry.FoundryRecipes;
import biotech.content.plan.ProjectCatalog.Part;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.TierEU;

/** Only GT has a product recipe. These pages describe its physical supply paths and alternatives. */
final class FoundryPages {

    private FoundryPages() {}

    static void add(GuideBook book) {
        layout(book, AMBER, "amber");
        layout(book, SPINE, "spine");
        layout(book, WINDOW, "window");
        feed(book, SPINE, "frame", Component.FRAME);
        feed(book, SPINE, "stem", Component.STEM);
        feed(book, AMBER, "glass", Component.GLASS);
        palette(book, AMBER, "curtain", "bio_glass");
        palette(book, SPINE, "beams", "bio_frame");
        palette(book, SPINE, "ribs", "bio_rib");
        ItemStack frame = book.part("flytrap_frame");
        ItemStack glass = book.part("flytrap_glass");
        ItemStack stem = book.part("flytrap_stem");
        book.page("foundry.check", book.part(WINDOW))
            .operation()
            .related(book.part(AMBER), book.part(SPINE), book.part("nesting_desk"))
            .line("pick")
            .line("read")
            .line("floor")
            .line("empty")
            .end();
        book.page("foundry.receive", book.part(WINDOW))
            .transfer()
            .inputs(frame, glass, stem)
            .outputs(frame, glass, stem)
            .related(book.part(AMBER), book.part(SPINE))
            .line("wait")
            .line("click")
            .line("stock")
            .line("start")
            .end();
    }

    private static void layout(GuideBook book, String name, String key) {
        ItemStack station = book.part(name);
        int center = -FoundryRecipes.offset(name);
        ItemStack bus = ItemList.Hatch_Input_Bus_LV.get(1);
        GuideBook.Builder plan = book.page("foundry." + key, station)
            .operation()
            .at(0, 0, station)
            .at(center - 1, 1, bus)
            .at(center, 1, ItemList.Machine_HV_Assembler.get(1))
            .at(center + 1, 1, bus)
            .at(center + 2, 1, book.part("construction_terminal"))
            .at(center + 3, 1, ItemList.Hatch_Energy_EV.get(1))
            .related(FoundryMaterial.assemblers())
            .related(book.part("industrial_nursery"));
        if (!AMBER.equals(name)) plan.localLayout();
        plan.line("place")
            .line("buses")
            .line("maker")
            .line("site")
            .end();
    }

    private static void feed(GuideBook book, String station, String key, Component component) {
        FoundryMaterial lot = FoundryMaterial.select(component.selector, null);
        if (lot == null || !lot.matches(TierEU.HV, 0, null)) return;
        book.page("foundry." + key, book.part(station))
            .transfer()
            .inputs(lot.parts)
            .outputs(lot.parts)
            .circuit(lot.selector)
            .related(lot.product, book.fluid(lot.binder), book.part(WINDOW), new ItemStack(Blocks.redstone_torch))
            .line("lot", lot.product.stackSize, lot.binder.amount)
            .line("floor")
            .line("load")
            .line("take")
            .end();
    }

    private static void palette(GuideBook book, String station, String key, String bank) {
        GuideBook.Builder page = book.page("foundry." + key, book.part(station))
            .operation();
        for (Part part : FoundryMaterial.facades(station))
            if (bank.equals(part.bank)) page.related(book.part(part.name));
        page.line("maker", ProjectRecipes.FACADE_CIRCUIT)
            .line("sample", ProjectRecipes.FACADE_BATCH)
            .line("feed")
            .line("take")
            .end();
    }
}
