package biotech.platform.gtnh;

import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import biotech.content.gtnh.PlatinumRecipe;
import biotech.content.gtnh.SifterOrgans;
import biotech.content.plan.SiftingEstimate;
import biotech.core.batch.BatchRules;
import biotech.core.batch.Talent;
import biotech.core.progress.MachineRegistry.Plate;
import biotech.core.symbiosis.OrganRules.Frame;
import biotech.platform.gtnh.persistence.FlytrapLedger;

/** Read the same server mappings as FlytrapProcess. Neither recipe stacks nor player slots escape this check. */
public final class FlytrapSupplies {

    public enum Status {
        READY,
        COMPARE,
        REJECTED,
        UNAVAILABLE,
        REFINED,
        SAMPLE
    }

    public final Status status;
    public final int dust, leaves;
    public final boolean leafAvailable;
    public final SiftingEstimate estimate, growth, efficiency;

    private FlytrapSupplies(Status status) {
        this.status = status;
        dust = leaves = 0;
        leafAvailable = false;
        estimate = growth = efficiency = null;
    }

    /** A null work counter means the powder/leaf inspection. A new sifter starts with a real zero. */
    FlytrapSupplies(ItemStack[] slots, ItemStack input, ItemStack leaf, BatchRules rules, int ticks, long power,
        int maximumPerUnit, Long work) {
        int powder = 0, foliage = 0;
        // The selected hotbar slot is already part of these 36 slots. Exclude armor, cursor and any extensions.
        for (int i = 0; i < 36; i++) {
            ItemStack stack = slots[i];
            if (matches(input, stack)) powder += stack.stackSize;
            else if (matches(leaf, stack)) foliage += stack.stackSize;
        }
        dust = powder;
        leaves = foliage;
        leafAvailable = leaf != null;
        if (work == null) {
            status = Status.READY;
            estimate = new SiftingEstimate(rules, ticks, power, maximumPerUnit, dust, leaves);
            growth = efficiency = null;
        } else {
            status = Status.COMPARE;
            estimate = new SiftingEstimate(rules, ticks, power, maximumPerUnit, dust, leaves, Talent.NONE, work);
            growth = new SiftingEstimate(rules, ticks, power, maximumPerUnit, dust, leaves, Talent.GROWTH, work);
            efficiency = new SiftingEstimate(
                rules,
                ticks,
                power,
                maximumPerUnit,
                dust,
                leaves,
                Talent.EFFICIENCY,
                work);
        }
    }

    /** One full ordinary order on the server's current mapping. No inspection of a particular controller. */
    public static SiftingEstimate firstRun() {
        PlatinumRecipe recipe = BioTech.recipe;
        if (recipe == null || recipe.error != null || BioTech.balance == null) return null;
        BatchRules rules = BioTech.balance.rules;
        return new SiftingEstimate(rules, recipe.ticks, recipe.power, recipe.maximumPerUnit, rules.baseParallel, 0);
    }

    public static FlytrapSupplies read(ItemStack[] slots, int selected) {
        return read(slots, selected, null, null);
    }

    public static FlytrapSupplies read(ItemStack[] slots, int selected, UUID team, FlytrapLedger ledger) {
        PlatinumRecipe recipe = BioTech.recipe;
        ItemStack leaf = BioTech.leaf;
        if (recipe == null || recipe.error != null
            || BioTech.balance == null
            || slots == null
            || slots.length < 36
            || selected < 0
            || selected >= 9) return new FlytrapSupplies(Status.UNAVAILABLE);
        ItemStack sample = slots[selected];
        if (matches(recipe.output, sample)) return new FlytrapSupplies(Status.REFINED);
        Long work = null;
        if (!matches(recipe.input, sample) && !matches(leaf, sample)) {
            if (ledger == null || team == null || sample == null) return new FlytrapSupplies(Status.SAMPLE);
            Frame frame = SifterOrgans.frame(sample);
            if (frame == null) {
                boolean marked = sample.hasTagCompound() && sample.getTagCompound()
                    .hasKey(SifterOrgans.PLATE_KEY);
                return new FlytrapSupplies(marked ? Status.REJECTED : Status.SAMPLE);
            }
            // frame() already validated the physical stack and UUID syntax. A carried name is never evidence.
            NBTTagCompound tag = sample.getTagCompound();
            UUID plate = tag != null && tag.hasKey(SifterOrgans.PLATE_KEY)
                ? UUID.fromString(tag.getString(SifterOrgans.PLATE_KEY))
                : null;
            work = priorWork(ledger, team, frame, plate);
            if (work == null) return new FlytrapSupplies(Status.REJECTED);
        }
        try {
            return new FlytrapSupplies(
                slots,
                recipe.input,
                leaf,
                BioTech.balance.rules,
                recipe.ticks,
                recipe.power,
                recipe.maximumPerUnit,
                work);
        } catch (ArithmeticException overflow) {
            // Do not publish a partial comparison or reset an exhausted history to zero.
            return new FlytrapSupplies(Status.REJECTED);
        }
    }

    /** Only an unmarked sifter starts at zero. A missing history is not a new plate. */
    static Long priorWork(FlytrapLedger ledger, UUID team, Frame frame, UUID id) {
        if (frame == null || team == null
            || ledger == null
            || !ledger.available()
            || !team.equals(ledger.resolve(team))) return null;
        if (id == null) return 0L;
        Plate plate = ledger.detachedSifter(team, id, frame);
        return plate == null ? null : plate.units();
    }

    private static boolean matches(ItemStack expected, ItemStack actual) {
        return expected != null && actual != null
            && expected.isItemEqual(actual)
            && ItemStack.areItemStackTagsEqual(expected, actual)
            && actual.stackSize > 0
            && actual.stackSize <= Math.min(64, actual.getMaxStackSize());
    }
}
