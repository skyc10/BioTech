package biotech.content.gtnh.fabrication;

import static biotech.content.gtnh.fabrication.FabricationRecipes.Cell.ASSEMBLER;
import static biotech.content.gtnh.fabrication.FabricationRecipes.Cell.ETCHER;
import static biotech.content.gtnh.fabrication.FabricationRecipes.Cell.MATRIX;
import static biotech.content.gtnh.fabrication.FabricationRecipes.Cell.PARTS;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;
import static gregtech.api.util.GTRecipeConstants.CLEANROOM;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import biotech.content.gtnh.fabrication.FabricationRecipes.Cell;
import biotech.content.gtnh.platinum.RecipeContract;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.common.items.ItemIntegratedCircuit;

/** A detached one-run packing list. Only positive, ordinary inputs can be taken from a stock bus. */
public final class FabricationKit {

    public enum Pattern {

        LUV("luv", ASSEMBLER, ItemList.Hull_LuV),
        CASING("casing", PARTS, ItemList.Casing_ZPM),
        HULL("hull", PARTS, ItemList.Hull_ZPM),
        CPU("cpu", ItemList.Circuit_Chip_CrystalCPU, ItemList.Circuit_Parts_Crystal_Chip_Elite, "Green", 10000, 30),
        SOC("soc", ItemList.Circuit_Chip_CrystalSoC, ItemList.Circuit_Chip_CrystalCPU, "Blue", 40000, 30),
        ADVANCED("advanced", ItemList.Circuit_Chip_CrystalSoC2, ItemList.Circuit_Chip_CrystalSoC, "Green", 80000, 60),
        CRYSTAL("crystal", MATRIX, ItemList.Circuit_Crystalprocessor),
        ASSEMBLY("assembly", MATRIX, ItemList.Circuit_Crystalcomputer),
        COMPUTER("computer", MATRIX, ItemList.Circuit_Ultimatecrystalcomputer),
        NEURO("neuro", MATRIX, ItemList.Circuit_Neuroprocessor),
        WETWARE("wetware", MATRIX, ItemList.Circuit_Wetwarecomputer);

        public final String key;
        public final Cell cell;
        private final ItemList product, blank;
        private final String colour;
        private final int power, ticks;

        Pattern(String key, Cell cell, ItemList product) {
            this(key, cell, product, null, null, 0, 0);
        }

        Pattern(String key, ItemList product, ItemList blank, String colour, int power, int seconds) {
            this(key, ETCHER, product, blank, colour, power, seconds * SECONDS);
        }

        Pattern(String key, Cell cell, ItemList product, ItemList blank, String colour, int power, int ticks) {
            this.key = key;
            this.cell = cell;
            this.product = product;
            this.blank = blank;
            this.colour = colour;
            this.power = power;
            this.ticks = ticks;
        }

        public ItemStack sample() {
            return product.hasBeenSet() ? product.get(1) : null;
        }

        public static Pattern select(Cell cell, ItemStack held) {
            if (cell == ASSEMBLER) return held == null ? LUV : null;
            if (!plain(held)) return null;
            for (Pattern pattern : values()) {
                if (cell == pattern.cell && held.isItemEqual(pattern.sample())) return pattern;
            }
            return null;
        }
    }

    public final Pattern pattern;
    public final ItemStack[] parts;
    public final ItemStack lens;
    public final FluidStack fluid;
    public final int dial, power, ticks;
    public final boolean clean;
    private final GTRecipe recipe;
    private final ItemStack result;

    private FabricationKit(Pattern pattern, GTRecipe recipe, ItemStack[] parts, int dial, ItemStack lens) {
        this.pattern = pattern;
        this.recipe = recipe;
        result = recipe.getOutput(0);
        this.parts = parts;
        this.dial = dial;
        this.lens = ItemStack.copyItemStack(lens);
        fluid = recipe.getRepresentativeFluidInput(0);
        clean = recipe.mSpecialValue == -200;
        power = recipe.mEUt;
        ticks = recipe.mDuration;
    }

    public static boolean plain(ItemStack item) {
        return item != null && item.getItem() != null
            && !item.hasTagCompound()
            && item.getItemDamage() != OreDictionary.WILDCARD_VALUE
            && item.stackSize > 0
            && item.stackSize <= Math.min(64, item.getMaxStackSize());
    }

    /** One click only queries the supplied GT inputs. The server never scans the recipe tables. */
    public static FabricationKit resolve(Pattern pattern, ItemStack[] stock, FluidStack tank, ItemStack dial,
        ItemStack lens) {
        if (pattern.cell == MATRIX) return matrix(pattern, unique(MATRIX, stock, tank, dial));
        if (pattern.cell == ETCHER) return etching(pattern, lens);
        return assembly(pattern);
    }

