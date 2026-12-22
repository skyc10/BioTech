package biotech.content.gtnh.foundry;

import static biotech.content.gtnh.foundry.FoundryRecipes.AMBER;
import static biotech.content.gtnh.foundry.FoundryRecipes.SPINE;
import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import biotech.content.gtnh.FlytrapRecipes.Component;
import biotech.content.gtnh.ProjectRecipes;
import biotech.content.gtnh.platinum.RecipeContract;
import biotech.content.plan.ProjectCatalog;
import biotech.content.plan.ProjectCatalog.Part;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

/** Only listed construction parts can travel on this line. Never derive a recipe from an arbitrary held item. */
public final class FoundryMaterial {

    private static final ProjectCatalog CATALOG = ProjectCatalog.load();
    private static final ItemList[] MACHINES = { ItemList.Machine_LV_Assembler, ItemList.Machine_MV_Assembler,
        ItemList.Machine_HV_Assembler, ItemList.Machine_EV_Assembler, ItemList.Machine_IV_Assembler };

    public final String station, id;
    public final ItemStack product;
    public final ItemStack[] parts;
    public final FluidStack binder;
    public final int selector, ticks;

    private FoundryMaterial(String station, String id, ItemStack product, ItemStack[] parts, FluidStack binder,
        int selector, int ticks) {
        this.station = station;
        this.id = id;
        this.product = product;
        this.parts = parts;
        this.binder = binder;
        this.selector = selector;
        this.ticks = ticks;
    }

    private static String station(Part part) {
        switch (part.bank) {
            case "bio_glass":
                return AMBER;
            case "bio_frame":
            case "bio_rib":
                return SPINE;
            default:
                return "";
        }
    }

    /** The same facade set is available for hand selection and NEI reverse lookups. */
    public static List<Part> facades(String station) {
        List<Part> all = new ArrayList<>();
        for (Part part : CATALOG.parts()) if (station.equals(station(part))) all.add(part);
        return Collections.unmodifiableList(all);
    }

    public static ItemStack[] assemblers() {
        ItemStack[] stacks = new ItemStack[MACHINES.length];
        for (int i = 0; i < stacks.length; i++) if (MACHINES[i].hasBeenSet()) stacks[i] = MACHINES[i].get(1);
        return stacks;
    }

    public static boolean supported(int meta, int tier, long voltage) {
        if (tier < 1 || tier > MACHINES.length || voltage != GTValues.V[tier]) return false;
        ItemList entry = MACHINES[tier - 1];
        return entry.hasBeenSet() && entry.get(1)
            .getItemDamage() == meta;
    }

    public static FoundryMaterial select(int circuit, ItemStack held) {
        if (held == null) {
            for (Component component : Component.values()) {
                if (component.selector != circuit) continue;
                String name = component.id.substring("biotech:".length());
                return new FoundryMaterial(
                    component == Component.GLASS ? AMBER : SPINE,
                    component.id,
                    GameRegistry.findItemStack("biotech", name, component.amount),
                    GTOreDictUnificator.setStackArray(true, false, component.inputs()),
                    component.binder(),
                    component.selector,
                    component.ticks);
            }
        } else if (circuit == ProjectRecipes.FACADE_CIRCUIT && !held.hasTagCompound()
            && held.stackSize > 0
            && held.stackSize <= 64 / ProjectRecipes.FACADE_BATCH) {
                for (Part part : CATALOG.parts()) {
                    String station = station(part);
                    if (station.isEmpty() || held.getItemDamage() != part.meta
                        || held.getItem() != GameRegistry.findItem("biotech", part.bank)) continue;
                    ItemStack output = held.copy();
                    output.stackSize = ProjectRecipes.FACADE_BATCH;
                    return new FoundryMaterial(
                        station,
                        part.id,
                        output,
                        ProjectRecipes.facadeInputs(part),
                        null,
                        circuit,
                        ProjectRecipes.FACADE_TICKS);
                }
            }
        return null;
    }

    /** Check the one-run bill first. Extra stock can enable an unrelated larger recipe on the same dial. */
    public boolean matches(long voltage, int runs, FluidStack tank) {
        if (binder != null && voltage < TierEU.HV || product == null) return false;
        try {
            RecipeContract contract = new RecipeContract(
                "foundry_supply",
                assemblerRecipes,
                voltage,
                binder == null ? TierEU.RECIPE_LV : TierEU.RECIPE_HV,
                ticks,
                selector,
                0);
            for (int i = 0; i < parts.length; i++) contract.in("raw_" + i, parts[i]);
            if (binder != null) contract.in("binder", binder);
            GTRecipe recipe = contract.out("product", product)
                .match();
            if (binder == null && !recipe.isNBTSensitive) return false;
            if (runs == 0) return true;
            ItemStack[] items = new ItemStack[parts.length + 1];
            for (int i = 0; i < parts.length; i++) {
                items[i] = parts[i].copy();
                items[i].stackSize *= runs;
            }
            items[parts.length] = GTUtility.getIntegratedCircuit(selector);
            GTRecipe[] found = assemblerRecipes.findRecipeQuery()
                .items(items)
                .fluids(tank == null ? new FluidStack[0] : new FluidStack[] { tank.copy() })
                .voltage(voltage)
                .findAll()
                .limit(2)
                .toArray(GTRecipe[]::new);
            return found.length == 1 && found[0] == recipe;
        } catch (IllegalArgumentException unavailable) {
            return false;
        }
    }
}
