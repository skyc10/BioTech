package biotech.integrations.nei.client;

import java.nio.DoubleBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import biotech.presentation.AssemblyCamera;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Stock inventory models only. No world, placed tile, ticking machine, display lists or framebuffer owned here. */
@SideOnly(Side.CLIENT)
final class AssemblyRenderer {

    private final RenderBlocks renderer = new RenderBlocks();
    private final DoubleBuffer plane = BufferUtils.createDoubleBuffer(4);
    private final List<Integer> order = new ArrayList<>();
    private List<ItemStack> pieces;

    void prepare(List<ItemStack> samples, AssemblyCamera camera) {
        pieces = samples;
        order.clear();
        for (int i = 0; i < samples.size(); i++) order.add(i);
        order.sort(Comparator.comparingDouble(camera::depth));
    }

    void draw(int[][] cells, AssemblyCamera camera, int x, int y, double yaw, double pitch, int selected,
        List<Integer> matches) {
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        try {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDepthMask(true);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.01F);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDisable(GL12.GL_RESCALE_NORMAL);
            GL11.glEnable(GL11.GL_NORMALIZE);
            RenderHelper.enableGUIStandardItemLighting();
            Minecraft.getMinecraft()
                .getTextureManager()
                .bindTexture(TextureMap.locationBlocksTexture);

            // Clip in recipe coordinates so GUI scaling and NEI's own scrolling/scissor still apply.
            GL11.glTranslated(x, y, 100);
            clip(GL11.GL_CLIP_PLANE0, 1, 0, AssemblyPanel.MODEL_WIDTH / 2);
            clip(GL11.GL_CLIP_PLANE1, -1, 0, AssemblyPanel.MODEL_WIDTH / 2);
            clip(GL11.GL_CLIP_PLANE2, 0, 1, AssemblyPanel.MODEL_HEIGHT / 2);
            clip(GL11.GL_CLIP_PLANE3, 0, -1, AssemblyPanel.MODEL_HEIGHT / 2);
            GL11.glTranslated(camera.zoom.x, camera.zoom.y, 0);
            GL11.glScaled(camera.scale, -camera.scale, camera.depthScale);
            GL11.glRotated(pitch, 1, 0, 0);
            GL11.glRotated(yaw, 0, 1, 0);
            GL11.glTranslated(-camera.centerX, -camera.centerY, -camera.centerZ);
            for (int index : order) {
                ItemStack stack = pieces.get(index);
                Block block = Block.getBlockFromItem(stack.getItem());
                if (block == null || block == Blocks.air) throw new IllegalArgumentException("Expected a block model");
                int[] cell = cells[index];
                GL11.glPushMatrix();
                try {
                    GL11.glTranslated(cell[0], cell[1], cell[2]);
                    GL11.glColor4f(1, 1, 1, 1);
                    renderer.renderBlockAsItem(block, stack.getItemDamage(), 1);
                } finally {
                    GL11.glPopMatrix();
                }
            }
            if (selected >= 0 || !matches.isEmpty()) outline(cells, selected, matches);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private void clip(int id, int x, int y, int distance) {
        plane.clear();
        plane.put(x)
            .put(y)
            .put(0)
            .put(distance);
        plane.flip();
        GL11.glClipPlane(id, plane);
        GL11.glEnable(id);
    }

    private void outline(int[][] cells, int selected, List<Integer> matches) {
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        // Keep dense casing grids legible by hiding rear edges. A single port remains visible through the shell.
        if (selected >= 0 || matches.size() == 1) GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glLineWidth(1.5F);
        GL11.glColor4f(1, 0.86F, 0.38F, 1);
        GL11.glBegin(GL11.GL_LINES);
        try {
            if (selected >= 0) box(cells[selected]);
            else for (int index : matches) box(cells[index]);
        } finally {
            GL11.glEnd();
        }
    }

    private void box(int[] cell) {
        for (int i = 0; i < 8; i++) {
            for (int mask = 1; mask <= 4; mask <<= 1) {
                if ((i & mask) == 0) {
                    corner(cell, i);
                    corner(cell, i | mask);
                }
            }
        }
    }

    private void corner(int[] cell, int bits) {
        GL11.glVertex3f(
            cell[0] + (bits & 1) - 0.5F,
            cell[1] + ((bits >> 1) & 1) - 0.5F,
            cell[2] + ((bits >> 2) & 1) - 0.5F);
    }
}
