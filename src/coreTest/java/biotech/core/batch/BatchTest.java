package biotech.core.batch;

import java.util.HashMap;
import java.util.Map;

/** Standalone acceptance checks. No test framework, game classes or JVM assertion flags required. */
public final class BatchTest {

    private static final BatchRules RULES = new BatchRules(4, 6, 1, 80, 10, 20, 30);

    private BatchTest() {}

    public static void main(String[] args) {
        testMappings();
        testPartialBatchAndSwitch();
        testBalanceAndRounding();
        testLimits();
        System.out.println("BatchTest passed: A2, A3, alternate mapping, no additive, rounding and bounds");
    }

    private static void testMappings() {
        // These are two unrelated inventories. The second fixture needs two raw items per recipe execution.
        checkOrder("fixture:salt", 1, "fixture:leaf", 0, 3200);
        checkOrder("fixture:salt", 1, "fixture:leaf", 6, 2960);
        checkOrder("fixture:salt", 1, "fixture:leaf", 16, 2560);
        checkOrder("alternate:ore", 2, "alternate:catalyst", 0, 3200);
        checkOrder("alternate:ore", 2, "alternate:catalyst", 6, 2960);
        checkOrder("alternate:ore", 2, "alternate:catalyst", 16, 2560);
        checkOrder("alternate:ore", 2, null, 0, 3200);
    }

    private static void checkOrder(String input, int cost, String additive, int supply, int expectedTicks) {
        Map<String, Integer> inventory = new HashMap<>();
        inventory.put("fixture:salt", 32);
        inventory.put("fixture:leaf", 64);
        inventory.put("alternate:ore", 32);
        inventory.put("alternate:catalyst", 64);
        inventory.put(input, 64 * cost);
        if (additive != null) {
            inventory.put(additive, supply);
        }
        Map<String, Integer> leftovers = new HashMap<>(inventory);
        leftovers.put(input, 0);
        if (additive != null) {
            leftovers.put(additive, 0);
        }

        int ticks = 0;
        int units = 0;
        for (int batch = 0; batch < 16; batch++) {
            int available = inventory.get(input) / cost;
            int extras = additive == null ? 0 : inventory.get(additive);
            BatchPlan plan = BatchCalculator.plan(RULES, 200, 11, available, extras, 4, Talent.NONE, false, true);
            equal(4, plan.units, "A2 units per batch");
            equal(44, plan.power, "A2 power");
            equal(batch < supply ? 1 : 0, plan.additives, "A2 consumption");
            inventory.put(input, inventory.get(input) - cost * plan.units);
            if (plan.additives > 0) {
                inventory.put(additive, extras - plan.additives);
            }
            units += plan.units;
            ticks += plan.ticks;
        }
        equal(64, units, "A2 units");
        if (!inventory.equals(leftovers)) {
            throw new AssertionError("Unexpected inventory after order: " + inventory);
        }
        equal(expectedTicks, ticks, "A2 total ticks");
        String extra = additive == null ? "no additive mapping" : additive + " x " + supply;
        System.out.println("A2 " + input + " + " + extra + " -> " + ticks + " ticks");
    }

    private static void testPartialBatchAndSwitch() {
        BatchPlan running = BatchCalculator.plan(RULES, 201, 11, 1, 1, 8, Talent.NONE, false, true);
        BatchPlan next = BatchCalculator.plan(RULES, 201, 11, 8, 1, 8, Talent.GROWTH, false, true);
        equal(1, running.units, "A3 tail units");
        equal(4, running.parallel, "A3 unchanged capacity");
        equal(0, running.additives, "A3 spare additive");
        equal(201, running.ticks, "A3 normal duration");
        equal(11, running.power, "A3 tail power");
        equal(6, next.units, "growth takes effect next batch");
        equal(66, next.power, "growth power");
        equal(1, next.additives, "one additive per batch");
        equal(161, next.ticks, "boosted duration rounded up");

        BatchPlan optedIn = BatchCalculator.plan(RULES, 201, 11, 1, 1, 8, Talent.NONE, false, false);
        equal(1, optedIn.additives, "A3 optional tail acceleration");
        equal(161, optedIn.ticks, "accelerated tail duration");
        BatchPlan limited = BatchCalculator.plan(RULES, 1, 1, 8, 1, 3, Talent.GROWTH, false, true);
        equal(3, limited.units, "platform limit");
        equal(1, limited.additives, "full batch at platform limit");
        equal(1, limited.ticks, "minimum duration");
    }

