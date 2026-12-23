package biotech.platform.gtnh.client;

import java.util.List;
import java.util.Locale;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import biotech.content.gtnh.FlytrapLimits;
import biotech.content.gtnh.PlatinumRecipe;
import biotech.content.gtnh.bamboo.BambooParts;
import biotech.content.gtnh.bamboo.BambooRecipes;
import biotech.content.gtnh.bamboo.BambooRecipes.Gas;
import biotech.content.gtnh.bamboo.BambooRecipes.Water;
import biotech.content.gtnh.corridor.CorridorParts;
import biotech.content.gtnh.lotus.LotusRecipes;
import biotech.content.gtnh.resonance.PulseRecipes;
import biotech.content.gtnh.resonance.ResonanceParts;
import biotech.content.gtnh.tidal.TidalParts;
import biotech.content.plan.BambooPlan;
import biotech.content.plan.Era;
import biotech.content.plan.FlytrapDrawing;
import biotech.content.plan.FlytrapDrawing.Type;
import biotech.content.plan.SifterGrowth;
import biotech.core.batch.BatchCalculator;
import biotech.core.batch.BatchPlan;
import biotech.core.batch.BatchRules;
import biotech.core.batch.Talent;
import biotech.core.industry.corridor.CorridorPlan;
import biotech.core.industry.lotus.LotusBuffer;
import biotech.core.power.TidalLungs.Rack;
import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.FlytrapShape.Role;
import biotech.core.structure.LotusShape;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.enums.TierEU;

/** Inventory cards for real controllers. The legacy resonance marker does not represent the live EV hub. */
@SideOnly(Side.CLIENT)
public final class SpecialTooltip {

    private enum Device {

        FLYTRAP("platinum_flytrap", Era.EV),
        TERMINAL("construction_terminal", Era.EV),
        NURSERY("industrial_nursery", Era.IV),
        CORRIDOR(CorridorParts.KEY, Era.IV),
        BENCH(BambooParts.KEY, Era.IV),
        LOTUS(LotusRecipes.KEY, Era.LUV),
        TIDE("tidal_backplane", Era.EV),
        HUB("resonance_hub", Era.EV);

        final String name, prefix;
        final Era tier;

        Device(String name, Era tier) {
            this.name = name;
            this.tier = tier;
            prefix = "biotech.card." + name + ".";
        }
    }

    private static final Device[] DEVICES = Device.values();
    private static BatchRules rules;
    private final Device device;
    private final List<String> lines;

    private SpecialTooltip(Device device, List<String> lines) {
        this.device = device;
        this.lines = lines;
    }

    /** Preview local settings only. Production always uses the server's own balance. */
    public static void configure(BatchRules settings) {
        rules = settings;
    }

    private static Device find(String name) {
        for (Device device : DEVICES) if (device.name.equals(name)) return device;
        return null;
    }

    public static boolean supports(String name) {
        return find(name) != null;
    }

    static Era tier(String name) {
        Device device = find(name);
        return device == null ? null : device.tier;
    }

    public static boolean append(String name, List<String> lines, boolean alt) {
        Device device = find(name);
        if (device == null) return false;
        SpecialTooltip card = new SpecialTooltip(device, lines);
        if (alt) card.operation();
        else {
            lines.add(EnumChatFormatting.LIGHT_PURPLE + StatCollector.translateToLocal(device.prefix + "flavor"));
            card.note("use");
        }
        return true;
    }

