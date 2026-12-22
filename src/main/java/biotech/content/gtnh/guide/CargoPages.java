package biotech.content.gtnh.guide;

import java.util.Locale;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.street.CargoItems;
import biotech.core.industry.street.CargoOrder;
import biotech.core.industry.street.CargoOrder.Goods;
import biotech.core.industry.street.CargoSurvey;
import gregtech.api.enums.ItemList;

/** These stations never manufacture freight. Only transfers and inspection are indexed here. */
final class CargoPages {

    private CargoPages() {}

    static void add(GuideBook book) {
        ItemStack wharf = book.part(CargoItems.WHARF), eye = book.part(CargoItems.EYE);
        ItemStack bus = ItemList.Hatch_Input_Bus_LV.get(1);
        ItemStack paper = new ItemStack(Items.paper), stick = new ItemStack(Items.stick);
        book.page("cargo.wharf", wharf)
            .operation()
            .at(-1, 0, bus)
            .at(0, 0, wharf)
            .at(1, 0, bus)
            .related(paper, stick, eye)
            .line("layout")
            .line("select", CargoOrder.LIMIT)
            .line("use")
            .line("cancel")
            .end();
        for (Goods type : Goods.values()) {
            ItemStack sample = CargoItems.sample(type, book.part("ring_window"));
            if (!GuideBook.exists(sample)) continue;
            book.page("cargo.ship", wharf)
                .variant(
                    type.name()
                        .toLowerCase(Locale.ROOT))
                .transfer()
                .inputs(sample)
                .outputs(sample)
                .related(bus, paper, stick, eye)
                .line("west")
                .line("full", CargoOrder.DUE)
                .line("part", CargoOrder.GRACE)
                .line("end")
                .end();
        }
        book.page("cargo.eye", eye)
            .operation()
            .at(0, 0, eye)
            .at(0, -1, wharf)
            .at(-1, -1, bus)
            .at(1, -1, bus)
            .at(0, 1, wharf)
            .at(-1, 1, bus)
            .at(1, 1, bus)
            .line("local")
            .line("orders", CargoOrder.MAX_ORDERS, CargoSurvey.VISIBLE)
            .line("quota", CargoSurvey.PERIOD, CargoSurvey.READINGS)
            .line("only")
            .end();
    }
}
