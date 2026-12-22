package biotech.platform.gtnh.planet;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

/** No coordinates or identity on the stack. Even an exact duplicate remains a read-only pointer for one player. */
final class HomePass extends Item {

    static final String NAME = "home_pass";
    static final HomePass ITEM = new HomePass();

    private HomePass() {
        setUnlocalizedName("biotech." + NAME);
        setTextureName("biotech:" + NAME);
        setMaxStackSize(1);
    }

    static ItemStack create(UUID token) {
        ItemStack paper = new ItemStack(ITEM);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", 1);
        tag.setString("token", token.toString());
        paper.setTagCompound(tag);
        return paper;
    }

    static UUID token(ItemStack paper) {
        if (paper == null || paper.getItem() != ITEM || !paper.hasTagCompound()) return null;
        try {
            UUID id = UUID.fromString(
                paper.getTagCompound()
                    .getString("token"));
            return ItemStack.areItemStacksEqual(paper, create(id)) ? id : null;
        } catch (IllegalArgumentException corrupt) {
            return null;
        }
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer actor) {
        if (!world.isRemote && stack == actor.getHeldItem()) HomeStation.read(world, actor);
        return stack;
    }
}
