package biotech.platform.gtnh.bill;

import static biotech.platform.gtnh.bill.RunCommand.tr;

import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;

import biotech.content.gtnh.EdenCrop;
import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.gtnh.lunar.LunarCatalog;
import biotech.content.gtnh.platinum.PlatinumRecipes;
import biotech.content.gtnh.swarm.SwarmRecipes;
import biotech.content.gtnh.swarm.SwarmRecipes.Kit;
import biotech.content.plan.Era;
import biotech.content.plan.FirstRun;
import biotech.content.plan.SiftingEstimate;
import biotech.content.plan.story.EvePath.Project;
import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Operation;
import biotech.integrations.cropsnh.Platina;
import biotech.platform.gtnh.FlytrapSupplies;
import biotech.presentation.SeedAdvice;

/** Only the requested operation is looked up. Nothing here queries a player, a machine or a reservation. */
final class RunSteps {

    private RunSteps() {}

    static boolean describe(FirstRun order, List<IChatComponent> lines) {
        switch (order.tier) {
            case ULV:
                lines.add(tr("ulv.register"));
                lines.add(tr("ulv.keep"));
                break;
            case LV:
                lines.add(tr("lv.plant"));
                lines.add(tr("lv.take"));
                break;
            case MV:
                lines.add(tr("mv.group", SeedAdvice.GROUP));
                lines.add(tr("mv.name"));
                break;
            case HV:
                lines.add(tr("hv.field", EdenCrop.LIGHT));
                lines.add(tr("hv.replant", EdenCrop.PLANTS, EdenCrop.FREE_SLOTS));
                lines.add(tr("hv.take", EdenCrop.EU_PER_BED));
                break;
            case EV:
                return sift(FlytrapSupplies.firstRun(), lines);
            case IV:
            case LUV:
                boolean colony = order.tier == Era.LUV;
                return sort(PlatinumRecipes.discover(colony).route, colony, lines);
            case ZPM:
            case UV:
                boolean deliver = order.tier == Era.UV;
                Kit kit = SwarmRecipes.inspect(deliver);
                if (kit.error != null) return false;
                swarm(deliver, kit.plate.stackSize, kit.rod.stackSize, kit.trim.stackSize, lines);
                break;
            case UHV:
                if (!mapped(order)) return false;
                lunar(order, lines);
                break;
            case UEV:
                lines.add(tr("uev.hold"));
                lines.add(tr("uev.pay", Era.UEV.voltage));
                lines.add(tr("uev.keep"));
                break;
            case UIV:
                if (!order.recorded && !mapped(order)) return false;
                sail(order.recorded, lines);
                break;
            case UMV:
                if (order.recorded && order.project != Project.REBOOK) {
                    lines.add(tr("umv.recorded"));
                    break;
                }
                lines.add(
                    order.project == Project.REBOOK ? new ChatComponentTranslation("biotech.path.rebook")
                        : tr("umv.layout"));
                lines.add(tr("umv.store", ArkRecipes.IGNITION, ArkRecipes.INSTRUMENTS + ArkRecipes.PUMP));
                lines.add(tr("umv.book"));
                break;
            case UXV:
                if (order.recorded) {
                    lines.add(tr("uxv.recorded"));
                    break;
                }
                lines.add(tr("uxv.layout"));
                lines.add(tr("uxv.fire", ArkRecipes.IGNITION, ArkRecipes.INSTRUMENTS + ArkRecipes.PUMP));
                lines.add(tr("uxv.keep"));
                break;
            case MAX:
                lines.add(tr("max.dish", ArkRecipes.CREATION));
                lines.add(tr("max.fruit"));
                break;
            default:
                return false;
        }
        return true;
    }

    static boolean sift(SiftingEstimate order, List<IChatComponent> lines) {
        if (order == null) return false;
        lines.add(tr("ev.salt", order.parallel));
        lines.add(tr("ev.power", order.peakPower, order.ticks, order.energy, order.batchSpace));
        lines.add(tr("ev.take"));
        return true;
    }

    /** Route operations are verified by the same live contract as the physical garden or colony. */
    static boolean sort(ProcessRoute route, boolean colony, List<IChatComponent> lines) {
        if (route == null) return false;
        Operation last = route.operations.get(route.operations.size() - 1);
        if (!"biotech:circuit_1".equals(last.circuit)) return false;
        if (colony) {
            Long concentrate = last.inputs.get(ProcessRoute.fluid("biotech:concentrate"));
            Long ammonium = last.inputs.get(ProcessRoute.fluid("biotech:ammonium_chloride"));
            Long salt = last.outputs.get(ProcessRoute.item("biotech:tiny_crude_salt"));
            Long raw = last.outputs.get(ProcessRoute.item("biotech:tiny_raw_powder"));
            Long acid = last.outputs.get(ProcessRoute.fluid("biotech:hydrochloric_acid"));
            if (concentrate == null || ammonium == null || salt == null || raw == null || acid == null) return false;
            lines.add(tr("luv.split", concentrate, ammonium, last.power, last.ticks));
            lines.add(tr("luv.route", salt, raw, acid));
            lines.add(tr("luv.take"));
        } else {
            Long salt = last.inputs.get(ProcessRoute.item("biotech:refined_salt"));
            Long powder = last.outputs.get(ProcessRoute.item("biotech:metallic_powder"));
            Long gas = last.outputs.get(ProcessRoute.fluid("biotech:chlorine"));
            if (salt == null || powder == null || gas == null) return false;
            lines.add(tr("iv.blast", salt, last.power, last.ticks));
            lines.add(tr("iv.route", powder, gas));
            lines.add(tr("iv.take"));
        }
        return true;
    }

    static void swarm(boolean deliver, int plate, int rod, int trim, List<IChatComponent> lines) {
        if (deliver) lines.add(tr("uv.owner", SwarmRecipes.RESERVATION_TICKS));
        else lines.add(tr("zpm.ingots"));
        lines.add(tr("kit.goods", plate, rod, trim));
        lines.add(deliver ? tr("uv.take", SwarmRecipes.deliveryEU(1)) : tr("zpm.book", SwarmRecipes.reservationEU(1)));
    }

    private static boolean mapped(FirstRun order) {
        try {
            if (order.tier == Era.UIV) {
                ItemStack wire = ArkRecipes.wire();
                return wire != null && wire.getItem() != null && wire.stackSize == 1;
            }
            return (order.recorded || order.project == Project.STUDIED
                || LunarCatalog.moonstone() != null && LunarCatalog.ore() != null) && Platina.findLeaf() != null
                && LunarCatalog.silver() != null;
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    static void lunar(FirstRun order, List<IChatComponent> lines) {
        if (!order.recorded && order.project != Project.STUDIED) {
            if (order.project == Project.UNCHECKED) lines.add(tr("uhv.check"));
            else if (order.project != Project.SURVEYED) lines.add(tr("uhv.moon"));
            lines.add(tr("uhv.home"));
        }
        lines.add(tr("uhv.take", Era.UHV.voltage));
    }

    static void sail(boolean recorded, List<IChatComponent> lines) {
        if (!recorded) {
            lines.add(tr("uiv.place"));
            lines.add(tr("uiv.weave", ArkRecipes.WIRE, ArkRecipes.WEAVE));
        } else lines.add(tr("uiv.woven"));
        lines.add(tr("uiv.grow", ArkRecipes.GROW));
    }
}
