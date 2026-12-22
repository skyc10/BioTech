package biotech.platform.gtnh.fabrication;

import net.minecraft.item.ItemStack;

import biotech.content.gtnh.fabrication.FabricationKit;

/** A plain sample must stay in the last hotbar slot. An equal replacement needs fresh approval. */
final class ShiftSample {

    private static final int SLOT = 8;
    private final ItemStack original, expected;

    private ShiftSample(ItemStack original) {
        this.original = original;
        expected = ItemStack.copyItemStack(original);
    }

    static ShiftSample pin(ItemStack[] inventory, boolean required) {
        if (!required) return new ShiftSample(null);
        if (inventory == null || inventory.length <= SLOT || !FabricationKit.plain(inventory[SLOT])) return null;
        return new ShiftSample(inventory[SLOT]);
    }

    ItemStack sample() {
        return ItemStack.copyItemStack(expected);
    }

    boolean current(ItemStack[] inventory) {
        return original == null || inventory != null && inventory.length > SLOT
            && inventory[SLOT] == original
            && ItemStack.areItemStacksEqual(expected, original);
    }
}
