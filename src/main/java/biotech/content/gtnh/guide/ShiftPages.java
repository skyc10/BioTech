package biotech.content.gtnh.guide;

import static biotech.content.gtnh.street.SplitMaterials.BED;
import static biotech.content.gtnh.street.SplitMaterials.NEST;
import static biotech.content.gtnh.street.SplitMaterials.PRISM;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.gallery.GalleryParts;
import biotech.content.gtnh.water.WaterParts;
import biotech.core.industry.AttendedShift;
import biotech.core.industry.street.SplitPlan;
import biotech.core.industry.water.WaterPlan;
import biotech.platform.gtnh.WorkshopShifts;

/** A torch is a reusable control. A sent load is not necessarily a completed GT process. */
final class ShiftPages {

    private ShiftPages() {}

    static void add(GuideBook book) {
        ItemStack torch = new ItemStack(Blocks.redstone_torch);
        ItemStack stick = new ItemStack(Items.stick);
        for (String id : WorkshopShifts.stations()) {
            ItemStack station = book.part(id);
            book.page("watch.local", station)
                .variant(id)
                .operation()
                .related(torch)
                .line("amount", AttendedShift.MAX_REQUEST)
                .line("active", AttendedShift.MAX_ACTIVE)
                .line("rate", AttendedShift.INTERVAL, AttendedShift.DURATION)
                .line("stop")
                .end();
            if (NEST.equals(id) || PRISM.equals(id)) {
                book.page("watch.street", station)
                    .variant(id)
                    .operation()
                    .related(book.part(NEST.equals(id) ? PRISM : NEST), book.part("district_sign"))
                    .line("feed", SplitPlan.LOT, SplitPlan.SHARE)
                    .line("open")
                    .line("send", SplitPlan.SHARE, SplitPlan.LOT)
                    .line("limits")
                    .end();
            } else if (BED.equals(id)) {
                book.page("watch.seed", station)
                    .operation()
                    .related(book.part("seed_atlas"))
                    .line("crop")
                    .line("keep", SplitPlan.RESERVE, SplitPlan.SHARE)
                    .line("change")
                    .line("review")
                    .end();
            } else storage(book, id, station, torch, stick);
        }
    }

    /** A shift repeats the empty-hand transfer only. The stick remains a separate manual command. */
    static void storage(GuideBook book, String id, ItemStack station, ItemStack torch, ItemStack stick) {
        if (!GalleryParts.KEY.equals(id) && !WaterParts.POOL.equals(id) && !WaterParts.KIDNEY.equals(id)) return;
        GuideBook.Builder page = book.page("watch.store", station)
            .variant(id)
            .operation()
            .related(torch, stick)
            .line("open");
        if (GalleryParts.KEY.equals(id)) {
            page.line("acid")
                .line("empty")
                .line("mixer");
        } else {
            if (WaterParts.POOL.equals(id)) page.line("water")
                .line("single");
            else page.line("reserve", WaterPlan.RESERVE)
                .line("pair", WaterPlan.DEFAULT_TARGET, WaterPlan.BUDGET);
            page.line("cutter");
        }
        page.end();
    }
}
