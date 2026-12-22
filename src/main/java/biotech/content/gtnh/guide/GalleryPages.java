package biotech.content.gtnh.guide;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.gallery.GalleryParts;
import biotech.content.gtnh.gallery.GalleryRecipe;
import biotech.core.industry.gallery.GallerySpan;
import biotech.core.industry.gallery.GallerySpan.Cell;
import biotech.core.industry.gallery.GallerySpan.Part;

/** Keep the existing colony out of the new span's bill. The live mixer process is indexed by MillPages. */
final class GalleryPages {

    private GalleryPages() {}

    static void add(GuideBook book) {
        ItemStack gallery = GalleryParts.stack(Part.DESK);
        ItemStack colony = GalleryParts.stack(Part.COLONY);
        GuideBook.Builder plan = book.page("gallery.span", gallery)
            .operation();
        for (Cell cell : GallerySpan.BLOCKS) {
            ItemStack piece = GalleryParts.stack(cell.part);
            if (cell.y == 0) plan.at(cell.x, cell.z, piece);
            else plan.voxel(cell.x, cell.y, cell.z, piece);
        }
        plan.line("size", GallerySpan.BLOCKS.size())
            .line("buffer")
            .line("mixer")
            .line("output")
            .end();

        GuideBook.Builder link = book.page("gallery.colony", gallery)
            .operation()
            .at(0, 0, gallery)
            .localLayout()
            .related(colony);
        for (Cell cell : GallerySpan.COLONY) link.at(cell.x, cell.z, GalleryParts.stack(cell.part));
        link.line("goal")
            .line("place")
            .line("owner")
            .line("stand")
            .end();

        GalleryRecipe recipe = GalleryRecipe.discover();
        if (recipe == null) return;
        ItemStack acid = book.fluid(recipe.acid());
        book.page("gallery.store", gallery)
            .transfer()
            .inputs(acid)
            .outputs(acid)
            .related(GalleryParts.stack(Part.BUFFER), colony)
            .line("hand")
            .line("source", recipe.volume)
            .line("empty")
            .line("next")
            .end();
        book.page("gallery.supply", gallery)
            .transfer()
            .inputs(acid)
            .outputs(acid)
            .related(
                new ItemStack(Items.stick),
                GalleryParts.stack(Part.MIXER),
                recipe.cell(),
                book.fluid(recipe.product()))
            .line("cell", GalleryRecipe.CIRCUIT)
            .line("power", recipe.energy)
            .line("hand", recipe.volume)
            .line("collect", recipe.output)
            .end();
    }
}
