package biotech.content.gtnh.ark;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.UUID;
import java.util.function.Function;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import biotech.content.plan.Era;
import biotech.core.genesis.Genesis.Role;
import biotech.core.genesis.Universe;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;

/** BioTech ground prototypes. All components still have to be made in the target pack. */
public final class ArkRecipes {

    public static final String TREE = "biotech:dyson_tree";
    public static final String HISTORY = "biotech:akashic_record", ENGINE = "biotech:genesis_engine";
    public static final String DESTINATION = "biotech:cosmic_dish/first";
    public static final long SECTIONS = 3, TREE_SECTIONS = 1;
    public static final int WIRE = 8;
    public static final long SIGN_TICKS = 1200;
    public static final long WEAVE = Era.UIV.voltage, GROW = Era.UIV.voltage;
    public static final long IGNITION = Era.UXV.voltage, CREATION = Era.MAX.voltage;
    public static final long INSTRUMENTS = Era.UEV.voltage, PUMP = 3 * Era.UEV.voltage;
    public static final Universe.Cost COST = new Universe.Cost(
        Era.UIV.voltage,
        Era.UMV.voltage,
        Era.UXV.voltage,
        Era.MAX.voltage);

    private static final Item FRUIT = new Item().setUnlocalizedName("biotech.stellar_fruit")
        .setTextureName("biotech:stellar_fruit")
        .setMaxStackSize(1);

    private ArkRecipes() {}

    public static void register() {
        GameRegistry.registerItem(FRUIT, "stellar_fruit");
    }

    /** In particular the UXV field generator itself needs MAX circuits at the research assembly line. */
    public static void recipes(Function<String, ItemStack> lookup) {
        assemble(lookup.apply(Era.UIV.machine), 11, TierEU.RECIPE_UIV, ItemList.Electric_Motor_UIV);
        assemble(lookup.apply(TREE), 12, TierEU.RECIPE_UIV, ItemList.Emitter_UIV);
        assemble(lookup.apply(Role.SERPENT.id), 13, TierEU.RECIPE_UIV, ItemList.Electric_Motor_UIV);
        assemble(lookup.apply(Role.VINE.id), 14, TierEU.RECIPE_UIV, ItemList.Robot_Arm_UIV);
        assemble(lookup.apply(Role.RANCH.id), 15, TierEU.RECIPE_UIV, ItemList.Electric_Pump_UIV);
        assemble(lookup.apply(Role.OBSERVER.id), 16, TierEU.RECIPE_UIV, ItemList.Sensor_UIV);
        assemble(lookup.apply(Role.CROWN.id), 17, TierEU.RECIPE_UIV, ItemList.Emitter_UIV);
        assemble(lookup.apply(Role.WOMB.id), 18, TierEU.RECIPE_UIV, ItemList.Field_Generator_UIV);
        assemble(lookup.apply(Era.UMV.machine), 19, TierEU.RECIPE_UMV, ItemList.Sensor_UMV);
        // Selector 20 plus two of these plates also makes Railcraft tank walls in GTNH 2.9.3.
        assemble(lookup.apply(Era.UXV.machine), 22, TierEU.RECIPE_UXV, ItemList.Electric_Motor_UXV);
        assemble(lookup.apply(Era.MAX.machine), 21, TierEU.RECIPE_UXV, ItemList.Field_Generator_UXV);
        instrument(lookup.apply(HISTORY), lookup.apply("biotech:museum"), 23, TierEU.RECIPE_UMV, ItemList.Sensor_UMV);
        instrument(
            lookup.apply(ENGINE),
            lookup.apply(Era.UMV.machine),
            24,
            TierEU.RECIPE_UXV,
            ItemList.Electric_Motor_UXV);
    }

    /**
     * Optional readers consume an extra plain console. Do not accept a player's named exhibit or other tagged input.
     */
    private static void instrument(ItemStack machine, ItemStack console, int selector, long power, ItemList part) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                console,
                part.get(1),
                GTOreDictUnificator.get(OrePrefixes.plate, Materials.Neutronium, 4))
            .nbtSensitive()
            .circuit(selector)
            .fluidInputs(Materials.SolderingAlloy.getMolten(4 * INGOTS))
            .itemOutputs(machine)
            .duration(10 * SECONDS)
            .eut(power)
            .addTo(assemblerRecipes);
    }

    private static void assemble(ItemStack machine, int selector, long power, ItemList part) {
        GTValues.RA.stdBuilder()
            .itemInputs(part.get(1), GTOreDictUnificator.get(OrePrefixes.plate, Materials.Neutronium, 4))
            .circuit(selector)
            .fluidInputs(Materials.SolderingAlloy.getMolten(4 * INGOTS))
            .itemOutputs(machine)
            .duration(10 * SECONDS)
            .eut(power)
            .addTo(assemblerRecipes);
    }

    public static ItemStack wire() {
        return GTOreDictUnificator.get(OrePrefixes.wireGt01, Materials.Gold, 1);
    }

    public static ItemStack fruit(UUID team, UUID firstSail) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", 1);
        tag.setString("team", team.toString());
        tag.setString("firstSail", firstSail.toString());
        ItemStack result = new ItemStack(FRUIT);
        result.setTagCompound(tag);
        return result;
    }

    public static boolean matches(ItemStack stack, UUID team, UUID firstSail) {
        return stack != null && stack.getItem() == FRUIT && ItemStack.areItemStacksEqual(stack, fruit(team, firstSail));
    }
}
