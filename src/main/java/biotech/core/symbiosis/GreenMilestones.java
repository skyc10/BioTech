package biotech.core.symbiosis;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import biotech.core.batch.Talent;
import biotech.core.batch.WorkOrder;
import biotech.core.progress.MachineRegistry;
import biotech.core.progress.MachineRegistry.Plate;
import biotech.core.progress.TeamProgress;

/**
 * Evidence for the seven introductory tasks of one team. The adapter supplies the authoritative owner's UUID
 * from the farm, flytrap or account. EP and trial entitlements stay with their respective owners.
 */
public final class GreenMilestones {

    public static final int VERSION = 1;

    public enum Task {

        NAMEPLATE("biotech:green/nameplate"),
        FIRST_HARVEST("biotech:green/first_harvest"),
        RECOVERY("biotech:green/salt_recovery"),
        POLLINATION("biotech:green/pollination"),
        GARDEN("biotech:green/garden"),
        FIRST_CHOICE("biotech:green/first_choice"),
        RESUMED("biotech:green/resumed");

        public final String id;

        Task(String id) {
            this.id = id;
        }
    }

    public final UUID team;
    private final Map<String, String> evidence = new LinkedHashMap<>();
    private final Set<UUID> blocked = new LinkedHashSet<>();

    public GreenMilestones(UUID team) {
        if (team == null) throw new IllegalArgumentException("Missing team");
        this.team = team;
    }

    public static GreenMilestones restore(int version, UUID team, Map<String, String> evidence,
        Collection<UUID> blocked) {
        if (version != VERSION || evidence == null || blocked == null) {
            throw new IllegalArgumentException("Unsupported or incomplete task record");
        }
        GreenMilestones result = new GreenMilestones(team);
        evidence.forEach((key, proof) -> {
            if (blank(key) || blank(proof)) throw new IllegalArgumentException("Missing task evidence");
            if (Task.FIRST_CHOICE.id.equals(key) && Talent.NONE.id.equals(proof)) {
                throw new IllegalArgumentException("An empty selection is not a learned talent");
            }
            if (Task.NAMEPLATE.id.equals(key) || Task.RECOVERY.id.equals(key)
                || Task.POLLINATION.id.equals(key)
                || Task.GARDEN.id.equals(key)
                || Task.RESUMED.id.equals(key)) {
                if (!UUID.fromString(proof)
                    .toString()
                    .equals(proof)) {
                    throw new IllegalArgumentException("Invalid machine or order ID");
                }
            }
            result.evidence.put(key, proof);
        });
        if (!result.completed(Task.RECOVERY) && (result.completed(Task.POLLINATION) || result.completed(Task.GARDEN)
            || result.completed(Task.RESUMED))) {
            throw new IllegalArgumentException("Missing recovery evidence");
        }
        for (UUID id : blocked) {
            if (id == null || result.completed(Task.RESUMED) || result.delivered(id) || !result.blocked.add(id)) {
                throw new IllegalArgumentException("Inconsistent pending deliveries");
            }
        }
        return result;
    }

    private static boolean blank(String text) {
        return text == null || text.trim()
            .isEmpty();
    }

    public Map<String, String> evidence() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(evidence));
    }

    public Set<UUID> blockedOrders() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(blocked));
    }

    public boolean completed(Task task) {
        if (task == Task.FIRST_CHOICE) return Talent.fromId(evidence.get(task.id)) != Talent.NONE;
        return evidence.containsKey(task.id);
    }

    /** Called only by the authenticated team merger. Keep the survivor's first proof for overlapping events. */
    public GreenMilestones merged(GreenMilestones consumed) {
        if (consumed == null || team.equals(consumed.team)) throw new IllegalArgumentException("Invalid team merger");
        // Check before choosing the surviving team's first proofs, which may hide a conflicting source receipt.
        if (blocked.stream()
            .anyMatch(consumed::delivered)
            || consumed.blocked.stream()
                .anyMatch(this::delivered)) {
            throw new IllegalArgumentException("An order is both outstanding and delivered");
        }
        GreenMilestones result = new GreenMilestones(team);
        result.evidence.putAll(evidence);
        consumed.evidence.forEach(result.evidence::putIfAbsent);
        if (!result.completed(Task.RESUMED)) {
            result.blocked.addAll(blocked);
            result.blocked.addAll(consumed.blocked);
        }
        return result;
    }

    public int count() {
        int count = 0;
        for (Task task : Task.values()) {
            if (completed(task)) count++;
        }
        return count;
    }

    private boolean record(Task task, String proof) {
        return evidence.putIfAbsent(task.id, proof) == null;
    }

    /** A task receipt cannot reopen the same order, even if a stale controller still shows a balance. */
    public boolean delivered(UUID order) {
        if (order == null) return false;
        String id = order.toString();
        return id.equals(evidence.get(Task.RECOVERY.id)) || id.equals(evidence.get(Task.POLLINATION.id))
            || id.equals(evidence.get(Task.GARDEN.id))
            || id.equals(evidence.get(Task.RESUMED.id));
    }

    public boolean namedWork(MachineRegistry machines, UUID plateId) {
        if (machines == null) return false;
        Plate plate = machines.plate(plateId);
        return plate != null && team.equals(plate.team)
            && plate.units() > 0
            && record(Task.NAMEPLATE, plate.id.toString());
    }

    /** Called after a successful harvest of a registered ordinary crop, including an external farm. */
    public boolean harvest(UUID owner, String registeredCrop, long harvested) {
        return team.equals(owner) && !blank(registeredCrop)
            && harvested > 0
            && record(Task.FIRST_HARVEST, registeredCrop);
    }

    public boolean learned(UUID owner, TeamProgress account, Talent talent) {
        return team.equals(owner) && account != null && account.learned(talent) && record(Task.FIRST_CHOICE, talent.id);
    }

    /** A preflight refusal is not an outstanding delivery. Remember only real balances blocked at the set limit. */
    public boolean blocked(UUID owner, WorkOrder order, long limit, long stored) {
        return team.equals(owner) && !completed(Task.RESUMED)
            && order != null
            && limit > 0
            && stored >= limit
            && stalled(owner, order);
    }

    /** Local delivery returned a real remainder with no eligible space in a live output bus. */
    public boolean stalled(UUID owner, WorkOrder order) {
        return team.equals(owner) && !completed(Task.RESUMED)
            && order != null
            && order.stage() == WorkOrder.Stage.OUTPUT
            && order.remaining() > 0
            && !delivered(order.id)
            && blocked.add(order.id);
    }

    /** Forced removal releases the pending observation. It is not a resumed delivery to the intended bus. */
    public boolean abandon(UUID owner, UUID order) {
        return team.equals(owner) && blocked.remove(order);
    }

    /** Only for an actual flytrap delivery. Partial transfers and canceled batches cannot serve as evidence. */
    public boolean delivery(UUID owner, WorkOrder order) {
        if (!team.equals(owner) || order == null || order.stage() != WorkOrder.Stage.DELIVERED) return false;
        if (delivered(order.id) || (order.rolled() == 0 && blocked.contains(order.id))) return false;
        String id = order.id.toString();
        boolean changed = record(Task.RECOVERY, id);
        if (order.plan.hasOrgan) changed |= record(Task.POLLINATION, id);
        if (order.plan.additives > 0) changed |= record(Task.GARDEN, id);
        if (blocked.contains(order.id)) {
            blocked.clear();
            changed |= record(Task.RESUMED, id);
        }
        return changed;
    }
}
