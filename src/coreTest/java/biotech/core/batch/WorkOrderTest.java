package biotech.core.batch;

import java.util.UUID;

import biotech.core.batch.WorkOrder.Stage;

/** Order invariants with pre-rolled fixtures. Live recipe sampling and actual transfers require the platform. */
public final class WorkOrderTest {

    private static final BatchRules RULES = new BatchRules(4, 6, 1, 80, 10, 20, 30);
    private static final BatchPlan PLAN = BatchCalculator.plan(RULES, 5, 11, 4, 1, 4, Talent.EFFICIENCY, true, true);

    private WorkOrderTest() {}

    public static void main(String[] args) {
        testTailAndSwitch();
        testFixedResults();
        testInterruptedDelivery();
        testCancellationAndFreeze();
        testInvalidRecords();
        System.out.println("WorkOrderTest passed: fixed results, restart, partial delivery, cancellation and freeze");
    }

    private static void testTailAndSwitch() {
        BatchPlan tail = BatchCalculator.plan(RULES, 3, 11, 1, 1, 8, Talent.NONE, false, true);
        WorkOrder running = WorkOrder.start(UUID.randomUUID(), tail, 1);
        check(!running.tick(true), "first tick");
        BatchPlan next = BatchCalculator.plan(RULES, 3, 11, 8, 1, 8, Talent.GROWTH, false, true);
        WorkOrder resumed = reload(running);
        check(resumed.plan.units == 1 && resumed.plan.parallel == 4 && resumed.plan.additives == 0, "tail cost");
        check(resumed.plan.talent == Talent.NONE && resumed.plan.power == 11, "unchanged tail talent");
        check(next.units == 6 && next.additives == 1 && next.power == 66, "next batch changes");
        check(!resumed.tick(true) && resumed.tick(true), "tail duration");
    }

    private static void testFixedResults() {
        // Different pre-rolled results, including the zero-output case, recur unchanged over every save boundary.
        for (int result = 0; result <= 12; result++) {
            WorkOrder order = WorkOrder.start(UUID.randomUUID(), PLAN, result);
            int completions = 0;
            for (int i = 0; i < PLAN.ticks + 2; i++) {
                order = reload(order);
                if (order.tick(true)) {
                    completions++;
                }
                check(order.rolled() == result && order.remaining() == result, "fixed result");
            }
            check(completions == 1 && order.progress() == PLAN.ticks, "one completion");
            check(order.stage() == (result == 0 ? Stage.DELIVERED : Stage.OUTPUT), "zero bypasses output");
            if (result > 0) {
                order.accept(result);
            }
            check(reload(order).stage() == Stage.DELIVERED, "closed after delivery");
        }
    }

    private static void testInterruptedDelivery() {
        WorkOrder active = WorkOrder.start(UUID.randomUUID(), PLAN, 6);
        check(!active.tick(true) && !active.tick(false) && !active.tick(false), "power outage");
        check(active.progress() == 1 && active.stage() == Stage.RUNNING, "paused progress");
        expect(IllegalStateException.class, () -> active.accept(1));
        WorkOrder output = reload(active);
        check(output.plan.savingPercent == 30 && output.plan.hasOrgan && output.plan.power == 31, "power snapshot");
        check(!output.tick(true) && !output.tick(true) && output.tick(true), "resumed completion");
        check(output.stage() == Stage.OUTPUT && !output.tick(true), "no repeated reward");
        expect(IllegalStateException.class, output::cancel);
        output.accept(3);
        output.accept(0);
        WorkOrder blocked = reload(output);
        check(blocked.rolled() == 6 && blocked.remaining() == 3 && !blocked.tick(true), "blocked at half");
        expect(IllegalArgumentException.class, () -> blocked.accept(-1));
        expect(IllegalArgumentException.class, () -> blocked.accept(4));
        check(blocked.remaining() == 3, "rejected transfer kept balance");
        blocked.accept(3);
        WorkOrder closed = reload(blocked);
        check(closed.stage() == Stage.DELIVERED && closed.remaining() == 0 && !closed.tick(true), "fully delivered");
        expect(IllegalStateException.class, () -> closed.accept(1));
        expect(IllegalStateException.class, closed::cancel);
    }

