package biotech.platform.gtnh.order;

import static net.minecraftforge.common.util.Constants.NBT.TAG_COMPOUND;
import static net.minecraftforge.common.util.Constants.NBT.TAG_INT;
import static net.minecraftforge.common.util.Constants.NBT.TAG_STRING;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/** A registered stack with an exact variant, quantity and independent copy of its complete item data. */
public final class ItemStackTag {

    private static final int VERSION = 1;

    private ItemStackTag() {}

    public static NBTTagCompound save(ItemStack stack) {
        if (stack == null || stack.getItem() == null) {
            throw new IllegalArgumentException("Missing item");
        }
        String name = Item.itemRegistry.getNameForObject(stack.getItem());
        if (name == null || Item.itemRegistry.getObject(name) != stack.getItem()) {
            throw new IllegalArgumentException("Unregistered item");
        }
        int damage = stack.getItemDamage();
        checkStack(stack, damage);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", VERSION);
        tag.setString("name", name);
        tag.setInteger("damage", damage);
        tag.setInteger("count", stack.stackSize);
        if (stack.hasTagCompound()) {
            tag.setTag(
                "data",
                stack.getTagCompound()
                    .copy());
        }
        return tag;
    }

    public static ItemStack load(NBTTagCompound tag) {
        if (tag == null || !tag.hasKey("version", TAG_INT)
            || tag.getInteger("version") != VERSION
            || !tag.hasKey("name", TAG_STRING)
            || !tag.hasKey("damage", TAG_INT)
            || !tag.hasKey("count", TAG_INT)) {
            throw new IllegalArgumentException("Missing or incompatible stack data");
        }
        boolean hasData = tag.hasKey("data", TAG_COMPOUND);
        if (tag.func_150296_c()
            .size() != (hasData ? 5 : 4)) {
            throw new IllegalArgumentException("Unexpected stack fields");
        }
        String name = tag.getString("name");
        Object registered = Item.itemRegistry.getObject(name);
        // Registry aliases and fallback objects must not silently rewrite an unknown identity.
        if (!(registered instanceof Item) || !name.equals(Item.itemRegistry.getNameForObject(registered))) {
            throw new IllegalArgumentException("Unknown item: " + name);
        }
        int damage = tag.getInteger("damage");
        ItemStack stack = new ItemStack((Item) registered, tag.getInteger("count"), damage);
        if (hasData) {
            stack.setTagCompound(
                (NBTTagCompound) tag.getCompoundTag("data")
                    .copy());
        }
        checkStack(stack, damage);
        return stack;
    }

    private static void checkStack(ItemStack stack, int damage) {
        if (damage < 0 || damage >= Short.MAX_VALUE
            || stack.getItemDamage() != damage
            || stack.stackSize < 1
            || stack.stackSize > stack.getMaxStackSize()) {
            throw new IllegalArgumentException("Invalid item variant or count");
        }
    }
}
