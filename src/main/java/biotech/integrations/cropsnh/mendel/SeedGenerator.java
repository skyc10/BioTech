package biotech.integrations.cropsnh.mendel;

import static java.lang.invoke.MethodType.methodType;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Collection;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.oredict.OreDictionary;

import biotech.integrations.cropsnh.CropEvidence;
import biotech.integrations.cropsnh.CropEvidence.Sample;
import biotech.integrations.cropsnh.mendel.Mendel.Mismatch;
import biotech.integrations.cropsnh.mendel.Mendel.Problem;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.IItemContainer;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTUtility;
import gregtech.api.util.OverclockCalculator;

/** CropsNH 2.0.143 MTESeedGenerator.checkRecipe uses registered cards and live stats, not the NEI templates. */
final class SeedGenerator {

    private static final String ROOT = "com.gtnewhorizon.cropsnh.";
    private static final MethodHandles.Lookup API = MethodHandles.publicLookup();

    final Fluid fluid;
    final int amount;
    final boolean hasDust;

    private SeedGenerator(Fluid fluid, int amount, boolean hasDust) {
        this.fluid = fluid;
        this.amount = amount;
        this.hasDust = hasDust;
    }

    static boolean matches(MTEBasicMachine machine) throws ReflectiveOperationException {
        IMetaTileEntity prototype = GregTechAPI.METATILEENTITIES[Mendel.GENERATOR_ID];
        IGregTechTileEntity base = machine.getBaseMetaTileEntity();
        if (prototype == null || machine.getClass() != prototype.getClass()
            || machine.getClass() != Class.forName(ROOT + "tileentity.singleblock.MTESeedGenerator")
            || base != null && base.getMetaTileID() != Mendel.GENERATOR_ID
            || machine.mTier != 3
            || machine.mAmperage != 1
            || machine.maxEUInput() != Mendel.VOLTAGE
            || machine.getMinimumStoredEU() != 2L * Mendel.START_EU
            || machine.mInputSlotCount != 2
            || machine.mOutputItems.length != 1
            || machine.getInputSlot() != 5
            || machine.getOutputSlot() != 7
            || machine.getInventoryStackLimit() != 64
            || machine.getCapacity() != 6400) return false;
        Class<?> items = Class.forName(ROOT + "api.CropsNHItemList");
        IItemContainer hv = (IItemContainer) invoke(API.findStaticGetter(items, "SeedGenerator_HV", items));
        return hv.hasBeenSet() && ItemStack.areItemStacksEqual(hv.get(1), prototype.getStackForm(1));
    }

    static boolean seed(ItemStack stack) throws ClassNotFoundException {
        return stack != null && Class.forName(ROOT + "items.ItemGenericSeed")
            .isInstance(stack.getItem());
    }

    static SeedGenerator read(MTEBasicMachine machine, ItemStack seed, Sample sample, ItemStack catalyst)
        throws ReflectiveOperationException {
        Class<?> type = machine.getClass();
        int basePower = (Integer) invoke(API.findStaticGetter(type, "BASE_RECIPE_EUT", int.class));
        int baseTicks = (Integer) invoke(API.findStaticGetter(type, "BASE_RECIPE_DURATION", int.class));
        // Same GT5U 5.09.54.279 calculator and settings as MTEBasicMachine.calculateOverclockedNess.
        OverclockCalculator oc = new OverclockCalculator().setRecipeEUt(basePower)
            .setEUt(machine.maxEUInput() * machine.mAmperage)
            .setDuration(baseTicks)
            .calculate();
        if (basePower != 30 || baseTicks != 160
            || oc.getConsumption() != Mendel.POWER
            || oc.getDuration() != Mendel.TICKS) throw new Mismatch(Problem.COST);

        Fluid fluid = (Fluid) invoke(
            API.findStaticGetter(
                Class.forName(ROOT + "init.CropsNHFluids"),
                "enrichedFertilizer",
                Class.forName(ROOT + "fluids.CropsNHCellFluid")));
        Map<?, ?> allowed = (Map<?, ?>) invoke(
            API.findStaticGetter(
                type,
                "ALLOWED_LIQUID_FERTILIZER",
                Class.forName("it.unimi.dsi.fastutil.objects.Object2FloatOpenHashMap")));
        if (fluid == null || fluid != FluidRegistry.getFluid("cropsnh.enrichedfertilizer")
            || !Float.valueOf(1.0F)
                .equals(allowed.get(fluid))
            || (Integer) invoke(API.findStaticGetter(type, "FERTILIZER_PER_STAT", int.class)) != 36)
            throw new Mismatch(Problem.FERTILIZER);
        int amount = (Integer) invoke(
            API.findStatic(
                type,
                "getFluidAmount",
                methodType(int.class, byte.class, byte.class, byte.class, float.class)),
            (byte) sample.gr,
            (byte) sample.ga,
            (byte) sample.re,
            1.0F);
        if (amount < 108 || amount > 3348 || amount > machine.getCapacity()) throw new Mismatch(Problem.FLUID_AMOUNT);
        return new SeedGenerator(fluid, amount, catalyst(seed, sample, catalyst));
    }

