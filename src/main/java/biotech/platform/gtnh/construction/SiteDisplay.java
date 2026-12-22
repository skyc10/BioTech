package biotech.platform.gtnh.construction;

import static biotech.content.plan.FlytrapDrawing.FRAME;
import static biotech.content.plan.FlytrapDrawing.GLASS;
import static biotech.content.plan.FlytrapDrawing.STEM;

import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.plan.FlytrapDrawing;
import biotech.content.plan.FlytrapDrawing.Type;
import biotech.content.plan.SiteForecast;
import biotech.core.construction.BuildOrder;
import biotech.core.construction.BuildOrder.State;
import biotech.core.construction.BuildPlan;
import biotech.core.construction.BuildPlan.Step;
import biotech.core.construction.SiteBudget;
import biotech.core.construction.SiteBudget.Reason;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.platform.gtnh.construction.SitePorts.Snapshot;
import biotech.presentation.SiteAction;
import biotech.presentation.SiteView;
import biotech.presentation.construction.NestingView;
import biotech.presentation.construction.SitePreview;

/** Formats observations only. No UI input can supply a quantity, price, drawing, team or coordinate. */
final class SiteDisplay {

    private SiteDisplay() {}

    /** Called only by the display supplier, never when deciding whether to accept a control request. */
    static SitePreview forecast(SiteData data, SiteWorld site) {
        NestingView reading = site.estimate(true);
        BuildOrder order = data.order;
        Snapshot s = site.snapshot;
        return SiteForecast.describe(
            site.drawing,
            Facing.valueOf(data.front.name()),
            data.nursery,
            data.automatic,
            reading,
            order == null ? 0 : order.cursor(),
            order == null ? site.reused : order.plan.reused,
            s == null ? 0 : s.storedEU,
            s == null ? 0 : s.limitEU,
            data.cap(),
            site.missingParts(),
            site.issue);
    }

