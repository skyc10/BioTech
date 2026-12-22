package biotech.integrations.cropsnh;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.interfaces.IItemContainer;

/** Optional CropsNH 2.0.143 mapping. A missing or changed crop leaves ordinary batches available. */
public final class Platina {

    private Platina() {}

    public static ItemStack findLeaf() {
        if (!Loader.isModLoaded("cropsnh")) return null;
        Item item = GameRegistry.findItem("cropsnh", "materialLeaf");
        if (item == null) return null;
        try {
            // Verify variant 12 against the registered API entry without a hard dependency on CropsNH.
            Object entry = Class.forName("com.gtnewhorizon.cropsnh.api.CropsNHItemList")
                .getField("platinaLeaf")
                .get(null);
            if (!(entry instanceof IItemContainer)) return null;
            IItemContainer leaf = (IItemContainer) entry;
            if (!leaf.hasBeenSet()) return null;
            ItemStack actual = leaf.get(1);
            return ItemStack.areItemStacksEqual(new ItemStack(item, 1, 12), actual) ? actual : null;
        } catch (ReflectiveOperationException | LinkageError incompatible) {
            return null;
        }
    }
}
