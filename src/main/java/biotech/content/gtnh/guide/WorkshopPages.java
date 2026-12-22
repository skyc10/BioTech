package biotech.content.gtnh.guide;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import biotech.content.gtnh.bamboo.BambooParts;
import biotech.content.gtnh.bamboo.BambooRecipes;
import biotech.content.gtnh.bamboo.BambooRecipes.Gas;
import biotech.content.gtnh.bamboo.BambooRecipes.Water;
import biotech.content.gtnh.lotus.LotusRecipes;
import biotech.content.gtnh.lotus.LotusRecipes.Contract;
import biotech.core.industry.ProcessRoute.Operation;
import biotech.core.structure.BambooShape;
import biotech.core.structure.LotusShape;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.util.GTOreDictUnificator;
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
        benchPlan(book, bench, furnace, cutter);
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
        for (Gas gas : Gas.values()) grow(book, bench, furnace, gas);
        for (Water water : Water.values()) slice(book, bench, cutter, water);
    }

    private static void benchPlan(GuideBook book, ItemStack bench, ItemStack furnace, ItemStack cutter) {
        GuideBook.Builder plan = book.page("works.bench", bench)
            .operation()
            .at(0, -2, furnace);
        for (BambooShape.Cell cell : BambooShape.DESK) {
            ItemStack machine;
            switch (cell.part) {
                case DESK:
                    machine = bench;
                    break;
                case RODS:
                    machine = gt(ItemList.Hatch_Output_Bus_ULV, 1);
                    break;
                case BULK:
                case CRYSTAL:
                case DOPANT:
                    machine = gt(ItemList.Hatch_Input_Bus_LV, 1);
                    break;
                default:
                    throw new IllegalStateException("Unknown bench port " + cell.part);
            }
            plan.at(cell.x, cell.z, machine);
        }
        // Both optional towers lie outside the five-cell bench row, including their bottom rings.
        for (BambooShape.Cell cell : BambooShape.STALK) towerCell(book, plan, cell, cutter);
        for (BambooShape.Cell cell : BambooShape.SLICER) towerCell(book, plan, cell, cutter);
        plan.line("owner")
            .line("ports")
            .line("order")
            .line("furnace")
            .end();
    }

    private static void towerCell(GuideBook book, GuideBook.Builder plan, BambooShape.Cell cell, ItemStack cutter) {
        ItemStack block = cutter;
        if (cell.part != BambooShape.Part.CUTTER) {
            String id = BambooParts.material(cell.part);
            block = book.part(id.substring(id.indexOf(':') + 1));
        }
        plan.voxel(cell.x, cell.y, cell.z, block);
    }

    private static void grow(GuideBook book, ItemStack bench, ItemStack furnace, Gas gas) {
        BambooRecipes recipe = BambooRecipes.discover(gas, Water.THREE);
        if (recipe.error != null) return;
        Operation step = recipe.harvest.whole.operations.get(0);
        FluidStack fluid = gas.stack();
        if (fluid == null) return;
        book.page("works.rod", bench)
            .inputs(recipe.input(0), recipe.input(1), recipe.input(2), book.fluid(fluid.copy()))
            .circuit(3)
            .outputs(recipe.rod())
            .related(furnace)
            .line("heat")
            .line("gas", gas.name(), fluid.amount)
            .timeFirstCost(step.ticks, step.power)
            .line("out", recipe.harvest.whole.energy)
            .end();
    }

    private static void slice(GuideBook book, ItemStack bench, ItemStack cutter, Water water) {
        // The second hop verifies the rod against the nitrogen catalog. It never consumes another gas charge.
        BambooRecipes recipe = BambooRecipes.discover(Gas.NITROGEN, water);
        if (recipe.error != null) return;
        Operation step = recipe.harvest.sliced.operations.get(1);
        FluidStack fluid = water.stack();
        if (fluid == null) return;
        book.page("works.cut", bench)
            .inputs(recipe.rod(), book.fluid(fluid.copy()))
            .outputs(
                gt(ItemList.Circuit_Silicon_Wafer4, 64),
                gt(ItemList.Circuit_Silicon_Wafer4, 32),
                GTOreDictUnificator.get(OrePrefixes.dust, Materials.SiliconSG, 32))
            .related(cutter)
            .line("in")
            .line("water", fluid.amount, water == Water.THREE ? 3 : 4)
            .timeFirstCost(step.ticks, step.power)
            .line("out")
            .end();
    }

    private static void lotus(GuideBook book) {
        ItemStack bench = book.part(LotusRecipes.KEY);
        if (bench == null) return;
        ItemStack furnace = gt(ItemList.Machine_Multi_BlastFurnace, 1);
        ItemStack freezer = gt(ItemList.Machine_Multi_VacuumFreezer, 1);
        lotusPlan(book, bench, furnace, freezer);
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
            book.page("works.plates", bench)
                .inputs(blast.mInputs[0].copy(), blast.mInputs[1].copy(), book.fluid(blast.mFluidInputs[0].copy()))
                .outputs(blast.mOutputs[0].copy())
                .related(furnace)
                .line("heat", plates.pair.minimumHeat)
                .line("fluid", blast.mFluidInputs[0].amount)
                .timeFirstCost(blast.mDuration, blast.mEUt)
                .line("out")
                .end();
        }
        if (dust != null) {
            GTRecipe blast = dust.blast;
            book.page("works.dust", bench)
                .inputs(blast.mInputs[0].copy())
                .circuit(1)
                .outputs(blast.mOutputs[0].copy())
                .related(furnace)
                .line("heat", dust.pair.minimumHeat)
                .line("select")
                .timeFirstCost(blast.mDuration, blast.mEUt)
                .line("out")
                .end();
        }
        // Both verified routes end with the same freezer recipe. List that physical operation just once.
        Contract pair = plates != null ? plates : dust;
        if (pair == null) return;
        GTRecipe cool = pair.cool;
        book.page("works.freeze", bench)
            .inputs(cool.mInputs[0].copy())
            .outputs(cool.mOutputs[0].copy())
            .related(freezer)
            .line("in")
            .line("empty")
            .timeFirstCost(cool.mDuration, cool.mEUt)
            .line("out")
            .end();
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

    private static void lotusPlan(GuideBook book, ItemStack bench, ItemStack furnace, ItemStack freezer) {
        ItemStack output = gt(ItemList.Hatch_Output_Bus_LV, 1);
        GuideBook.Builder plan = book.page("works.lotus", bench)
            .operation()
            .at(LotusShape.FURNACE.dx, 0, furnace)
            .at(LotusShape.HOT_BUS.dx, 0, output)
            .at(LotusShape.BENCH.dx, 0, bench)
            .at(LotusShape.COOLING_INLET.dx, 0, gt(ItemList.Hatch_Input_Bus_LV, 1))
            .at(LotusShape.FREEZER.dx, 0, freezer);
        // The compulsory cold outlet is the sixth cell in the row. Only the seat below is optional.
        plan.voxel(LotusShape.COLD_BUS.dx, 0, 0, output);
        for (LotusShape.Cell cell : LotusShape.SEAT) {
            ItemStack block;
            switch (cell.part) {
                case OUTPUT:
                    block = output;
                    break;
                case HOT_SHELL:
                    block = gt(ItemList.Casing_HeatProof, 1);
                    break;
                case COLD_SHELL:
                    block = gt(ItemList.Casing_FrostProof, 1);
                    break;
                case FRAME:
                    block = book.part("flytrap_frame");
                    break;
                default:
                    throw new IllegalStateException("Unknown lotus seat " + cell.part);
            }
            plan.voxel(cell.x, cell.y, cell.z, block);
        }
        plan.line("control")
            .line("hot")
            .line("cold")
            .line("out")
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
