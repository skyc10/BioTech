package biotech.core.batch;

import java.util.UUID;

import biotech.core.batch.WorkOrder.Stage;

/** Previewing a frozen, completed or cancelled order must not turn it into a fresh offer. */
public final class BatchOutlookTest {

    private BatchOutlookTest() {}

    public static void main(String[] args) {
        BatchPlan plan = BatchPlan.restore(4, 4, 0, 600, 120, 0, Talent.NONE.id, false);
        UUID id = UUID.randomUUID();
        for (int rolled : new int[] { 0, 1, 36 }) {
            WorkOrder running = WorkOrder.restore(id, plan, rolled, 182, rolled, Stage.RUNNING.id);
            BatchOutlook preview = BatchOutlook.read(running, false, 112);
            require(id.equals(preview.id) && preview.progress == 182 && preview.duration == 600);
            require(preview.pending == 0 && preview.power == 120 && preview.stored == 112);
            require(preview.reserveTicks == 0 && preview.poweredTicks == 418);
            require(preview.energyNeeded == 50160 && preview.shortfall == 50048);
            require(BatchOutlook.read(running, false, -1) == null);
            require(BatchOutlook.read(running, false, 239).reserveTicks == 1);
            require(BatchOutlook.read(running, false, 240).reserveTicks == 2);
            BatchOutlook full = BatchOutlook.read(running, true, Long.MAX_VALUE);
            require(full.paused && full.reserveTicks == 418 && full.shortfall == 0);
            require(running.stage() == Stage.RUNNING && running.progress() == 182 && running.remaining() == rolled);
            running.cancel();
            require(BatchOutlook.read(running, false, 112) == null);
        }
        WorkOrder due = WorkOrder.restore(id, plan, 5, 600, 4, Stage.OUTPUT.id);
        BatchOutlook partial = BatchOutlook.read(due, false, 0);
        require(partial.pending == 4 && due.remaining() == 4 && partial.energyNeeded == 0 && partial.shortfall == 0);
        require(partial.reserveTicks == 0 && partial.poweredTicks == 0 && partial.power == 0);
        due.accept(4);
        require(BatchOutlook.read(due, false, 0) == null);
        require(BatchOutlook.read(null, false, 0).id == null);
        WorkOrder boosted = WorkOrder.start(id, BatchPlan.restore(4, 4, 1, 480, 84, 30, Talent.EFFICIENCY.id, true), 1);
        require(BatchOutlook.read(boosted, false, 40319).shortfall == 1);
        boosted.freeze();
        require(BatchOutlook.read(boosted, false, 0) == null);
        BatchPlan enormous = BatchPlan.restore(1, 1, 0, 2, Long.MAX_VALUE, 0, Talent.NONE.id, false);
        require(BatchOutlook.read(WorkOrder.start(id, enormous, 0), false, 0) == null);
        System.out.println("BatchOutlookTest passed: hidden rolls, power interruption, reserve, partial delivery");
    }

    private static void require(boolean valid) {
        if (!valid) throw new AssertionError("Invalid production outlook");
    }
}
