package biotech.content.gtnh.guide;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.gtnh.stellar.StellarRecipes;
import biotech.content.gtnh.stellar.StellarRecipes.Site;
import biotech.core.genesis.ark.LaunchPad;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;

/** Stellar fruit samples have no team tag. Only recovery of the original apple creates an item. */
final class StellarPages {

    private StellarPages() {}

    static void add(GuideBook book) {
        ItemStack fall = book.part(Site.EAST.name);
        ItemStack garden = book.part(Site.GARDEN.name);
        ItemStack ring = book.part(Site.RING.name);
        ItemStack sea = book.part(Site.SEA.name);
        ItemStack fruit = book.part("stellar_fruit");

        book.page("stellar.fall", fall)
            .operation()
            .at(0, 0, fall)
            .voxel(0, -1, 0, machine(MetaTileEntityIDs.ENERGY_HATCH_UEV))
            .line("when")
            .line("power")
            .line("fruit")
            .line("keep")
            .end();

        book.page("stellar.burn", fall)
            .operation()
            .inputs(fruit)
            .related(book.part("dyson_tree"), garden)
            .line("click")
            .line("yield", StellarRecipes.YIELD)
            .line("full")
            .line("loss")
            .end();

        book.page("stellar.salvage", fall)
            .inputs(fruit)
            .outputs(new ItemStack(Items.golden_apple))
            .related(new ItemStack(Items.shears))
            .line("tool")
            .line("slot")
            .line("price", StellarRecipes.RECLAIM)
            .line("result")
            .end();

        GuideBook.Builder plan = book.page("stellar.garden", garden)
            .operation()
            .at(0, 0, garden);
        banks(plan, Site.GARDEN, fall);
        plan.line("place")
            .line("hatch")
            .line("level")
            .line("view")
            .end();

        book.page("stellar.fill", garden)
            .operation()
            .inputs(fruit)
            .related(fall, sea)
            .line("click")
            .line("cost", StellarRecipes.YIELD)
            .line("order")
            .line("direct")
            .end();

        GuideBook.Builder gallery = book.page("stellar.ring", ring)
            .operation();
        deck(book, gallery, Site.RING, true);
        gallery.line("place")
            .line("read")
            .line("north")
            .line("centre")
            .end();

        GuideBook.Builder rehearsal = book.page("stellar.rehearsal", ring)
            .operation()
            .localLayout();
        deck(book, rehearsal, Site.RING, false);
        rehearsal.line("air")
            .line("main", ArkRecipes.IGNITION)
            .line("backup", StellarRecipes.RESERVE)
            .line("launch")
            .end();

        book.page("stellar.book", ring)
            .operation()
            .inputs(new ItemStack(Items.paper))
            .related(book.part(Site.BRAIN.name), book.part(Site.ARK.name))
            .line("when")
            .line("click")
            .line("reserve")
            .line("ignite")
            .end();

        GuideBook.Builder layout = book.page("stellar.sea", sea)
            .operation()
            .localLayout()
            .at(0, 0, sea)
            .voxel(0, -1, 0, machine(MetaTileEntityIDs.ENERGY_HATCH_UMV))
            .at(Site.GARDEN.x - Site.SEA.x, Site.GARDEN.z - Site.SEA.z, garden);
        deck(book, layout, Site.SEA, true);
        banks(layout, Site.SEA, fall);
        layout.line("place")
            .line("hatch")
            .line("model")
            .line("view")
            .end();

        book.page("stellar.route", sea)
            .operation()
            .inputs(new ItemStack(Items.redstone))
            .related(ring, garden, book.part(Site.BRAIN.name), book.part(Site.ARK.name))
            .line("click")
            .line("fee", StellarRecipes.UNITS_PER_EU)
            .line("limit", StellarRecipes.LIMIT)
            .line("source")
            .end();

        book.page("stellar.budget", sea)
            .operation()
            .line("backup", StellarRecipes.RESERVE)
            .line("main", ArkRecipes.IGNITION)
            .line("ready")
            .line("stop")
            .end();
    }

    private static void banks(GuideBook.Builder page, Site origin, ItemStack fall) {
        for (Site site : StellarRecipes.BANKS) {
            int east = site.x - origin.x, south = site.z - origin.z;
            // The six-column combined model extends one block beyond the five-column plan.
            if (origin == Site.SEA && site == Site.EAST) page.voxel(east, 0, south, fall);
            else page.at(east, south, fall);
            page.voxel(east, -1, south, machine(MetaTileEntityIDs.ENERGY_HATCH_UEV));
        }
    }

    private static void deck(GuideBook book, GuideBook.Builder page, Site origin, boolean installed) {
        page.at(Site.RING.x - origin.x, Site.RING.z - origin.z, book.part(Site.RING.name))
            .at(Site.BRAIN.x - origin.x, Site.BRAIN.z - origin.z, book.part(Site.BRAIN.name))
            .voxel(Site.ARK.x - origin.x, -1, Site.ARK.z - origin.z, machine(MetaTileEntityIDs.ENERGY_HATCH_UMV))
            .voxel(Site.BRAIN.x - origin.x, -1, Site.BRAIN.z - origin.z, machine(MetaTileEntityIDs.ENERGY_HATCH_UIV));
        if (installed) page.at(Site.ARK.x - origin.x, Site.ARK.z - origin.z, book.part(Site.ARK.name));
        for (LaunchPad pad : LaunchPad.BERTHS) {
            String id = pad.role.id;
            page.at(pad.x - origin.x, pad.z - origin.z, book.part(id.substring(id.indexOf(':') + 1)));
        }
    }

    private static ItemStack machine(MetaTileEntityIDs type) {
        IMetaTileEntity machine = GregTechAPI.METATILEENTITIES[type.ID];
        return machine == null ? null : machine.getStackForm(1);
    }
}
