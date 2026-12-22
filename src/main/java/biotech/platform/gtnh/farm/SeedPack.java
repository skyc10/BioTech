package biotech.platform.gtnh.farm;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.item.ItemStack;

import biotech.integrations.cropsnh.CropEvidence;

/** Eden accepts plain planting items in vanilla slots 0..35. Extra slots can still interfere with nursery naming. */
final class SeedPack {

    private static final int VANILLA_SLOTS = 36;
    private final Map<String, Integer> counts = new HashMap<>();
    private boolean extra;
    private int free;

    private SeedPack() {}

    static SeedPack read(ItemStack[] inventory, int limit) {
        if (inventory == null || inventory.length < VANILLA_SLOTS || limit <= 0) return null;
        SeedPack result = new SeedPack();
        IdentityHashMap<ItemStack, Boolean> seen = new IdentityHashMap<>();
        for (int i = 0; i < inventory.length; i++) {
            ItemStack item = inventory[i];
            if (item == null) {
                if (i < VANILLA_SLOTS) result.free++;
                continue;
            }
            if (item.getItem() == null) return null;
            if (!CropEvidence.seedCarrier(item)) continue;
            if (i >= VANILLA_SLOTS || item.hasTagCompound()) {
                result.extra = true;
                continue;
            }
            if (item.stackSize < 1 || item.stackSize > Math.min(limit, item.getMaxStackSize())
                || seen.put(item, Boolean.TRUE) != null) return null;
            CropEvidence.Sample sample = CropEvidence.sample(item, false);
            if (sample == null || sample.scanned || sample.species == null) result.extra = true;
            else result.counts.merge(sample.species, item.stackSize, Math::addExact);
        }
        return result;
    }

    int count(String species) {
        return counts.getOrDefault(species, 0);
    }

    boolean otherSeeds() {
        return extra || counts.size() > 1;
    }

    int free() {
        return free;
    }
}
