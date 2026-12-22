package biotech.integrations.nei.client;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;

import org.lwjgl.input.Keyboard;

import biotech.platform.gtnh.client.layout.LayoutSession;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiUsageRecipe;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Client-side lookups only. No pick-block event, inventory writes or calls into a tile entity. */
@SideOnly(Side.CLIENT)
public final class WorldQuery {

    @SubscribeEvent
    public void onKey(InputEvent.KeyInputEvent event) {
        if (!Keyboard.getEventKeyState() || Keyboard.isRepeatEvent()) return;
        int code = Keyboard.getEventKey();
        if (code <= 0 || !NEIClientConfig.isLoaded() || !NEIClientConfig.isEnabled()) return;
        boolean usage = code == NEIClientConfig.getKeyBinding("recipe.usage");
        boolean recipe = code == NEIClientConfig.getKeyBinding("recipe.recipe");
        if (usage == recipe || modified()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != null || !mc.inGameHasFocus
            || mc.theWorld == null
            || mc.thePlayer == null
            || mc.thePlayer.isDead
            || mc.thePlayer.openContainer != mc.thePlayer.inventoryContainer) return;
        if (usage && LayoutSession.place()) return;
        MovingObjectPosition hit = mc.objectMouseOver;
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;
        int x = hit.blockX, y = hit.blockY, z = hit.blockZ;
        if (!mc.theWorld.blockExists(x, y, z)) return;
        ItemStack device = NEIBioTechConfig
            .target(mc.theWorld.getBlock(x, y, z), mc.theWorld.getBlockMetadata(x, y, z));
        if (device == null) return;
        if (usage) GuiUsageRecipe.openRecipeGui("item", device);
        else GuiCraftingRecipe.openRecipeGui("item", device);
    }

    private static boolean modified() {
        return Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL)
            || Keyboard.isKeyDown(Keyboard.KEY_LSHIFT)
            || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT)
            || Keyboard.isKeyDown(Keyboard.KEY_LMENU)
            || Keyboard.isKeyDown(Keyboard.KEY_RMENU)
            || Keyboard.isKeyDown(Keyboard.KEY_LMETA)
            || Keyboard.isKeyDown(Keyboard.KEY_RMETA)
            || Keyboard.isKeyDown(Keyboard.KEY_F3);
    }
}
