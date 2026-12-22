package biotech.platform.gtnh.archipelago;

import static biotech.content.gtnh.archipelago.PearlRecipes.KIT;
import static net.minecraftforge.common.util.Constants.NBT.TAG_INT;

import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;

import biotech.content.gtnh.archipelago.PearlRecipes;
import biotech.core.industry.IndustryLedger;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.platform.gtnh.order.ItemStackTag;

/** One single-use edit of ordinary backpack slots. No drops, intermediate inventories or persistent claim tickets. */
final class PearlPack {

    enum Status {
        HINT,
        LEFT,
        RIGHT,
        FRAMES,
        FULL,
        INVALID,
        PACKED,
        UNPACKED
    }

    private static final int SIZE = 36;
    private static final int VERSION = 1;
    private static final String MANIFEST = "biotech:sail_refit_kit";
    private static final Resource[] PARTS = { KIT.left, KIT.right, KIT.brace, KIT.brace };

    final Status status;
    private final ItemStack[] slots, after;
    private final ItemStack[] before = new ItemStack[SIZE];
    private final boolean[] touched = new boolean[SIZE];
    private final int hand;
    private final ItemStack[] samples;
    private boolean closed;

    PearlPack(ItemStack[] slots, int selected, ItemStack frame) {
        this.slots = slots;
        hand = selected;
        after = Arrays.copyOf(slots, SIZE);
        samples = new ItemStack[] { PearlRecipes.sail(false), PearlRecipes.sail(true), frame, frame };
        status = prepare();
    }

    private Status prepare() {
        if (slots.length < SIZE || hand < 0
            || hand >= 9
            || KIT.braces != PARTS.length - 2
            || !legal(samples[2])
            || samples[2].stackSize != 1) return Status.INVALID;
        ItemStack held = after[hand];
        if (held == null) return Status.HINT;
        try {
            if (held.getItem() == PearlRecipes.shell()
                .getItem()) return open(held);
            if (!held.isItemEqual(samples[0]) && !held.isItemEqual(samples[1])) return Status.HINT;
            if (!legal(held)) return Status.INVALID;
            return pack();
        } catch (IllegalArgumentException | IOException invalid) {
            return Status.INVALID;
        }
    }

    private static boolean legal(ItemStack stack) {
        return stack != null && stack.getItem() != null
            && stack.stackSize > 0
            && stack.stackSize <= Math.min(64, stack.getMaxStackSize());
    }

    private void replace(int index, ItemStack next) {
        if (!touched[index]) {
            touched[index] = true;
            before[index] = ItemStack.copyItemStack(slots[index]);
        }
        after[index] = next;
    }

    /** Prefer the held panel over other copies, including differently named surplus in earlier slots. */
    private ItemStack take(ItemStack sample) {
        for (int offset = 0; offset < SIZE; offset++) {
            int index = (hand + offset) % SIZE;
            ItemStack actual = after[index];
            if (actual == null || !sample.isItemEqual(actual) || !legal(actual)) continue;
            ItemStack rest = actual.copy();
            ItemStack unit = rest.splitStack(1);
            replace(index, rest.stackSize == 0 ? null : rest);
            return unit;
        }
        return null;
    }

    /** Every deposit is a single physical piece. Combine only equal tags and exact metadata. */
    private boolean place(ItemStack unit) {
        int empty = -1;
        for (int offset = 0; offset < SIZE; offset++) {
            int index = (hand + offset) % SIZE;
            ItemStack current = after[index];
            if (current == null) {
                if (empty < 0) empty = index;
            } else if (current.isItemEqual(unit) && ItemStack.areItemStackTagsEqual(current, unit)
                && current.stackSize > 0
                && current.stackSize < Math.min(64, unit.getMaxStackSize())) {
                    ItemStack merged = current.copy();
                    merged.stackSize++;
                    replace(index, merged);
                    return true;
                }
        }
        if (empty < 0) return false;
        replace(empty, unit);
        return true;
    }

    /** Fixed slots and stable logical keys distinguish both sides and preserve two independently named frames. */
    private static String field(int index) {
        return PARTS[index].id + "/" + index;
    }

    private Status pack() throws IOException {
        IndustryLedger measured = new IndustryLedger(1);
        NBTTagCompound manifest = new NBTTagCompound();
        manifest.setInteger("version", VERSION);
        for (int i = 0; i < PARTS.length; i++) {
            ItemStack actual = take(samples[i]);
            if (actual == null) continue;
            manifest.setTag(field(i), ItemStackTag.save(actual));
            measured.supply(PARTS[i], actual.stackSize);
        }
        Map<Resource, Long> missing = KIT.missing(measured);
        if (missing.containsKey(KIT.left)) return Status.LEFT;
        if (missing.containsKey(KIT.right)) return Status.RIGHT;
        if (!missing.isEmpty()) return Status.FRAMES;
        ItemStack result = PearlRecipes.shell();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag(MANIFEST, manifest);
        // The 1.7.10 slot packet uses a signed short for the compressed item tag.
        if (CompressedStreamTools.compress(tag).length > Short.MAX_VALUE) return Status.INVALID;
        result.setTagCompound(tag);
        if (!place(result)) return Status.FULL;
        // The local ledger measures only the selected real items. The physical kit is the sole durable receipt.
        return KIT.handover(measured, UUID.randomUUID(), true, true) == IndustryLedger.Result.OK ? Status.PACKED
            : Status.INVALID;
    }

    /** Use the identical versioned manifest checks for the dock and the player's unpack operation. */
    static boolean complete(ItemStack kit, ItemStack frame) {
        try {
            return contents(kit, frame) != null;
        } catch (IllegalArgumentException unknown) {
            return false;
        }
    }

    private static ItemStack[] contents(ItemStack kit, ItemStack frame) {
        if (kit == null || !kit.isItemEqual(PearlRecipes.shell())
            || kit.stackSize != 1
            || !kit.hasTagCompound()
            || KIT.braces != PARTS.length - 2
            || !legal(frame)
            || frame.stackSize != 1) return null;
        NBTTagCompound manifest = kit.getTagCompound()
            .getCompoundTag(MANIFEST);
        if (!manifest.hasKey("version", TAG_INT) || manifest.getInteger("version") != VERSION
            || manifest.func_150296_c()
                .size() != PARTS.length + 1)
            return null;
        ItemStack[] parts = { PearlRecipes.sail(false), PearlRecipes.sail(true), frame, frame };
        for (int i = 0; i < PARTS.length; i++) {
            ItemStack actual = ItemStackTag.load(manifest.getCompoundTag(field(i)));
            if (!parts[i].isItemEqual(actual) || actual.stackSize != 1) return null;
            parts[i] = actual;
        }
        return parts;
    }

    private Status open(ItemStack held) {
        ItemStack[] parts = contents(held, samples[2]);
        if (parts == null) return Status.INVALID;
        replace(hand, null);
        for (ItemStack actual : parts) if (!place(actual)) return Status.FULL;
        return Status.UNPACKED;
    }

    /** Recheck after the last permission or recipe callback. No external code runs between the slot writes. */
    boolean commit(ItemStack[] current, int selected) {
        if (closed || status != Status.PACKED && status != Status.UNPACKED) return false;
        closed = true;
        if (slots != current || hand != selected) return false;
        for (int i = 0; i < SIZE; i++) {
            if (touched[i] && !ItemStack.areItemStacksEqual(slots[i], before[i])) return false;
        }
        for (int i = 0; i < SIZE; i++) if (touched[i]) slots[i] = after[i];
        return true;
    }
}
