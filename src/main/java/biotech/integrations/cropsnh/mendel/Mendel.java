package biotech.integrations.cropsnh.mendel;

import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import org.apache.logging.log4j.LogManager;

import biotech.content.plan.IntroCrops;
import biotech.core.farm.Crop;
import biotech.core.farm.FarmPlan;
import biotech.core.farm.MendelRecipe;
import biotech.integrations.cropsnh.CropEvidence;
import biotech.integrations.cropsnh.CropEvidence.Sample;
import cpw.mods.fml.common.Loader;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;

/** Server-side preflight for one copy in an HV CropsNH seed generator. This never starts a machine. */
public final class Mendel {

    public static final int GENERATOR_ID = 28015;
    public static final int VOLTAGE = 512, POWER = 480, TICKS = 40, START_EU = 4096;
    private static final String RECIPE = "biotech:mendel/seed_generator/hv";
    private static final String FERTILIZER = "biotech:enriched_fertilizer", PLATINUM = "biotech:platinum_dust";

    private Mendel() {}

    public enum Status {
        UNAVAILABLE,
        WRONG_MACHINE,
        BUSY,
        SEED,
        INVALID,
        MISSING,
        NO_SPACE,
        NO_POWER,
        READY
    }

    /** Fixed codes only. No exception messages, stack NBT, seed identities or team data leave the check. */
    public enum Problem {
        NONE,
        CROPSNH_ABSENT,
        GENERATOR_API,
        INVENTORY,
        SEED_API,
        RECIPE_API,
        COST,
        FERTILIZER,
        FLUID_AMOUNT,
        CROP_CARD,
        UNEXPECTED_CATALYST,
        MISSING_PLATINUM_CATALYST,
        INVALID_PLATINUM_CATALYST,
        DUST_PLATINUM_MISMATCH,
        PLANNER
    }

    private static final EnumSet<Problem> WARNED = EnumSet.noneOf(Problem.class);

    static final class Mismatch extends IllegalStateException {

        private static final long serialVersionUID = 1L;
        final Problem problem;

        Mismatch(Problem problem) {
            super(problem.name());
            this.problem = problem;
        }
    }

    private static synchronized Problem diagnostic(Problem stage, Throwable error) {
        Problem problem = error instanceof Mismatch ? ((Mismatch) error).problem : stage;
        if (WARNED.add(problem)) {
            String type = error instanceof ReflectiveOperationException ? "api"
                : error instanceof LinkageError ? "linkage" : error instanceof Mismatch ? "contract" : "runtime";
            LogManager.getLogger("BioTech")
                .warn("Mendel HV preflight unavailable [{} / {}]", problem, type);
        }
        return problem;
    }

    /** Fertilizer is measured in mB. The EU shortfall covers the GT start check, not sustained power. */
    public static final class Report {

        public final Status status;
        public final Problem problem;
        public final String species;
        public final int fertilizer, missingFertilizer, missingPlatinum;
        public final boolean missingAtlas;
        public final long missingEU;

        private Report(Status status) {
            this(status, Problem.NONE, null, 0, 0, 0, false, 0);
        }

        private Report(Problem problem) {
            this(Status.UNAVAILABLE, problem, null, 0, 0, 0, false, 0);
        }

        private Report(Status status, Problem problem, String species, int fertilizer, int missingFertilizer,
            int missingPlatinum, boolean missingAtlas, long missingEU) {
            this.status = status;
            this.problem = problem;
            this.species = species;
            this.fertilizer = fertilizer;
            this.missingFertilizer = missingFertilizer;
            this.missingPlatinum = missingPlatinum;
            this.missingAtlas = missingAtlas;
            this.missingEU = missingEU;
        }
    }

    public static boolean generator(IMetaTileEntity machine) {
        if (!(machine instanceof MTEBasicMachine)) return false;
        try {
            return Loader.isModLoaded("cropsnh") && SeedGenerator.matches((MTEBasicMachine) machine);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError incompatible) {
            diagnostic(Problem.GENERATOR_API, incompatible);
            return false;
        }
    }

