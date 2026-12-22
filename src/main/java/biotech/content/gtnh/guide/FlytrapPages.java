package biotech.content.gtnh.guide;

import java.util.Arrays;

import net.minecraft.item.ItemStack;

import biotech.content.gtnh.PlatinumRecipe;
import biotech.content.plan.SifterGrowth;
import biotech.core.batch.BatchCalculator;
import biotech.core.batch.BatchPlan;
import biotech.core.batch.BatchRules;
import biotech.core.batch.Talent;
import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Role;
import biotech.integrations.cropsnh.Platina;
import gregtech.api.enums.ItemList;

/** Use a verified sifter recipe, not the contents of an active server, a player's machines or a second roll. */
final class FlytrapPages {

    private FlytrapPages() {}

    static void add(GuideBook book, BatchRules rules) {
        ItemStack controller = book.part("platinum_flytrap");
        PlatinumRecipe recipe = PlatinumRecipe.discover();
        ItemStack leaf = Platina.findLeaf();
        if (recipe.error == null) {
            batch(book, controller, recipe, rules, null, Talent.NONE);
            if (leaf != null) batch(book, controller, recipe, rules, leaf, Talent.NONE);
            batch(book, controller, recipe, rules, leaf, Talent.GROWTH);
            batch(book, controller, recipe, rules, leaf, Talent.EFFICIENCY);
            book.page("sift.gills", book.part("mineral_gills"))
                .operation()
                .inputs(recipe.input)
                .related(controller, leaf)
                .line("hand")
                .line("tail")
                .line("stock")
                .line("space")
                .end();
        } else {
            book.page("sift.unavailable", controller)
                .operation()
                .line("recipe")
                .line("check")
                .end();
        }

        ItemStack frame = count(book.part("flytrap_frame"), FlytrapShape.count(Role.FRAME));
        ItemStack glass = count(book.part("flytrap_glass"), FlytrapShape.count(Role.GLASS));
        ItemStack stem = count(book.part("flytrap_stem"), FlytrapShape.count(Role.STEM));
        book.page("sift.frame", controller)
            .operation()
            .inputs(frame, glass, stem)
            .related(book.part("construction_terminal"))
            .line("base")
            .line("stem")
            .line("crown")
            .line("guide")
            .end();
        GuideBook.Builder ports = book.page("sift.ports", controller)
            .operation();
        for (FlytrapShape.Cell cell : FlytrapShape.cells(FlytrapShape.Facing.SOUTH)) {
            ItemStack part;
            switch (cell.role) {
                case CONTROLLER:
                    part = controller;
                    break;
                case INPUT:
                case LEAF:
                    part = ItemList.Hatch_Input_Bus_LV.get(1);
                    break;
                case OUTPUT:
                    part = ItemList.Hatch_Output_Bus_LV.get(1);
                    break;
                case ENERGY:
                    part = ItemList.Hatch_Energy_EV.get(1);
                    break;
                case MAINTENANCE:
                    part = ItemList.Hatch_Maintenance.get(1);
                    break;
                case FRAME:
                    part = count(frame, 1);
                    break;
                case STEM:
                    part = count(stem, 1);
                    break;
                case GLASS:
                    part = count(glass, 1);
                    break;
                default:
                    continue;
            }
            if (cell.dy == 0) ports.at(cell.dx, cell.dz, part);
            else ports.voxel(cell.dx, cell.dy, cell.dz, part);
        }
        ports.related(glass)
            .line("input")
            .line("output")
            .line("energy")
            .line("tape")
            .end();
        ItemStack[] organs = { ItemList.Machine_LV_Sifter.get(1), ItemList.Machine_MV_Sifter.get(1),
            ItemList.Machine_HV_Sifter.get(1), ItemList.Machine_EV_Sifter.get(1) };
        if (recipe.error == null) {
            book.page("sift.compare", book.part("mineral_gills"))
                .operation()
                .inputs(organs)
                .related(controller, recipe.input, leaf)
                .line("hand")
                .line("plate")
                .line("options")
                .line("next")
                .end();
        }
        book.page("sift.organ", controller)
            .operation()
            .inputs(organs)
            .line("slot")
            .line("saving", Math.min(rules.organSavingPercent, rules.maxSavingPercent))
            .line("growth", SifterGrowth.UNITS_PER_PERCENT, SifterGrowth.CAP_PERCENT)
            .line("keep")
            .end();

        ItemStack plate = book.part("nameplate_bench"), museum = book.part("museum");
        book.page("sift.plate", plate)
            .operation()
            .inputs(organs)
            .related(controller, museum)
            .line("register")
            .line("history")
            .line("work")
            .line("team")
            .end();
        book.page("sift.museum", museum)
            .operation()
            .inputs(organs)
            .related(plate, controller)
            .line("show")
            .line("contribution")
            .line("swap")
            .line("keep")
            .end();
        book.page("sift.echo", book.part("echo_theatre"))
            .operation()
            .inputs(controller)
            .line("place")
            .line("owner")
            .line("compare")
            .line("pending")
            .end();
    }

    private static ItemStack count(ItemStack original, int quantity) {
        if (original == null) return null;
        ItemStack sample = original.copy();
        sample.stackSize = quantity;
        return sample;
    }

    private static void batch(GuideBook book, ItemStack controller, PlatinumRecipe recipe, BatchRules rules,
        ItemStack leaf, Talent talent) {
        boolean fitted = talent == Talent.EFFICIENCY;
        BatchPlan plan = BatchCalculator.plan(
            rules,
            recipe.ticks,
            recipe.power,
            rules.expandedParallel,
            leaf == null ? 0 : rules.additivesPerBatch,
            rules.expandedParallel,
            talent,
            fitted,
            true);
        String kind = fitted ? "efficient" : talent == Talent.GROWTH ? "growth" : leaf == null ? "basic" : "leaf";
        GuideBook.Builder page = book.page("sift." + kind, controller)
            .inputs(count(recipe.input, plan.units));
        if (plan.additives > 0) page.inputs(count(leaf, plan.additives));
        if (fitted) {
            page.related(
                ItemList.Machine_LV_Sifter.get(1),
                ItemList.Machine_MV_Sifter.get(1),
                ItemList.Machine_HV_Sifter.get(1),
                ItemList.Machine_EV_Sifter.get(1));
        }
        // One set of nine slots, repeated independently per powder. No fixed-size output or extra GT recipe.
        ItemStack[] slots = new ItemStack[recipe.maximumPerUnit];
        Arrays.fill(slots, recipe.output);
        int ticks = fitted ? SifterGrowth.duration(plan.ticks, SifterGrowth.CAP_PERCENT) : plan.ticks;
        page.outputs(slots)
            .probabilities(recipe.chances())
            .related(book.part("mineral_gills"))
            .line("power", plan.power, ticks, Math.multiplyExact(plan.power, ticks))
            .line("rolls", plan.units, plan.units * slots.length)
            .line("mode", fitted ? SifterGrowth.CAP_PERCENT : plan.parallel)
            .line("note")
            .end();
    }
}
