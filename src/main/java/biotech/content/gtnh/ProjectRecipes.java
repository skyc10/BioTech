package biotech.content.gtnh;

import java.util.function.Function;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.planter.PlanterRecipe;
import biotech.content.plan.GardenPlan;
import biotech.content.plan.ProjectCatalog;
import biotech.content.plan.ProjectCatalog.Part;
import biotech.content.plan.ProjectCatalog.Style;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;

/** Observation, harvest and decorative blocks. None of these substitutes for a GT hatch or flytrap component. */
public final class ProjectRecipes {

    public static final int FACADE_BATCH = 16, FACADE_CIRCUIT = 23, FACADE_TICKS = 100;

    private ProjectRecipes() {}

    public static void register(ProjectCatalog catalog, Function<String, ItemStack> lookup) {
        WorkbenchRecipe.add(
            lookup.apply("biotech:seed_atlas"),
            " P ",
            "SBS",
            "WWW",
            'P',
            Items.paper,
            'S',
            Items.wheat_seeds,
            'B',
            Items.book,
            'W',
            new ItemStack(Blocks.wooden_slab, 1, 0));
        WorkbenchRecipe.add(
            lookup.apply("biotech:nursery"),
            "SGS",
            "PBP",
            "WWW",
            'S',
            Items.wheat_seeds,
            'G',
            Blocks.glass,
            'P',
            Items.paper,
            'B',
            Items.book,
            'W',
            new ItemStack(Blocks.wooden_slab, 1, 0));
        WorkbenchRecipe.add(
            lookup.apply("biotech:eden"),
            "GNG",
            "PHP",
            "SMS",
            'G',
            Blocks.glass,
            'N',
            lookup.apply("biotech:nursery"),
            'P',
            ItemList.Electric_Pump_HV.get(1),
            'H',
            ItemList.Hull_HV.get(1),
            'S',
            Items.wheat_seeds,
            'M',
            ItemList.Electric_Motor_HV.get(1));
        PlanterRecipe.register(lookup);
        station(
            lookup.apply("biotech:solar_field"),
            ItemList.Sensor_HV,
            ItemList.Hull_HV,
            lookup.apply("biotech:rib_grove"),
            new ItemStack(Items.wheat_seeds));
        station(
            lookup.apply("biotech:mineral_gills"),
            ItemList.Sensor_EV,
            ItemList.Hull_EV,
            lookup.apply("biotech:glass_crystal"),
            new ItemStack(Items.flint));
        station(
            lookup.apply("biotech:echo_theatre"),
            ItemList.Sensor_LuV,
            ItemList.Hull_LuV,
            lookup.apply("biotech:trace_lung"),
            new ItemStack(Blocks.noteblock));
        station(
            lookup.apply(GardenPlan.CANOPY),
            ItemList.Sensor_ZPM,
            ItemList.Hull_ZPM,
            lookup.apply("biotech:frond_tree"),
            lookup.apply("biotech:solar_field"));
        WorkbenchRecipe.add(
            lookup.apply("biotech:eve_habitat"),
            " P ",
            "GBG",
            "WWW",
            'P',
            Items.paper,
            'G',
            Blocks.glass,
            'B',
            Items.book,
            'W',
            new ItemStack(Blocks.wooden_slab, 1, 0));
        for (Part part : catalog.parts()) {
            if (part.style != Style.CONSOLE) registerFacade(part, lookup.apply(part.id));
        }
    }

    private static void station(ItemStack output, ItemList sensor, ItemList hull, ItemStack sides, ItemStack center) {
        WorkbenchRecipe.add(
            output,
            "GSG",
            "BCB",
            "RHR",
            'G',
            new ItemStack(Blocks.glass),
            'S',
            sensor.get(1),
            'B',
            sides,
            'C',
            center,
            'R',
            Items.redstone,
            'H',
            hull.get(1));
    }

    private static void registerFacade(Part part, ItemStack result) {
        Block base = part.style == Style.GLASS ? Blocks.glass : Blocks.stonebrick;
        int color = dye(part);
        Object accent = motif(part.bank);
        result.stackSize = 4;
        WorkbenchRecipe.add(
            result,
            "SDS",
            "PMP",
            "S S",
            'S',
            base,
            'D',
            new ItemStack(Items.dye, 1, color),
            'P',
            Items.paper,
            'M',
            accent);

        // Four crafts per run. Use plain blocks in the assembler and keep the table's existing block wildcards.
        ItemStack batch = result.copy();
        batch.stackSize = FACADE_BATCH;
        GTValues.RA.stdBuilder()
            .itemInputsUnified(facadeInputs(part))
            .nbtSensitive()
            // Circuit 24 also matches NHCore's Chisel paper wall with just paper and a stick.
            .circuit(FACADE_CIRCUIT)
            .itemOutputs(batch)
            .duration(FACADE_TICKS)
            .eut(TierEU.RECIPE_LV)
            .addTo(RecipeMaps.assemblerRecipes);
    }

    /** A fresh set for registration or a local assembler stock check, independent of any previous query. */
    public static ItemStack[] facadeInputs(Part part) {
        Block base = part.style == Style.GLASS ? Blocks.glass : Blocks.stonebrick;
        Object accent = motif(part.bank);
        ItemStack detail = accent instanceof Block ? new ItemStack((Block) accent, 4) : new ItemStack((Item) accent, 4);
        return new ItemStack[] { new ItemStack(base, 16), new ItemStack(Items.dye, 4, dye(part)),
            new ItemStack(Items.paper, 8), detail };
    }

    private static int dye(Part part) {
        switch (part.name.substring(part.name.indexOf('_') + 1)) {
            case "grove":
                return 10;
            case "flesh":
                return 1;
            case "alloy":
                return 7;
            case "crystal":
                return 13;
            case "cosmos":
                return 5;
            case "halo":
                return 15;
            case "medusa":
                return 6;
            case "reef":
                return 14;
            case "lung":
                return 12;
            case "tree":
                return 2;
            case "tidal":
                return 4;
            case "sample":
                return 3;
            case "pier":
                return 8;
            default:
                throw new IllegalArgumentException(part.name);
        }
    }

    private static Object motif(String bank) {
        switch (bank) {
            case "bio_frame":
                return Items.stick;
            case "bio_rib":
                return Items.bone;
            case "bio_glass":
                return Items.string;
            case "bio_trace":
                return Blocks.torch;
            case "bio_bus":
                return Items.redstone;
            case "bio_lamp":
                return Items.glowstone_dust;
            case "bio_shell":
                return Items.brick;
            case "bio_inlet":
                return Items.flint;
            case "bio_outlet":
                return Items.feather;
            case "bio_trim":
                return Items.clay_ball;
            case "bio_cell":
                return Items.slime_ball;
            case "bio_liquid":
                return Items.reeds;
            case "bio_halo":
                return Blocks.redstone_torch;
            case "bio_relay":
                return Items.gold_nugget;
            case "bio_frond":
                return Items.wheat;
            case "bio_stalk":
                return Items.reeds;
            case "bio_supply":
                return Items.wheat_seeds;
            case "bio_power":
                return Items.coal;
            case "bio_service":
                return Items.iron_ingot;
            case "bio_floor":
                return Items.snowball;
            default:
                throw new IllegalArgumentException(bank);
        }
    }
}
