package biotech.content.gtnh.guide;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.bill.BillStructures;
import biotech.content.gtnh.resonance.PulseRecipes;
import biotech.content.plan.AssemblyPlan;
import biotech.content.plan.StructureKit;
import biotech.content.plan.StructureKit.Piece;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.ResonanceShape;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;

/** Operating cards only. The native assembler owns both recipes and the actual outputs. */
final class PulsePages {

    private PulsePages() {}

    static void add(GuideBook book) {
        ItemStack heart = book.part(PulseRecipes.HEART);
        ItemStack garden = book.part(PulseRecipes.GARDEN);
        ItemStack hub = GameRegistry.findItemStack("biotech", "resonance_hub", 1);
        ItemStack inlet = ItemList.Hatch_Energy_IV.get(1);
        ItemStack paper = new ItemStack(Items.paper);
        ItemStack stick = new ItemStack(Items.stick);
        single(book, "pulse.heart", heart, hub, inlet).line("position")
            .line("inlet")
            .line("toggle")
            .line("start", PulseRecipes.HEART_SPEED, PulseRecipes.TICKS)
            .end();

        pair(book, "pulse.garden", garden, heart, hub, inlet).line("position", PulseRecipes.ARM)
            .line("toggle")
            .line("start", PulseRecipes.GARDEN_SPEED, PulseRecipes.TICKS)
            .line("separate")
            .end();
        book.page("pulse.control", heart)
            .operation()
            .inputs(paper, stick)
            .related(garden, hub, inlet)
            .line("paper")
            .line("stick")
            .line("local")
            .line("reload")
            .end();
        book.page("pulse.cost", garden)
            .operation()
            .related(heart, hub, inlet, ItemList.Hatch_Energy_EV.get(1))
            .line("limits", PulseRecipes.HEART_LIMIT, PulseRecipes.GARDEN_LIMIT)
            .line("downgrade")
            .line("idle")
            .line("tail")
            .end();

        ItemStack solder = book.fluid(Materials.SolderingAlloy.getMolten(PulseRecipes.SOLDER));
        book.page("pulse.pump", heart)
            .operation()
            .inputs(PulseRecipes.heartMaterials())
            .circuit(PulseRecipes.HEART_CIRCUIT)
            .related(solder)
            .line("tier", PulseRecipes.HEART_CIRCUIT)
            .line("solder", PulseRecipes.SOLDER, PulseRecipes.DURATION)
            .line("extra")
            .end();
        book.page("pulse.clock", garden)
            .operation()
            .inputs(PulseRecipes.gardenMaterials(heart))
            .circuit(PulseRecipes.GARDEN_CIRCUIT)
            .related(solder)
            .line("tier", PulseRecipes.GARDEN_CIRCUIT)
            .line("solder", PulseRecipes.SOLDER, PulseRecipes.DURATION)
            .line("extra")
            .end();

        // Keep the wiring views available even if a part of the full T02 example is unavailable.
        GuideBook.Builder solo = single(book, "pulse.solo", heart, hub, inlet).localLayout();
        GuideBook.Builder twins = pair(book, "pulse.twins", garden, heart, hub, inlet).localLayout();
        for (AssemblyPlan.Cell cell : AssemblyPlan.of(StructureKit.T02, Facing.SOUTH).cells) {
            if (cell.piece == null || cell.piece == Piece.CONTROLLER) continue;
            ItemStack block = BillStructures.sample(StructureKit.T02, cell.piece);
            int y = ResonanceShape.PROCESSOR.dy + cell.y, south = cell.z - 1;
            solo.voxel(cell.x, y, south, block);
            twins.voxel(cell.x - PulseRecipes.ARM, y, south, block)
                .voxel(cell.x + PulseRecipes.ARM, y, south, block);
        }
        solo.line("front", ResonanceShape.PROCESSOR.dy)
            .line("power")
            .line("column")
            .line("heart")
            .end();
        twins.line("front")
            .line("offset", PulseRecipes.ARM)
            .line("wires")
            .line("orders")
            .end();
    }

    private static GuideBook.Builder single(GuideBook book, String id, ItemStack heart, ItemStack hub,
        ItemStack inlet) {
        GuideBook.Builder page = book.page(id, heart)
            .operation()
            .at(0, -1, hub)
            .at(0, 0, heart)
            .at(0, 1, inlet);
        column(book, page, 0);
        return page;
    }

    private static GuideBook.Builder pair(GuideBook book, String id, ItemStack garden, ItemStack heart, ItemStack hub,
        ItemStack inlet) {
        GuideBook.Builder page = book.page(id, garden)
            .operation()
            .at(0, 0, garden);
        // The two columns span seven blocks. Only the centre fits on the compact 2D plan.
        for (int east : new int[] { -PulseRecipes.ARM, PulseRecipes.ARM }) {
            page.voxel(east, 0, -1, hub)
                .voxel(east, 0, 0, heart)
                .voxel(east, 0, 1, inlet);
            column(book, page, east);
        }
        return page;
    }

    private static void column(GuideBook book, GuideBook.Builder page, int east) {
        page.voxel(east, ResonanceShape.PROCESSOR.dy, -1, book.part("platinum_flytrap"))
            .voxel(east, ResonanceShape.BUD.dy, -1, book.part("resonance_bud"))
            .voxel(east, ResonanceShape.ROOT.dy, -1, GameRegistry.findItemStack("biotech", "resonance_root", 1))
            .voxel(east, ResonanceShape.INLET.dy, -1, ItemList.Hatch_Energy_EV.get(1));
    }
}
