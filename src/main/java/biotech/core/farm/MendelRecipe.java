package biotech.core.farm;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import biotech.core.farm.FarmPlan.Status;
import biotech.core.farm.FarmPlan.Supply;

/** A verified seed processing recipe. The adapter supplies the original gates, consumables and reusable tools. */
public final class MendelRecipe {

    public final String id, environment;
    public final Set<Crop> required;
    public final Map<String, Long> inputs, retained;
    public final Crop result;
    public final long amount, ticks, power;

    public MendelRecipe(String id, Collection<Crop> required, String environment, Map<String, Long> inputs,
        Map<String, Long> retained, Crop result, long amount, long ticks, long power) {
        Set<Crop> species = new LinkedHashSet<>(required);
        if (species.isEmpty() || species.contains(null)
            || inputs.isEmpty()
            || result == null
            || amount < 1
            || ticks < 1
            || power < 1) {
            throw new IllegalArgumentException("Invalid seed recipe");
        }
        this.id = Crop.key(id);
        this.required = Collections.unmodifiableSet(species);
        this.environment = environment == null ? null : Crop.key(environment);
        this.inputs = FarmPlan.amounts(inputs, 1);
        this.retained = FarmPlan.amounts(retained, 1);
        this.result = result;
        this.amount = amount;
        this.ticks = ticks;
        this.power = power;
    }

    /** Run serially. Reserve a base and reusable tools once, but pay the full materials and time for each batch. */
    public FarmPlan plan(SeedAtlas atlas, String actualEnvironment, long batches, Supply supply) {
        return planRegistered(atlas::registered, actualEnvironment, batches, supply);
    }

    /** Retain exact seed and species matching without handing a writable team atlas to an integration. */
    public FarmPlan planRegistered(Predicate<Crop> registered, String actualEnvironment, long batches, Supply supply) {
        if (batches < 1) throw new IllegalArgumentException("Empty order");
        Set<String> missing = new LinkedHashSet<>();
        for (Crop crop : required) {
            if (!registered.test(crop)) missing.add(crop.species);
        }
        if (environment != null && (!environment.equals(actualEnvironment) || !supply.unlocked.contains(environment))) {
            missing.add(environment);
        }
        try {
            return FarmPlan.check(
                supply,
                id,
                missing,
                FarmPlan.scale(inputs, batches),
                retained,
                Collections.singletonMap(result.seed, Math.multiplyExact(amount, batches)),
                Math.multiplyExact(ticks, batches),
                power);
        } catch (ArithmeticException tooLarge) {
            return FarmPlan.stopped(Status.OVERFLOW);
        }
    }
}
