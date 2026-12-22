package biotech.content.gtnh;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import biotech.content.plan.FlytrapDrawing;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;

/** Survival recipes for the four BioTech blocks in the 5 x 5 x 5 prototype. */
public final class FlytrapRecipes {

    private FlytrapRecipes() {}

    /** The construction stock check and the original HV assembler consume the same bill of materials. */
    public enum Component {

        FRAME(FlytrapDrawing.FRAME, 21, 2, 2 * INGOTS, 5 * SECONDS),
        GLASS(FlytrapDrawing.GLASS, 22, 3, INGOTS, 5 * SECONDS),
        STEM(FlytrapDrawing.STEM, 23, 4, 4 * INGOTS, 10 * SECONDS);

        public final String id;
        public final int selector, amount, ticks;
        private final int binder;

        Component(String id, int selector, int amount, int binder, int ticks) {
            this.id = id;
            this.selector = selector;
            this.amount = amount;
            this.binder = binder;
            this.ticks = ticks;
        }

        public ItemStack[] inputs() {
            switch (this) {
                case FRAME:
                    return new ItemStack[] { ItemList.Casing_CleanStainlessSteel.get(2),
                        GTOreDictUnificator.get(OrePrefixes.foil, Materials.Copper, 4) };
                case GLASS:
                    return new ItemStack[] { new ItemStack(Blocks.glass, 3),
                        GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.StainlessSteel, 1) };
                case STEM:
                    return new ItemStack[] {
                        GTOreDictUnificator.get(OrePrefixes.pipeLarge, Materials.StainlessSteel, 4),
                        GTOreDictUnificator.get(OrePrefixes.cableGt01, Materials.Aluminium, 4),
                        ItemList.Electric_Pump_HV.get(1) };
                default:
                    throw new AssertionError(this);
            }
        }

        public FluidStack binder() {
            return Materials.Polyethylene.getMolten(binder);
        }

        private void register(Block block) {
            GTValues.RA.stdBuilder()
                .itemInputs(inputs())
                .circuit(selector)
                .fluidInputs(binder())
                .itemOutputs(new ItemStack(block, amount))
                .duration(ticks)
                .eut(TierEU.RECIPE_HV)
                .addTo(assemblerRecipes);
        }
    }

    /** Register once in postInit on both sides, after GregTech has populated its materials and components. */
    public static void register(Block frame, Block glass, Block stem, Block controller) {
        Component.FRAME.register(frame);
        Component.GLASS.register(glass);
        Component.STEM.register(stem);

        // The two EV circuits are consumed. The programmed circuit only selects the recipe.
        GTValues.RA.stdBuilder()
            .itemInputs(
                ItemList.Hull_EV.get(1),
                ItemList.Electric_Motor_EV.get(2),
                ItemList.Electric_Piston_EV.get(2),
                new Object[] { OrePrefixes.circuit.get(Materials.EV), 2 })
            .circuit(24)
            .fluidInputs(Materials.SolderingAlloy.getMolten(2 * INGOTS))
            .itemOutputs(new ItemStack(controller, 1))
            .duration(20 * SECONDS)
            .eut(TierEU.RECIPE_EV)
            .addTo(assemblerRecipes);
    }
}
