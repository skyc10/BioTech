package biotech.platform.gtnh.ui;

import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.utils.serialization.ByteBufAdapters;
import com.cleanroommc.modularui.value.DoubleValue;
import com.cleanroommc.modularui.value.sync.GenericSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.cleanroommc.modularui.widgets.PageButton;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.ProgressWidget;
import com.cleanroommc.modularui.widgets.ScrollingTextWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.google.gson.Gson;

import biotech.content.plan.SifterGrowth;
import biotech.core.batch.BatchPlan;
import biotech.core.batch.Talent;
import biotech.presentation.FlytrapAction;
import biotech.presentation.FlytrapView;

/** One instance per open panel. Widgets only read the latest complete server snapshot. */
public final class FlytrapPanel {

    static final int TEXT = 0xFFE6F4EA;
    static final int MINT = 0xFF80E7C3;
    static final int GOLD = 0xFFFFCF78;
    static final int MUTED = 0xFFB4CCC8;
    private static final Gson JSON = new Gson();
    private final PanelSyncManager sync;
    private FlytrapView state = FlytrapView.EMPTY;
    private String payload;
    private ItemStack displayItem;
    private int sample;
    private String armedBatch;
    private int confirmTicks;

    public static ModularPanel build(PosGuiData data, PanelSyncManager sync, UISettings settings,
        Supplier<FlytrapView> view, Supplier<ItemStack> icon, Predicate<EntityPlayer> allowed,
        BiPredicate<FlytrapAction, String> action) {
        return new FlytrapPanel(data, sync, settings, view, icon, allowed, action).panel();
    }

    private FlytrapPanel(PosGuiData data, PanelSyncManager sync, UISettings settings, Supplier<FlytrapView> view,
        Supplier<ItemStack> icon, Predicate<EntityPlayer> allowed, BiPredicate<FlytrapAction, String> action) {
        this.sync = sync;
        settings.canInteractWith(
            player -> player != null && player == data.getPlayer()
                && data.getDistance(player) <= UISettings.DEFAULT_INTERACT_RANGE
                && (sync.isClient() || allowed.test(player)));

        // MUI polls registered handlers in order, sometimes more than once a tick. Sample both sources together.
        StringSyncValue frames = new StringSyncValue(() -> {
            if (sync.isClient()) return "";
            if (!settings.canPlayerInteractWithUI(data.getPlayer())) {
                displayItem = null;
                payload = null;
                return "";
            }
            int now = data.getPlayer().ticksExisted / 4;
            if (payload == null || sample != now) {
                sample = now;
                FlytrapView current = view.get();
                payload = JSON.toJson(current == null ? FlytrapView.EMPTY : current);
                // The display gets only the item type and damage. Never share inventory stacks or nameplate NBT.
                ItemStack item = icon.get();
                displayItem = item == null || item.stackSize <= 0 || item.getItem() == null ? null
                    : new ItemStack(item.getItem(), 1, item.getItemDamage());
            }
            return payload;
        }, value -> {
            if (sync.isClient()) {
                state = value.isEmpty() ? FlytrapView.EMPTY : JSON.fromJson(value, FlytrapView.class);
                if (!cancelable() || !state.batchId.equals(armedBatch)) confirmTicks = 0;
            }
        });
        sync.syncValue("frame", frames.allowC2S(false));
        sync.syncValue(
            "organ",
            GenericSyncValue.builder(ItemStack.class)
                .getter(() -> displayItem)
                .adapter(ByteBufAdapters.ITEM_STACK)
                .copy(ItemStack::copy)
                .nullable()
                .build()
                .allowC2S(false));
        for (FlytrapAction request : FlytrapAction.values()) {
            sync.registerServerSyncedAction(request.name(), packet -> {
                if (!settings.canPlayerInteractWithUI(sync.getPlayer())) return;
                String expected = expectedBatch(request, packet);
                if (expected != null && action.test(request, expected)) payload = null;
            });
        }
        sync.onClientTick(() -> { if (confirmTicks > 0) confirmTicks--; });
    }

