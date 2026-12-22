package biotech.presentation;

import java.math.BigDecimal;

/** One base GT cycle or one local flytrap example. No overclock, live machine state or random rolls. */
public final class ProcessCost {

    public enum Basis {
        RECIPE,
        ASSEMBLY,
        SIFTER
    }

    public final Basis basis;
    public final long power, energy;
    public final int ticks;
    public final String seconds;
    /** Only sifter samples have repeated, independent rolls for one identical product per slot. */
    public final int units;
    public final long space;
    public final String average;

    private ProcessCost(Basis basis, long power, int ticks, int units, long space, String average) {
        if (power < 1 || ticks < 1) throw new IllegalArgumentException("Invalid machine cycle");
        this.basis = basis;
        this.power = power;
        this.ticks = ticks;
        energy = Math.multiplyExact(power, ticks);
        seconds = decimal(ticks * 5L, 2); // At 20 TPS each tick is five hundredths of a second.
        this.units = units;
        this.space = space;
        this.average = average;
    }

    /** Validated on the installed pack's recipe map. */
    public static ProcessCost recipe(long power, int ticks) {
        return new ProcessCost(Basis.RECIPE, power, ticks, 0, 0, null);
    }

    /** Declared assembly parameters. The installed recipe map has not been queried for this card. */
    public static ProcessCost assembly(long power, int ticks) {
        return new ProcessCost(Basis.ASSEMBLY, power, ticks, 0, 0, null);
    }

    /** Power already covers all parallel inputs. Only the output distribution repeats per unit. */
    public static ProcessCost sifter(long power, int ticks, int units, int[] chances) {
        if (units < 1 || chances.length == 0) throw new IllegalArgumentException("Empty sifter example");
        long sum = 0;
        for (int chance : chances) {
            if (chance < 0 || chance > 10_000) throw new IllegalArgumentException("Invalid output chance");
            sum += chance;
        }
        // The server reserves all slots, even though a batch may deliver zero dust.
        long space = (long) chances.length * units;
        return new ProcessCost(Basis.SIFTER, power, ticks, units, space, decimal(Math.multiplyExact(sum, units), 4));
    }

    private static String decimal(long value, int scale) {
        return BigDecimal.valueOf(value, scale)
            .stripTrailingZeros()
            .toPlainString();
    }
}
