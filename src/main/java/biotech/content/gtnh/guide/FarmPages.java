package biotech.content.gtnh.guide;

import static biotech.content.plan.DigesterPlan.BREW;
import static biotech.content.plan.DigesterPlan.MIX;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.EdenCrop;
import biotech.content.gtnh.garden.DigesterRecipes;
import biotech.content.plan.GardenPlan;
import biotech.integrations.cropsnh.PlanterLeaves;
import biotech.integrations.cropsnh.mendel.Mendel;
import biotech.presentation.SeedAdvice;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.util.GTOreDictUnificator;

/** Wheat is the worked example. Other eligible crops are usages, never simultaneous ingredients or guaranteed drops. */
final class FarmPages {

    private FarmPages() {}

    static void add(GuideBook book) {
        firstHarvest(book);
        fields(book);
        ferrofern(book);
        mendel(book);
        digester(book);
    }

    private static void firstHarvest(GuideBook book) {
        book.page("farm.atlas", book.part("seed_atlas"))
            .operation()
            .inputs(new ItemStack(Items.wheat_seeds), new ItemStack(Items.carrot), new ItemStack(Items.potato))
            .line("action")
            .line("keep")
            .line("next")
            .line("cards")
            .end();
        book.page("farm.fieldbook", book.part("seed_atlas"))
            .operation()
            .related(
                new ItemStack(Items.paper),
                new ItemStack(Items.wheat_seeds),
                new ItemStack(Items.carrot),
                new ItemStack(Items.potato),
                book.part("sprout_pot"),
                book.part("nursery"),
                book.part("eden"))
            .line("paper")
            .line("team")
            .line("own", SeedAdvice.GROUP, EdenCrop.PLANTS)
            .line("free", EdenCrop.FREE_SLOTS)
            .end();
        book.page("farm.planter", book.part("sprout_pot"))
            .inputs(new ItemStack(Items.wheat_seeds))
            .outputs(new ItemStack(Items.wheat))
            .line("plant")
            .line("action", EdenCrop.FREE_SLOTS)
            .line("pickup")
            .line("next")
            .related(book.part("seed_atlas"), new ItemStack(Items.carrot), new ItemStack(Items.potato))
            .end();
        book.page("farm.nursery", book.part("nursery"))
            .operation()
            .inputs(new ItemStack(Items.wheat_seeds, 2), new ItemStack(Items.name_tag))
            .line("group")
            .line("check")
            .line("name")
            .line("keep")
            .related(book.part("sprout_pot"), new ItemStack(Items.carrot), new ItemStack(Items.potato))
            .end();
        book.page("farm.index", book.part("life_index"))
            .operation()
            .line("all")
            .line("sample")
            .line("missing")
            .line("platina")
            .related(new ItemStack(Items.wheat_seeds), new ItemStack(Items.carrot), new ItemStack(Items.potato))
            .end();
        book.page("farm.eve", book.part("eve_habitat"))
            .operation()
            .line("action")
            .line("manual")
            .line("english")
            .end();
    }

    private static void fields(GuideBook book) {
        ItemStack hatch = machine(MetaTileEntityIDs.ENERGY_HATCH_HV);
        book.page("farm.field", book.part("eden"))
            .operation()
            .inputs(hatch)
            .line("first")
            .line("layout")
            .line("light", EdenCrop.LIGHT)
            .line("hatch")
            .related(book.part("nursery"))
            .end();
        book.page("farm.eden", book.part("eden"))
            .inputs(new ItemStack(Items.wheat_seeds, EdenCrop.PLANTS))
            .outputs(new ItemStack(Items.wheat, EdenCrop.PLANTS))
            .line("seeds", EdenCrop.PLANTS, EdenCrop.FREE_SLOTS)
            .line("action")
            .line("replant", EdenCrop.EU_PER_BED)
            .line("drops")
            .related(new ItemStack(Items.carrot), new ItemStack(Items.potato))
            .end();
        book.page("farm.solar", book.part("solar_field"))
            .operation()
            .at(0, 0, book.part("solar_field"))
            .at(0, 1, book.part("eden"))
            .voxel(0, -1, 1, hatch)
            .line("place")
            .line("action")
            .line("check", EdenCrop.LIGHT)
            .line("next")
            .end();
        GuideBook.Builder garden = book.page("farm.gardens", book.part("hanging_gardens"))
            .operation();
        branch(garden, book, hatch, 0);
        garden.related(hatch)
            .line("place")
            .line("upper", GardenPlan.UPPER.rise)
            .line("action")
            .line("cost", EdenCrop.PLANTS, EdenCrop.EU_PER_BED)
            .end();
        GuideBook.Builder tree = book.page("farm.canopy", book.part("city_tree"))
            .operation()
            .at(0, 0, book.part("city_tree"));
        branch(tree, book, hatch, -GardenPlan.BRANCH_SPACING);
        branch(tree, book, hatch, GardenPlan.BRANCH_SPACING);
        tree.line("place", GardenPlan.BRANCH_SPACING)
            .line("beds")
            .line("action")
            .line("cost", EdenCrop.PLANTS * 4, EdenCrop.EU_PER_BED * 4)
            .end();
    }