    /**
     * The caller checks the live tile, enabled state, permissions and team before inspection. Only the two input
     * slots, output slot and input tank count. A pending GT output or an ambiguous seed pair has no preview.
     */
    public static Report inspect(IMetaTileEntity machine, Predicate<Crop> registered, long storedEU) {
        if (!(machine instanceof MTEBasicMachine)) return new Report(Status.WRONG_MACHINE);
        Problem stage = Problem.GENERATOR_API;
        try {
            if (!Loader.isModLoaded("cropsnh")) return new Report(Problem.CROPSNH_ABSENT);
            MTEBasicMachine generator = (MTEBasicMachine) machine;
            if (!SeedGenerator.matches(generator)) return new Report(Status.WRONG_MACHINE);
            stage = Problem.INVENTORY;
            if (generator.mMaxProgresstime != 0 || generator.mProgresstime != 0 || generator.mOutputItems[0] != null)
                return new Report(Status.BUSY);
            int first = generator.getInputSlot();
            ItemStack a = generator.getStackInSlot(first), b = generator.getStackInSlot(first + 1);
            ItemStack output = generator.getStackInSlot(generator.getOutputSlot());
            FluidStack tank = generator.getFillableStack();
            if (storedEU < 0 || !valid(a)
                || !valid(b)
                || !valid(output)
                || a != null && a == b
                || output != null && (a == output || b == output)
                || tank != null && (tank.getFluid() == null || tank.tag != null
                    || tank.amount < 0
                    || tank.amount > generator.getCapacity()))
                return new Report(Status.INVALID);

            stage = Problem.SEED_API;
            boolean left = SeedGenerator.seed(a), right = SeedGenerator.seed(b);
            if (left == right) return new Report(Status.SEED);
            ItemStack seed = left ? a : b;
            Sample sample = CropEvidence.sample(seed, false);
            if (sample == null || !sample.scanned) return new Report(Status.SEED);
            Crop crop = IntroCrops.byId(sample.species);
            if (crop == null) return new Report(Status.SEED);
            stage = Problem.RECIPE_API;
            SeedGenerator cost = SeedGenerator.read(generator, seed, sample, left ? b : a);
            int available = tank != null && tank.getFluid() == cost.fluid ? tank.amount : 0;
            boolean room = output == null || output.stackSize < Math.min(64, output.getMaxStackSize())
                && sample.equals(CropEvidence.sample(output, false));
            stage = Problem.PLANNER;
            return assess(crop, registered, cost.amount, available, cost.hasDust, room, storedEU);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError incompatible) {
            return new Report(diagnostic(stage, incompatible));
        }
    }

    private static boolean valid(ItemStack stack) {
        return stack == null || stack.getItem() != null && stack.stackSize > 0
            && stack.stackSize <= Math.min(64, stack.getMaxStackSize());
    }

    // The verified generator itself supplies the process gate. Duplication has no growth bed or research orb.
    static Report assess(Crop crop, Predicate<Crop> registered, int amount, int available, boolean hasDust,
        boolean room, long storedEU) {
        boolean platinum = CropEvidence.PLATINA.equals(crop.species);
        Map<String, Long> consumed = new LinkedHashMap<>();
        consumed.put(FERTILIZER, (long) amount);
        if (platinum) consumed.put(PLATINUM, 1L);
        MendelRecipe rule = new MendelRecipe(
            RECIPE,
            Collections.singleton(crop),
            null,
            consumed,
            Collections.singletonMap(crop.seed, 1L),
            crop,
            1,
            TICKS,
            POWER);
        Map<String, Long> stock = new LinkedHashMap<>();
        stock.put(crop.seed, 1L);
        stock.put(FERTILIZER, (long) available);
        if (platinum && hasDust) stock.put(PLATINUM, 1L);
        FarmPlan.Supply supply = new FarmPlan.Supply(
            Collections.singleton(RECIPE),
            stock,
            Collections.singletonMap(crop.seed, room ? 1L : 0L),
            storedEU >= START_EU ? POWER : 0);
        FarmPlan plan = rule.planRegistered(registered, null, 1, supply);
        return new Report(
            Status.valueOf(plan.status.name()),
            Problem.NONE,
            crop.species,
            amount,
            Math.max(0, amount - available),
            platinum && !hasDust ? 1 : 0,
            plan.missing.contains(crop.species),
            Math.max(0, START_EU - storedEU));
    }
}
