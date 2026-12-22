package biotech.platform.gtnh.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;

import org.lwjgl.opengl.GL11;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Short-lived outline of cells disclosed to this player. Never requests a chunk or reads a block. */
@SideOnly(Side.CLIENT)
public final class SiteProjection {

    private static final long LIFETIME = 15_000_000_000L;
    private static final int MANUAL = 4;
    private static final int CONFLICT = 10;
    private static final int MISSING = 11;
    private static final int[] COLORS = { 0x54ED8D, 0x34DFD7, 0xA1D4FF, 0xDB9EFF, 0xFFBD6D };
    // Bits 0, 1, 2 select the high X, Y, Z corner respectively. Each pair is a line segment.
    private static final int[] EDGES = { 0, 1, 1, 3, 3, 2, 2, 0, 4, 5, 5, 7, 7, 6, 6, 4, 0, 4, 1, 5, 2, 6, 3, 7 };
    private static final int[] CROSSES = { 0, 3, 1, 2, 4, 7, 5, 6, 0, 5, 1, 4, 2, 7, 3, 6, 0, 6, 2, 4, 1, 7, 3, 5 };
    // K I L O E M on a 3x3 grid numbered 012 / 345 / 678. Kept in wire order.
    private static final String[] LETTERS = { "062338", "021768", "0668", "02288660", "02066834", "06044228" };
    private static SiteProjection listener;

    private World world;
    private EntityPlayer player;
    private int[] cells;
    private double centerX, centerY, centerZ;
    private long started;

    private SiteProjection() {}

    public static void register() {
        if (listener != null) return;
        listener = new SiteProjection();
        MinecraftForge.EVENT_BUS.register(listener);
        FMLCommonHandler.instance()
            .bus()
            .register(listener);
    }

