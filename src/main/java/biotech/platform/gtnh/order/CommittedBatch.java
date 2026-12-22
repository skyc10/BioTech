package biotech.platform.gtnh.order;

import static net.minecraftforge.common.util.Constants.NBT.TAG_COMPOUND;

import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import biotech.content.gtnh.FlytrapLimits;
import biotech.content.gtnh.PlatinumRecipe;
import biotech.content.plan.SifterGrowth;
import biotech.core.batch.BatchCalculator;
import biotech.core.batch.BatchPlan;
import biotech.core.batch.WorkOrder;
import biotech.core.progress.MachineRegistry.Plate;

/** Server-side material record for one already charged batch. Never rolls output during save or recovery. */
public final class CommittedBatch {

    private static final int BASE_VERSION = 1;
    private static final int SPEED_VERSION = 2;
    private static final String RECIPE_ID = "biotech:platinum_sifting";

    public final WorkOrder order;
    public final ItemStack input, leaf, output;
    public final UUID plate;
    public final long sequence;
    public final int originalTicks, speedPercent;

    /** Samples are single items. Only the charged quantities are retained for possible refunds. */
    public CommittedBatch(WorkOrder order, ItemStack input, ItemStack leaf, ItemStack output, UUID plate,
        long sequence) {
        this(order, input, leaf, output, plate, sequence, order == null ? 0 : order.plan.ticks, 0);
    }

    /** Freeze both the post-leaf duration and the rate at charge time, before any material leaves the buses. */
    public CommittedBatch(WorkOrder order, ItemStack input, ItemStack leaf, ItemStack output, UUID plate, long sequence,
        int originalTicks, int speedPercent) {
        if (order == null || order.plan.hasOrgan != (plate != null) || (plate == null ? sequence != 0 : sequence < 1)) {
            throw new IllegalArgumentException("Invalid order or plate sequence");
        }
        BatchPlan plan = order.plan;
        if ((plate == null && speedPercent != 0) || plan.ticks != SifterGrowth.duration(originalTicks, speedPercent)) {
            throw new IllegalArgumentException("Invalid charged sifter speed");
        }
        if (plan.parallel > FlytrapLimits.MAX_PARALLEL || plan.additives > FlytrapLimits.MAX_ADDITIVES
            || plan.savingPercent > FlytrapLimits.MAX_SAVING) {
            throw new IllegalArgumentException("Batch exceeds prototype limits");
        }
        this.order = order;
        this.input = copySample(input, plan.units);
        this.leaf = plan.additives == 0 ? null : copySample(leaf, plan.additives);
        this.output = copySample(output, 1);
        this.plate = plate;
        this.sequence = sequence;
        this.originalTicks = originalTicks;
        this.speedPercent = speedPercent;
    }

    /** Earlier batches never acquire a new rate on reload. Any saved increase requires prior delivered work. */
    public boolean matchesSifter(Plate active) {
        if (active == null) return plate == null;
        return active.id.equals(plate) && active.lastSequence() == sequence - 1
            && active.canCredit(order.plan.units)
            && active.units() >= (long) speedPercent * SifterGrowth.UNITS_PER_PERCENT;
    }

    private static ItemStack copySample(ItemStack sample, int count) {
        if (sample == null || sample.getItem() == null || sample.stackSize != 1 || count > sample.getMaxStackSize()) {
            throw new IllegalArgumentException("Invalid item sample or charge");
        }
        ItemStack copy = sample.copy();
        copy.stackSize = count;
        return copy;
    }

    /** Verify before resuming. Old batches keep their own costs when a server adjusts its balance settings. */
    public boolean matches(PlatinumRecipe recipe, ItemStack knownLeaf) {
        if (recipe == null || recipe.error != null) return false;
        return matchesContract(
            recipe.input,
            knownLeaf,
            recipe.output,
            recipe.ticks,
            recipe.power,
            recipe.maximumPerUnit);
    }

    boolean matchesContract(ItemStack raw, ItemStack knownLeaf, ItemStack refined, int ticks, int power,
        int maxPerUnit) {
        if (ticks <= 0 || power <= 0 || maxPerUnit <= 0) {
            return false;
        }
        BatchPlan plan = order.plan;
        if (!same(input, raw, plan.units) || !same(output, refined, 1)
            || (leaf != null && !same(leaf, knownLeaf, plan.additives))) {
            return false;
        }
        // The verified recipe duration is a multiple of 100. Only whole percentages in [1, 100] are legal.
        long scaledTicks = 100L * originalTicks;
        return order.rolled() <= (long) maxPerUnit * plan.units
            && plan.power == BatchCalculator.totalPower(power, plan.units, plan.savingPercent)
            && originalTicks <= ticks
            && (leaf == null ? originalTicks == ticks : scaledTicks % ticks == 0);
    }

