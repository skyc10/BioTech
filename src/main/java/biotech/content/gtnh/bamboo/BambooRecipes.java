package biotech.content.gtnh.bamboo;

import static biotech.core.industry.ProcessRoute.fluid;
import static biotech.core.industry.ProcessRoute.item;
import static gregtech.api.util.GTRecipeConstants.ADDITIVE_AMOUNT;
import static gregtech.api.util.GTRecipeConstants.COIL_HEAT;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import bartworks.system.material.WerkstoffLoader;
import biotech.core.industry.IndustryLedger.Node;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.industry.ProcessRoute.Step;
import biotech.core.industry.bamboo.BambooHarvest;
import biotech.core.industry.bamboo.BambooHarvest.Timing;
import biotech.core.industry.bamboo.BambooWorkshop;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

/** GTNH 2.9.3 process contract. Each selected pair must match two live recipes before it can enter a workshop. */
public final class BambooRecipes {

    /** GT5U 5.09.54.279 BlastFurnaceGasStat applied to 8000 mB and 15 minutes. No gas-free recipe. */
    public enum Gas {

        NITROGEN("nitrogen", 8000, 18000),
        HELIUM("helium", 8000, 16200),
        ARGON("argon", 6800, 14400),
        RADON("radon", 5600, 12600),
        NEON("neon", 4400, 10800),
        KRYPTON("krypton", 3200, 9000),
        XENON("xenon", 2000, 7200),
        OGANESSON("oganesson", 800, 5400);

        final String key, recipe;
        final Resource resource;
        public final int amount, ticks;

        Gas(String key, int amount, int ticks) {
            this.key = key;
            recipe = "biotech:blast_furnace/europium_silicon/" + key;
            resource = fluid("biotech:" + key);
            this.amount = amount;
            this.ticks = ticks;
        }

        public static Gas supplied(FluidStack fluid) {
            Gas gas = present(fluid);
            return gas != null && fluid.amount >= gas.amount ? gas : null;
        }

        /** A partial tank identifies the intended route but does not permit loading a batch. */
        public static Gas present(FluidStack fluid) {
            if (fluid != null && fluid.tag == null && fluid.amount > 0) {
                for (Gas gas : values()) if (fluid.isFluidEqual(gas.stack())) return gas;
            }
            return null;
        }

        // Resolve registered fluids only after loadComplete. Never mutate the shared gas stat stacks.
        public FluidStack stack() {
            switch (this) {
                case NITROGEN:
                    return Materials.Nitrogen.getGas(amount);
                case HELIUM:
                    return Materials.Helium.getGas(amount);
                case ARGON:
                    return Materials.Argon.getGas(amount);
                case RADON:
                    return Materials.Radon.getGas(amount);
                case NEON:
                    return WerkstoffLoader.Neon.getFluidOrGas(amount);
                case KRYPTON:
                    return WerkstoffLoader.Krypton.getFluidOrGas(amount);
                case XENON:
                    return WerkstoffLoader.Xenon.getFluidOrGas(amount);
                case OGANESSON:
                    return WerkstoffLoader.Oganesson.getFluidOrGas(amount);
                default:
                    throw new IllegalArgumentException("europium/gas");
            }
        }
    }

    public enum Water {

        THREE(3, 2400),
        FOUR(4, 1200);

        final String recipe;
        final Resource resource;
        public final int grade, ticks;

        Water(int grade, int ticks) {
            this.grade = grade;
            recipe = "biotech:cutter/europium_silicon/water_" + grade;
            resource = fluid("biotech:purified_water/" + grade);
            this.ticks = ticks;
        }

        public static Water supplied(FluidStack fluid) {
            return fluid != null && fluid.amount >= WATER_MB ? present(fluid) : null;
        }

        public static Water present(FluidStack fluid) {
            if (fluid != null && fluid.tag == null && fluid.amount > 0) {
                for (Water water : values()) if (fluid.isFluidEqual(water.stack())) return water;
            }
            return null;
        }

