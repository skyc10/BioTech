package biotech.platform.gtnh.ui;

import java.util.Locale;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.DoubleValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.PageButton;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.ProgressWidget;
import com.cleanroommc.modularui.widgets.ScrollingTextWidget;

import biotech.presentation.SiteAction;
import biotech.presentation.SiteView;

/** One local construction panel per open container. Each button sends just the displayed revision. */
public final class SitePanel {

    static final int WIDTH = 304;
    static final int HEIGHT = 228;
    static final int TOP = 21, PAGE_HEIGHT = 181, TABS_Y = 205;
    private static final String PREFIX = "biotech.site.ui.";
    private static final int TEXT = 0xFFE6F4EA;
    private static final int MUTED = 0xFFAFCDC6;
    private static final int MINT = 0xFF80E7C3;
    private static final int GOLD = 0xFFFFCF78;

    private final PanelSyncManager sync;
    private SiteView shown;
    private int confirmTicks, page;
    private boolean closed;

    public static ModularPanel build(PosGuiData data, PanelSyncManager sync, UISettings settings,
        Supplier<SiteView> view, Predicate<EntityPlayer> allowed, BiPredicate<SiteAction, String> action) {
        return new SitePanel(data, sync, settings, view, allowed, action).panel();
    }

    private SitePanel(PosGuiData data, PanelSyncManager sync, UISettings settings, Supplier<SiteView> view,
        Predicate<EntityPlayer> allowed, BiPredicate<SiteAction, String> action) {
        this.sync = sync;
        World world = data.getWorld();
        EntityPlayer owner = data.getPlayer();
        Predicate<EntityPlayer> nearby = player -> !closed && player == owner
            && !player.isDead
            && player.worldObj == world
            && data.getDistance(player) <= UISettings.DEFAULT_INTERACT_RANGE;
        SiteChannel server = sync.isClient() ? null
            : new SiteChannel(view, () -> nearby.test(owner) && allowed.test(owner), action);
        settings
            .canInteractWith(player -> player == owner && (server == null ? nearby.test(player) : server.allowed()));
        StringSyncValue frames = new StringSyncValue(
            () -> server == null ? "" : server.poll(owner.ticksExisted),
            value -> {
                if (!sync.isClient() || closed) return;
                SiteView next = SiteChannel.read(value);
                if (shown == null || next == null
                    || !shown.revision.equals(next.revision)
                    || !next.enabled.contains(SiteAction.CANCEL)) confirmTicks = 0;
                shown = next;
            });
        sync.syncValue("site", frames.allowC2S(false));
        for (SiteAction request : SiteAction.values()) {
            sync.registerServerSyncedAction(request.name(), packet -> {
                if (server != null && sync.getModularSyncManager()
                    .isOpen() && sync.getPlayer() == owner && owner.openContainer == sync.getContainer())
                    server.press(request, packet);
            });
        }
        sync.onClientTick(() -> { if (confirmTicks > 0) confirmTicks--; });
        sync.addCloseListener(player -> {
            closed = true;
            if (server != null) server.close();
            shown = null;
            confirmTicks = 0;
            frames.setStringValue("", false, false);
        });
    }

    private boolean enabled(SiteAction request) {
        return !closed && page == 0 && shown != null && shown.enabled.contains(request);
    }

    private boolean press(SiteAction request, int mouse) {
        if (mouse != 0 || !sync.isClient() || !enabled(request)) return false;
        if (request == SiteAction.CANCEL && confirmTicks == 0) {
            confirmTicks = 60;
            return true;
        }
        confirmTicks = 0;
        String expected = shown.revision;
        sync.callSyncedAction(request.name(), packet -> SiteChannel.write(packet, expected));
        return true;
    }

    private ModularPanel panel() {
        PagedWidget.Controller tabs = new PagedWidget.Controller();
        SiteReadouts pages = new SiteReadouts(() -> shown == null ? null : shown.preview);
        ModularPanel panel = ModularPanel.defaultPanel("biotech.site", WIDTH, HEIGHT)
            .background(new Rectangle().verticalGradient(0xFF163438, 0xFF0D2026), fill(0xFF42786D).hollow())
            .disableHoverBackground()
            .child(line(11, 6, 166, () -> shown == null ? text("waiting") : shown.title, GOLD))
            .child(line(180, 6, 100, () -> shown == null ? "" : shown.status, MINT).textAlign(Alignment.CenterRight))
            .child(
                ButtonWidget.panelCloseButton()
                    .size(14))
            .child(
                new PagedWidget<>().controller(tabs)
                    .pos(0, TOP)
                    .size(WIDTH, PAGE_HEIGHT)
                    .onPageChange(index -> {
                        page = index;
                        confirmTicks = 0;
                    })
                    .addPage(operations())
                    .addPage(pages.now())
                    .addPage(pages.next())
                    .addPage(pages.keep()));
        String[] names = { "work", "now", "next", "keep" };
        for (int i = 0; i < names.length; ++i) {
            String key = PREFIX + "preview.tab." + names[i];
            PageButton tab = new PageButton(i, tabs).pos(8 + 73 * i, TABS_Y)
                .size(69, 18)
                .background(true, fill(0xFF246555), fill(MINT).hollow())
                .background(false, fill(0xFF244349), fill(0xFF568B82).hollow())
                .hoverBackground(fill(0xFF356860), fill(GOLD).hollow())
                .overlay(
                    IKey.lang(key)
                        .color(TEXT)
                        .shadow(false))
                .addTooltipLine(IKey.lang(key + ".tip"));
            if (i == 0) tab.addTooltipLine(IKey.dynamic(this::hint))
                .tooltipAutoUpdate(true);
            panel.child(tab);
        }
        return panel;
    }

