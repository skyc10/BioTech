package biotech.content.plan;

import java.util.UUID;
import java.util.function.BiFunction;

import biotech.core.campaign.Progression.Proof;
import biotech.core.genesis.Genesis;

/** Read-only bridge to the existing first weave. Its tree and ark sections remain assigned to those projects. */
public final class SailPlan {

    public static final String ZONE = "biotech:sky_medusa";

    private SailPlan() {}

    /**
     * Supply the current team's validated ark snapshot, the loom's configured allocations and the team journal's
     * evidence lookup. A receipt authenticates prior work only. It never credits left or right replacement stock.
     */
    public static UUID firstSail(UUID owner, Genesis.Snapshot state, long arkSections, long treeSections,
        BiFunction<UUID, String, Proof> evidence) {
        if (owner == null || state == null
            || state.version != Genesis.VERSION
            || !owner.equals(state.team)
            || arkSections < 1
            || treeSections < 1
            || state.fullSailSections != arkSections
            || state.sequence != 1
            || state.tree != treeSections
            || state.woven < state.tree
            || state.woven - state.tree != arkSections
            || state.activePlan != null
            || state.launch != null
            || evidence == null) return null;
        Proof proof = evidence.apply(owner, Era.UIV.goal);
        return proof != null && Era.UIV.goal.equals(proof.milestone) && Era.UIV.machine.equals(proof.source)
            ? proof.receipt
            : null;
    }
}
