package biotech.content.gtnh.street;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

import biotech.core.industry.street.CargoOrder;
import biotech.core.industry.street.CargoOrder.Goods;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Mods;

/** Exact item and metadata only. Equivalent ore names and renamed samples do not authorize a shipment. */
public final class CargoItems {

    public static final String WHARF = "tide_wharf", EYE = "watch_eye";

    private CargoItems() {}

    public static ItemStack sample(Goods goods, ItemStack window) {
        switch (goods) {
            case GLASS:
                return new ItemStack(Blocks.glass);
            case REINFORCED:
                return ItemList.ReinforcedGlass.hasBeenSet() ? ItemList.ReinforcedGlass.get(1) : null;
            case PLATE:
                return GameRegistry.findItemStack(Mods.NewHorizonsCoreMod.ID, "ReinforcedGlassPlate", 1);
            case WINDOW:
                return ItemStack.copyItemStack(window);
            default:
                throw new IllegalArgumentException("Invalid freight type");
        }
    }

    public static boolean matches(ItemStack stack, ItemStack sample) {
        return stack != null && sample != null
            && stack.getItem() != null
            && sample.getItem() == stack.getItem()
            && sample.getItemDamage() == stack.getItemDamage()
            && sample.stackSize == 1
            && !sample.hasTagCompound()
            && !stack.hasTagCompound()
            && stack.stackSize > 0
            && stack.stackSize <= Math.min(stack.getMaxStackSize(), CargoOrder.LIMIT);
    }

    public static Goods select(ItemStack stack, ItemStack window) {
        for (Goods goods : Goods.values()) if (matches(stack, sample(goods, window))) return goods;
        return null;
    }
}
