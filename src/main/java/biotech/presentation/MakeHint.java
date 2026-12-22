package biotech.presentation;

/** Quantity per craft and the base (before overclock) cost of a single, unambiguous assembly recipe. */
public final class MakeHint {

    public final int crafted, assembled, selector, ticks, power;
    public final String tier;

    public MakeHint(int crafted, int assembled, String tier, int selector, int ticks, int power) {
        if (crafted < 0 || assembled < 0 || (assembled == 0 && crafted == 0))
            throw new IllegalArgumentException("Invalid product amounts");
        if (assembled == 0) {
            if (tier != null || selector != 0 || ticks != 0 || power != 0)
                throw new IllegalArgumentException("Unexpected assembly parameters");
        } else if (tier == null || tier.isEmpty() || selector <= 0 || ticks <= 0 || power <= 0) {
            throw new IllegalArgumentException("Incomplete assembly parameters");
        }
        this.crafted = crafted;
        this.assembled = assembled;
        this.tier = tier;
        this.selector = selector;
        this.ticks = ticks;
        this.power = power;
    }

    public long baseEnergy() {
        return (long) power * ticks;
    }
}
