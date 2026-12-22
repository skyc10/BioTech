package biotech.content.gtnh.guide;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.bill.BillStructures;
import biotech.content.plan.StructureKit;
import biotech.core.industry.street.WindowDeal;

/** The transaction transfers existing stock. Its example does not register either item as craftable. */
final class TradePages {

    private TradePages() {}

    static void add(GuideBook book) {
        StructureKit kit = StructureKit.TRADE;
        ItemStack sign = book.part(kit.device);
        ItemStack windows = book.part("ring_window");
        ItemStack paper = new ItemStack(Items.paper), compass = new ItemStack(Items.compass);
        ItemStack feather = new ItemStack(Items.feather), dust = new ItemStack(Items.redstone);
        ItemStack stick = new ItemStack(Items.stick);
        GuideBook.Builder plan = book.page("trade.place", sign)
            .operation();
        for (StructureKit.Cell cell : kit.layout()) {
            plan.at(cell.x, cell.z, BillStructures.sample(kit, cell.piece));
        }
        plan.related(windows, new ItemStack(Items.gold_ingot))
            .line("buses")
            .line("buy")
            .line("sell")
            .line("permission")
            .end();
        book.page("trade.price", sign)
            .operation()
            .related(paper, compass, feather, dust)
            .line("order", WindowDeal.MAX)
            .line("gold", WindowDeal.MAX)
            .line("quote", WindowDeal.CONSENT)
            .line("sign")
            .end();
        book.page("trade.confirm", sign)
            .operation()
            .related(feather, dust, stick)
            .line("hand")
            .line("pay", WindowDeal.CONSENT)
            .line("withdraw")
            .line("expiry", WindowDeal.LIFETIME)
            .end();
        ItemStack pair = windows.copy();
        pair.stackSize = 2;
        ItemStack fee = new ItemStack(Items.gold_ingot, 6);
        book.page("trade.example", sign)
            .transfer()
            .inputs(pair, fee)
            .outputs(pair, fee)
            .related(paper, compass, feather, dust)
            .line("quote")
            .line("accept")
            .line("move")
            .line("repeat")
            .end();
    }
}