    private static FabricationKit assembly(Pattern pattern) {
        boolean casing = pattern == Pattern.CASING;
        RecipeContract contract = new RecipeContract(
            "fabrication/" + pattern.key,
            pattern.cell.map(),
            pattern.cell.voltage(),
            TierEU.RECIPE_LV / 2,
            50,
            casing ? 8 : -1,
            0);
        if (casing) {
            contract.in("plate", GTOreDictUnificator.get(OrePrefixes.plate, Materials.Iridium, 8));
        } else {
            boolean luv = pattern == Pattern.LUV;
            Materials cable = luv ? Materials.VanadiumGallium : Materials.Naquadah;
            Materials plastic = luv ? Materials.Polytetrafluoroethylene : Materials.Polybenzimidazole;
            contract.in("cable", GTOreDictUnificator.get(OrePrefixes.cableGt01, cable, 2))
                .in("body", (luv ? ItemList.Casing_LuV : ItemList.Casing_ZPM).get(1))
                .in("plastic", plastic.getMolten(2 * INGOTS));
        }
        try {
            GTRecipe recipe = contract.out("product", pattern.sample())
                .match();
            if (recipe.mHidden) return null;
            ItemStack[] parts = new ItemStack[casing ? 1 : 2];
            for (int i = 0; i < parts.length; i++) parts[i] = recipe.mInputs[i].copy();
            return new FabricationKit(pattern, recipe, parts, casing ? 8 : 0, null);
        } catch (IllegalArgumentException unavailable) {
            return null;
        }
    }

    private static boolean standard(Pattern pattern, GTRecipe recipe) {
        if (recipe == null || !recipe.mEnabled
            || recipe.mHidden
            || recipe.mFakeRecipe
            || recipe.mSpecialItems != null
            || recipe.mNeedsEmptyOutput
            || recipe.mDuration <= 0
            || recipe.mEUt <= 0
            || recipe.mEUt > pattern.cell.voltage()
            || recipe.mFluidOutputs.length != 0
            || recipe.mOutputs.length != 1
            || !plain(recipe.mOutputs[0])
            || !recipe.mOutputs[0].isItemEqual(pattern.sample())
            || recipe.getOutputChance(0) != 10000) return false;
        if (recipe.mSpecialValue != 0 && recipe.mSpecialValue != -200) return false;
        boolean clean = recipe.getMetadataOrDefault(CLEANROOM, false);
        return (!clean || recipe.mSpecialValue == -200) && recipe.getMetadataStorage()
            .getEntries()
            .size() == (clean ? 1 : 0);
    }

    private static FabricationKit etching(Pattern pattern, ItemStack lens) {
        if (!plain(lens) || lens.stackSize != 1 || !pattern.blank.hasBeenSet()) return null;
        String ore = "craftingLens" + pattern.colour;
        if (!OreDictionary.getOres(ore, false)
            .stream()
            .anyMatch(lens::isItemEqual)) return null;
        ItemStack blank = pattern.blank.get(1);
        GTRecipe recipe = unique(ETCHER, new ItemStack[] { lens, blank }, null, null);
        if (!standard(pattern, recipe) || recipe.mSpecialValue != -200
            || recipe.mDuration != pattern.ticks
            || recipe.mEUt != pattern.power
            || recipe.mOutputs[0].stackSize != 1
            || recipe.mFluidInputs.length != 0
            || recipe.mInputs.length != 2
            || !ItemStack.areItemStacksEqual(blank, recipe.mInputs[0])
            || recipe.getInputChance(0) != 10000
            || recipe.mInputs[1] == null
            || recipe.mInputs[1].stackSize != 0) return null;
        return new FabricationKit(pattern, recipe, new ItemStack[] { blank }, 0, lens);
    }

    /** Do not copy assembly-line research, imprints, tools, alternative solders or other special inputs. */
    private static FabricationKit matrix(Pattern pattern, GTRecipe recipe) {
        if (!standard(pattern, recipe) || recipe.mFluidInputs.length != 1 || recipe.getFluidInputChance(0) != 10000)
            return null;
        FluidStack fluid = recipe.mFluidInputs[0];
        if (fluid == null || fluid.amount <= 0
            || fluid.tag != null
            || !fluid.isFluidEqual(Materials.SolderingAlloy.getMolten(1))) return null;
        List<ItemStack> parts = new ArrayList<>();
        int dial = 0;
        for (int i = 0; i < recipe.mInputs.length; i++) {
            ItemStack input = recipe.mInputs[i];
            if (input == null || input.hasTagCompound() || recipe.getInputChance(i) != 10000) return null;
            if (input.stackSize == 0) {
                int n = input.getItemDamage();
                if (dial != 0 || n < 1
                    || n > ItemIntegratedCircuit.MAX_CIRCUIT_NUMBER
                    || !ItemStack.areItemStacksEqual(input, GTUtility.getIntegratedCircuit(n))) return null;
                dial = n;
            } else {
                if (!plain(input) || input.isItemEqual(recipe.mOutputs[0])
                    || parts.stream()
                        .anyMatch(input::isItemEqual))
                    return null;
                parts.add(input.copy());
            }
        }
        if (parts.isEmpty() || parts.size() > MATRIX.slots) return null;
        return new FabricationKit(pattern, recipe, parts.toArray(new ItemStack[0]), dial, null);
    }

