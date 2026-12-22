package biotech.content.gtnh.guide;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.fabrication.FabricationKit;
import biotech.content.gtnh.fabrication.FabricationKit.Pattern;
import biotech.content.gtnh.fabrication.FabricationRecipes.Cell;
import gregtech.api.enums.ItemList;

/** Before and after a handoff the same stock exists. The sample and the tank never enter the transfer. */
final class FabricationPages {

    private FabricationPages() {}

    static void add(GuideBook book) {
        ItemStack input = ItemList.Hatch_Input_Bus_MV.get(1);
        for (Cell cell : Cell.values()) {
            ItemStack table = book.part(cell.key);
            GuideBook.Builder plan = book.page("fabrication." + cell.key, table)
                .operation()
                .at(0, 0, table)
                .at(-1, 0, input)
                .at(1, 0, cell.device());
            if (cell == Cell.MATRIX) plan.at(0, -1, cell.device());
            plan.line("stock")
                .line("panel")
                .line("order")
                .line("check")
                .end();
        }
        book.page("fabrication.access", book.part(Cell.ASSEMBLER.key))
            .operation()
            .related(book.part(Cell.PARTS.key), book.part(Cell.ETCHER.key), book.part(Cell.MATRIX.key), input)
            .line("access")
            .line("gates")
            .line("idle")
            .line("transfer")
            .end();
        for (FabricationKit kit : FabricationKit.examples()
            .values()) show(book, kit);
        for (Cell cell : Cell.values()) shift(book, cell);
    }

    private static void shift(GuideBook book, Cell cell) {
        GuideBook.Builder page = book.page("fabrication.watch." + cell.key, book.part(cell.key))
            .operation()
            .related(new ItemStack(Blocks.redstone_torch), cell.device());
        page.line("sample")
            .line("setup")
            .line("start");
        if (cell == Cell.PARTS || cell == Cell.ETCHER) page.line("run", cell.limit);
        else page.line("run");
        page.end();
    }

    private static void show(GuideBook book, FabricationKit kit) {
        Pattern pattern = kit.pattern;
        Cell cell = pattern.cell;
        GuideBook.Builder card = book.page("fabrication." + pattern.key, book.part(cell.key))
            .transfer()
            .inputs(kit.parts)
            .outputs(kit.parts)
            .related(pattern.sample(), cell.device());
        if (kit.lens != null) card.related(kit.lens);
        if (kit.fluid != null) card.related(book.fluid(kit.fluid));
        if (kit.dial != 0) card.circuit(kit.dial);
        card.line("action");
        if (kit.fluid != null) card.line("tank", kit.fluid.amount);
        else card.line("setup");
        if (cell == Cell.MATRIX) card.line(kit.clean ? "clean" : "pair");
        else if (cell == Cell.ASSEMBLER) card.line("single");
        else card.line("batch", cell.limit);
        card.baseCost("cost", kit.power, kit.ticks)
            .end();
    }
}
