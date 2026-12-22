package biotech.platform.gtnh.client.layout;

import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.StatCollector;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.WorldEvent;

import biotech.content.plan.AssemblyFaces;
import biotech.content.plan.AssemblyPlan;
import biotech.content.plan.LayoutGuide;
import biotech.content.plan.LayoutRequest;
import biotech.content.plan.LayoutRequest.Kind;
import biotech.content.plan.LayoutView;
import biotech.content.plan.StructureKit;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.platform.gtnh.client.SiteProjection;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One transient local guide per client. No world edits, packets, machine inventory reads or persistence. */
@SideOnly(Side.CLIENT)
public final class LayoutSession {

    private static final long SELECT_NS = 30_000_000_000L, SHOW_NS = 900_000_000_000L;
    private static final String KEY = "biotech.layout.session.";
    private static LayoutSession listener;

    private WorldClient world;
    private EntityClientPlayerMP player;
    private int dimension;
    private long started;
    private StructureKit kit;
    private LayoutGuide guide;
    private LayoutScan scanner;
    private int delay;

    private LayoutSession() {}

    public static void register() {
        if (listener != null) return;
        listener = new LayoutSession();
        LayoutCommand.register();
        MinecraftForge.EVENT_BUS.register(listener);
        FMLCommonHandler.instance()
            .bus()
            .register(listener);
    }

    /** Called only after leaving the local recipe screen. Wait for a fresh hit in the world. */
    public static void arm(StructureKit selected) {
        Minecraft mc = Minecraft.getMinecraft();
        if (listener == null || selected == null || !ready(mc) || mc.currentScreen != null) return;
        listener.begin(mc, selected);
        message("armed", title(selected));
    }

    /** The NEI integration checks the bound usage key and normal world focus before calling. */
    public static boolean place() {
        Minecraft mc = Minecraft.getMinecraft();
        if (listener == null || listener.guide != null || !listener.valid(mc)) return false;
        listener.start(mc, listener.kit, null, false);
        return true;
    }

    public static void run(LayoutRequest request) {
        Minecraft mc = Minecraft.getMinecraft();
        if (listener == null || request == null || !ready(mc)) return;
        if (request.kind == Kind.OFF) {
            listener.clear();
            message("off");
        } else if (request.kind == Kind.START) {
            listener.start(mc, request.kit, request.front, request.above);
        } else if (!listener.valid(mc)) {
            message("none");
        } else if (listener.guide == null) {
            message("armed", title(listener.kit));
        } else {
            listener.action(request);
        }
    }

    private static boolean ready(Minecraft mc) {
        return mc != null && mc.theWorld != null
            && mc.thePlayer != null
            && mc.thePlayer.worldObj == mc.theWorld
            && mc.thePlayer.isEntityAlive()
            && mc.thePlayer.sendQueue != null;
    }

    private void begin(Minecraft mc, StructureKit selected) {
        clear();
        player = mc.thePlayer;
        world = mc.theWorld;
        dimension = player.dimension;
        kit = selected;
        started = System.nanoTime();
    }

    private void clear() {
        world = null;
        player = null;
        kit = null;
        guide = null;
        scanner = null;
        delay = 0;
    }

    private boolean valid(Minecraft mc) {
        if (kit == null) return false;
        if (!ready(mc) || world != mc.theWorld || player != mc.thePlayer || player.dimension != dimension) {
            clear();
            return false;
        }
        if (System.nanoTime() - started >= (guide == null ? SELECT_NS : SHOW_NS)
            || guide != null && player.getDistanceSq(guide.x + 0.5, guide.y + 0.5, guide.z + 0.5) > 32 * 32) {
            boolean pending = guide == null;
            clear();
            message(pending ? "timeout" : "ended");
            return false;
        }
        return true;
    }