    private static boolean same(ItemStack saved, ItemStack sample, int count) {
        return sample != null && sample.stackSize == 1
            && saved.stackSize == count
            && saved.isItemEqual(sample)
            && ItemStack.areItemStackTagsEqual(saved, sample);
    }

    public NBTTagCompound save() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", speedPercent == 0 ? BASE_VERSION : SPEED_VERSION);
        if (speedPercent > 0) {
            tag.setInteger("originalTicks", originalTicks);
            tag.setInteger("speedPercent", speedPercent);
        }
        tag.setString("recipe", RECIPE_ID);
        tag.setString("id", order.id.toString());
        tag.setString("stage", order.stage().id);
        tag.setInteger("progress", order.progress());
        tag.setInteger("rolled", order.rolled());
        tag.setInteger("remaining", order.remaining());
        BatchPlan plan = order.plan;
        tag.setInteger("units", plan.units);
        tag.setInteger("parallel", plan.parallel);
        tag.setInteger("additives", plan.additives);
        tag.setInteger("ticks", plan.ticks);
        tag.setLong("power", plan.power);
        tag.setInteger("saving", plan.savingPercent);
        tag.setString("talent", plan.talent.id);
        tag.setBoolean("hasOrgan", plan.hasOrgan);
        tag.setLong("sequence", sequence);
        if (plate != null) tag.setString("plate", plate.toString());
        tag.setTag("input", ItemStackTag.save(input));
        if (leaf != null) tag.setTag("leaf", ItemStackTag.save(leaf));
        tag.setTag("output", ItemStackTag.save(output));
        return tag;
    }

    /** The caller keeps the original tag on failure and checks the live recipe via matches before use. */
    public static CommittedBatch load(NBTTagCompound tag) {
        int version = tag == null ? 0 : tag.getInteger("version");
        if ((version != BASE_VERSION && version != SPEED_VERSION) || !RECIPE_ID.equals(tag.getString("recipe"))) {
            throw new IllegalArgumentException("Unknown order version or recipe");
        }
        BatchPlan plan = BatchPlan.restore(
            tag.getInteger("units"),
            tag.getInteger("parallel"),
            tag.getInteger("additives"),
            tag.getInteger("ticks"),
            tag.getLong("power"),
            tag.getInteger("saving"),
            tag.getString("talent"),
            tag.getBoolean("hasOrgan"));
        WorkOrder order = WorkOrder.restore(
            UUID.fromString(tag.getString("id")),
            plan,
            tag.getInteger("rolled"),
            tag.getInteger("progress"),
            tag.getInteger("remaining"),
            tag.getString("stage"));
        CommittedBatch batch = new CommittedBatch(
            order,
            readSample(tag, "input", plan.units),
            plan.additives == 0 ? null : readSample(tag, "leaf", plan.additives),
            readSample(tag, "output", 1),
            plan.hasOrgan ? UUID.fromString(tag.getString("plate")) : null,
            tag.getLong("sequence"),
            version == BASE_VERSION ? plan.ticks : tag.getInteger("originalTicks"),
            version == BASE_VERSION ? 0 : tag.getInteger("speedPercent"));
        // Numeric NBT getters accept other types and default missing values to zero. Require exact typed round-trip,
        // including zero-valued fields and optional keys, so a newer or corrupt record is never silently rewritten.
        if (!tag.equals(batch.save())) {
            throw new IllegalArgumentException("Incomplete, mistyped or unexpected order fields");
        }
        return batch;
    }

    private static ItemStack readSample(NBTTagCompound tag, String key, int count) {
        if (!tag.hasKey(key, TAG_COMPOUND)) {
            throw new IllegalArgumentException("Missing batch item: " + key);
        }
        ItemStack stack = ItemStackTag.load(tag.getCompoundTag(key));
        if (stack.stackSize != count) {
            throw new IllegalArgumentException("Wrong saved quantity: " + key);
        }
        stack.stackSize = 1;
        return stack;
    }
}