    private void operation() {
        switch (device) {
            case FLYTRAP:
                flytrap(rules);
                break;
            case TERMINAL:
                stat("stat", Drawing.CROWN, Drawing.SHELL, FlytrapDrawing.STEP_EU);
                stat("resume", Drawing.SHELL - Drawing.CROWN);
                stat("cost", Drawing.SHELL * FlytrapDrawing.STEP_EU);
                note("stock");
                note("cancel");
                note("limit");
                break;
            case NURSERY:
                stat("stat", Drawing.CHILD, Drawing.CHILD * FlytrapDrawing.STEP_EU);
                stat("parts", Drawing.FRAMES, Drawing.GLASS, Drawing.STEMS);
                note("parent");
                note("inherit");
                note("limit");
                note("start");
                break;
            case CORRIDOR:
                CorridorPlan plan = CorridorParts.PLAN;
                stat("stat", plan.route.peakPower, plan.route.ticks, plan.route.energy);
                stat("batch", plan.pieces);
                int orders = plan.branches.size();
                stat("round", orders, orders, orders * plan.pieces + 1);
                stat("bins", plan.mainLimit, plan.sideLimit, plan.overflowLimit);
                note("confirm", CorridorParts.CONFIRM_TICKS);
                note("limit");
                break;
            case BENCH:
                stat("stat", BambooRecipes.HEAT, TierEU.RECIPE_IV);
                stat("grow", Gas.NITROGEN.amount, Gas.NITROGEN.ticks);
                stat("cut", TierEU.RECIPE_EV, BambooRecipes.WATER_MB);
                stat("water", Water.THREE.grade, Water.THREE.ticks, Water.FOUR.grade, Water.FOUR.ticks);
                stat("output", BambooRecipes.WAFERS, BambooRecipes.DUST_COUNT);
                note("limit", BambooPlan.WORKSHOP.bench, BambooPlan.WORKSHOP.first, BambooPlan.WORKSHOP.slicer);
                break;
            case LOTUS:
                stat("stat", LotusRecipes.HEAT, TierEU.RECIPE_LuV);
                stat("plate", TierEU.RECIPE_HV, LotusRecipes.PLATE_TICKS);
                stat("dust", TierEU.RECIPE_MV, LotusRecipes.DUST_TICKS);
                stat("freeze", LotusRecipes.FREEZE_TICKS);
                stat("seat", LotusShape.SEAT.size(), LotusBuffer.CAPACITY);
                note("limit");
                break;
            case TIDE:
                stat("stat", TidalParts.BUS_LIMIT, TidalParts.VOLTAGE);
                Rack section = Rack.pod(1, TidalParts.CELL_EU);
                stat("capacity", section.cells, String.format(Locale.ROOT, "%,d", section.capacity));
                stat("efficiency", TidalParts.EFFICIENCY / 10);
                note("share");
                note("select");
                note("limit");
                break;
            case HUB:
                stat("stat", ResonanceParts.DRAW_LIMIT, ResonanceParts.EFFICIENCY / 10);
                stat("speed");
                stat("upgrade", PulseRecipes.HEART_SPEED, PulseRecipes.GARDEN_SPEED);
                note("base");
                note("limit");
                note("power");
                break;
        }
    }

    private void flytrap(BatchRules settings) {
        if (settings == null) {
            stat("cap", FlytrapLimits.MAX_PARALLEL);
        } else {
            stat("stat", settings.baseParallel, settings.expandedParallel, settings.additivesPerBatch);
            BatchPlan plain = preview(settings, 0);
            BatchPlan boosted = preview(settings, settings.additivesPerBatch);
            stat("batch", plain.power, plain.ticks, boosted.ticks);
            stat("saving", settings.organSavingPercent, settings.talentSavingPercent, settings.maxSavingPercent);
        }
        stat("growth", SifterGrowth.UNITS_PER_PERCENT, SifterGrowth.CAP_PERCENT);
        note("roll", PlatinumRecipe.rollsPerUnit());
        note("limit");
    }

    private static BatchPlan preview(BatchRules settings, int leaves) {
        return BatchCalculator.plan(
            settings,
            PlatinumRecipe.BASE_TICKS,
            TierEU.RECIPE_LV,
            settings.baseParallel,
            leaves,
            settings.baseParallel,
            Talent.NONE,
            false,
            true);
    }

    private void stat(String key, Object... args) {
        lines.add(EnumChatFormatting.WHITE + StatCollector.translateToLocalFormatted(device.prefix + key, args));
    }

    private void note(String key, Object... args) {
        lines.add(EnumChatFormatting.GRAY + StatCollector.translateToLocalFormatted(device.prefix + key, args));
    }

    /** Resolve immutable drawings once, and only if a construction item is inspected. */
    private static final class Drawing {

        static final int CROWN = count(Type.CROWN);
        static final int SHELL = count(Type.SHELL);
        static final int CHILD = count(Type.CHILD);
        static final int FRAMES = FlytrapShape.count(Role.FRAME);
        static final int GLASS = FlytrapShape.count(Role.GLASS);
        static final int STEMS = FlytrapShape.count(Role.STEM);

        private static int count(Type type) {
            return new FlytrapDrawing(type, Facing.SOUTH, 0, 0, 0).steps.size();
        }
    }
}