    /** A cancellation identifies the displayed order. The tile compares it to its current order before refunding. */
    static String expectedBatch(FlytrapAction request, PacketBuffer packet) {
        if (request != FlytrapAction.CANCEL) return packet.isReadable() ? null : "";
        if (packet.readableBytes() != 2 * Long.BYTES) return null;
        return new UUID(packet.readLong(), packet.readLong()).toString();
    }

    private ModularPanel panel() {
        PagedWidget.Controller tabs = new PagedWidget.Controller();
        ModularPanel panel = ModularPanel.defaultPanel("biotech.platinum_flytrap", 276, 210)
            .background(new Rectangle().verticalGradient(0xFF163438, 0xFF0D2026), color(0xFF42786D).hollow())
            .disableHoverBackground()
            .child(line(11, 5, 135, IKey.lang("tile.biotech.platinum_flytrap.name"), GOLD))
            .child(line(148, 5, 104, IKey.dynamic(() -> status("status")), MINT).textAlign(Alignment.CenterRight))
            .child(
                ButtonWidget.panelCloseButton()
                    .size(14))
            .child(
                new PagedWidget<>().controller(tabs)
                    .pos(8, 44)
                    .size(260, 121)
                    .background(color(0xFF0B1C21))
                    .onPageChange(page -> confirmTicks = 0)
                    .addPage(runPage())
                    .addPage(talentPage())
                    .addPage(organPage())
                    .addPage(new FlytrapGuide(() -> state).page()));
        String[] pages = { "run", "talents", "organ", "build" };
        for (int i = 0; i < pages.length; i++) {
            panel.child(
                new PageButton(i, tabs).pos(8 + i * 66, 22)
                    .size(62, 18)
                    .background(true, color(0xFF246555), color(MINT).hollow())
                    .background(false, color(0xFF244349))
                    .hoverBackground(color(0xFF356860), color(GOLD).hollow())
                    .overlay(
                        key("tab." + pages[i]).color(TEXT)
                            .shadow(false)));
        }
        return panel.child(
            color(0xFF204044).asWidget()
                .pos(8, 170)
                .size(260, 32))
            .child(line(14, 174, 24, IKey.str("EVE"), GOLD))
            .child(scroll(40, 174, 222, () -> status("eve"), TEXT))
            .child(scroll(14, 187, 248, this::detail, MUTED));
    }

    private String status(String group) {
        String prefix = "biotech." + group + ".";
        String name = prefix + state.status;
        return StatCollector.translateToLocal(StatCollector.canTranslate(name) ? name : prefix + "unknown");
    }

    private String detail() {
        if (armed()) return text("cancel.refund");
        if ("structure".equals(state.status) || "unloaded".equals(state.status)) {
            return FlytrapGuide.position(state.detail);
        }
        if ("maintenance".equals(state.status)) return text("maintenance", state.detail);
        if (!state.detail.isEmpty()) return state.detail;
        if (state.pendingDelivery() > 0) return text("pending", state.pendingDelivery());
        if ("output".equals(state.status)) return text("space");
        if ("power".equals(state.status)) {
            return state.plan == null ? text("uncharged") : text("required", state.plan.power);
        }
        if ("paused".equals(state.status)) {
            return state.plan == null ? text("no_batch") : text("resume_power", state.plan.power);
        }
        if (!"idle".equals(state.status) && !"running".equals(state.status) && !"complete".equals(state.status)) {
            return "";
        }
        if (!state.paused && state.lastDelivered >= 0) return text("last_delivery", state.lastDelivered);
        if (!stockVisible()) return "";
        if (!state.leafAvailable) return text("no_leaf_support");
        if (!state.leavesEnabled) return text("leaves_off");
        if (state.rules == null) return "";
        if (state.leaves < state.rules.additivesPerBatch) return text("fallback", state.rules.additivesPerBatch);
        return text("boost", state.rules.additivesPerBatch, state.rules.boostedDurationPercent);
    }

    private boolean stockVisible() {
        return state.stockKnown && !state.paused && !"paused".equals(state.status);
    }