    private void start(Minecraft mc, StructureKit selected, Facing front, boolean above) {
        LayoutTarget hit = LayoutTarget.read(mc, selected, front, above);
        if (hit == null) {
            message("aim");
            return;
        }
        begin(mc, selected);
        AssemblyPlan plan = AssemblyPlan.of(kit, hit.front);
        scanner = new LayoutScan(plan);
        guide = new LayoutGuide(plan, hit.x, hit.y, hit.z, scanner.scan(world, hit.x, hit.y, hit.z));
        delay = 5;
        status();
        message("keys");
    }

    private void action(LayoutRequest request) {
        refresh();
        if (request.kind == Kind.STATUS) {
            status();
        } else if (!guide.change(request)) {
            message(request.kind == Kind.LAYER ? "layer" : "extras");
        } else if (request.kind == Kind.NEXT || request.kind == Kind.PREV) {
            LayoutView.Mark target = guide.view().focus;
            if (target == null) message("empty");
            else message("focus", target.cell.x, target.cell.y, target.cell.z);
        } else {
            status();
        }
    }

    private void refresh() {
        guide.observe(scanner.scan(world, guide.x, guide.y, guide.z));
        delay = 5;
    }

    private boolean fits() {
        return AssemblyFaces
            .fits(guide.plan, guide.x, guide.y, guide.z, world.getActualHeight(), guide.view().withExtras);
    }

    private void status() {
        LayoutView v = guide.view();
        String heading = title(kit);
        if (kit == StructureKit.T02) heading += " " + StatCollector.translateToLocal(
            "biotech.ui.facing." + v.plan.front.name()
                .toLowerCase(Locale.ROOT));
        String mode = StatCollector.translateToLocal(KEY + (v.missingOnly ? "filtered" : "full"));
        if (kit == StructureKit.BAMBOO)
            mode += " · " + StatCollector.translateToLocal(KEY + (v.withExtras ? "both" : "base"));
        message(
            "origin",
            heading,
            v.x,
            v.y,
            v.z,
            v.layer == null ? StatCollector.translateToLocal(KEY + "all") : v.layer,
            mode);
        message("counts", v.matched, v.total, v.missing, v.wrong, v.unknown);
        if (!fits()) message("risk");
    }

    private static String title(StructureKit kit) {
        return StatCollector.translateToLocal("biotech.quote.set." + kit.id);
    }

    private static void message(String suffix, Object... args) {
        Minecraft.getMinecraft().thePlayer.addChatMessage(new ChatComponentTranslation(KEY + suffix, args));
    }

    @SubscribeEvent
    public void unload(WorldEvent.Unload event) {
        if (event.world.isRemote && event.world == world) clear();
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || kit == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (valid(mc) && guide != null && visible(mc) && --delay <= 0) refresh();
    }

    private boolean visible(Minecraft mc) {
        return mc.renderViewEntity == player && mc.currentScreen == null
            && mc.inGameHasFocus
            && !mc.gameSettings.hideGUI
            && !mc.gameSettings.showDebugInfo
            && !mc.gameSettings.keyBindPlayerList.getIsKeyPressed()
            && !SiteProjection.showing(mc);
    }

    @SubscribeEvent
    public void draw(RenderWorldLastEvent event) {
        if (guide == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (valid(mc) && visible(mc)) LayoutRenderer.draw(guide.view(), event.partialTicks);
    }

    @SubscribeEvent
    public void hud(RenderGameOverlayEvent.Post event) {
        if (guide == null || event.type != RenderGameOverlayEvent.ElementType.ALL) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!valid(mc) || !visible(mc)) return;
        // Leave the paper card area to the book-inspection overlay during its normal gesture.
        if (player.isSneaking() && mc.gameSettings.keyBindSneak.getIsKeyPressed()) {
            ItemStack held = player.getHeldItem();
            if (held != null && held.getItem() == Items.book && held.getItemDamage() == 0 && !held.hasTagCompound())
                return;
        }
        LayoutHud.draw(guide.view(), event.resolution.getScaledWidth(), event.resolution.getScaledHeight(), fits());
    }
}
