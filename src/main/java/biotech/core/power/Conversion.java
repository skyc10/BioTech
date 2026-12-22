package biotech.core.power;

/** A fractional balance is measured in thousandths of the output unit. All arguments are nonnegative. */
final class Conversion {

    private Conversion() {}

    static int efficiency(int value) {
        if (value <= 0 || value > 1000) throw new IllegalArgumentException("Invalid conversion efficiency");
        return value;
    }

    static long output(long input, int rate, int carry) {
        return input / 1000 * rate + (input % 1000 * rate + carry) / 1000;
    }

    static int remainder(long input, int rate, int carry) {
        return (int) ((input % 1000 * rate + carry) % 1000);
    }

    /** Minimum input needed to produce the requested whole units. Call only after checking affordability. */
    static long input(long output, int rate, int carry) {
        if (output == 0) return 0;
        // Splitting at output - 1 also handles Long.MAX_VALUE when a previous carry reduces the bill.
        long whole = (output - 1) / rate;
        long tail = ((output - 1) % rate + 1) * 1000 - carry;
        return Math.addExact(Math.multiplyExact(whole, 1000), (tail + rate - 1) / rate);
    }
}