        public FluidStack stack() {
            return (this == THREE ? Materials.Grade3PurifiedWater : Materials.Grade4PurifiedWater).getFluid(WATER_MB);
        }
    }

    public static final Resource SILICON = item("biotech:silicon/sg_block");
    public static final Resource CRYSTAL = item("biotech:gallium_arsenide_crystal");
    public static final Resource EUROPIUM = item("biotech:europium_ingot");
    public static final Resource NITROGEN = Gas.NITROGEN.resource;
    public static final Resource WATER = Water.THREE.resource;
    public static final Resource ROD = item("biotech:silicon/europium_rod");
    public static final Resource WAFER = item("biotech:silicon/europium_wafer");
    public static final Resource DUST = item("biotech:silicon/sg_dust");

    private static final String CIRCUIT = "biotech:circuit_3", NONE = "biotech:no_circuit";
    public static final int HEAT = 6484, WATER_MB = 100;
    private static final int FIRST_STACK = 64, SECOND_STACK = 32;
    public static final int WAFERS = FIRST_STACK + SECOND_STACK, DUST_COUNT = 32;
    private static final String COIL = "biotech:coil_heat/" + HEAT;

    public final String error;
    public final BambooHarvest harvest;
    private final ItemStack selector, rod, wafer, dust;
    private final ItemStack[] feed;

    /** Return copies only. Never hand a shared GT recipe stack to a live inventory. */
    public ItemStack input(int index) {
        return feed[index].copy();
    }

    public ItemStack rod() {
        return rod.copy();
    }

    public ItemStack wafer() {
        return wafer.copy();
    }

    public ItemStack dust() {
        return dust.copy();
    }

    private BambooRecipes(String error) {
        this.error = error;
        harvest = null;
        selector = rod = wafer = dust = null;
        feed = null;
    }

    private BambooRecipes(Gas gas, GTRecipe growth, Water water, GTRecipe cutting) {
        if (!ItemStack.areItemStacksEqual(growth.mOutputs[0], cutting.mInputs[0])
            || growth.mFluidInputs[0].isFluidEqual(cutting.mFluidInputs[0]))
            throw new IllegalArgumentException("europium/chain");
        ItemStack[] parts = { growth.mInputs[0], growth.mInputs[1], growth.mInputs[2], growth.mInputs[3],
            growth.mOutputs[0], cutting.mOutputs[0], cutting.mOutputs[2] };
        for (int i = 0; i < parts.length; ++i) {
            for (int j = 0; j < i; ++j) {
                if (parts[i].isItemEqual(parts[j])) throw new IllegalArgumentException("europium/material_alias");
            }
        }
        // The size-zero programmed circuit is a live selector. The cutter needs water and no tool loan.
        selector = growth.mInputs[3].copy();
        rod = growth.mOutputs[0].copy();
        wafer = cutting.mOutputs[0].copy();
        dust = cutting.mOutputs[2].copy();
        feed = new ItemStack[] { growth.mInputs[0].copy(), growth.mInputs[1].copy(), growth.mInputs[2].copy() };
        Step grow = new Step(gas.recipe, CIRCUIT, TierEU.IV, growth.mEUt, growth.mDuration).research(COIL)
            .itemIn(SILICON.id, growth.mInputs[0].stackSize)
            .itemIn(CRYSTAL.id, growth.mInputs[1].stackSize)
            .itemIn(EUROPIUM.id, growth.mInputs[2].stackSize)
            .fluidIn(gas.resource.id, growth.mFluidInputs[0].amount)
            .itemOut(ROD.id, growth.mOutputs[0].stackSize);
        Step cut = new Step(water.recipe, NONE, TierEU.EV, cutting.mEUt, cutting.mDuration)
            .itemIn(ROD.id, cutting.mInputs[0].stackSize)
            .fluidIn(water.resource.id, cutting.mFluidInputs[0].amount)
            .itemOut(WAFER.id, cutting.mOutputs[0].stackSize)
            .itemOut(WAFER.id, cutting.mOutputs[1].stackSize)
            .itemOut(DUST.id, cutting.mOutputs[2].stackSize);
        harvest = new BambooHarvest(
            "biotech:crystal_bamboo/europium/" + gas.key + "_water_" + water.grade,
            Timing.MATURE,
            grow,
            cut,
            WAFER);
        error = null;
    }