    private static void testBalanceAndRounding() {
        BatchPlan organ = BatchCalculator.plan(RULES, 200, 11, 4, 0, 4, Talent.NONE, true, true);
        equal(40, organ.power, "organ only");
        BatchPlan efficiency = BatchCalculator.plan(RULES, 200, 11, 4, 0, 4, Talent.EFFICIENCY, false, true);
        equal(36, efficiency.power, "efficiency only");
        BatchPlan both = BatchCalculator.plan(RULES, 200, 11, 4, 0, 4, Talent.EFFICIENCY, true, true);
        equal(30, both.savingPercent, "additive savings");
        equal(31, both.power, "round only the total");
        equal(both.power, BatchCalculator.totalPower(11, both.units, both.savingPercent), "snapshot power");

        BatchRules custom = new BatchRules(2, 5, 3, 51, 17, 28, 40);
        BatchPlan capped = BatchCalculator.plan(custom, 101, 11, 5, 3, 8, Talent.EFFICIENCY, true, true);
        equal(2, capped.units, "custom capacity");
        equal(3, capped.additives, "custom additive cost");
        equal(52, capped.ticks, "custom duration");
        equal(40, capped.savingPercent, "custom saving cap");
        equal(14, capped.power, "capped power");
        BatchPlan scarce = BatchCalculator.plan(custom, 101, 11, 5, 2, 8, Talent.GROWTH, false, true);
        equal(5, scarce.units, "custom expanded capacity");
        equal(0, scarce.additives, "insufficient additives");
        equal(101, scarce.ticks, "normal fallback");

        if (Talent.fromId("biotech:growth") != Talent.GROWTH || Talent.fromId("biotech:future") != Talent.NONE
            || Talent.fromId("biotech:efficiency") != Talent.EFFICIENCY) {
            throw new AssertionError("Talent IDs must be stable and unknown IDs inactive");
        }
    }

    private static void testLimits() {
        BatchRules free = new BatchRules(1, 1, 1, 80, 100, 0, 100);
        BatchPlan minimum = BatchCalculator.plan(free, Integer.MAX_VALUE, 1, 1, 1, 1, Talent.NONE, true, true);
        equal(1, minimum.power, "minimum power");
        equal(1717986918, minimum.ticks, "maximum base duration");
        BatchRules half = new BatchRules(2, 2, 1, 80, 50, 0, 50);
        BatchPlan large = BatchCalculator.plan(half, 1, Long.MAX_VALUE, 2, 0, 2, Talent.NONE, true, true);
        equal(Long.MAX_VALUE, large.power, "representable total despite large intermediate");
        expect(IllegalArgumentException.class, () -> BatchCalculator.totalPower(0, 1, 0));
        expect(IllegalArgumentException.class, () -> BatchCalculator.totalPower(1, 0, 0));
        expect(IllegalArgumentException.class, () -> BatchCalculator.totalPower(1, 1, -1));
        expect(IllegalArgumentException.class, () -> BatchCalculator.totalPower(1, 1, 101));
        expect(
            ArithmeticException.class,
            () -> BatchCalculator.plan(RULES, 1, Long.MAX_VALUE, 2, 0, 2, Talent.NONE, false, true));
        expect(
            ArithmeticException.class,
            () -> BatchCalculator.plan(RULES, 1, Long.MAX_VALUE / 2 + 1, 2, 0, 2, Talent.NONE, false, true));
        expect(
            IllegalArgumentException.class,
            () -> BatchCalculator.plan(RULES, 0, 1, 1, 0, 1, Talent.NONE, false, true));
        expect(
            IllegalArgumentException.class,
            () -> BatchCalculator.plan(RULES, 1, 0, 1, 0, 1, Talent.NONE, false, true));
        expect(
            IllegalArgumentException.class,
            () -> BatchCalculator.plan(RULES, 1, 1, 0, 0, 1, Talent.NONE, false, true));
        expect(
            IllegalArgumentException.class,
            () -> BatchCalculator.plan(RULES, 1, 1, 1, -1, 1, Talent.NONE, false, true));
        expect(
            IllegalArgumentException.class,
            () -> BatchCalculator.plan(RULES, 1, 1, 1, 0, 0, Talent.NONE, false, true));
        expect(IllegalArgumentException.class, () -> new BatchRules(4, 3, 1, 80, 10, 20, 30));
        expect(IllegalArgumentException.class, () -> new BatchRules(4, 6, 0, 80, 10, 20, 30));
        expect(IllegalArgumentException.class, () -> new BatchRules(4, 6, 1, 101, 10, 20, 30));
        expect(IllegalArgumentException.class, () -> new BatchRules(4, 6, 1, 80, 10, 20, -1));
    }

    private static void expect(Class<? extends RuntimeException> expected, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException error) {
            if (expected.isInstance(error)) {
                return;
            }
            throw error;
        }
        throw new AssertionError("Expected " + expected.getSimpleName());
    }

    private static void equal(long expected, long actual, String label) {
        if (actual != expected) {
            throw new AssertionError(label + ": expected " + expected + ", got " + actual);
        }
    }
}
