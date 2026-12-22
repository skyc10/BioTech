package biotech.platform.gtnh.lunar;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

/** Reserve only normal backpack and hotbar slots. No merging, dropping, offhand access or refilling containers. */
final class LunarPack {

    static final int SIZE = 36;
    private final ItemStack[] slots;
    private final ItemStack[] before = new ItemStack[SIZE];
    private final ItemStack[] after = new ItemStack[SIZE];
    private final boolean[] reserved = new boolean[SIZE];
    private final int hand;
    private boolean keepHand;

    LunarPack(ItemStack[] slots, int hand) {
        this.slots = slots;
        this.hand = hand;
    }

    private boolean matches(int index, ItemStack sample) {
        ItemStack actual = slots[index];
        return !reserved[index] && sample != null
            && sample.getItem() != null
            && sample.stackSize == 1
            && actual != null
            && actual.stackSize > 0
            && actual.stackSize <= Math.min(64, actual.getMaxStackSize())
            && sample.isItemEqual(actual)
            && ItemStack.areItemStackTagsEqual(sample, actual);
    }

    boolean held(ItemStack sample) {
        return matches(hand, sample);
    }

    boolean spendHeld(ItemStack sample) {
        return spendAt(hand, sample);
    }

    boolean spendAt(int hotbar, ItemStack sample) {
        if (hotbar < 0 || hotbar >= 9 || !matches(hotbar, sample)) return false;
        consume(hotbar);
        return true;
    }

    boolean showHeld(ItemStack sample) {
        if (!held(sample)) return false;
        before[hand] = slots[hand].copy();
        keepHand = true;
        reserved[hand] = true;
        return true;
    }

    boolean spend(ItemStack sample) {
        for (int i = 0; i < SIZE; i++) {
            if (matches(i, sample)) {
                consume(i);
                return true;
            }
        }
        return false;
    }

    private void consume(int index) {
        before[index] = slots[index].copy();
        reserved[index] = true;
        if (before[index].stackSize > 1) {
            after[index] = before[index].copy();
            after[index].stackSize--;
        }
    }

    boolean water() {
        ItemStack full = new ItemStack(Items.water_bucket);
        for (int i = 0; i < SIZE; i++) {
            if (!matches(i, full) || slots[i].stackSize != 1) continue;
            consume(i);
            after[i] = new ItemStack(Items.bucket);
            return true;
        }
        return false;
    }

    boolean give(ItemStack output) {
        return give(output, 1);
    }

    /** Propagation uses one new slot for a complete bed. Never enlarge a team-stamped single item. */
    boolean give(ItemStack output, int count) {
        if (output == null || output.stackSize != 1
            || output.getItem() == null
            || count < 1
            || count > Math.min(64, output.getMaxStackSize())) return false;
        for (int i = 0; i < SIZE; i++) {
            if (slots[i] != null || reserved[i]) continue;
            reserved[i] = true;
            after[i] = output.copy();
            after[i].stackSize = count;
            return true;
        }
        return false;
    }

    boolean current(ItemStack[] current, int selected) {
        if (current != slots || selected != hand) return false;
        for (int i = 0; i < SIZE; i++) {
            if (reserved[i] && !ItemStack.areItemStacksEqual(slots[i], before[i])) return false;
        }
        return true;
    }

    void apply() {
        // A displayed sample is read-only. Never restore a cached reference over an equal replacement stack.
        for (int i = 0; i < SIZE; i++) if (reserved[i] && (!keepHand || i != hand)) slots[i] = after[i];
    }
}
