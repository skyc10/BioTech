package biotech.content.gtnh.guide;

import static biotech.content.gtnh.neural.NeuralLayout.CAD;
import static biotech.content.gtnh.neural.NeuralLayout.EYE;
import static biotech.content.gtnh.neural.NeuralLayout.HIVE;
import static biotech.content.gtnh.neural.NeuralLayout.LOWER;
import static biotech.content.gtnh.neural.NeuralLayout.NORTH;
import static biotech.content.gtnh.neural.NeuralLayout.SOUTH;
import static biotech.content.gtnh.neural.NeuralLayout.SYNAPSE;
import static biotech.content.gtnh.neural.NeuralLayout.VALVE;
import static biotech.content.gtnh.neural.NeuralLayout.VALVE_X;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.corridor.CorridorParts;
import biotech.content.gtnh.neural.NeuralLayout;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.MetaTileEntityIDs;

/** The GT assembler is the only manufacturing source. The sorter keeps every receipt and ingot mould. */
final class NeuralPages {

    private NeuralPages() {}

    static void add(GuideBook book) {
        ItemStack station = book.part(CorridorParts.KEY);
        ItemStack valve = book.part(VALVE);
        ItemStack input = ItemList.Hatch_Input_Bus_LV.get(1);
        ItemStack power = new ItemStack(GregTechAPI.sBlockMachines, 1, MetaTileEntityIDs.ENERGY_HATCH_LV.ID);
        ItemStack paper = new ItemStack(Items.paper);
        ItemStack manual = new ItemStack(Items.book);
        ItemStack synapse = book.part(SYNAPSE.name), cad = book.part(CAD.name);
        ItemStack hive = book.part(HIVE.name), eye = book.part(EYE.name);

        for (NeuralLayout level : NeuralLayout.values()) {
            GuideBook.Builder plan = book.page("neural." + level.name, book.part(level.name))
                .operation();
            for (NeuralLayout layer : NeuralLayout.values()) {
                if (layer == level) plan.at(0, 0, book.part(layer.name));
                else if (layer.height < level.height)
                    plan.voxel(0, layer.height - level.height, 0, book.part(layer.name));
            }
            plan.voxel(0, LOWER - level.height, 0, input);
            for (int lane : new int[] { NORTH, SOUTH }) {
                if (level == SYNAPSE) {
                    plan.at(0, lane, station)
                        .at(VALVE_X, lane, valve);
                } else {
                    plan.voxel(0, -level.height, lane, station)
                        .voxel(VALVE_X, -level.height, lane, valve);
                }
                plan.voxel(0, LOWER - level.height, lane, power);
            }
            if (level != SYNAPSE) plan.localLayout();
            plan.line("make", level.selector)
                .line("place")
                .line("check")
                .line("action")
                .end();
        }

        book.page("neural.order", synapse)
            .operation()
            .related(station, CorridorParts.gauge(), paper, power)
            .line("owner")
            .line("mould")
            .line("sign", CorridorParts.CONFIRM_TICKS)
            .line("power", CorridorParts.PLAN.route.energy)
            .end();

        int pieces = CorridorParts.PLAN.pieces;
        book.page("neural.single", synapse)
            .transfer()
            .inputs(CorridorParts.material(false, 1), CorridorParts.material(true, pieces + 1))
            .related(input, valve, station, paper, manual)
            .line("load")
            .line("side")
            .line("next", pieces)
            .line("keep")
            .end();
        book.page("neural.pair", synapse)
            .transfer()
            .inputs(CorridorParts.material(false, 2), CorridorParts.material(true, 2 * pieces + 1))
            .related(input, valve, manual, cad, hive)
            .line("valve")
            .line("jobs")
            .line("loop", 2 * pieces)
            .line("return")
            .end();
        book.page("neural.copy", cad)
            .operation()
            .related(synapse, valve, station, paper, manual)
            .line("source")
            .line("empty")
            .line("time", CorridorParts.CONFIRM_TICKS)
            .line("keep")
            .end();
        book.page("neural.priority", hive)
            .transfer()
            .inputs(CorridorParts.material(false, 4), CorridorParts.material(true, 4 * pieces + 2))
            .related(input, station, paper, manual, eye)
            .line("example")
            .line("first")
            .line("next")
            .line("cost", 4 * CorridorParts.PLAN.route.energy)
            .end();
        book.page("neural.shift", hive)
            .operation()
            .related(new ItemStack(Blocks.redstone_torch), station, input, valve)
            .line("sign")
            .line("start")
            .line("turn")
            .line("limit")
            .end();
        book.page("neural.readings", eye)
            .operation()
            .related(synapse, hive, input, station)
            .line("live")
            .line("stock")
            .line("travel")
            .line("blocked")
            .end();
    }
}