    private ParentWidget<?> runPage() {
        ParentWidget<?> page = new ParentWidget<>().size(260, 121);
        page.child(
            scroll(6, 4, 147, () -> state.batchId.isEmpty() ? text("no_batch") : text("batch", state.batchId), MINT));
        page.child(
            line(
                155,
                4,
                99,
                IKey.dynamic(() -> state.plan == null ? "" : text("ticks", state.progress, state.plan.ticks)),
                TEXT).textAlign(Alignment.CenterRight));
        page.child(
            new ProgressWidget().pos(6, 19)
                .size(248, 5)
                .texture(UITexture.fullImage("gregtech", "gui/progressbar/meter_mint"), 248)
                .value(new DoubleValue.Dynamic(() -> state.progressFraction(), null)));
        page.child(scroll(6, 28, 121, () -> text("inputs", stockVisible() ? state.inputs : "—"), TEXT));
        page.child(
            scroll(
                132,
                28,
                122,
                () -> text("leaves", stockVisible() && state.leafAvailable ? state.leaves : "—"),
                TEXT));
        page.child(scroll(6, 42, 121, this::units, MUTED));
        page.child(scroll(132, 42, 122, this::power, GOLD));
        page.child(scroll(6, 56, 248, this::sources, MINT));
        page.child(
            button(
                6,
                74,
                122,
                IKey.dynamic(() -> text("use_leaves", state.leafAvailable ? toggle(state.leavesEnabled) : "-")),
                () -> request(FlytrapAction.TOGGLE_LEAVES))
                    .addTooltipLine(
                        IKey.dynamic(() -> text(state.leafAvailable ? "use_leaves.tip" : "no_leaf_support")))
                    .addTooltipLine(
                        IKey.dynamic(
                            () -> state.rules == null || !state.leafAvailable ? ""
                                : text("boost", state.rules.additivesPerBatch, state.rules.boostedDurationPercent)))
                    .tooltipAutoUpdate(true));
        page.child(
            button(
                132,
                74,
                122,
                IKey.dynamic(() -> text("spare", state.leafAvailable ? toggle(state.sparePartial) : "-")),
                () -> request(FlytrapAction.TOGGLE_SPARE))
                    .addTooltipLine(IKey.dynamic(() -> text(state.leafAvailable ? "spare.tip" : "no_leaf_support")))
                    .tooltipAutoUpdate(true));
        page.child(
            button(
                6,
                97,
                122,
                IKey.dynamic(() -> text(state.paused ? "resume" : "pause")),
                () -> request(FlytrapAction.TOGGLE_PAUSE)).addTooltipLine(key("pause.tip")));
        page.child(
            button(132, 97, 122, IKey.dynamic(() -> text(armed() ? "confirm" : "cancel")), this::cancel)
                .background(color(0xFF653D3C), color(0xFF915753).hollow())
                .hoverBackground(color(0xFF8F4841), color(GOLD).hollow())
                .addTooltipLine(key("cancel.tip"))
                .addTooltipLine(key("cancel.refund")));
        return page;
    }

    private String units() {
        BatchPlan plan = state.plan;
        if (plan != null) return text("units", plan.units, plan.parallel, plan.additives);
        return state.rules == null ? "" : text("base", state.rules.baseParallel);
    }

    private String power() {
        BatchPlan plan = state.plan;
        if (plan == null) return state.rules == null ? "" : text("limit", state.rules.maxSavingPercent);
        if (state.pendingDelivery() > 0) return text("output_left", state.pendingDelivery());
        int left = state.stoppedWorkTicks();
        if (left > 0) return text("work_left", left);
        return text("power", plan.power, plan.savingPercent);
    }

    private String sources() {
        BatchPlan plan = state.plan;
        if (plan == null) return text("next", talent(state.selected));
        return text("sources", talent(plan.talent), toggle(plan.hasOrgan), talent(state.selected));
    }

    private boolean armed() {
        return confirmTicks > 0 && state.batchId.equals(armedBatch);
    }

    private boolean interactive() {
        return sync.isClient() && !"syncing".equals(state.status) && !"frozen".equals(state.status);
    }

