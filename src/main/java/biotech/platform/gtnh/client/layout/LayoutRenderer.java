package biotech.platform.gtnh.client.layout;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;

import org.lwjgl.opengl.GL11;

import biotech.content.plan.LayoutView;
import biotech.content.plan.LayoutView.Face;
import biotech.content.plan.LayoutView.Mark;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Draws only the filtered snapshot. Cell offsets and required faces are already in world axes. */
@SideOnly(Side.CLIENT)
public final class LayoutRenderer {

    // Keep marks on installed blocks just in front of the surface without disabling terrain occlusion.
    private static final double SURFACE = 0.503;

    private LayoutRenderer() {}

    public static void draw(LayoutView view, float partialTicks) {
        if (view == null || view.marks.isEmpty()) return;
        Entity eye = Minecraft.getMinecraft().renderViewEntity;
        if (eye == null) return;
        double x = view.x + 0.5 - (eye.lastTickPosX + (eye.posX - eye.lastTickPosX) * partialTicks);
        double y = view.y + 0.5 - (eye.lastTickPosY + (eye.posY - eye.lastTickPosY) * partialTicks);
        double z = view.z + 0.5 - (eye.lastTickPosZ + (eye.posZ - eye.lastTickPosZ) * partialTicks);
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT
                | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_LINE_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_LINE_STIPPLE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDepthMask(false);
            GL11.glLineWidth(1.5F);
            GL11.glBegin(GL11.GL_LINES);
            try {
                for (int i = 0; i < view.marks.size(); i++) {
                    Mark mark = view.marks.get(i);
                    cell(x + mark.cell.x, y + mark.cell.y, z + mark.cell.z, mark);
                }
            } finally {
                GL11.glEnd();
            }
            Mark focus = view.focus;
            if (focus != null && focus.attention() && view.marks.contains(focus)) {
                GL11.glLineWidth(3F);
                GL11.glBegin(GL11.GL_LINES);
                try {
                    color(0xF7FFF8, 255);
                    frame(x + focus.cell.x, y + focus.cell.y, z + focus.cell.z, 0.516, 0.34);
                } finally {
                    GL11.glEnd();
                }
            }
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static void cell(double x, double y, double z, Mark mark) {
        switch (mark.state) {
            case MATCH:
                color(0x72DDA5, 135);
                frame(x, y, z, SURFACE, 0.41);
                break;
            case MISSING:
                // Neighboring placeholders share their edges so tall assemblies stay legible.
                color(0xFFD064, 140);
                frame(x, y, z, 0.5, mark.cell.optional ? 0.15 : 0);
                break;
            case WRONG:
                color(0xFF6666, 235);
                frame(x, y, z, SURFACE, mark.cell.optional ? 0.15 : 0);
                crosses(x, y, z);
                break;
            case BLOCKED:
                color(0xFF6666, 235);
                crosses(x, y, z);
                return;
            case REFERENCE:
                color(0xBDA6FF, 190);
                frame(x, y, z, SURFACE, 0.29);
                break;
            default:
                return;
        }
        if (mark.face != Face.ANY) front(x, y, z, mark.face);
    }

    private static void color(int rgb, int alpha) {
        GL11.glColor4ub((byte) (rgb >> 16), (byte) (rgb >> 8), (byte) rgb, (byte) alpha);
    }

    /** A gap on each side of the midpoint turns a box into corner brackets. */
    private static void frame(double x, double y, double z, double radius, double gap) {
        double fraction = gap / radius;
        for (int i = -1; i <= 1; i += 2) {
            for (int j = -1; j <= 1; j += 2) {
                double a = i * radius, b = j * radius;
                edge(x, y + a, z + b, radius, 0, 0, fraction);
                edge(x + a, y, z + b, 0, radius, 0, fraction);
                edge(x + a, y + b, z, 0, 0, radius, fraction);
            }
        }
    }

    private static void edge(double x, double y, double z, double dx, double dy, double dz, double gap) {
        GL11.glVertex3d(x - dx, y - dy, z - dz);
        if (gap > 0) {
            GL11.glVertex3d(x - gap * dx, y - gap * dy, z - gap * dz);
            GL11.glVertex3d(x + gap * dx, y + gap * dy, z + gap * dz);
        }
        GL11.glVertex3d(x + dx, y + dy, z + dz);
    }

    private static void crosses(double x, double y, double z) {
        for (int side = -1; side <= 1; side += 2) {
            double plane = side * SURFACE;
            for (int slope = -1; slope <= 1; slope += 2) {
                double offset = slope * 0.26;
                GL11.glVertex3d(x + plane, y - 0.26, z - offset);
                GL11.glVertex3d(x + plane, y + 0.26, z + offset);
                GL11.glVertex3d(x - 0.26, y + plane, z - offset);
                GL11.glVertex3d(x + 0.26, y + plane, z + offset);
                GL11.glVertex3d(x - 0.26, y - offset, z + plane);
                GL11.glVertex3d(x + 0.26, y + offset, z + plane);
            }
        }
    }

    /** Four fins point outward from the required face, also forming a plus when viewed head on. */
    private static void front(double x, double y, double z, Face face) {
        int dx = face == Face.EAST ? 1 : face == Face.WEST ? -1 : 0;
        int dy = face == Face.UP ? 1 : face == Face.DOWN ? -1 : 0;
        int dz = face == Face.SOUTH ? 1 : face == Face.NORTH ? -1 : 0;
        double tx = x + dx * 0.79, ty = y + dy * 0.79, tz = z + dz * 0.79;
        x += dx * SURFACE;
        y += dy * SURFACE;
        z += dz * SURFACE;
        color(0x56E5FF, 255);
        for (int sign = -1; sign <= 1; sign += 2) {
            double d = sign * 0.15;
            if (dx == 0) {
                GL11.glVertex3d(x + d, y, z);
                GL11.glVertex3d(tx, ty, tz);
            }
            if (dy == 0) {
                GL11.glVertex3d(x, y + d, z);
                GL11.glVertex3d(tx, ty, tz);
            }
            if (dz == 0) {
                GL11.glVertex3d(x, y, z + d);
                GL11.glVertex3d(tx, ty, tz);
            }
        }
    }
}