    static SiteView show(SiteData data, SiteWorld site, Reason waiting, String detail, SiteBudget budget, long tick) {
        EnumSet<SiteAction> actions = EnumSet.noneOf(SiteAction.class);
        Snapshot s = site.snapshot;
        BuildOrder order = data.order;
        boolean preview = order == null;
        int total = site.drawing.steps.size();
        long reused = preview ? site.reused : order.plan.reused;
        int existing = Long.bitCount(reused);
        int placed = preview ? 0 : order.placed();
        int at = preview ? 0 : order.cursor();
        while (at < total && (reused & (1L << at)) != 0) ++at;
        int pack = at == total ? (total + 5) / 6 : site.drawing.steps.get(at).pack;
        Map<String, Long> need = new LinkedHashMap<>();
        Map<String, Long> additions = new LinkedHashMap<>();
        Map<String, Long> floors = new LinkedHashMap<>();
        for (int i = 0; i < total; i++) {
            if ((reused & (1L << i)) != 0) continue;
            Step step = site.drawing.steps.get(i);
            floors.put(step.material, (long) data.floor());
            additions.merge(step.material, 1L, Long::sum);
            if (i >= at && step.pack == pack) need.merge(step.material, 1L, Long::sum);
        }
        boolean held = !preview && !order.escrow()
            .isEmpty();
        SiteBudget.Plan supply = s == null || need.isEmpty() || held ? null
            : budget.preview(
                data.job,
                preview ? 1 : order.revision(),
                FlytrapDrawing.VERSION,
                need,
                SiteBudget.Stock.total(s.store, s.stock, floors, Collections.emptyMap()),
                tick);
        String port = s == null ? "左侧输入总线，右侧能源仓，均朝外"
            : "存 " + parts(s.stock) + " · 各留 " + data.floor() + " · " + s.storedEU + " EU";
        String goods = held ? "托管 " + parts(order.escrow()) : "本包 " + parts(need);
        if (supply != null && !supply.missing.isEmpty()) goods += " · 缺 " + parts(supply.missing);
        else if (preview) goods += " · 共 " + parts(additions);
        else if (!order.refunded()
            .isEmpty()) goods += " · 已退 " + parts(order.refunded());
        String balance = preview
            ? "新增 " + (total - existing)
                + " · 复用 "
                + existing
                + " · "
                + (total - existing) * FlytrapDrawing.STEP_EU
                + " EU"
            : "新增 " + placed + " · 复用 " + existing + " · " + order.spentEU() + " EU / " + order.activeTicks() + " 工作刻";
        String limits = data.cap() == 0 ? "全网 10% · 暂无发电读数，请切独立口"
            : "独立 " + (s == null ? "?" : Long.toString(Math.min(s.limitEU, data.cap())))
                + "/"
                + data.cap()
                + " EU/t · 每格 "
                + FlytrapDrawing.STEP_EU
                + " EU";
        String title = data.type == Type.CROWN ? "花冠样段" : data.type == Type.SHELL ? "捕蝇草外壳" : "母巢子株";
        String location = "K " + site.drawing.kx
            + ","
            + site.drawing.y
            + ","
            + site.drawing.kz
            + " 朝"
            + direction(ForgeDirection.valueOf(site.drawing.facing.name()))
            + " · 维度 "
            + data.dimension;
        String stage = "第 " + pack + "/" + (total + 5) / 6 + " 包 · " + (data.automatic ? "自动续建" : "逐包确认");
        String status;
        String notes = data.type == Type.CROWN ? "两包可续建，样段本身没有产能。"
            : data.type == Type.CHILD ? "母株继续工作。子株手装五仓和主控，验收后停机。" : "手装五仓和主控，另留 72 格空气。";
        // Preview tokens cover every bill-affecting field. After confirmation pause/return/cancel address the
        // live job, not an amount: a paid step between rendering and a click cannot create a stale refund.
        String token = data.job + "/" + data.controls;
        if (preview) {
            actions.addAll(EnumSet.of(SiteAction.BLUEPRINT, SiteAction.FLOOR, SiteAction.POWER, SiteAction.AUTO));
            actions.add(SiteAction.ROTATE);
            BuildPlan quote = site.quote();
            if (quote != null) {
                actions.add(SiteAction.CONFIRM);
                token += "/" + quote.digest + "/" + s.revision;
            }
            if (data.type == Type.CHILD && !data.nursery) status = "需 IV 工业母巢";
            else if (!site.issue.isEmpty()) status = "检查位置";
            else if (s == null || s.plan != null) status = "核对两仓";
            else if (data.cap() == 0) status = "无发电读数";
            else if (s.limitEU < FlytrapDrawing.STEP_EU) status = "功率不足";
            else status = "图纸预览";
            if (data.type == Type.CHILD && !data.nursery) notes = "可预览子株。升级为 IV 工业母巢后可施工。";
            else if (!site.issue.isEmpty()) notes = site.issue;
            else if (s == null) notes = "同区块、同仓主、普通 GT 仓，拆下覆盖板。";
            else if (site.mother != null)
                notes = "已核对母株交货 · 自动供叶" + yes(site.mother.leaves()) + " · 尾包节省" + yes(site.mother.spare());
        } else {
            State state = order.state();
            boolean same = order.last()
                .matches(site.receipt(s));
            token += "/" + state.name() + "/" + data.released + "/" + same;
            if (state == State.REVIEW) {
                status = "回执待核对";
                goods = "待核对 " + parts(order.disputed());
                notes = "保留双仓、终端和存档，停止自动扣料。";
            } else if (order.closed()) {
                status = state == State.CANCELLED ? "已取消"
                    : data.type == Type.CROWN ? "样段已验收" : data.type == Type.CHILD ? "子株已验收" : "结构已验收";
                if (state == State.ACCEPTED) {
                    notes = "今天回家的时候，记得抬头看一眼。";
                    actions.add(SiteAction.REPLAY);
                    goods = "本单已验收 · 累计 " + data.count + " · 已领 " + parts(order.taken());
                } else notes = "已放的方块留在原处。";
                if (data.released) actions.add(SiteAction.RESET);
                else status = "等待双仓解绑";
            } else if (order.pending() != null || !same) {
                status = s == null ? "仓口离线" : "正在核对";
                notes = "原仓主恢复两仓权限和供电后继续核对。";
            } else if (state == State.INSPECTION) {
                status = "已施工，待验收";
                actions.add(SiteAction.CANCEL);
                actions.add(SiteAction.INSPECT);
                if (!site.issue.isEmpty()) notes = site.issue;
                else if (data.type == Type.CHILD) notes = "通过后子株保持停机，请在控制器手动开启。";
            } else if (state == State.RETURNING || state == State.CANCELLING) {
                status = "退料待领";
                notes = "请给原总线腾出整包空间，未退回前不会销账。";
                if (state == State.RETURNING) actions.add(SiteAction.CANCEL);
            } else {
                actions.addAll(EnumSet.of(SiteAction.PAUSE, SiteAction.RETURN, SiteAction.CANCEL));
                if (state == State.PAUSED) status = "已暂停";
                else if (supply != null && !supply.ready()) status = "等待材料";
                else if (waiting == Reason.CHANGED) status = "检查位置或仓位";
                else if (waiting == Reason.UNLOADED || waiting == Reason.DENIED) status = "等待授权或加载";
                else if (s.storedEU < FlytrapDrawing.STEP_EU || waiting == Reason.NO_POWER) status = "等待供电";
                else if (waiting == Reason.POWER_LIMIT) status = "功率不足";
                else status = held ? "施工中" : "等待整包领料";
                if (!detail.isEmpty()) notes = detail;
                else if (order.next() != null) notes = "下一格 " + order.next()
                    .address() + " · 序号 " + order.last().sequence;
            }
        }
        if (!data.fault.isEmpty()) {
            actions.clear();
            status = "工单待核对";
            notes = "已保存原记录，暂停领退与供电。";
        }
        return new SiteView(
            BuildPlan.fingerprint(token),
            title + " · v" + FlytrapDrawing.VERSION,
            status,
            stage,
            existing + placed,
            total,
            location,
            port,
            goods,
            balance,
            limits,
            notes,
            actions);
    }

    private static String yes(boolean flag) {
        return flag ? "开" : "关";
    }

    private static String direction(ForgeDirection front) {
        switch (front) {
            case SOUTH:
                return "南";
            case NORTH:
                return "北";
            case WEST:
                return "西";
            default:
                return "东";
        }
    }

    private static String parts(Map<String, Long> items) {
        String result = part(items, FRAME, "框") + part(items, GLASS, "玻") + part(items, STEM, "茎");
        return result.isEmpty() ? "0" : result;
    }

    private static String part(Map<String, Long> items, String id, String label) {
        long amount = items.getOrDefault(id, 0L);
        return amount == 0 ? "" : amount + label;
    }
}