    private boolean cancelable() {
        return interactive() && state.plan != null
            && !state.batchId.isEmpty()
            && state.pending == 0
            && state.progress < state.plan.ticks;
    }

    private void cancel() {
        if (!cancelable()) return;
        if (armed()) {
            confirmTicks = 0;
            UUID id;
            try {
                id = UUID.fromString(armedBatch);
            } catch (IllegalArgumentException invalid) {
                return;
            }
            if (!id.toString()
                .equals(armedBatch)) return;
            sync.callSyncedAction(FlytrapAction.CANCEL.name(), packet -> {
                packet.writeLong(id.getMostSignificantBits());
                packet.writeLong(id.getLeastSignificantBits());
            });
        } else {
            armedBatch = state.batchId;
            confirmTicks = 80;
        }
    }

    private void request(FlytrapAction request) {
        confirmTicks = 0;
        if (request == FlytrapAction.TRANSFER && !canTransfer()) return;
        if (!state.leafAvailable && (request == FlytrapAction.TOGGLE_LEAVES || request == FlytrapAction.TOGGLE_SPARE)) {
            return;
        }
        if (interactive()) sync.callSyncedAction(request.name());
    }

    private ParentWidget<?> talentPage() {
        ParentWidget<?> page = new ParentWidget<>().size(260, 121);
        page.child(scroll(6, 4, 248, this::budget, GOLD));
        page.child(line(6, 18, 248, key("earn"), MUTED));
        page.child(talentRow(35, Talent.GROWTH, FlytrapAction.LEARN_GROWTH, FlytrapAction.SELECT_GROWTH));
        page.child(talentRow(66, Talent.EFFICIENCY, FlytrapAction.LEARN_EFFICIENCY, FlytrapAction.SELECT_EFFICIENCY));
        page.child(scroll(6, 100, 146, () -> text("next", talent(state.selected)), MINT));
        page.child(button(158, 97, 96, key("clear"), () -> request(FlytrapAction.SELECT_NONE)));
        return page;
    }

    private String budget() {
        if (state.rules == null) return "";
        return text(
            "budget",
            state.ep,
            state.selected == Talent.NONE ? 0 : state.talentCost,
            state.capacity,
            state.talentCost);
    }

    private ParentWidget<?> talentRow(int y, Talent talent, FlytrapAction learn, FlytrapAction select) {
        ParentWidget<?> row = new ParentWidget<>().pos(4, y)
            .size(252, 28)
            .background(color(0xFF162E34));
        row.child(line(4, 2, 143, IKey.dynamic(() -> talent(talent)), TEXT));
        row.child(scroll(4, 14, 143, () -> {
            if (state.rules == null) return "";
            if (talent == Talent.GROWTH)
                return text("parallel", state.rules.baseParallel, state.rules.expandedParallel);
            return text("saving", state.rules.talentSavingPercent, state.rules.maxSavingPercent);
        }, MUTED));
        row.child(button(154, 5, 96, IKey.dynamic(() -> {
            if (!known(talent)) return text("learn", state.epCost);
            return text(state.selected == talent ? "selected" : "activate");
        }), () -> { if (state.selected != talent) request(known(talent) ? select : learn); })
            .addTooltipLine(key("talent.tip")));
        return row;
    }

    private boolean known(Talent talent) {
        return talent == Talent.GROWTH ? state.growthKnown : state.efficiencyKnown;
    }

    private boolean canTransfer() {
        return interactive() && !state.organName.isEmpty()
            && state.plan == null
            && state.batchId.isEmpty()
            && state.pending == 0
            && !"organ".equals(state.status)
            && !"disabled".equals(state.status)
            && !"team".equals(state.status);
    }

    /** A projection from completed deliveries only. The run tab always uses the server's locked plan. */
    static String sifterPreview(FlytrapView state) {
        if (state.rules == null || "organ".equals(state.status) || state.work < 0) return "";
        if (state.organName.isEmpty()) return text("compatible");
        int speed = SifterGrowth.bonusPercent(state.work);
        int remaining = SifterGrowth.nextUnits(state.work);
        return remaining == 0 ? text("sifter.max", speed) : text("sifter.next", speed, remaining);
    }

