package biotech.content.gtnh.guide;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import biotech.content.gtnh.bamboo.BambooParts;
import biotech.content.gtnh.bamboo.BambooRecipes;
import biotech.content.gtnh.bamboo.BambooRecipes.Gas;
import biotech.content.gtnh.bamboo.BambooRecipes.Water;
import biotech.content.gtnh.guide.GuideBook.Builder;
import biotech.content.gtnh.lotus.LotusRecipes;
import biotech.content.gtnh.lotus.LotusRecipes.Contract;
import biotech.core.industry.ProcessRoute.Operation;
import gregtech.api.enums.ItemList;
import gregtech.api.util.GTRecipe;

/** Operating cards describe local handoffs. Only matched GT operations have a recipe result. */
final class WorkshopPages {

    private WorkshopPages() {}

    static void add(GuideBook book) {
        bamboo(book);
        lotus(book);
    }

    private static ItemStack part(GuideBook book, String name, int count) {
        ItemStack sample = book.part(name);
        if (sample == null) return null;
        ItemStack stack = sample.copy();
        stack.stackSize = count;
        return stack;
    }

    private static ItemStack gt(ItemList part, int count) {
        return part.hasBeenSet() ? part.get(count) : null;
    }

    private static void bamboo(GuideBook book) {
        ItemStack bench = book.part(BambooParts.KEY);
        if (bench == null) return;
        ItemStack furnace = gt(ItemList.Machine_Multi_BlastFurnace, 1);
        ItemStack cutter = gt(ItemList.Machine_EV_Cutter, 1);
        new WorkshopLayouts().bamboo(book, bench);
        book.page("works.furnace", bench)
            .operation()
            .inputs(
                gt(ItemList.Hatch_Input_Bus_LV, 1),
                gt(ItemList.Hatch_Output_Bus_LV, 1),
                gt(ItemList.Hatch_Input_IV, 1),
                gt(ItemList.Hatch_Energy_IV, 1),
                gt(ItemList.Hatch_Maintenance, 1),
                gt(ItemList.Hatch_Muffler_IV, 1))
            .related(furnace, gt(ItemList.Casing_Coil_HSSS, 1), gt(ItemList.Casing_HeatProof, 1))
            .line("front")
            .line("rear")
            .line("protect")
            .line("vent")
            .end();
        book.page("works.feed", bench)
            .operation()
            .inputs(new ItemStack(Items.paper), new ItemStack(Items.redstone))
            .line("inspect")
            .line("paper")
            .line("repeat")
            .line("keep")
            .end();
        book.page("works.stalk", bench)
            .operation()
            .inputs(
                part(book, "frame_crystal", 16),
                part(book, "rib_crystal", 8),
                part(book, "glass_crystal", 2),
                book.part("lamp_crystal"))
            .line("center")
            .line("ends")
            .line("sides")
            .line("cap")
            .end();
        book.page("works.supply", bench)
            .operation()
            .inputs(gt(ItemList.Battery_Buffer_2by2_IV, 1), gt(ItemList.Energy_LapotronicOrb, 2))
            .related(gt(ItemList.Hatch_Energy_IV, 1))
            .line("wire")
            .line("direct")
            .line("charge")
            .line("risk")
            .end();
        book.page("works.tillers", bench)
            .operation()
            .inputs(new ItemStack(Items.stick), new ItemStack(Items.clock))
            .line("survey")
            .line("cost")
            .line("turn")
            .line("reach")
            .end();
        book.page("works.tower", bench)
            .operation()
            .inputs(
                part(book, "frame_crystal", 15),
                part(book, "rib_crystal", 16),
                part(book, "glass_crystal", 16),
                cutter)
            .line("center")
            .line("ends")
            .line("sides")
            .line("base")
            .end();
        book.page("works.outlet", bench)
            .operation()
            .related(cutter)
            .line("whole")
            .line("cut")
            .line("ready")
            .line("space")
            .end();
        // BambooLine checks the second hop against nitrogen even if a different gas grew this rod.
        BambooRecipes standard = BambooRecipes.discover(Gas.NITROGEN, Water.THREE);
        BambooRecipes pure = BambooRecipes.discover(Gas.NITROGEN, Water.FOUR);
        for (Gas gas : Gas.values()) {
            BambooRecipes recipe = gas == Gas.NITROGEN ? standard : BambooRecipes.discover(gas, Water.THREE);
            boolean sliceOnly = recipe.error != null && pure.error == null;
            if (sliceOnly) {
                // A matched grade-four chain can still feed the slicer when grade three is unavailable.
                recipe = gas == Gas.NITROGEN ? pure : BambooRecipes.discover(gas, Water.FOUR);
            }
            if (recipe.error == null) grow(book, bench, furnace, gas, recipe, sliceOnly);
        }
        if (standard.error == null) {
            handoff(
                book.page("works.rod_store", bench)
                    .related(furnace, gt(ItemList.Hatch_Output_Bus_ULV, 1)),
                standard.rod());
        }
        BambooRecipes cutting = standard.error == null ? standard : pure;
        if (cutting.error != null) return;
        handoff(
            book.page("works.rod_feed", bench)
                .related(furnace, cutter)
                .circuit(2),
            cutting.rod());
        if (standard.error == null) slice(book, bench, cutter, Water.THREE, standard);
        if (pure.error == null) slice(book, bench, cutter, Water.FOUR, pure);
    }

    static void handoff(Builder page, ItemStack rod) {
        page.transfer()
            .inputs(rod)
            .outputs(rod)
            .line("route")
            .line("move")
            .line("check")
            .line("keep")
            .end();
    }