    public ItemStack selector() {
        return dial == 0 ? null : GTUtility.getIntegratedCircuit(dial);
    }

    /** A shift keeps exactly the approved recipe, including a particular assembly variant and its yield. */
    public boolean current() {
        FabricationKit now = resolve(pattern, parts, fluid, selector(), lens);
        if (now == null || now.recipe != recipe
            || now.power != power
            || now.ticks != ticks
            || now.dial != dial
            || now.clean != clean
            || !ItemStack.areItemStacksEqual(result, now.result)
            || !ItemStack.areItemStacksEqual(lens, now.lens)
            || (fluid == null ? now.fluid != null : !fluid.isFluidStackIdentical(now.fluid))
            || now.parts.length != parts.length) return false;
        for (int i = 0; i < parts.length; i++) if (!ItemStack.areItemStacksEqual(parts[i], now.parts[i])) return false;
        return true;
    }

    /** Match a full stock bus against the approved circuit even when more than one kit is available. */
    public boolean accepts(ItemStack[] stock, FluidStack tank) {
        return pattern.cell != MATRIX || unique(MATRIX, stock, tank, selector()) == recipe;
    }

    private static GTRecipe unique(Cell cell, ItemStack[] items, FluidStack fluid, ItemStack selector) {
        ItemStack[] test = new ItemStack[items.length + (selector == null ? 0 : 1)];
        for (int i = 0; i < items.length; i++) test[i] = items[i].copy();
        if (selector != null) test[items.length] = selector.copy();
        GTRecipe[] found = cell.map()
            .findRecipeQuery()
            .items(test)
            .fluids(fluid == null ? new FluidStack[0] : new FluidStack[] { fluid.copy() })
            .voltage(cell.voltage())
            .findAll()
            .limit(2)
            .toArray(GTRecipe[]::new);
        return found.length == 1 ? found[0] : null;
    }

    /** GT will see each shrinking stack and its remaining tank, not just the first batch. */
    public boolean unique(int batches, FluidStack tank) {
        if (batches < 1 || batches > pattern.cell.limit || (fluid == null) != (tank == null)) return false;
        if (fluid != null && (!fluid.isFluidEqual(tank) || tank.amount < (long) fluid.amount * batches)) return false;
        FluidStack remaining = tank == null ? null : tank.copy();
        int start = lens == null ? 0 : 1;
        ItemStack[] inputs = new ItemStack[parts.length + start];
        if (lens != null) inputs[0] = lens;
        for (int n = batches; n > 0; n--) {
            for (int i = 0; i < parts.length; i++) {
                inputs[start + i] = parts[i].copy();
                inputs[start + i].stackSize *= n;
            }
            if (unique(pattern.cell, inputs, remaining, selector()) != recipe) return false;
            if (remaining != null) remaining.amount -= fluid.amount;
        }
        return true;
    }

    /** The guide shows one installed example per pattern. Live input still selects the actual circuit variant. */
    public static Map<Pattern, FabricationKit> examples() {
        Map<Pattern, FabricationKit> found = new EnumMap<>(Pattern.class);
        for (Pattern pattern : Pattern.values()) {
            if (pattern.cell == MATRIX) continue;
            if (pattern.cell == ETCHER) {
                for (ItemStack entry : OreDictionary.getOres("craftingLens" + pattern.colour, false)) {
                    ItemStack lens = entry.copy();
                    lens.stackSize = 1;
                    FabricationKit kit = etching(pattern, lens);
                    if (kit != null) {
                        found.put(pattern, kit);
                        break;
                    }
                }
            } else {
                FabricationKit kit = assembly(pattern);
                if (kit != null) found.put(pattern, kit);
            }
        }
        for (GTRecipe recipe : MATRIX.map()
            .getAllRecipes()) {
            if (recipe.mOutputs.length != 1) continue;
            Pattern pattern = Pattern.select(MATRIX, recipe.mOutputs[0]);
            if (pattern == null || found.containsKey(pattern)) continue;
            FabricationKit kit = matrix(pattern, recipe);
            if (kit != null && kit.unique(1, kit.fluid)) found.put(pattern, kit);
        }
        return found;
    }
}