    /** A complete branch. Both Eden beds need their own hatch, one block below the corresponding console. */
    private static void branch(GuideBook.Builder page, GuideBook book, ItemStack hatch, int south) {
        int rise = GardenPlan.UPPER.rise;
        page.at(0, south, book.part("hanging_gardens"))
            .at(1, south, book.part("eden"))
            .voxel(1, -1, south, hatch)
            .voxel(1, rise, south, book.part("eden"))
            .voxel(1, rise - 1, south, hatch);
    }

    /** A real, analyzed crop in the world supplies the leaves. Never build a substitute seed card for display. */
    private static void ferrofern(GuideBook book) {
        Item material = GameRegistry.findItem("cropsnh", "materialLeaf");
        if (material == null) return;
        ItemStack leaf = new ItemStack(material, 1, 27);
        if (!PlanterLeaves.leaf(leaf)) return;
        book.page("farm.fern", book.part("sprout_pot"))
            .outputs(leaf)
            .line("first")
            .line("crop")
            .line("soil")
            .line("action")
            .related(new ItemStack(Blocks.chest))
            .end();
        book.page("farm.recover", book.part("sprout_pot"))
            .operation()
            .inputs(new ItemStack(Items.bowl))
            .line("retry")
            .line("recover")
            .line("keep")
            .related(leaf)
            .end();
    }

    private static void mendel(GuideBook book) {
        IMetaTileEntity generator = GregTechAPI.METATILEENTITIES[Mendel.GENERATOR_ID];
        if (!Mendel.generator(generator)) return;
        book.page("farm.mendel", book.part("mendel_lab"))
            .operation()
            .inputs(generator.getStackForm(1))
            .line("place")
            .line("seed")
            .line("check")
            .line("dust")
            .related(book.part("seed_atlas"), GTOreDictUnificator.get(OrePrefixes.dust, Materials.Platinum, 1))
            .end();
    }

    /** Only advertise the two GT operations if the same live pair required by the station exists. */
    private static void digester(GuideBook book) {
        DigesterRecipes recipes = DigesterRecipes.discover();
        if (recipes == null) return;
        ItemStack bus = machine(MetaTileEntityIDs.INPUT_BUS_HV);
        ItemStack mixer = machine(MetaTileEntityIDs.MIXER_HV);
        ItemStack brewery = machine(MetaTileEntityIDs.BREWERY_HV);
        book.page("farm.feed", book.part("digester"))
            .operation()
            .at(0, 0, book.part("digester"))
            .at(-1, 0, bus)
            .at(1, 0, mixer)
            .at(0, -1, brewery)
            .line("unlock")
            .line("west")
            .line("east")
            .line("north")
            .end();
        book.page("farm.compost", book.part("digester"))
            .inputs(
                new ItemStack(Items.wheat, MIX.batch),
                new ItemStack(Blocks.dirt),
                book.fluid(Materials.Water.getFluid(MIX.water)))
            .outputs(recipes.mixer.mOutputs[0].copy())
            .line("setup")
            .line("action")
            .line("reserve", MIX.batch)
            .line("next")
            .related(bus, mixer)
            .end();
        ItemStack compost = recipes.mixer.mOutputs[0].copy();
        compost.stackSize = BREW.batch;
        book.page("farm.biomass", book.part("digester"))
            .inputs(compost, book.fluid(Materials.Water.getFluid(BREW.water)))
            .outputs(book.fluid(recipes.brewery.mFluidOutputs[0].copy()))
            .line("sample")
            .line("action")
            .line("reserve", BREW.batch)
            .line("next", BREW.amount)
            .related(mixer, brewery)
            .end();
    }

    private static ItemStack machine(MetaTileEntityIDs type) {
        IMetaTileEntity machine = GregTechAPI.METATILEENTITIES[type.ID];
        return machine == null ? null : machine.getStackForm(1);
    }
}