    private static void testCancellationAndFreeze() {
        WorkOrder active = WorkOrder.start(UUID.randomUUID(), PLAN, 8);
        active.tick(true);
        active.cancel();
        WorkOrder cancelled = reload(active);
        check(cancelled.stage() == Stage.CANCELLED && cancelled.rolled() == 8, "record cancelled result");
        check(cancelled.remaining() == 0 && !cancelled.tick(true), "void output");
        expect(IllegalStateException.class, cancelled::cancel);
        expect(IllegalStateException.class, () -> cancelled.accept(1));
        WorkOrder partial = WorkOrder.restore(UUID.randomUUID(), PLAN, 8, 4, 3, "biotech:output");
        partial.freeze();
        WorkOrder frozen = reload(partial);
        check(frozen.stage() == Stage.FROZEN && frozen.remaining() == 3 && !frozen.tick(true), "quarantine");
        expect(IllegalStateException.class, frozen::cancel);
        expect(IllegalStateException.class, () -> frozen.accept(1));
        WorkOrder paused = WorkOrder.start(UUID.randomUUID(), PLAN, 8);
        paused.freeze();
        check(!reload(paused).tick(true) && paused.progress() == 0, "frozen before completion");
    }

    private static void testInvalidRecords() {
        UUID id = UUID.randomUUID();
        expect(IllegalArgumentException.class, () -> WorkOrder.start(null, PLAN, 1));
        expect(IllegalArgumentException.class, () -> WorkOrder.start(id, null, 1));
        expect(IllegalArgumentException.class, () -> WorkOrder.start(id, PLAN, -1));
        expect(IllegalArgumentException.class, () -> WorkOrder.restore(id, PLAN, 1, 0, 1, "biotech:unknown"));
        reject(Stage.RUNNING, -1, 2);
        reject(Stage.RUNNING, PLAN.ticks, 2);
        reject(Stage.RUNNING, 0, 0);
        reject(Stage.OUTPUT, PLAN.ticks - 1, 1);
        reject(Stage.OUTPUT, PLAN.ticks, 0);
        reject(Stage.OUTPUT, PLAN.ticks, 3);
        reject(Stage.DELIVERED, PLAN.ticks, 1);
        reject(Stage.DELIVERED, PLAN.ticks - 1, 0);
        reject(Stage.CANCELLED, PLAN.ticks, 0);
        reject(Stage.CANCELLED, 1, 2);
        reject(Stage.FROZEN, PLAN.ticks + 1, 2);
        reject(Stage.FROZEN, 1, 1);
        reject(Stage.FROZEN, 0, -1);
        expect(IllegalArgumentException.class, () -> BatchPlan.restore(1, 1, 0, 1, 1, 0, "biotech:unknown", false));
        expect(IllegalArgumentException.class, () -> BatchPlan.restore(2, 1, 0, 1, 1, 0, Talent.NONE.id, false));
        expect(IllegalArgumentException.class, () -> BatchPlan.restore(1, 1, -1, 1, 1, 0, Talent.NONE.id, false));
        expect(IllegalArgumentException.class, () -> BatchPlan.restore(1, 1, 0, 0, 1, 0, Talent.NONE.id, false));
        expect(IllegalArgumentException.class, () -> BatchPlan.restore(1, 1, 0, 1, 0, 0, Talent.NONE.id, false));
        expect(IllegalArgumentException.class, () -> BatchPlan.restore(1, 1, 0, 1, 1, 101, Talent.NONE.id, true));
        expect(IllegalArgumentException.class, () -> BatchPlan.restore(1, 1, 0, 1, 1, 1, Talent.NONE.id, false));
    }

    private static void reject(Stage stage, int progress, int balance) {
        expect(
            IllegalArgumentException.class,
            () -> WorkOrder.restore(UUID.randomUUID(), PLAN, 2, progress, balance, stage.id));
    }

    private static WorkOrder reload(WorkOrder order) {
        BatchPlan p = order.plan;
        BatchPlan saved = BatchPlan
            .restore(p.units, p.parallel, p.additives, p.ticks, p.power, p.savingPercent, p.talent.id, p.hasOrgan);
        WorkOrder restored = WorkOrder
            .restore(order.id, saved, order.rolled(), order.progress(), order.remaining(), order.stage().id);
        check(restored.id.equals(order.id) && restored.stage() == order.stage(), "identity and stage");
        return restored;
    }

    private static void check(boolean passed, String label) {
        if (!passed) {
            throw new AssertionError(label);
        }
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
}
