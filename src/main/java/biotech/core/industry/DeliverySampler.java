package biotech.core.industry;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import biotech.core.industry.ExpansionAdvice.Condition;
import biotech.core.industry.ExpansionAdvice.Limits;
import biotech.core.industry.ExpansionAdvice.Window;
import biotech.core.industry.IndustryLedger.Job;
import biotech.core.industry.ProcessRoute.Resource;

/**
 * Read-only observer of one live ledger and a fixed group of running nodes. Call on the ledger's thread.
 * Recreate on reload or membership change. Never derive elapsed seconds from recipe ticks.
 * Retains at most one start per node and a fixed number of seconds, with no second receipt archive.
 */
public final class DeliverySampler {

    private static final class Second {

        final long at;
        long delivered;
        long earliestStart;
        Condition condition = Condition.BASE;

        Second(long at) {
            this.at = earliestStart = at;
        }
    }

    private static final class Batch {

        final UUID id;
        final long start;

        Batch(UUID id, long start) {
            this.id = id;
            this.start = start;
        }
    }

    private final IndustryLedger ledger;
    private final ProcessRoute route;
    private final String organ, settings;
    private final int seconds;
    private final long units;
    private final Set<String> members = new HashSet<>();
    private final Map<String, Batch> active = new HashMap<>();
    private final ArrayDeque<Second> history = new ArrayDeque<>();
    private long stableFrom;

    /** The caller supplies stable organ and operating profile IDs for the whole group. */
    public DeliverySampler(IndustryLedger ledger, ProcessRoute route, Resource product, String organ, String settings,
        int seconds, String... nodes) {
        this.ledger = Objects.requireNonNull(ledger);
        this.route = Objects.requireNonNull(route);
        this.organ = ProcessRoute.key(organ);
        this.settings = ProcessRoute.key(settings);
        units = route.netProduced(Objects.requireNonNull(product));
        if (units < 1 || seconds < 1 || nodes.length == 0) throw new IllegalArgumentException("Invalid sampling group");
        for (String node : nodes) {
            if (!members.add(ProcessRoute.key(node))) throw new IllegalArgumentException("Repeated node");
        }
        this.seconds = seconds;
    }

    /**
     * Report before ledger events in every monotonic second, including idle time, and again on every change.
     * A non-base observation anywhere in the group interrupts all batches that span it.
     */
    public boolean observe(long second, String organ, String settings, Condition condition) {
        Second last = history.peekLast();
        if (second < 0 || second == Long.MAX_VALUE || (last != null && second < last.at)) return interrupt();
        if (last == null || second > last.at) {
            if (last != null) {
                // A receipt that was never reported in its own second cannot be dated retrospectively.
                if (active.values()
                    .removeIf(batch -> ledger.active(batch.id) == null)) interrupt();
                if (second != last.at + 1) {
                    history.clear();
                    stableFrom = second;
                }
            }
            if (history.size() == seconds) history.removeFirst();
            last = new Second(second);
            history.addLast(last);
        }
        if (!this.organ.equals(organ) || !this.settings.equals(settings) || condition == null) return interrupt();
        if (condition != Condition.BASE) {
            last.condition = condition;
            stableFrom = second + 1;
        }
        return true;
    }

    /** Immediately after start and before any progress. An old production or shipment receipt cannot start again. */
    public boolean started(long second, UUID id) {
        if (!current(second)) return interrupt();
        Job job = ledger.active(id);
        if (job == null || !members.contains(job.node)) return false;
        Batch prior = active.get(job.node);
        if (prior != null && prior.id.equals(id)) return false;
        if (!route.same(job.route) || !IndustryLedger.RUNNING.equals(job.stage) || job.paidTicks != 0)
            return interrupt();
        if (prior != null) interrupt();
        active.put(job.node, new Batch(id, second));
        return true;
    }

    /** After atomic local delivery. Acknowledging a receipt is separate from eligibility for the baseline. */
    public boolean delivered(long second, String node, UUID id) {
        if (!current(second)) return interrupt();
        Batch batch = active.get(node);
        if (batch == null || !batch.id.equals(id) || !ledger.produced(id)) return false;
        active.remove(node);
        Second last = history.getLast();
        last.earliestStart = Math.min(last.earliestStart, batch.start);
        if (last.delivered > Long.MAX_VALUE - units) return interrupt();
        last.delivered += units;
        return true;
    }

    private boolean current(long second) {
        return !history.isEmpty() && history.getLast().at == second;
    }

    private boolean interrupt() {
        if (!history.isEmpty()) {
            Second last = history.getLast();
            last.condition = Condition.OFFLINE;
            stableFrom = last.at + 1;
        }
        return false;
    }

    /**
     * Query after completing [now - seconds, now), before opening the next second. A demand or configuration
     * change also excludes deliveries from work started before that change. Never creates construction orders.
     */
    public ExpansionAdvice assess(Limits limits, int dormant, int building, long now, long stableSince) {
        return ExpansionAdvice.assess(
            limits,
            members.size(),
            dormant,
            building,
            now,
            stableSince,
            seconds,
            windows(now, Math.max(stableFrom, stableSince)));
    }

    private Window[] windows(long now, long since) {
        if (history.size() != seconds || history.getLast().at + 1 != now) return new Window[0];
        for (Batch batch : active.values()) {
            if (batch.start < since || ledger.active(batch.id) == null) return new Window[0];
        }
        Window[] windows = new Window[seconds];
        int index = 0;
        for (Second sample : history) {
            // Even after the interruption itself ages out, a later delivery may still include accelerated work.
            if (sample.at >= since && sample.earliestStart < since) return new Window[0];
            windows[index++] = new Window(sample.at, sample.at + 1, sample.delivered, sample.condition);
        }
        return windows;
    }
}