    private ParentWidget<?> organPage() {
        ParentWidget<?> page = new ParentWidget<>().size(260, 121);
        page.child(
            new ItemDisplayWidget().syncHandler("organ")
                .pos(8, 8)
                .addTooltipLine(key("slot.tip"))
                .addTooltipLine(key("history")));
        page.child(scroll(34, 4, 218, () -> {
            if (state.rules == null) return "";
            if ("organ".equals(state.status)) return text("unbound");
            return state.organName.isEmpty() ? text("empty") : state.organName;
        }, GOLD));
        page.child(scroll(34, 18, 218, () -> {
            if (state.rules == null || "organ".equals(state.status)) return "";
            return state.organName.isEmpty() ? text("no_saving") : text("work", state.work);
        }, TEXT));
        page.child(scroll(6, 32, 248, () -> {
            if (state.rules == null || "organ".equals(state.status)) return "";
            return text(
                state.organName.isEmpty() ? "install_saving" : "saving",
                state.rules.organSavingPercent,
                state.rules.maxSavingPercent);
        }, MINT));
        page.child(scroll(6, 46, 248, () -> sifterPreview(state), GOLD));
        page.child(scroll(6, 60, 248, () -> {
            if (state.rules == null || "organ".equals(state.status)) return "";
            return state.organName.isEmpty() ? text("anvil")
                : text("sifter.rule", SifterGrowth.UNITS_PER_PERCENT, SifterGrowth.CAP_PERCENT);
        }, MUTED));
        page.child(
            line(6, 77, 248, key("transfer.locked"), MUTED).textAlign(Alignment.Center)
                .setEnabledIf(widget -> !canTransfer()));
        page.child(
            button(6, 74, 248, key("transfer"), () -> request(FlytrapAction.TRANSFER)).disabled()
                .setEnabledIf(widget -> canTransfer())
                .addTooltipLine(key("transfer.held"))
                .addTooltipLine(key("transfer.install"))
                .addTooltipLine(key("transfer.return"))
                .addTooltipLine(key("remove.tip")));
        page.child(
            button(6, 97, 122, key("install"), () -> request(FlytrapAction.INSTALL)).addTooltipLine(key("slot.tip")));
        page.child(
            button(132, 97, 122, key("remove"), () -> request(FlytrapAction.REMOVE)).addTooltipLine(key("slot.tip"))
                .addTooltipLine(key("remove.tip")));
        return page;
    }

    private static String talent(Talent talent) {
        if (talent == Talent.GROWTH) return text("growth");
        if (talent == Talent.EFFICIENCY) return text("efficiency");
        return text("none");
    }

    private static String toggle(boolean enabled) {
        return text(enabled ? "on" : "off");
    }

    static Rectangle color(int color) {
        return new Rectangle().color(color);
    }

    static IKey key(String name) {
        return IKey.lang("biotech.ui." + name);
    }

    static String text(String name, Object... args) {
        return StatCollector.translateToLocalFormatted("biotech.ui." + name, args);
    }

    static TextWidget<?> line(int x, int y, int width, IKey label, int color) {
        return label.asWidget()
            .pos(x, y)
            .size(width, 11)
            .color(color)
            .shadow(false);
    }

    private static ScrollingTextWidget scroll(int x, int y, int width, Supplier<String> label, int color) {
        return new ScrollingTextWidget(IKey.dynamic(label)).pos(x, y)
            .size(width, 11)
            .color(color)
            .shadow(false);
    }

    static ButtonWidget<?> button(int x, int y, int width, IKey label, Runnable press) {
        return new ButtonWidget<>().pos(x, y)
            .size(width, 18)
            .background(new Rectangle().verticalGradient(0xFF2A5658, 0xFF204145), color(0xFF497572).hollow())
            .hoverBackground(color(0xFF356860), color(GOLD).hollow())
            .overlay(
                label.color(TEXT)
                    .shadow(false))
            .onMousePressed(mouse -> {
                if (mouse != 0) return false;
                press.run();
                return true;
            });
    }
}
