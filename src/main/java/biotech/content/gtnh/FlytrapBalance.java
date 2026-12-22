package biotech.content.gtnh;

import static biotech.content.gtnh.FlytrapLimits.MAX_ADDITIVES;
import static biotech.content.gtnh.FlytrapLimits.MAX_PARALLEL;
import static biotech.content.gtnh.FlytrapLimits.MAX_SAVING;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

import biotech.core.batch.BatchRules;

/** Server-owned trial settings. The controller snapshots the costs of each charged order. */
public final class FlytrapBalance {

    public final BatchRules rules;
    public final int capacity;
    public final int talentCost;
    public final int epCost;
    public final int epReward;

    public FlytrapBalance(File file) {
        Configuration c = new Configuration(file);
        c.load();
        int base = c.getInt("baseParallel", "flytrap", 4, 1, MAX_PARALLEL, "Ordinary units per batch.");
        int growth = c.getInt("growthParallel", "flytrap", 6, base, MAX_PARALLEL, "Units with Growth selected.");
        rules = new BatchRules(
            base,
            growth,
            c.getInt("leaves", "flytrap", 1, 1, MAX_ADDITIVES, "Leaves per boosted batch."),
            c.getInt("durationPercent", "flytrap", 80, 1, 100, "Boosted processing time as a percentage."),
            c.getInt("sifterSaving", "flytrap", 10, 0, MAX_SAVING, "Organ power reduction, percent."),
            c.getInt("efficiencySaving", "flytrap", 20, 0, MAX_SAVING, "Efficiency power reduction, percent."),
            c.getInt("maxSaving", "flytrap", 30, 0, MAX_SAVING, "Combined power reduction cap, percent."));
        capacity = c.getInt("capacity", "talents", 10, 1, 100, "EV expression capacity.");
        talentCost = c.getInt("expressionCost", "talents", 6, 1, capacity, "Expression cost of one main talent.");
        epReward = c.getInt("milestoneEP", "talents", 1, 1, 100, "Award per distinct team milestone.");
        epCost = c.getInt("learnEP", "talents", 1, 1, epReward, "One-time learning cost per talent.");
        if (c.hasChanged()) c.save();
    }
}
