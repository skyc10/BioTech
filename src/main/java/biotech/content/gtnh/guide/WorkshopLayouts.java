package biotech.content.gtnh.guide;

import java.util.function.BiFunction;
import java.util.function.Function;

import net.minecraft.command.CommandException;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.bamboo.BambooRecipes;
import biotech.content.gtnh.bill.BillStructures;
import biotech.content.gtnh.guide.GuideBook.Builder;
import biotech.content.gtnh.lotus.LotusRecipes;
import biotech.content.plan.AssemblyPlan;
import biotech.content.plan.StructureKit;
import biotech.content.plan.StructureKit.Piece;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.LotusShape;
import gregtech.api.enums.ItemList;

/**
 * South-facing GTNH 2.9.3 examples for the Twin Lotus and bamboo furnace lines.
 * The GT shells and power supply give context to the actual placement kits. Never add them to a kit quote.
 */
final class WorkshopLayouts {

    private final Function<ItemList, ItemStack> gt;
    private final BiFunction<StructureKit, Piece, ItemStack> sample;

    WorkshopLayouts() {
        this(item -> item.hasBeenSet() ? item.get(1) : null, BillStructures::sample);
    }

    WorkshopLayouts(Function<ItemList, ItemStack> gt, BiFunction<StructureKit, Piece, ItemStack> sample) {
        this.gt = gt;
        this.sample = sample;
    }

    private void kit(Builder plan, StructureKit kit) {
        for (AssemblyPlan.Cell cell : AssemblyPlan.of(kit, Facing.SOUTH).cells) {
            if (cell.piece == null) continue;
            ItemStack block;
            try {
                block = sample.apply(kit, cell.piece);
            } catch (CommandException unavailable) {
                // A missing example invalidates only this model. The book still indexes actual processes.
                block = null;
            }
            if (cell.y == 0 && !cell.optional) plan.at(cell.x, cell.z, block);
            else plan.voxel(cell.x, cell.y, cell.z, block);
        }
    }

    void bamboo(GuideBook book, ItemStack bench) {
        Builder plan = book.page("works.bench", bench)
            .operation();
        kit(plan, StructureKit.BAMBOO);
        // The three rows behind the desk fit on the overhead plan. The optional direct buffer is further north.
        plan.at(-1, -2, gt.apply(ItemList.Hatch_Input_Bus_LV))
            .at(0, -2, gt.apply(ItemList.Machine_Multi_BlastFurnace))
            .at(1, -2, gt.apply(ItemList.Hatch_Output_Bus_LV))
            .at(-1, -4, gt.apply(ItemList.Hatch_Input_IV))
            .at(0, -4, gt.apply(ItemList.Hatch_Energy_IV))
            .at(1, -4, gt.apply(ItemList.Hatch_Maintenance))
            .voxel(0, 0, -5, gt.apply(ItemList.Battery_Buffer_2by2_IV));
        for (int x = -1; x <= 1; x++) plan.at(x, -3, gt.apply(ItemList.Casing_HeatProof));
        furnace(plan, 0, -2, ItemList.Casing_Coil_HSSS, ItemList.Hatch_Muffler_IV);
        plan.line("owner")
            .line("ports")
            .line("order")
            .line("furnace")
            .end();
        book.page("works.bamboo_body", bench)
            .operation()
            .related(
                gt.apply(ItemList.Machine_Multi_BlastFurnace),
                gt.apply(ItemList.Casing_Coil_HSSS),
                gt.apply(ItemList.Battery_Buffer_2by2_IV))
            .line("example")
            .line("coil", BambooRecipes.HEAT)
            .line("power")
            .line("kit")
            .end();
    }

