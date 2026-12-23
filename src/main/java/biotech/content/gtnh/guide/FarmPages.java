package biotech.content.gtnh.guide;

import static biotech.content.plan.DigesterPlan.BREW;
import static biotech.content.plan.DigesterPlan.MIX;

import java.util.Locale;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.EdenCrop;
import biotech.content.gtnh.garden.DigesterRecipes;
import biotech.content.plan.GardenPlan;
import biotech.content.plan.HabitatPlan;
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

/** Each field example refers to one real harvest. Never roll crops or create signed seeds for the guide. */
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
        ItemStack pot = book.part("sprout_pot");
        planterPlot(book, pot, new ItemStack(Blocks.farmland));
        book.page("farm.planter", pot)
            .inputs(new ItemStack(EdenCrop.WHEAT.seed))
            .outputs(new ItemStack(EdenCrop.WHEAT.produce))
            .line("plant")
            .line("action", EdenCrop.FREE_SLOTS)
            .line("pickup")
            .line("next")
            .related(book.part("seed_atlas"))
            .end();
        for (EdenCrop crop : EdenCrop.values()) {
            if (crop == EdenCrop.WHEAT) continue;
            // A carrot or potato is both seed and produce. Show the real field drop with the planting item
            // as a reference, never a one-in/one-out inventory recipe.
            book.page("farm.root", pot)
                .variant(id(crop))
                .outputs(new ItemStack(crop.produce))
                .related(new ItemStack(crop.seed), book.part("seed_atlas"))
                .line("plant")
                .line("action", EdenCrop.FREE_SLOTS)
                .line("pickup")
                .line("next")
                .end();
        }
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
            .related(new ItemStack(Items.paper))
            .line("action")
            .line("paper")
            .line("manual")
            .line("english")
            .end();
    }

    static void planterPlot(GuideBook book, ItemStack pot, ItemStack soil) {
        if (!GuideBook.exists(soil)) return;
        book.page("farm.plot", pot)
            .operation()
            .at(0, 0, pot)
            .voxel(1, -1, 0, soil)
            .line("east")
            .line("level")
            .line("ready")
            .line("pickup")
            .end();
    }

    private static String id(EdenCrop crop) {
        return crop.name()
            .toLowerCase(Locale.ROOT);
    }

    private static void fields(GuideBook book) {
        ItemStack hatch = machine(MetaTileEntityIDs.ENERGY_HATCH_HV);
        ItemStack soil = new ItemStack(Blocks.farmland);
        ItemStack eden = book.part("eden");
        GuideBook.Builder field = book.page("farm.field", eden)
            .operation()
            .at(0, 0, eden)
            .voxel(0, -1, 0, hatch);
        bed(field, 0, 0, 0, soil);
        field.line("first")
            .line("layout")
            .line("light", EdenCrop.LIGHT)
            .line("hatch")
            .related(book.part("nursery"))
            .end();
        book.page("farm.eden", eden)
            .inputs(new ItemStack(EdenCrop.WHEAT.seed, EdenCrop.PLANTS))
            .outputs(new ItemStack(EdenCrop.WHEAT.produce, EdenCrop.PLANTS))
            .line("seeds", EdenCrop.PLANTS, EdenCrop.FREE_SLOTS)
            .line("action")
            .line("replant", EdenCrop.EU_PER_BED)
            .line("drops")
            .end();
        GuideBook.Builder panel = book.page("farm.solar", book.part("solar_field"))
            .operation()
            .at(0, 0, book.part("solar_field"))
            .at(0, 1, eden)
            .voxel(0, -1, 1, hatch);
        bed(panel, 0, 0, 1, soil);
        panel.line("place")
            .line("action")
            .line("check", EdenCrop.LIGHT)
            .line("next")
            .end();
        ItemStack gardens = book.part("hanging_gardens");
        GuideBook.Builder garden = book.page("farm.gardens", gardens)
            .operation();
        branch(garden, gardens, eden, hatch, soil, 0);
        garden.related(hatch)
            .line("place")
            .line("upper", GardenPlan.UPPER.rise)
            .line("action")
            .line("cost", EdenCrop.PLANTS, EdenCrop.EU_PER_BED)
            .end();
        ItemStack city = book.part("city_tree");
        GuideBook.Builder tree = book.page("farm.canopy", city)
            .operation()
            .at(0, 0, city);
        branch(tree, gardens, eden, hatch, soil, -GardenPlan.BRANCH_SPACING);
        branch(tree, gardens, eden, hatch, soil, GardenPlan.BRANCH_SPACING);
        tree.line("place", GardenPlan.BRANCH_SPACING)
            .line("beds")
            .line("action")
            .line("cost", EdenCrop.PLANTS * 4, EdenCrop.EU_PER_BED * 4)
            .end();
        for (EdenCrop crop : EdenCrop.values()) {
            ItemStack seed = new ItemStack(crop.seed, EdenCrop.PLANTS);
            ItemStack produce = new ItemStack(crop.produce, EdenCrop.PLANTS);
            if (crop != EdenCrop.WHEAT) harvest(book, eden, id(crop), seed, produce, hatch);
            harvest(book, gardens, "gardens." + id(crop), seed, produce, eden, hatch);
            harvest(book, city, "city." + id(crop), seed, produce, gardens, eden, hatch);
        }
    }

    /** The gardens and tree call EdenStation.harvest separately per bed. A missed layer pays out nothing. */
    static void harvest(GuideBook book, ItemStack station, String variant, ItemStack seed, ItemStack produce,
        ItemStack... equipment) {
        GuideBook.Builder page = book.page("farm.harvest", station)
            .variant(variant);
        if (seed.isItemEqual(produce)) page.related(seed);
        else page.inputs(seed);
        page.outputs(produce)
            .related(equipment)
            .line("action")
            .line("seed", EdenCrop.PLANTS, EdenCrop.FREE_SLOTS)
            .line("power", EdenCrop.EU_PER_BED)
            .line("drops")
            .end();
    }

    /** The moonlit plot uses Eden's field offsets from a console one block south of Eden. */
    private static void bed(GuideBook.Builder page, int east, int up, int south, ItemStack soil) {
        if (!GuideBook.exists(soil)) return;
        for (int i = 0; i < EdenCrop.PLANTS; i++) {
            page.voxel(east + HabitatPlan.east(i), up - 1, south + HabitatPlan.south(i) - HabitatPlan.BED_NORTH, soil);
        }
    }

    /** A complete branch. Both Eden beds need their own hatch, one block below the corresponding console. */
    static void branch(GuideBook.Builder page, ItemStack gardens, ItemStack eden, ItemStack hatch, ItemStack soil,
        int south) {
        int rise = GardenPlan.UPPER.rise;
        page.at(0, south, gardens)
            .at(1, south, eden)
            .voxel(1, -1, south, hatch)
            .voxel(1, rise, south, eden)
            .voxel(1, rise - 1, south, hatch);
        bed(page, 1, 0, south, soil);
        bed(page, 1, rise, south, soil);
    }

    /** A real, analyzed crop in the world supplies the leaves. Never build a substitute seed card for display. */
    private static void ferrofern(GuideBook book) {
        Item material = GameRegistry.findItem("cropsnh", "materialLeaf");
        if (material == null) return;
        ItemStack leaf = new ItemStack(material, 1, 27);
        if (!PlanterLeaves.leaf(leaf)) return;
        Block sticks = GameRegistry.findBlock("cropsnh", "cropSticks");
        if (!PlanterLeaves.sticks(sticks)) return;
        ItemStack pot = book.part("sprout_pot");
        ItemStack chest = new ItemStack(Blocks.chest);
        fernPlot(book, pot, chest, new ItemStack(Blocks.stone), new ItemStack(Blocks.iron_block));
        book.page("farm.fern", pot)
            .outputs(leaf)
            .line("first")
            .line("crop")
            .line("soil")
            .line("action")
            .related(chest, new ItemStack(sticks))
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

    /** CropsNH 2.0.143 leaves renderInventoryBlock empty. Show its sticks on the harvest page instead. */
    static void fernPlot(GuideBook book, ItemStack pot, ItemStack chest, ItemStack stone, ItemStack iron) {
        book.page("farm.fern_base", pot)
            .operation()
            .at(0, 0, pot)
            .at(-1, 0, chest)
            .voxel(1, -1, 0, stone)
            .voxel(1, -2, 0, iron)
            .line("west")
            .line("below")
            .line("sticks")
            .line("crop")
            .end();
    }

    private static void mendel(GuideBook book) {
        IMetaTileEntity generator = GregTechAPI.METATILEENTITIES[Mendel.GENERATOR_ID];
        ItemStack lab = book.part("mendel_lab");
        if (!Mendel.generator(generator)) {
            book.page("farm.unavailable", lab)
                .operation()
                .line("generator")
                .line("inspect")
                .end();
            return;
        }
        seedLab(book, lab, generator.getStackForm(1));
        book.page("farm.mendel", lab)
            .operation()
            .inputs(generator.getStackForm(1))
            .line("place")
            .line("seed")
            .line("check")
            .line("dust")
            .related(book.part("seed_atlas"), GTOreDictUnificator.get(OrePrefixes.dust, Materials.Platinum, 1))
            .end();
    }

    static void seedLab(GuideBook book, ItemStack lab, ItemStack generator) {
        book.page("farm.lab", lab)
            .operation()
            .at(0, 0, lab)
            .voxel(0, -1, 0, generator)
            .line("place")
            .line("access")
            .line("idle")
            .line("work")
            .end();
    }

    /** Only advertise the two GT operations if the same live pair required by the station exists. */
    private static void digester(GuideBook book) {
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
        DigesterRecipes recipes = DigesterRecipes.discover();
        if (recipes == null) {
            book.page("farm.offline", book.part("digester"))
                .operation()
                .related(mixer, brewery)
                .line("pair")
                .line("pause")
                .end();
            return;
        }
        book.page("farm.compost", book.part("digester"))
            .circuit(recipes.mixer.mInputs[2].getItemDamage())
            .inputs(
                new ItemStack(Items.wheat, MIX.batch),
                new ItemStack(Blocks.dirt),
                book.fluid(Materials.Water.getFluid(MIX.water)))
            .outputs(recipes.mixer.mOutputs[0].copy())
            .line("setup")
            .line("action")
            .line("reserve", MIX.batch)
            .baseCost("cost", recipes.mixer.mEUt, recipes.mixer.mDuration)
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
            .baseCost("cost", recipes.brewery.mEUt, recipes.brewery.mDuration)
            .related(mixer, brewery)
            .end();
    }

    private static ItemStack machine(MetaTileEntityIDs type) {
        IMetaTileEntity machine = GregTechAPI.METATILEENTITIES[type.ID];
        return machine == null ? null : machine.getStackForm(1);
    }
}
