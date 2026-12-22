package biotech.core.batch;

import java.util.UUID;

/**
 * One committed batch on the server. The platform owns the input, additive and output stacks. It validates the
 * recipe-specific output limit and supplies a single roll for the entire batch, even when that roll is zero.
 */
public final class WorkOrder {

    public enum Stage {

        RUNNING("biotech:running"),
        OUTPUT("biotech:output"),
        DELIVERED("biotech:delivered"),
        CANCELLED("biotech:cancelled"),
        FROZEN("biotech:frozen");

        public final String id;

        Stage(String id) {
            this.id = id;
        }

        private static Stage fromId(String id) {
            for (Stage stage : values()) {
                if (stage.id.equals(id)) {
                    return stage;
                }
            }
            throw new IllegalArgumentException("Unknown order stage: " + id);
        }
    }

    public final UUID id;
    public final BatchPlan plan;
    private final int rolled;
    private int progress;
    private int remaining;
    private Stage stage;

    private WorkOrder(UUID id, BatchPlan plan, int rolled, int progress, int remaining, Stage stage) {
        if (id == null || plan == null) {
            throw new IllegalArgumentException("Missing order ID or plan");
        }
        if (progress < 0 || progress > plan.ticks || rolled < 0 || remaining < 0 || remaining > rolled) {
            throw new IllegalArgumentException("Invalid order progress or output count");
        }
        boolean finished = progress == plan.ticks;
        if (!finished && remaining != rolled && remaining != 0) {
            throw new IllegalArgumentException("Partial delivery before completion");
        }
        if ((stage == Stage.RUNNING && (finished || remaining != rolled))
            || (stage == Stage.OUTPUT && (!finished || remaining == 0))
            || (stage == Stage.DELIVERED && (!finished || remaining != 0))
            || (stage == Stage.CANCELLED && (finished || remaining != 0))) {
            throw new IllegalArgumentException("Order stage disagrees with progress or balance: " + stage.id);
        }
        this.id = id;
        this.plan = plan;
        this.rolled = rolled;
        this.progress = progress;
        this.remaining = remaining;
        this.stage = stage;
    }

    public static WorkOrder start(UUID id, BatchPlan plan, int rolled) {
        return new WorkOrder(id, plan, rolled, 0, rolled, Stage.RUNNING);
    }

    /** Reject unknown or contradictory records so the caller can quarantine the original save data. */
    public static WorkOrder restore(UUID id, BatchPlan plan, int rolled, int progress, int remaining, String stageId) {
        return new WorkOrder(id, plan, rolled, progress, remaining, Stage.fromId(stageId));
    }

    /** Returns true exactly on the paid tick that completes processing, independent of delivery. */
    public boolean tick(boolean paid) {
        if (stage != Stage.RUNNING || !paid) {
            return false;
        }
        progress++;
        if (progress < plan.ticks) {
            return false;
        }
        stage = remaining == 0 ? Stage.DELIVERED : Stage.OUTPUT;
        return true;
    }

    /** Record only what the destination actually accepted. A blocked destination may accept zero. */
    public void accept(int accepted) {
        if (stage != Stage.OUTPUT) {
            throw new IllegalStateException("Order is not awaiting delivery");
        }
        if (accepted < 0 || accepted > remaining) {
            throw new IllegalArgumentException("Accepted quantity outside outstanding balance");
        }
        remaining -= accepted;
        if (remaining == 0) {
            stage = Stage.DELIVERED;
        }
    }

    /** Void the result before the caller refunds the charged inputs. A completed order can never be refunded. */
    public void cancel() {
        if (stage != Stage.RUNNING) {
            throw new IllegalStateException("Only a running order can be cancelled");
        }
        remaining = 0;
        stage = Stage.CANCELLED;
    }

    /** Keep the evidence for recovery. No further processing, refunds or transfers are permitted. */
    public void freeze() {
        stage = Stage.FROZEN;
    }

    public Stage stage() {
        return stage;
    }

    public int progress() {
        return progress;
    }

    public int rolled() {
        return rolled;
    }

    /** Includes reserved units during processing. Only OUTPUT permits transfer. */
    public int remaining() {
        return remaining;
    }
}
