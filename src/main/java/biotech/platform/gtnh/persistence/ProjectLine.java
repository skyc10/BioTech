package biotech.platform.gtnh.persistence;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.plan.Era;
import biotech.core.campaign.Progression;
import biotech.core.campaign.Progression.Proof;
import biotech.core.genesis.Genesis.Snapshot;
import biotech.core.genesis.Universe;
import biotech.platform.gtnh.ark.ArkStation;
import biotech.platform.gtnh.lunar.LunarTrial;
import biotech.platform.gtnh.planet.PlanetData;

/**
 * The one payable branch of a team's lunar and ark history. Firsts may come from different branches after a
 * merger. Keep references into the journal, never a copy of the balance, launch, recipient or an item stamp.
 */
final class ProjectLine {

    enum Phase {
        INVALID,
        EMPTY,
        VISITED,
        STUDIED,
        DELIVERED,
        REBUILT,
        WOVEN,
        REHEARSED,
        RESERVED,
        LAUNCHED,
        CREATED,
        COMPLETE,
        OPENED,
        REPLIED
    }

    private static final EnumSet<Era> STEPS = EnumSet.range(Era.UHV, Era.MAX);
    final UUID owner;
    private final Map<Era, Proof> receipts = new EnumMap<>(Era.class);

    ProjectLine(UUID owner) {
        this.owner = owner;
    }

    static ProjectLine original(Progression story) {
        // V1/V2 journals did not identify the active branch of overlapping late projects. Never mix their firsts.
        for (Proof retired : story.superseded()) {
            for (Era step : STEPS) if (step.goal.equals(retired.milestone)) return new ProjectLine(null);
        }
        ProjectLine line = new ProjectLine(story.team());
        for (Era step : STEPS) line.note(step, story.proof(step.goal));
        return line;
    }

    void note(Era step, Proof proof) {
        if (owner != null && STEPS.contains(step) && proof != null) receipts.putIfAbsent(step, proof);
    }

    Proof proof(Era step) {
        return receipts.get(step);
    }

    NBTTagCompound write() {
        NBTTagCompound tag = new NBTTagCompound();
        if (owner == null) tag.setBoolean("frozen", true);
        else tag.setString("owner", owner.toString());
        receipts.forEach((step, proof) -> tag.setString(step.goal, proof.receipt.toString()));
        return tag;
    }

    /** The second world file independently records which branch won, including only receipts paid at the merger. */
    NBTTagCompound handoff(UUID surviving) {
        NBTTagCompound tag = write();
        tag.setInteger("version", 1);
        tag.setString("active", surviving.toString());
        tag.setInteger("count", receipts.size());
        return tag;
    }

    boolean matches(UUID surviving, NBTTagCompound saved) {
        int count = saved.getInteger("count");
        if (owner == null || count < 0 || count > receipts.size()) return false;
        NBTTagCompound expected = handoff(surviving);
        expected.setInteger("count", count);
        int index = 0;
        for (Era step : STEPS) if (index++ >= count) expected.removeTag(step.goal);
        return expected.equals(saved);
    }

    static ProjectLine read(NBTTagCompound tag, Progression story) {
        if (tag.getBoolean("frozen")) return new ProjectLine(null);
        ProjectLine line = new ProjectLine(UUID.fromString(tag.getString("owner")));
        for (Era era : STEPS) {
            Proof first = story.proof(era.goal);
            if (first == null) continue;
            String selected = tag.getString(era.goal);
            if (first.receipt.toString()
                .equals(selected)) line.note(era, first);
            else {
                for (Proof other : story.superseded()) {
                    if (era.goal.equals(other.milestone) && other.receipt.toString()
                        .equals(selected)) line.note(era, other);
                }
                if (line.proof(era) == null) throw new IllegalArgumentException("Unproven project receipt");
            }
        }
        // TeamJournal checks the canonical encoding, including unknown fields and extra receipt IDs.
        return line;
    }

    /** A later payment cannot stand in for a missing earlier one. Observe the actual archive before charging. */
    Phase phase(PlanetData planet, Snapshot ark) {
        if (owner == null) return Phase.INVALID;
        boolean gap = false;
        for (Era step : STEPS) {
            Proof proof = proof(step);
            if (proof == null) gap = true;
            else if (gap || !step.machine.equals(proof.source)) return Phase.INVALID;
        }
        LunarTrial.Progress lunar = LunarTrial.progress(planet, owner);
        if (lunar == null || (lunar == LunarTrial.Progress.DELIVERED) != (proof(Era.UHV) != null)) return Phase.INVALID;
        if (ark != null && (!owner.equals(ark.team) || ark.fullSailSections != ArkRecipes.SECTIONS))
            return Phase.INVALID;
        if (proof(Era.UIV) == null) {
            if (ark != null && (ark.sequence != 0 || !ark.modules.isEmpty() || !ark.cancelled.isEmpty()))
                return Phase.INVALID;
            if (proof(Era.UEV) != null) return Phase.REBUILT;
            if (proof(Era.UHV) != null) return Phase.DELIVERED;
            if (lunar == LunarTrial.Progress.STUDIED) return Phase.STUDIED;
            return lunar == LunarTrial.Progress.VISITED ? Phase.VISITED : Phase.EMPTY;
        }
        if (ark == null || ark.sequence != 1
            || ark.tree != ArkRecipes.TREE_SECTIONS
            || ark.woven != ark.tree + ArkRecipes.SECTIONS) return Phase.INVALID;
        Proof rehearsal = proof(Era.UMV);
        if (rehearsal == null) return ark.modules.isEmpty() && ark.cancelled.isEmpty() ? Phase.WOVEN : Phase.INVALID;
        // A cancelled first rehearsal stays spent when a later plan launches.
        if (!rehearsal.receipt.equals(ark.activePlan) && !rehearsal.receipt.equals(ark.launch)
            && !ark.cancelled.contains(rehearsal.receipt)) return Phase.INVALID;
        if (ark.launch == null) {
            if (proof(Era.UXV) != null) return Phase.INVALID;
            if (ark.activePlan != null) return Phase.RESERVED;
            return ark.modules.isEmpty() ? Phase.REHEARSED : Phase.INVALID;
        }
        if (proof(Era.UXV) == null || !ArkStation.ignition(ark.launch)
            .equals(proof(Era.UXV).receipt)
            || !ark.civilization.homeKey.equals(
                planet.archive()
                    .home())
            || !ArkRecipes.DESTINATION.equals(ark.civilization.destinationKey)) return Phase.INVALID;
        Universe universe = ark.universe;
        if (universe == null) return proof(Era.MAX) == null ? Phase.LAUNCHED : Phase.INVALID;
        if (proof(Era.MAX) == null || !universe.id.equals(proof(Era.MAX).receipt)) return Phase.INVALID;
        if (universe.replied) return Phase.REPLIED;
        if (universe.opened) return Phase.OPENED;
        return universe.work == universe.cost.total ? Phase.COMPLETE : Phase.CREATED;
    }
}
