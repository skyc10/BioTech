package biotech.content.gtnh.guide;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.resonance.PulseRecipes;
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
        GuideBook.Builder single = book.page("pulse.heart", heart)
            .operation()
            .at(0, -1, hub)
            .at(0, 0, heart)
            .at(0, 1, inlet);
        column(book, single, 0);
        single.line("position")
            .line("inlet")
            .line("toggle")
            .line("start", PulseRecipes.HEART_SPEED, PulseRecipes.TICKS)
            .end();

        GuideBook.Builder pair = book.page("pulse.garden", garden)
            .operation()
            .at(0, 0, garden);
        // The pair is seven blocks wide. Keep the centre on the 2D plan and show both complete columns in 3D.
        for (int east : new int[] { -PulseRecipes.ARM, PulseRecipes.ARM }) {
            pair.voxel(east, 0, -1, hub)
                .voxel(east, 0, 0, heart)
                .voxel(east, 0, 1, inlet);
            column(book, pair, east);
        }
        pair.line("position", PulseRecipes.ARM)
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
    }

    private static void column(GuideBook book, GuideBook.Builder page, int east) {
        page.voxel(east, ResonanceShape.PROCESSOR.dy, -1, book.part("platinum_flytrap"))
            .voxel(east, ResonanceShape.BUD.dy, -1, book.part("resonance_bud"))
            .voxel(east, ResonanceShape.ROOT.dy, -1, GameRegistry.findItemStack("biotech", "resonance_root", 1))
            .voxel(east, ResonanceShape.INLET.dy, -1, ItemList.Hatch_Energy_EV.get(1));
    }
}