    void lotus(GuideBook book, ItemStack bench) {
        ItemStack output = gt.apply(ItemList.Hatch_Output_Bus_LV);
        Builder plan = book.page("works.lotus", bench)
            .operation()
            .at(LotusShape.FURNACE.dx, 0, gt.apply(ItemList.Machine_Multi_BlastFurnace))
            .at(LotusShape.HOT_BUS.dx, 0, output)
            .at(LotusShape.BENCH.dx, 0, bench)
            .at(LotusShape.COOLING_INLET.dx, 0, gt.apply(ItemList.Hatch_Input_Bus_LV))
            .at(LotusShape.FREEZER.dx, 0, gt.apply(ItemList.Machine_Multi_VacuumFreezer))
            .voxel(LotusShape.COLD_BUS.dx, 0, 0, output);
        // Only the six named positions above are fixed by the link. This example includes the plate route's tank.
        int hot = LotusShape.FURNACE.dx;
        plan.voxel(hot - 1, 0, 0, gt.apply(ItemList.Hatch_Energy_LuV))
            .voxel(hot - 1, 0, -1, gt.apply(ItemList.Hatch_Input_Bus_LV))
            .voxel(hot - 1, 0, -2, gt.apply(ItemList.Hatch_Maintenance))
            .voxel(hot, 0, -2, gt.apply(ItemList.Hatch_Input_LV))
            .voxel(hot, 0, -1, gt.apply(ItemList.Casing_HeatProof))
            .voxel(hot + 1, 0, -1, gt.apply(ItemList.Casing_HeatProof))
            .voxel(hot + 1, 0, -2, gt.apply(ItemList.Casing_HeatProof));
        furnace(plan, hot, 0, ItemList.Casing_Coil_Trinium, ItemList.Hatch_Muffler_LV);
        freezer(plan);
        kit(plan, StructureKit.LOTUS_SEAT);
        plan.line("control")
            .line("hot")
            .line("cold")
            .line("out")
            .end();
        book.page("works.lotus_body", bench)
            .operation()
            .related(
                gt.apply(ItemList.Machine_Multi_BlastFurnace),
                gt.apply(ItemList.Machine_Multi_VacuumFreezer),
                gt.apply(ItemList.Casing_Coil_Trinium),
                gt.apply(ItemList.Hatch_Input_LV))
            .line("fixed", LotusShape.values().length)
            .line("example")
            .line("tank")
            .line("kit", LotusShape.SEAT.size())
            .end();
        book.page("works.lotus_cores", bench)
            .operation()
            .related(
                gt.apply(ItemList.Hatch_Muffler_LV),
                gt.apply(ItemList.Casing_HeatProof),
                gt.apply(ItemList.Casing_FrostProof))
            .line("coil", LotusRecipes.HEAT)
            .line("air")
            .line("cold")
            .line("floor")
            .end();
    }

    /** Two rings above the machine-specific foundation, with a clear shaft below the roof vent. */
    private void furnace(Builder plan, int controllerX, int controllerZ, ItemList coil, ItemList vent) {
        ItemStack casing = gt.apply(ItemList.Casing_HeatProof);
        ItemStack winding = gt.apply(coil);
        for (int x = controllerX - 1; x <= controllerX + 1; x++) {
            for (int z = controllerZ - 2; z <= controllerZ; z++) {
                if (x == controllerX && z == controllerZ - 1) {
                    plan.voxel(x, 3, z, gt.apply(vent));
                } else {
                    plan.voxel(x, 1, z, winding)
                        .voxel(x, 2, z, winding)
                        .voxel(x, 3, z, casing);
                }
            }
        }
    }

    /** The freezer controller is on the middle layer. Its lower shell is compulsory even without the seat. */
    private void freezer(Builder plan) {
        int center = LotusShape.FREEZER.dx;
        ItemStack casing = gt.apply(ItemList.Casing_FrostProof);
        for (int x = center - 1; x <= center + 1; x++) {
            for (int z = -2; z <= 0; z++) {
                plan.voxel(x, -1, z, casing)
                    .voxel(x, 1, z, casing);
                if (z == 0 || x == center && z == -1) continue;
                ItemStack block = x == center + 1
                    ? gt.apply(z == -1 ? ItemList.Hatch_Energy_LuV : ItemList.Hatch_Maintenance)
                    : casing;
                plan.voxel(x, 0, z, block);
            }
        }
    }
}
