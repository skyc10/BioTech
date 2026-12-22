package biotech.content.gtnh.swarm;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.recipe.RecipeMaps.benderRecipes;
import static gregtech.api.recipe.RecipeMaps.latheRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;

import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.platinum.RecipeContract;
import biotech.platform.gtnh.Works;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;

/** Pressing and turning are performed on real GT machines. Only handling their measured products is priced here. */
public final class SwarmRecipes {

    public static final long RESERVATION_TICKS = 12000;
    public static final int MAX_KITS = 16;
    // Per-kit handling only. Assembly recipes and the minimum ZPM/UV hatch voltages remain independent.
    public static final long RESERVATION_EU = 192L;
    public static final long DELIVERY_EU = 768L;

    private SwarmRecipes() {}

    public static long reservationEU(int kits) {
        return Math.multiplyExact(RESERVATION_EU, checked(kits));
    }

    public static long deliveryEU(int kits) {
        return Math.multiplyExact(DELIVERY_EU, checked(kits));
    }

    private static int checked(int kits) {
        if (kits < 1 || kits > MAX_KITS) throw new IllegalArgumentException("Invalid platinum kit count");
        return kits;
    }

    public static String station(boolean deliver) {
        return deliver ? "biotech:platinum_devourer" : "biotech:swarm_dispatcher";
    }

    private static RecipeContract assembly(boolean deliver) {
        if (deliver) {
            return new RecipeContract("assemble_devourer", assemblerRecipes, TierEU.UV, TierEU.RECIPE_UV, 800, 20, 0)
                .in("hull", ItemList.Hull_UV.get(1))
                .in("arm", ItemList.Robot_Arm_UV.get(2))
                .in("sensor", ItemList.Sensor_UV.get(1))
                .in("belt", ItemList.Conveyor_Module_UV.get(2))
                .in("outlet", Works.stack("biotech:outlet_flesh"))
                .in("solder", Materials.SolderingAlloy.getMolten(8 * INGOTS))
                .out("platinum_devourer", Works.stack(station(true)));
        }
        return new RecipeContract("assemble_dispatcher", assemblerRecipes, TierEU.ZPM, TierEU.RECIPE_ZPM, 600, 19, 0)
            .in("hull", ItemList.Hull_ZPM.get(1))
            .in("emitter", ItemList.Emitter_ZPM.get(1))
            .in("sensor", ItemList.Sensor_ZPM.get(2))
            .in("belt", ItemList.Conveyor_Module_ZPM.get(1))
            .in("bus", Works.stack("biotech:bus_flesh"))
            .in("solder", Materials.SolderingAlloy.getMolten(6 * INGOTS))
            .out("swarm_dispatcher", Works.stack(station(false)));
    }

    public static void register() {
        for (boolean deliver : new boolean[] { false, true }) {
            try {
                assembly(deliver).assemble();
            } catch (RuntimeException | LinkageError error) {
                LogManager.getLogger("biotech")
                    .error("Could not register " + station(deliver), error);
            }
        }
    }

    public static String verify() {
        return inspect(true).error;
    }

    private static ItemStack platinum(OrePrefixes form, int count) {
        return GTOreDictUnificator.get(form, Materials.Platinum, count);
    }

    /** A detached sample for the optional two-machine feeder. Only the installed GT machines turn it into goods. */
    public static ItemStack ingot() {
        return ItemStack.copyItemStack(platinum(OrePrefixes.ingot, 1));
    }

    public static Kit inspect(boolean deliver) {
        return inspect(deliver, 1);
    }

    /** Match the actual single-run recipes, then quote their combined outputs without editing recipe stacks. */
    public static Kit inspect(boolean deliver, int kits) {
        checked(kits);
        try {
            assembly(false).match();
            if (deliver) assembly(true).match();
            GTRecipe press = new RecipeContract("platinum_plate", benderRecipes, TierEU.LV, 24, 195, 1, 0)
                .in("ingot", ingot())
                .out("plate", platinum(OrePrefixes.plate, 1))
                .match();
            GTRecipe turn = new RecipeContract("platinum_rod", latheRecipes, TierEU.LV, 16, 975).in("ingot", ingot())
                .out("rod", platinum(OrePrefixes.stick, 1))
                .out("trim", platinum(OrePrefixes.dustSmall, 2))
                .match();
            ItemStack plate = press.getOutput(0);
            ItemStack rod = turn.getOutput(0);
            ItemStack trim = turn.getOutput(1);
            if (plate.isItemEqual(rod) || plate.isItemEqual(trim) || rod.isItemEqual(trim)) {
                return new Kit("platinum/alias");
            }
            return new Kit(press, turn, total(plate, kits), total(rod, kits), total(trim, kits));
        } catch (RuntimeException | LinkageError failure) {
            return new Kit(
                failure instanceof IllegalArgumentException && failure.getMessage() != null ? failure.getMessage()
                    : "lookup/" + failure.getClass()
                        .getSimpleName());
        }
    }

    private static ItemStack total(ItemStack sample, int kits) {
        ItemStack result = sample.copy();
        result.stackSize = Math.multiplyExact(sample.stackSize, kits);
        return result;
    }

    /** Detached samples for this interaction. Never put these into player inventories as a reward. */
    public static final class Kit {

        public final String error;
        public final ItemStack plate, rod, trim;
        /** One GT cycle on each physical machine, independent of the number of kits being delivered. */
        public final int pressPower, pressTicks, turnPower, turnTicks;

        private Kit(String error) {
            this.error = error;
            plate = rod = trim = null;
            pressPower = pressTicks = turnPower = turnTicks = 0;
        }

        private Kit(GTRecipe press, GTRecipe turn, ItemStack plate, ItemStack rod, ItemStack trim) {
            error = null;
            this.plate = plate;
            this.rod = rod;
            this.trim = trim;
            pressPower = press.mEUt;
            pressTicks = press.mDuration;
            turnPower = turn.mEUt;
            turnTicks = turn.mDuration;
        }
    }
}