    private static boolean catalyst(ItemStack seed, Sample sample, ItemStack offered)
        throws ReflectiveOperationException {
        Class<?> card = Class.forName(ROOT + "api.ICropCard");
        Class<?> registry = Class.forName(ROOT + "farming.registries.CropRegistry");
        Object registered = invoke(
            API.findVirtual(registry, "get", methodType(card, ItemStack.class, boolean.class)),
            invoke(API.findStaticGetter(registry, "instance", registry)),
            seed,
            false);
        String id = seed.getTagCompound()
            .getString("crop");
        String key = id.substring("cropsnh:".length());
        String field = Character.toUpperCase(key.charAt(0)) + key.substring(1);
        Object expected = invoke(API.findStaticGetter(Class.forName(ROOT + "api.CropsNHCrops"), field, card));
        if (registered == null || registered != expected
            || !id.equals(invoke(API.findVirtual(card, "getId", methodType(String.class)), registered))
            || !((Float) invoke(API.findVirtual(card, "getCrossingThreshold", methodType(float.class)), registered)
                >= 0.0F))
            throw new Mismatch(Problem.CROP_CARD);
        Collection<?> catalysts = (Collection<?>) invoke(
            API.findVirtual(card, "getDuplicationCatalysts", methodType(Collection.class)),
            registered);
        if (!CropEvidence.PLATINA.equals(sample.species)) {
            if (!catalysts.isEmpty()) throw new Mismatch(Problem.UNEXPECTED_CATALYST);
            return false;
        }
        if (catalysts.isEmpty()) throw new Mismatch(Problem.MISSING_PLATINUM_CATALYST);
        boolean found = false;
        Collection<ItemStack> ores = OreDictionary.getOres("dustPlatinum", false);
        for (Object value : catalysts) {
            ItemStack dust = (ItemStack) value;
            requireDust(dust, ores);
            if (offered != null && offered.getItemDamage() != OreDictionary.WILDCARD_VALUE
                && GTUtility.areStacksEqual(dust, offered)) found = true;
        }
        return found;
    }

    static void requireDust(ItemStack dust, Collection<ItemStack> ores) {
        if (dust == null || dust.getItem() == null
            || dust.stackSize != 1
            || dust.hasTagCompound()
            || dust.getItemDamage() == OreDictionary.WILDCARD_VALUE)
            throw new Mismatch(Problem.INVALID_PLATINUM_CATALYST);
        // Forge 1.7.10 delegates iterator() to the backing list. ArrayList.spliterator() sees empty storage.
        for (ItemStack entry : ores) {
            if (dust.isItemEqual(entry)) return;
        }
        throw new Mismatch(Problem.DUST_PLATINUM_MISMATCH);
    }

    // Enumerating all card methods can resolve client-only sprite classes on a dedicated server.
    private static Object invoke(MethodHandle method, Object... args) throws ReflectiveOperationException {
        try {
            return method.invokeWithArguments(args);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new ReflectiveOperationException(failure);
        }
    }
}