    /** Called on the client thread. An empty packet withdraws the previous preview immediately. */
    public static void show(int dimension, int[] cells) {
        if (listener == null) return;
        listener.clear();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.theWorld.provider.dimensionId != dimension
            || mc.thePlayer == null
            || cells == null
            || cells.length == 0
            || cells.length > 4 * 125
            || cells.length % 4 != 0) return;
        int minX = cells[0], minY = cells[1], minZ = cells[2];
        int maxX = minX, maxY = minY, maxZ = minZ;
        for (int i = 0; i < cells.length; i += 4) {
            int x = cells[i], y = cells[i + 1], z = cells[i + 2], kind = cells[i + 3];
            if (kind < 0 || kind > MISSING
                || x < -30_000_000
                || x >= 30_000_000
                || z < -30_000_000
                || z >= 30_000_000
                || y < 0
                || y >= 256
                || !mc.theWorld.blockExists(x, y, z)) return;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
        }
        listener.centerX = (minX + maxX + 1) * 0.5;
        listener.centerY = (minY + maxY + 1) * 0.5;
        listener.centerZ = (minZ + maxZ + 1) * 0.5;
        listener.world = mc.theWorld;
        listener.player = mc.thePlayer;
        listener.cells = cells.clone();
        listener.started = System.nanoTime();
        listener.active(mc);
    }

    /** A brief server-supplied site survey takes precedence over a longer local guide. */
    public static boolean showing(Minecraft client) {
        return listener != null && listener.active(client);
    }

    private void clear() {
        world = null;
        player = null;
        cells = null;
    }

    private boolean active(Minecraft mc) {
        if (cells == null) return false;
        if (world == mc.theWorld && player == mc.thePlayer
            && player.worldObj == world
            && !player.isDead
            && System.nanoTime() - started < LIFETIME
            && player.getDistanceSq(centerX, centerY, centerZ) <= 16 * 16) return true;
        clear();
        return false;
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (cells != null && event.phase == TickEvent.Phase.END) active(Minecraft.getMinecraft());
    }

    @SubscribeEvent
    public void unload(WorldEvent.Unload event) {
        if (event.world.isRemote && event.world == world) clear();
    }

    @SubscribeEvent
    public void unloadChunk(ChunkEvent.Unload event) {
        if (!event.world.isRemote || event.world != world) return;
        for (int i = 0; i < cells.length; i += 4) {
            if ((cells[i] >> 4) == event.getChunk().xPosition && (cells[i + 2] >> 4) == event.getChunk().zPosition) {
                clear();
                return;
            }
        }
    }

    @SubscribeEvent
    public void render(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!active(mc)) return;
        Entity eye = mc.renderViewEntity;
        if (eye == null || eye.worldObj != world) return;
        double x = eye.lastTickPosX + (eye.posX - eye.lastTickPosX) * event.partialTicks;
        double y = eye.lastTickPosY + (eye.posY - eye.lastTickPosY) * event.partialTicks;
        double z = eye.lastTickPosZ + (eye.posZ - eye.lastTickPosZ) * event.partialTicks;
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT
                | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_LINE_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glLineWidth(1.5F);
            Symbols symbols = new Symbols();
            GL11.glBegin(GL11.GL_LINES);
            try {
                for (int i = 0; i < cells.length; i += 4) {
                    symbols.cell(cells[i] + 0.5 - x, cells[i + 1] + 0.5 - y, cells[i + 2] + 0.5 - z, cells[i + 3]);
                }
            } finally {
                GL11.glEnd();
            }
        } finally {
            GL11.glPopAttrib();
        }
    }

    /** Billboard basis shared by all letters this frame. Vertices are camera-relative even at the world border. */
    private static final class Symbols {

        private final double yaw = Math.toRadians(RenderManager.instance.playerViewY);
        private final double pitch = Math.toRadians(RenderManager.instance.playerViewX);
        private final double rightX = -Math.cos(yaw), rightZ = -Math.sin(yaw);
        private final double upX = rightZ * Math.sin(pitch), upY = Math.cos(pitch), upZ = -rightX * Math.sin(pitch);

        private void cell(double x, double y, double z, int kind) {
            int color = kind == CONFLICT ? 0xFF4545 : kind == MISSING ? 0xFFE637 : COLORS[Math.min(kind, MANUAL)];
            GL11.glColor4ub(
                (byte) (color >> 16),
                (byte) (color >> 8),
                (byte) color,
                (byte) (kind < MANUAL ? 150 : 235));
            // A manual mark can also be an installed hatch with a different cable route.
            box(x, y, z, kind == 0 || (kind >= MANUAL && kind <= CONFLICT) ? 0.505 : 0.46, EDGES);
            if (kind == CONFLICT) {
                box(x, y, z, 0.506, CROSSES);
            } else if (kind == MISSING) {
                point(x, y, z, 0, 0.28);
                point(x, y, z, 0, -0.07);
                point(x, y, z, 0, -0.17);
                point(x, y, z, 0, -0.25);
            } else if (kind >= MANUAL) {
                String letter = LETTERS[kind - MANUAL];
                // Project the same billboard onto the nearest cube face. The hatch cannot hide its own letter,
                // but depth testing still hides it behind other blocks. No client-side block query is needed.
                double distance = Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z)));
                for (int i = 0; i < letter.length(); i++) {
                    int p = letter.charAt(i) - '0';
                    double u = (p % 3 - 1) * 0.17, v = (1 - p / 3) * 0.24;
                    double px = x + rightX * u + upX * v, py = y + upY * v, pz = z + rightZ * u + upZ * v;
                    double axis = distance == Math.abs(x) ? px : distance == Math.abs(y) ? py : pz;
                    double scale = distance > 0.506 ? (distance - 0.506) / Math.abs(axis) : 1;
                    GL11.glVertex3d(px * scale, py * scale, pz * scale);
                }
            }
        }

        private void point(double x, double y, double z, double u, double v) {
            GL11.glVertex3d(x + rightX * u + upX * v, y + upY * v, z + rightZ * u + upZ * v);
        }

        private static void box(double x, double y, double z, double radius, int[] segments) {
            for (int p : segments) {
                GL11.glVertex3d(
                    x + ((p & 1) == 0 ? -radius : radius),
                    y + ((p & 2) == 0 ? -radius : radius),
                    z + ((p & 4) == 0 ? -radius : radius));
            }
        }
    }
}
