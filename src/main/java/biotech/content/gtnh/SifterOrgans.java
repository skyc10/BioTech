package biotech.content.gtnh;

import static net.minecraftforge.common.util.Constants.NBT.TAG_BYTE;
import static net.minecraftforge.common.util.Constants.NBT.TAG_COMPOUND;
import static net.minecraftforge.common.util.Constants.NBT.TAG_INT;
import static net.minecraftforge.common.util.Constants.NBT.TAG_STRING;

import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatAllowedCharacters;

import biotech.core.symbiosis.OrganRules.Frame;
import gregtech.api.enums.ItemList;

/** Only the four ordinary LV through EV sifting machines may occupy the prototype's organ slot. */
public final class SifterOrgans {

    public static final String PLATE_KEY = "biotech:plate";

    private static final ItemList[] SIFTERS = { ItemList.Machine_LV_Sifter, ItemList.Machine_MV_Sifter,
        ItemList.Machine_HV_Sifter, ItemList.Machine_EV_Sifter };

    private SifterOrgans() {}

    /** Read-only. The server must also check the plate's team and current binding before moving one item. */
    public static boolean accepts(ItemStack stack) {
        if (stack == null || stack.getItem() == null || stack.stackSize < 1) return false;
        for (ItemList sifter : SIFTERS) {
            ItemStack expected = sifter.hasBeenSet() ? sifter.get(1) : null;
            if (expected != null && stack.isItemEqual(expected)) {
                return stack.stackSize <= stack.getMaxStackSize() && validData(stack);
            }
        }
        return false;
    }

    public static Frame frame(ItemStack stack) {
        if (!accepts(stack)) return null;
        if (stack.isItemEqual(ItemList.Machine_LV_Sifter.get(1))) return Frame.LV;
        if (stack.isItemEqual(ItemList.Machine_MV_Sifter.get(1))) return Frame.MV;
        if (stack.isItemEqual(ItemList.Machine_HV_Sifter.get(1))) return Frame.HV;
        if (stack.isItemEqual(ItemList.Machine_EV_Sifter.get(1))) return Frame.EV;
        return null;
    }

    private static boolean validData(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) return true;
        for (String key : tag.func_150296_c()) {
            if (!validTag(tag, key, stack.stackSize)) return false;
        }
        return tag.getByte("mOtherUpgrades") + tag.getByte("mLockUpgrade") <= 8;
    }

    private static boolean validTag(NBTTagCompound tag, String key, int count) {
        switch (key) {
            case PLATE_KEY:
                return count == 1 && tag.hasKey(key, TAG_STRING) && validId(tag.getString(key));
            case "display":
                return tag.hasKey(key, TAG_COMPOUND) && validName(tag.getCompoundTag(key));
            case "RepairCost":
                return tag.hasKey(key, TAG_INT) && tag.getInteger(key) >= 0;
            // BaseMetaTileEntity.getDrops and CoverableTileEntity.writeCoverNBT write positive bytes.
            case "mColor":
                return positiveByte(tag, key, 16);
            case "mLockUpgrade":
                return positiveByte(tag, key, 1);
            case "mOtherUpgrades":
                return positiveByte(tag, key, 8);
            case "mStrongRedstone":
                return positiveByte(tag, key, 63);
            default:
                // Covers can carry their own items and settings. Remove them first, never strip unknown data.
                return false;
        }
    }

    private static boolean positiveByte(NBTTagCompound tag, String key, int max) {
        return tag.hasKey(key, TAG_BYTE) && tag.getByte(key) > 0 && tag.getByte(key) <= max;
    }

    private static boolean validName(NBTTagCompound display) {
        if (!display.hasKey("Name", TAG_STRING) || display.func_150296_c()
            .size() != 1) return false;
        String name = display.getString("Name");
        return name.length() <= 30 && !name.trim()
            .isEmpty() && name.equals(ChatAllowedCharacters.filerAllowedCharacters(name));
    }

    private static boolean validId(String id) {
        try {
            return UUID.fromString(id)
                .toString()
                .equalsIgnoreCase(id);
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }
}