    private static void grow(GuideBook book, ItemStack bench, ItemStack furnace, Gas gas, BambooRecipes recipe,
        boolean sliceOnly) {
        Operation step = recipe.harvest.whole.operations.get(0);
        FluidStack fluid = gas.stack();
        if (fluid == null) return;
        Builder page = book.page("works.rod", bench)
            .inputs(recipe.input(0), recipe.input(1), recipe.input(2), book.fluid(fluid.copy()))
            .circuit(3)
            .related(furnace);
        if (sliceOnly) page.line("heat4", BambooRecipes.HEAT);
        else page.line("heat");
        page.line("gas", gas.name(), fluid.amount);
        single(page, step, recipe.rod(), recipe.harvest.whole.energy);
    }

    /** One real machine operation, without charging for the handoff or the rest of the chain. */
    static void single(Builder page, Operation step, ItemStack output, Object... note) {
        page.outputs(output)
            .timeFirstCost(step.ticks, step.power)
            .line("out", note)
            .end();
    }

    private static void slice(GuideBook book, ItemStack bench, ItemStack cutter, Water water, BambooRecipes recipe) {
        FluidStack fluid = water.stack();
        if (fluid == null) return;
        Builder page = book.page("works.cut", bench)
            .inputs(recipe.rod(), book.fluid(fluid.copy()))
            .related(cutter);
        wafers(page, recipe.harvest.sliced.operations.get(1), recipe.wafer(), recipe.dust(), water);
    }

    /** The process route combines equal products. Restore the two verified physical slots for NEI. */
    static void wafers(Builder page, Operation step, ItemStack first, ItemStack dust, Water water) {
        ItemStack second = first.copy();
        second.stackSize = Math.toIntExact(step.outputs.get(BambooRecipes.WAFER) - first.stackSize);
        page.outputs(first, second, dust)
            .line("in")
            .line("water", BambooRecipes.WATER_MB, water.grade)
            .timeFirstCost(step.ticks, step.power)
            .line("out")
            .end();
    }

    private static void lotus(GuideBook book) {
        ItemStack bench = book.part(LotusRecipes.KEY);
        if (bench == null) return;
        ItemStack furnace = gt(ItemList.Machine_Multi_BlastFurnace, 1);
        ItemStack freezer = gt(ItemList.Machine_Multi_VacuumFreezer, 1);
        new WorkshopLayouts().lotus(book, bench);
        book.page("works.locks", bench)
            .operation()
            .related(furnace, freezer, gt(ItemList.Hatch_Energy_LuV, 1))
            .line("owner")
            .line("power")
            .line("protect")
            .line("repair")
            .end();
        book.page("works.trial", bench)
            .operation()
            .related(furnace, freezer)
            .line("empty")
            .line("watch")
            .line("move")
            .line("take")
            .end();
        book.page("works.seat", bench)
            .operation()
            .inputs(
                part(book, "flytrap_frame", 17),
                gt(ItemList.Casing_HeatProof, 9),
                gt(ItemList.Casing_FrostProof, 9),
                gt(ItemList.Hatch_Output_Bus_LV, 1))
            .line("below")
            .line("walls")
            .line("spine")
            .line("bus")
            .end();
        Contract plates = contract("biotech:lotus/atomic_separation_catalyst");
        Contract dust = contract("biotech:lotus/atomic_separation_catalyst_dust");
        if (plates != null) {
            GTRecipe blast = plates.blast;
            Builder page = book.page("works.plates", bench)
                .inputs(blast.mInputs[0].copy(), blast.mInputs[1].copy(), book.fluid(blast.mFluidInputs[0].copy()))
                .related(furnace)
                .line("heat", plates.pair.minimumHeat)
                .line("fluid", blast.mFluidInputs[0].amount);
            single(page, plates.pair.furnace.operations.get(0), blast.mOutputs[0].copy());
        }
        if (dust != null) {
            GTRecipe blast = dust.blast;
            Builder page = book.page("works.dust", bench)
                .inputs(blast.mInputs[0].copy())
                .circuit(1)
                .related(furnace)
                .line("heat", dust.pair.minimumHeat)
                .line("select");
            single(page, dust.pair.furnace.operations.get(0), blast.mOutputs[0].copy());
        }
        // Both verified routes end with the same freezer recipe. List that physical operation just once.
        Contract matched = plates != null ? plates : dust;
        if (matched == null) return;
        GTRecipe cool = matched.cool;
        Builder freeze = book.page("works.freeze", bench)
            .inputs(cool.mInputs[0].copy())
            .related(freezer)
            .line("in")
            .line("empty");
        single(freeze, matched.pair.freezer.operations.get(0), cool.mOutputs[0].copy());
        book.page("works.direct", bench)
            .transfer()
            .inputs(cool.mInputs[0].copy())
            .outputs(cool.mInputs[0].copy())
            .related(furnace, freezer, new ItemStack(Items.paper))
            .line("paper")
            .line("hot")
            .line("blocked")
            .line("stop")
            .end();
        book.page("works.buffer", bench)
            .transfer()
            .inputs(cool.mInputs[0].copy())
            .outputs(cool.mInputs[0].copy())
            .related(new ItemStack(Items.redstone), gt(ItemList.Hatch_Output_Bus_LV, 1))
            .line("link")
            .line("order")
            .line("full")
            .line("reload")
            .end();
        book.page("works.restart", bench)
            .operation()
            .related(freezer, new ItemStack(Items.paper), new ItemStack(Items.redstone))
            .line("ready")
            .line("stop")
            .line("relink")
            .line("keep")
            .end();
    }

    private static Contract contract(String id) {
        try {
            return LotusRecipes.lookup(id);
        } catch (IllegalStateException | LinkageError unavailable) {
            // A missing plate route must not hide an independently verified dust recipe, or vice versa.
            return null;
        }
    }
}
