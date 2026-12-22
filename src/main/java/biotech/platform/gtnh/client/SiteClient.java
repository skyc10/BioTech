package biotech.platform.gtnh.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.IIcon;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.common.MinecraftForge;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The common block never links against the client texture registry or renderer. */
@SideOnly(Side.CLIENT)
public final class SiteClient {

    private static final IIcon[] ICONS = new IIcon[4];

    public static void register() {
        MinecraftForge.EVENT_BUS.register(new SiteClient());
        SiteProjection.register();
    }

    @SubscribeEvent
    public void stitch(TextureStitchEvent.Pre event) {
        if (event.map.getTextureType() != 0) return;
        for (int i = 0; i < ICONS.length; i++) {
            String id = i < 2 ? "construction_terminal" : "industrial_nursery";
            ICONS[i] = event.map.registerIcon("biotech:" + id + (i % 2 == 0 ? "_on" : "_side"));
        }
    }

    public static IIcon icon(boolean nursery, boolean side) {
        return ICONS[(nursery ? 2 : 0) + (side ? 1 : 0)];
    }

    public static void receive(int dimension, int[] cells) {
        Minecraft.getMinecraft()
            .func_152344_a(() -> SiteProjection.show(dimension, cells));
    }
}
