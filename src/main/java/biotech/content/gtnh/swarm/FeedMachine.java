package biotech.content.gtnh.swarm;

import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;

/** Only the stock single-block tools. Use the same registered variants for the operator and the guide. */
public enum FeedMachine {

    BENDER(ItemList.Machine_LV_Bender, ItemList.Machine_MV_Bender, ItemList.Machine_HV_Bender,
        ItemList.Machine_EV_Bender, ItemList.Machine_IV_Bender),
    LATHE(ItemList.Machine_LV_Lathe, ItemList.Machine_MV_Lathe, ItemList.Machine_HV_Lathe, ItemList.Machine_EV_Lathe,
        ItemList.Machine_IV_Lathe);

    private final ItemList[] variants;

    FeedMachine(ItemList... variants) {
        this.variants = variants;
    }

    private ItemStack sample(int tier) {
        if (tier < 1 || tier > variants.length) return null;
        ItemList machine = variants[tier - 1];
        return machine.hasBeenSet() ? machine.get(1) : null;
    }

    public boolean supports(int machineId, int tier, long voltage) {
        ItemStack tool = sample(tier);
        return tool != null && tool.getItemDamage() == machineId && voltage == GTValues.V[tier];
    }

    public ItemStack[] examples() {
        ItemStack[] stacks = new ItemStack[variants.length];
        for (int i = 0; i < stacks.length; i++) stacks[i] = sample(i + 1);
        return stacks;
    }
}