    /** Keep each existing control at its old panel coordinate. The footer now switches client-local pages. */
    private ParentWidget<?> operations() {
        ParentWidget<?> panel = new ParentWidget<>().size(WIDTH, PAGE_HEIGHT)
            .child(
                fill(0xFF0B1C21).asWidget()
                    .pos(8, 0)
                    .size(288, 92))
            .child(line(13, 23 - TOP, 178, () -> shown == null ? "" : shown.stage, MINT))
            .child(
                line(194, 23 - TOP, 97, () -> shown == null ? "" : shown.done + " / " + shown.total, TEXT)
                    .textAlign(Alignment.CenterRight))
            .child(
                new ProgressWidget().pos(13, 37 - TOP)
                    .size(278, 5)
                    .texture(UITexture.fullImage("gregtech", "gui/progressbar/meter_mint"), 278)
                    .value(new DoubleValue.Dynamic(() -> shown == null ? 0 : shown.progressFraction(), null)));
        row(panel, 46, "location", view -> view.location, TEXT);
        row(panel, 59, "ports", view -> view.ports, TEXT);
        row(panel, 72, "materials", view -> view.materials, TEXT);
        row(panel, 85, "balance", view -> view.balance, MINT);
        row(panel, 98, "limits", view -> view.limits, GOLD);
        panel.child(
            fill(0xFF204044).asWidget()
                .pos(8, 116 - TOP)
                .size(288, 18))
            .child(line(13, 119 - TOP, 23, () -> "EVE", GOLD))
            .child(
                line(
                    39,
                    119 - TOP,
                    252,
                    () -> confirmTicks > 0 ? text("cancel_hint") : shown == null ? "" : shown.notes,
                    TEXT));
        buttons(
            panel,
            139,
            SiteAction.BLUEPRINT,
            SiteAction.ROTATE,
            SiteAction.FLOOR,
            SiteAction.POWER,
            SiteAction.AUTO);
        buttons(panel, 161, SiteAction.CONFIRM, SiteAction.PAUSE, SiteAction.RETURN, SiteAction.CANCEL);
        buttons(panel, 183, SiteAction.INSPECT, SiteAction.REPLAY, SiteAction.RESET);
        return panel;
    }

    private String hint() {
        if (shown == null) return text("waiting");
        if (confirmTicks > 0) return text("cancel_hint");
        if (shown.enabled.isEmpty()) return text("locked");
        return StatCollector.translateToLocalFormatted(PREFIX + "available", shown.enabled.size());
    }

    private void row(ParentWidget<?> panel, int y, String label, Function<SiteView, String> value, int color) {
        panel.child(line(13, y - TOP, 39, () -> text(label), MUTED))
            .child(line(55, y - TOP, 236, () -> shown == null ? "" : value.apply(shown), color));
    }

    private void buttons(ParentWidget<?> panel, int y, SiteAction... actions) {
        for (int i = 0; i < actions.length; i++) {
            int start = i * 292 / actions.length;
            int end = (i + 1) * 292 / actions.length;
            panel.child(button(actions[i], 8 + start, y - TOP, end - start - 4));
        }
    }

    private ButtonWidget<?> button(SiteAction request, int x, int y, int width) {
        String key = request.name()
            .toLowerCase(Locale.ROOT);
        boolean cancel = request == SiteAction.CANCEL;
        IDrawable off = IDrawable.of(fill(0xFF162E34), fill(0xFF365157).hollow());
        IDrawable on = IDrawable.of(
            fill(cancel ? 0xFF764536 : request == SiteAction.CONFIRM ? 0xFF166B55 : 0xFF244349),
            fill(0xFF568B82).hollow());
        IDrawable hover = IDrawable.of(fill(cancel ? 0xFF994D36 : 0xFF356860), fill(GOLD).hollow());
        ButtonWidget<?> button = new ButtonWidget<>().pos(x, y)
            .size(width, 18)
            .background(new DynamicDrawable(() -> enabled(request) ? on : off))
            .hoverBackground(new DynamicDrawable(() -> enabled(request) ? hover : off))
            .child(
                line(2, 3, width - 4, () -> text(cancel && confirmTicks > 0 ? "cancel_again" : key), TEXT)
                    .textAlign(Alignment.Center)
                    .color(() -> enabled(request) ? cancel ? GOLD : TEXT : 0xFF94A9A7))
            .addTooltipLine(IKey.lang(PREFIX + key + ".tip"))
            .onMousePressed(mouse -> press(request, mouse));
        if (request == SiteAction.BLUEPRINT) button.addTooltipLine(IKey.lang(PREFIX + "blueprint.parent"));
        return button;
    }

    private static Rectangle fill(int color) {
        return new Rectangle().color(color);
    }

    private static String text(String key) {
        return StatCollector.translateToLocal(PREFIX + key);
    }

    static ScrollingTextWidget line(int x, int y, int width, Supplier<String> value, int color) {
        IKey key = IKey.dynamic(() -> PanelText.line(value.get()));
        return new ScrollingTextWidget(key).pos(x, y)
            .size(width, 11)
            .shadow(false)
            .color(color);
    }
}
