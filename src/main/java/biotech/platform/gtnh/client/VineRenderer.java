package biotech.platform.gtnh.client;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.common.util.ForgeDirection;

import cpw.mods.fml.client.registry.ISimpleBlockRenderingHandler;
import cpw.mods.fml.client.registry.RenderingRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Two-sided hanging foliage. The lower edge leans away from the support. */
@SideOnly(Side.CLIENT)
public final class VineRenderer implements ISimpleBlockRenderingHandler {

    public static final int id = RenderingRegistry.getNextAvailableRenderId();

    public static void register() {
        RenderingRegistry.registerBlockHandler(new VineRenderer());
    }

    @Override
    public int getRenderId() {
        return id;
    }

    @Override
    public boolean shouldRender3DInInventory(int model) {
        return false;
    }

    @Override
    public void renderInventoryBlock(Block block, int meta, int model, RenderBlocks renderer) {}

    @Override
    public boolean renderWorldBlock(IBlockAccess world, int x, int y, int z, Block block, int model,
        RenderBlocks renderer) {
        int meta = world.getBlockMetadata(x, y, z);
        ForgeDirection d = ForgeDirection.getOrientation(2 + (meta >> 2));
        IIcon icon = renderer.getBlockIcon(block, world, x, y, z, 1);
        Tessellator t = Tessellator.instance;
        t.setBrightness(block.getMixedBrightnessForBlock(world, x, y, z));
        t.setColorOpaque_F(1, 1, 1);
        for (int i = 0; i < 8; i++) {
            int corner = i < 4 ? i : 7 - i;
            boolean right = corner == 1 || corner == 2, bottom = corner >= 2;
            double offset = right ? 0.5 : -0.5, depth = bottom ? 0.30 : 0.46;
            t.addVertexWithUV(
                x + 0.5 - depth * d.offsetX + offset * d.offsetZ,
                y + (bottom ? 0 : 1),
                z + 0.5 - depth * d.offsetZ - offset * d.offsetX,
                right ? icon.getMaxU() : icon.getMinU(),
                bottom ? icon.getMaxV() : icon.getMinV());
        }
        return true;
    }
}
