package biotech.integrations.nei.client;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import biotech.content.plan.Era;
import biotech.content.plan.ProjectCatalog;
import biotech.content.plan.WorkshopPaths;
import biotech.content.plan.WorkshopPaths.Path;
import biotech.platform.gtnh.Works;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Bind the portable route list once, after item registration. Never lend NEI a shared mutable stack. */
@SideOnly(Side.CLIENT)
final class PathDevices {

    private final Map<Item, Map<Integer, String>> keys = new IdentityHashMap<>();
    private final Map<String, ItemStack> samples = new HashMap<>();
    private final Map<String, String> tiers = new HashMap<>();

    PathDevices(ProjectCatalog catalog) {
        for (Path path : WorkshopPaths.ALL) {
            for (String id : path.devices) {
                if (samples.containsKey(id)) continue;
                ItemStack sample = Works.device(id);
                if (sample == null || sample.getItem() == null) continue;
                samples.put(id, sample.copy());
                keys.computeIfAbsent(sample.getItem(), ignored -> new HashMap<>())
                    .put(sample.getItemDamage(), id);
                ProjectCatalog.Part part = catalog.part("biotech:" + id);
                if (part != null && part.era != null) tiers.put(id, part.era.label);
            }
        }
        // Main-route milestones include controllers that are not palette variants.
        for (Era era : Era.values()) tiers.put(era.machine.substring("biotech:".length()), era.label);
    }

    ItemStack copy(String id) {
        return ItemStack.copyItemStack(samples.get(id));
    }

    String key(ItemStack input) {
        ItemStack sample = Works.device(input);
        if (sample == null) return null;
        Map<Integer, String> variants = keys.get(sample.getItem());
        return variants == null ? null : variants.get(sample.getItemDamage());
    }

    /** Independent controllers can encode a facing in block metadata. Their inventory form is always variant 0. */
    ItemStack target(Block block, int meta) {
        Item item = Item.getItemFromBlock(block);
        if (item == null || (!(block instanceof Works) && !keys.containsKey(item))) return null;
        return copy(key(new ItemStack(item, 1, block instanceof Works ? meta : 0)));
    }

    String tier(String id) {
        return tiers.getOrDefault(id, "");
    }

    boolean available(Path path) {
        return samples.keySet()
            .containsAll(path.devices);
    }
}
