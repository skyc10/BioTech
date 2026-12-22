package biotech.platform.gtnh.ark;

import net.minecraft.item.ItemStack;

/** Stage only the exact vanilla inventory slots used by one server action. Never spill output into the world. */
final class ArkPack {

    static final int SIZE = 36;
    private final ItemStack[] slots;
    private final int hand;
    private final boolean[] used = new boolean[SIZE];
    private final ItemStack[] before = new ItemStack[SIZE];
    private final ItemStack[] after = new ItemStack[SIZE];

    ArkPack(ItemStack[] slots, int hand) {
        this.slots = slots;
        this.hand = hand;
    }

    private void replace(int slot, ItemStack result) {
        used[slot] = true;
        before[slot] = ItemStack.copyItemStack(slots[slot]);
        after[slot] = ItemStack.copyItemStack(result);
    }

    private void spend(int slot, int quantity) {
        ItemStack remaining = slots[slot].copy();
        remaining.stackSize -= quantity;
        replace(slot, remaining.stackSize == 0 ? null : remaining);
    }

    boolean held(ItemStack sample) {
        ItemStack value = slots[hand];
        return sample != null && sample.getItem() != null
            && sample.stackSize == 1
            && value != null
            && value.stackSize > 0
            && value.stackSize <= Math.min(value.getMaxStackSize(), 64)
            && value.isItemEqual(sample)
            && ItemStack.areItemStackTagsEqual(sample, value);
    }

    boolean useHeld(ItemStack sample, ItemStack output) {
        if (used[hand] || !held(sample)) return false;
        if (output == null) {
            spend(hand, 1);
            return true;
        }
        if (output.getItem() == null || output.stackSize != 1) return false;
        if (slots[hand].stackSize == 1) {
            replace(hand, output);
            return true;
        }
        for (int i = 0; i < SIZE; i++) {
            if (slots[i] == null && !used[i]) {
                spend(hand, 1);
                replace(i, output);
                return true;
            }
        }
        return false;
    }

    boolean wires(ItemStack sample, int needed) {
        if (sample == null || sample.getItem() == null || sample.stackSize != 1 || needed <= 0) return false;
        for (int i = 0; i < SIZE && needed > 0; i++) {
            ItemStack actual = slots[i];
            if (used[i] || i == hand
                || actual == null
                || actual.stackSize <= 0
                || actual.stackSize > Math.min(64, actual.getMaxStackSize())
                || !actual.isItemEqual(sample)
                || !ItemStack.areItemStackTagsEqual(actual, sample)) continue;
            int amount = Math.min(needed, actual.stackSize);
            spend(i, amount);
            needed -= amount;
        }
        return needed == 0;
    }

    boolean valid(ItemStack[] current, int selected) {
        if (current != slots || hand != selected) return false;
        for (int i = 0; i < SIZE; i++) {
            if (used[i] && !ItemStack.areItemStacksEqual(slots[i], before[i])) return false;
        }
        return true;
    }

    void commit() {
        for (int i = 0; i < SIZE; i++) {
            if (used[i]) slots[i] = after[i];
        }
    }
}