    /** Preserve the original single-program catalog and archive keys. Other combinations are opt-in. */
    public static BambooRecipes discover() {
        return discover(Gas.NITROGEN, Water.THREE);
    }

    /** Query after loadComplete. GT5U 5.09.54.279 BlastFurnaceRecipes 431-441 and CuttingRecipes 98-107. */
    public static BambooRecipes discover(Gas gas, Water water) {
        if (gas == null || water == null) return new BambooRecipes("europium/selection");
        try {
            if (!ItemList.GalliumArsenideCrystal.hasBeenSet() || !ItemList.Circuit_Integrated.hasBeenSet()
                || !ItemList.Circuit_Silicon_Ingot4.hasBeenSet()
                || !ItemList.Circuit_Silicon_Wafer4.hasBeenSet()) return new BambooRecipes("europium/items");
            ItemStack selector = GTUtility.getIntegratedCircuit(3);
            if (selector == null || selector.stackSize != 0) return new BambooRecipes(gas.recipe + "/circuit");
            GTRecipe growth = match(
                gas.recipe,
                RecipeMaps.blastFurnaceRecipes,
                TierEU.IV,
                TierEU.RECIPE_IV,
                gas.ticks,
                HEAT,
                new ItemStack[] { GTOreDictUnificator.get(OrePrefixes.block, Materials.SiliconSG, 32),
                    ItemList.GalliumArsenideCrystal.get(2),
                    GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Europium, 2), selector },
                gas.stack(),
                gas.amount,
                ItemList.Circuit_Silicon_Ingot4.get(1));
            GTRecipe cutting = match(
                water.recipe,
                RecipeMaps.cutterRecipes,
                TierEU.EV,
                TierEU.RECIPE_EV,
                water.ticks,
                0,
                new ItemStack[] { ItemList.Circuit_Silicon_Ingot4.get(1) },
                water.stack(),
                WATER_MB,
                ItemList.Circuit_Silicon_Wafer4.get(FIRST_STACK),
                ItemList.Circuit_Silicon_Wafer4.get(SECOND_STACK),
                GTOreDictUnificator.get(OrePrefixes.dust, Materials.SiliconSG, DUST_COUNT));
            return new BambooRecipes(gas, growth, water, cutting);
        } catch (RuntimeException | LinkageError failure) {
            return new BambooRecipes("europium/lookup " + failure);
        }
    }

    /** Fresh server observations only. The coil qualification expires with this node and is never a team unlock. */
    public Node node(int bay, long furnaceVoltage, int effectiveHeat, ItemStack circuit, long cutterVoltage,
        boolean authorized, boolean online) {
        return checkedNode(
            bay,
            furnaceVoltage,
            effectiveHeat,
            circuit != null && circuit.stackSize > 0
                && !circuit.hasTagCompound()
                && selector != null
                && selector.isItemEqual(circuit),
            cutterVoltage,
            authorized,
            online);
    }

    /** A GT input bus has a separate zero-count selector slot. It must not be interpreted as physical stock. */
    public Node connected(long voltage, int heat, ItemStack ghost, long cutterVoltage, boolean authorized,
        boolean online) {
        return checkedNode(0, voltage, heat, exact(selector, ghost), cutterVoltage, authorized, online);
    }

    private Node checkedNode(int bay, long furnaceVoltage, int effectiveHeat, boolean selected, long cutterVoltage,
        boolean authorized, boolean online) {
        if (harvest == null) throw new IllegalStateException(error);
        String grow = harvest.whole.operations.get(0).recipe;
        String[] allowed = cutterVoltage >= TierEU.EV
            ? new String[] { grow, harvest.sliced.operations.get(1).recipe, harvest.sliced.id }
            : new String[] { grow };
        Node node = new Node(BambooWorkshop.bay(bay), furnaceVoltage, false, authorized, online, allowed).circuit(NONE);
        if (effectiveHeat >= HEAT) node.research(COIL);
        if (selected) node.circuit(CIRCUIT);
        return node;
    }

    private static GTRecipe match(String name, RecipeMap<?> machine, long voltage, long power, int duration, int heat,
        ItemStack[] items, FluidStack fluid, int amount, ItemStack... outputs) {
        if (amount <= 0 || fluid == null || fluid.getFluid() == null || fluid.tag != null || fluid.amount != amount)
            throw new IllegalArgumentException(name + "/fluid");
        GTRecipe[] found = machine.findRecipeQuery()
            .items(items)
            .fluids(fluid)
            .voltage(voltage)
            .findAll()
            .limit(2)
            .toArray(GTRecipe[]::new);
        if (found.length != 1)
            throw new IllegalArgumentException(name + (found.length == 0 ? "/missing" : "/ambiguous"));
        GTRecipe recipe = found[0];
        requireDirect(name, recipe.getClass(), recipe.mAltFluidInputs);
        if (!recipe.mEnabled || recipe.mFakeRecipe
            || recipe.mHidden
            || recipe.mSpecialItems != null
            || recipe.mNeedsEmptyOutput
            || recipe.isNBTSensitive) throw new IllegalArgumentException(name + "/conditions");
        requireMetadata(
            name,
            heat,
            recipe.mSpecialValue,
            recipe.getMetadataStorage()
                .getEntries()
                .size(),
            recipe.getMetadataOrDefault(COIL_HEAT, 0),
            recipe.getMetadataOrDefault(ADDITIVE_AMOUNT, 0));
        if (recipe.mEUt != power || recipe.mDuration != duration) throw new IllegalArgumentException(name + "/cost");
        if (recipe.mInputs.length != items.length || recipe.mOutputs.length != outputs.length
            || recipe.mFluidInputs.length != 1
            || recipe.mFluidOutputs.length != 0
            || !fluid.isFluidStackIdentical(recipe.mFluidInputs[0])
            || recipe.getFluidInputChance(0) != 10000) throw new IllegalArgumentException(name + "/ports");
        for (int i = 0; i < items.length; ++i) {
            if (!exact(items[i], recipe.mInputs[i]) || recipe.getInputChance(i) != 10000)
                throw new IllegalArgumentException(name + "/input/" + i);
        }
        for (int i = 0; i < outputs.length; ++i) {
            if (!exact(outputs[i], recipe.mOutputs[i]) || recipe.getOutputChance(i) != 10000)
                throw new IllegalArgumentException(name + "/output/" + i);
        }
        return recipe;
    }

    static void requireDirect(String name, Class<? extends GTRecipe> implementation, FluidStack[][] alternatives) {
        if (implementation != GTRecipe.class || alternatives != null)
            throw new IllegalArgumentException(name + "/variants");
    }

    // BlastFurnaceWithGas scales the physical input and duration but leaves the base amount in metadata.
    static void requireMetadata(String name, int heat, int special, int entries, int coil, int additive) {
        if (special != heat || coil != heat || entries != (heat == 0 ? 0 : 2) || additive != (heat == 0 ? 0 : 8000))
            throw new IllegalArgumentException(name + "/conditions");
    }

    private static boolean exact(ItemStack expected, ItemStack actual) {
        return expected != null && expected.getItem() != null
            && !expected.hasTagCompound()
            && expected.getItemDamage() != OreDictionary.WILDCARD_VALUE
            && ItemStack.areItemStacksEqual(expected, actual);
    }
}
