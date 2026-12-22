package biotech.platform.gtnh.story;

import java.util.EnumSet;
import java.util.UUID;

import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.gtnh.lunar.LunarProgram;
import biotech.content.plan.Era;
import biotech.content.plan.story.EvePath.Project;
import biotech.content.plan.story.EvePath.State;
import biotech.core.campaign.Progression.Proof;
import biotech.core.planet.PlanetArchive;
import biotech.platform.gtnh.lunar.LunarTrial;
import biotech.platform.gtnh.lunar.LunarTrial.Progress;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.persistence.ProjectWorld;
import biotech.platform.gtnh.planet.PlanetData;

/** Project milestones must follow one paid branch even when an older team's journal has earlier firsts. */
public final class PathProgress {

    private PathProgress() {}

    public static State read(World world, UUID team, FlytrapLedger ledger) {
        if (world == null || world.isRemote
            || team == null
            || ledger == null
            || !ledger.available()
            || !team.equals(ledger.resolve(team))) return State.unavailable();
        UUID owner = ledger.projectOwner(team);
        WorldServer clock = DimensionManager.getWorld(0);
        if (owner == null || clock == null) return State.unavailable();
        long now = clock.getTotalWorldTime();
        EnumSet<Era> verified = EnumSet.noneOf(Era.class);
        for (Era tier : EnumSet.range(Era.ULV, Era.UV)) {
            if (ledger.evidence(team, tier.goal) != null) verified.add(tier);
        }
        boolean paid = false;
        for (Era tier : EnumSet.range(Era.UHV, Era.MAX)) {
            Proof proof = ledger.projectEvidence(team, tier);
            if (proof == null) {
                if (ledger.evidence(team, tier.goal) != null) return State.unavailable();
                continue;
            }
            if (!tier.machine.equals(proof.source) || proof.at > now) return State.unavailable();
            verified.add(tier);
            paid = true;
        }
        ProjectWorld.Record record = ProjectWorld.project(world, team, false);
        if (record == null) {
            // An unstarted project also lacks a slot. With no receipt, ask the array to check before paying.
            return paid || !team.equals(owner) ? State.unavailable() : new State(verified, Project.UNCHECKED, false);
        }
        PlanetData planet = record.lunar();
        Progress progress = LunarTrial.progress(planet, owner);
        if (progress == null) return State.unavailable();
        PlanetArchive archive = planet.archive();
        for (PlanetArchive.Event event : archive.history()) if (event.at > now) return State.unavailable();
        boolean away = archive.home() != null && !archive.home()
            .equals(LunarProgram.SITE + world.provider.dimensionId);
        Project project = Project.NORMAL;
        if (progress == Progress.VISITED) project = Project.SURVEYED;
        if (progress == Progress.STUDIED) project = Project.STUDIED;
        if (verified.contains(Era.UIV) && !verified.contains(Era.UXV)) {
            if (record.hasHarbour()) project = Project.HARBOUR;
            // ProjectWorld checked the existing ark and its six leases before returning this paid branch.
            else if (verified.contains(Era.UMV) && record.ark(ArkRecipes.SECTIONS)
                .value()
                .snapshot().activePlan == null) project = Project.REBOOK;
        }
        return new State(verified, project, away);
    }
}
