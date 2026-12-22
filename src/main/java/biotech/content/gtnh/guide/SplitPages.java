package biotech.content.gtnh.guide;

import static biotech.content.gtnh.street.SplitMaterials.BED;
import static biotech.content.gtnh.street.SplitMaterials.NEST;
import static biotech.content.gtnh.street.SplitMaterials.PRISM;
import static biotech.core.industry.street.SplitPlan.LOT;
import static biotech.core.industry.street.SplitPlan.RESERVE;
import static biotech.core.industry.street.SplitPlan.SHARE;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.street.SplitMaterials;
import gregtech.api.enums.ItemList;

/** Only the moved goods appear on transfer pages. The reserve, control paper and idle buses are never inputs. */
final class SplitPages {

    private SplitPages() {}

    static void add(GuideBook book) {
        ItemStack nest = book.part(NEST), prism = book.part(PRISM), bed = book.part(BED);
        ItemStack bus = ItemList.Hatch_Input_Bus_LV.get(1);
        ItemStack paper = new ItemStack(Items.paper);
        book.page("split.nest", nest)
            .operation()
            .at(0, 0, nest)
            .at(-1, 0, bus)
            .at(0, -1, bus)
            .at(1, 0, bus)
            .at(0, 1, bus)
            .line("port")
            .line("idle")
            .line("share", SHARE)
            .line("south")
            .end();
        book.page("split.parts", nest)
            .operation()
            .variant(NEST)
            .related(SplitMaterials.examples(NEST))
            .line("choice")
            .line("match")
            .line("empty")
            .line("pause")
            .end();
        book.page("split.divide", nest)
            .transfer()
            .inputs(new ItemStack(Blocks.glass, LOT))
            .outputs(new ItemStack(Blocks.glass, SHARE), new ItemStack(Blocks.glass, SHARE))
            .line("start", LOT + 1)
            .line("send", SHARE)
            .line("keep")
            .line("single", SHARE)
            .end();
        book.page("split.express", nest)
            .transfer()
            .inputs(new ItemStack(Blocks.glass, SHARE))
            .outputs(new ItemStack(Blocks.glass, SHARE))
            .related(paper)
            .line("order")
            .line("side", SHARE)
            .line("normal")
            .line("control")
            .end();
        book.page("split.prism", prism)
            .operation()
            .at(0, 0, prism)
            .at(-1, 0, bus)
            .at(0, -1, bus)
            .at(1, 0, bus)
            .line("port")
            .line("pair")
            .line("east", LOT)
            .line("rush", LOT)
            .end();
        book.page("split.parts", prism)
            .operation()
            .variant(PRISM)
            .related(SplitMaterials.examples(PRISM))
            .line("choice")
            .line("match")
            .line("empty")
            .line("pause")
            .end();
        book.page("split.join", prism)
            .transfer()
            .inputs(new ItemStack(Blocks.glass, SHARE), new ItemStack(Blocks.glass, SHARE))
            .outputs(new ItemStack(Blocks.glass, LOT))
            .line("both", SHARE)
            .line("balance")
            .line("one")
            .line("only")
            .end();
        book.page("split.early", prism)
            .transfer()
            .inputs(new ItemStack(Items.quartz, 1), new ItemStack(Items.quartz, 2))
            .outputs(new ItemStack(Items.quartz, 3))
            .related(paper)
            .line("wait", LOT - 3)
            .line("rush")
            .line("collect")
            .line("control")
            .end();
        book.page("split.link", nest)
            .operation()
            .at(0, 0, nest)
            .at(-1, 0, bus)
            .at(0, -1, bus)
            .at(1, 0, bus)
            .at(2, 0, prism)
            .at(2, -1, bus)
            .at(3, 0, bus)
            .line("place")
            .line("glass", LOT, SHARE)
            .line("touch")
            .line("result", SHARE, LOT)
            .end();
        book.page("split.bed", bed)
            .operation()
            .at(0, 0, bed)
            .at(-1, 0, bus)
            .at(0, -1, bus)
            .at(1, 0, bus)
            .line("port")
            .line("unlock")
            .line("sample")
            .line("keep", RESERVE, SHARE)
            .end();
        book.page("split.seed", bed)
            .transfer()
            .inputs(new ItemStack(Items.wheat_seeds, LOT))
            .outputs(new ItemStack(Items.wheat_seeds, SHARE), new ItemStack(Items.wheat_seeds, SHARE))
            .related(SplitMaterials.examples(BED))
            .related(book.part("seed_atlas"), book.part("eden"))
            .line("stock", LOT + RESERVE)
            .line("action", SHARE)
            .line("keep", RESERVE)
            .line("one", RESERVE + SHARE)
            .end();
    }
}
