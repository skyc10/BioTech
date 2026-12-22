package biotech.platform.gtnh.farm;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;

import biotech.integrations.cropsnh.CropEvidence;
import biotech.integrations.cropsnh.CropEvidence.Sample;
import biotech.platform.gtnh.farm.NurseryView.Group;

/** One server-side inspection of the player's main inventory. No atlas, research or farm orders are touched. */
public final class Nursery {

    private Nursery() {}

    public static NurseryView inspect(ItemStack[] mainInventory) {
        return inspect(mainInventory, 0);
    }

    /** Naming requires every candidate seed stack to be identifiable and physically valid. */
    static NurseryView inspect(ItemStack[] mainInventory, int slotLimit) {
        Map<Sample, Long> counts = new LinkedHashMap<>();
        Map<ItemStack, Boolean> seen = slotLimit > 0 ? new IdentityHashMap<>() : null;
        long unscanned = 0;
        for (ItemStack stack : mainInventory) {
            Sample sample = CropEvidence.sample(stack, slotLimit == 0);
            if (seen != null && CropEvidence.seedCarrier(stack)
                && (sample == null || stack.stackSize > slotLimit
                    || stack.stackSize > stack.getMaxStackSize()
                    || seen.put(stack, Boolean.TRUE) != null)) {
                return null;
            }
            if (sample == null) continue;
            if (sample.species == null) unscanned = Math.addExact(unscanned, stack.stackSize);
            else counts.merge(sample, (long) stack.stackSize, Math::addExact);
        }
        List<Group> groups = new ArrayList<>();
        counts.forEach(
            (seed, count) -> groups.add(new Group(seed.species, seed.scanned, seed.gr, seed.ga, seed.re, count)));
        return new NurseryView(groups, unscanned);
    }
}
