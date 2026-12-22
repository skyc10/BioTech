package biotech.content.gtnh.guide;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.archipelago.FreightRecipes;
import biotech.content.gtnh.archipelago.PearlRecipes;
import biotech.content.gtnh.archipelago.RefitRecipes;
import biotech.core.industry.archipelago.FreightWindow;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;

/** The assembler builds both gates. The freight transfer itself creates no product or progress proof. */
final class FreightPages {

    private FreightPages() {}

    static void add(GuideBook book) {
        ItemStack gate = book.part(FreightRecipes.GATE);
        ItemStack dock = book.part(RefitRecipes.DOCK);
        ItemStack input = ItemList.Hatch_Input_Bus_MV.get(1);
        ItemStack output = ItemList.Hatch_Output_Bus_MV.get(1);
        ItemStack kit = PearlRecipes.shell();
        book.page("freight.ports", gate)
            .operation()
            .at(-1, 0, input)
            .at(0, 0, gate)
            .at(2, 0, gate)
            .at(3, 0, output)
            .related(book.part("planet_array"), book.part("golden_realm"))
            .line("home")
            .line("range", FreightWindow.RANGE)
            .line("west")
            .line("east")
            .end();
        book.page("freight.book", gate)
            .operation()
            .related(kit, new ItemStack(Items.paper), new ItemStack(Items.stick), book.part("twin_pearls"))
            .line("load")
            .line("paper", FreightWindow.CAPACITY)
            .line("wait", FreightWindow.DELAY / 20)
            .line("cancel")
            .end();
        book.page("freight.receive", gate)
            .transfer()
            .inputs(kit)
            .outputs(kit)
            .related(dock, input, output)
            .line("owner")
            .line("empty")
            .line("full")
            .line("expires", FreightWindow.EXPIRES / 20)
            .end();
        book.page("freight.dock", gate)
            .operation()
            .at(0, 0, gate)
            .at(1, 0, output)
            .at(2, 0, input)
            .at(3, 0, dock)
            .at(3, -1, input)
            .at(4, 0, output)
            .related(kit)
            .line("feed")
            .line("one")
            .line("old")
            .line("swap")
            .end();
        if (GuideBook.exists(gate) && ItemList.AssemblingMachineUEV.hasBeenSet()) {
            book.page("freight.build", ItemList.AssemblingMachineUEV.get(1))
                .circuit(FreightRecipes.SELECTOR)
                .inputs(FreightRecipes.parts(dock))
                .inputs(book.fluid(Materials.SolderingAlloy.getMolten(FreightRecipes.SOLDER)))
                .outputs(FreightRecipes.pair(gate))
                .assemblyCost("cost", TierEU.RECIPE_UEV, FreightRecipes.TICKS)
                .line("parts", FreightRecipes.SELECTOR, FreightRecipes.SOLDER)
                .line("pair")
                .line("spare")
                .end();
        }
    }
}
