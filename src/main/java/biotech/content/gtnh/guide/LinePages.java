package biotech.content.gtnh.guide;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.corridor.CorridorParts;
import biotech.core.industry.corridor.CorridorPlan;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.MetaTileEntityIDs;

/** Sorting preserves both grades of gold. Even the replaced wall is a return, never a crafting result. */
final class LinePages {

    private LinePages() {}

    static void add(GuideBook book) {
        CorridorPlan plan = CorridorParts.PLAN;
        int pair = plan.pieces * 2;
        ItemStack station = book.part(CorridorParts.KEY);
        ItemStack root = book.part("root_tile");
        ItemStack bud = book.part("bud_wall");
        ItemStack membrane = book.part("honey_membrane");
        ItemStack window = book.part("ring_window");
        ItemStack valve = book.part("season_valve");
        ItemStack tools = book.part("tool_wall");
        ItemStack molt = book.part("molting_wall");
        ItemStack input = ItemList.Hatch_Input_Bus_LV.get(1);
        ItemStack output = ItemList.Hatch_Output_Bus_LV.get(1);
        ItemStack power = new ItemStack(GregTechAPI.sBlockMachines, 1, MetaTileEntityIDs.ENERGY_HATCH_LV.ID);
        ItemStack mould = CorridorParts.gauge();
        ItemStack paper = new ItemStack(Items.paper);
        ItemStack manual = new ItemStack(Items.book);
        ItemStack shears = new ItemStack(Items.shears);
        ItemStack stick = new ItemStack(Items.stick);

        book.page("line.layout", station)
            .operation()
            .at(-2, 0, input)
            .at(-1, 0, bud)
            .at(0, 0, station)
            .at(1, 0, membrane)
            .at(2, 0, output)
            .at(1, -1, output)
            .voxel(0, -1, 0, power)
            .voxel(0, 1, 0, window)
            .line("feed")
            .line("ingots")
            .line("nuggets")
            .line("vertical")
            .end();

        book.page("line.access", station)
            .operation()
            .related(root, bud, membrane, window, valve, tools, molt)
            .line("owner")
            .line("chunk")
            .line("ports")
            .line("clear")
            .end();

        book.page("line.controls", station)
            .operation()
            .related(valve, tools, molt, paper, manual, stick, shears)
            .line("inspect")
            .line("plain")
            .line("keep")
            .line("sneak")
            .end();

        book.page("line.sort", station)
            .transfer()
            .inputs(CorridorParts.material(false, 2), CorridorParts.material(true, pair + 1))
            .outputs(CorridorParts.material(false, 2), CorridorParts.material(true, pair))
            .related(power, mould, paper)
            .line("hatch")
            .line("load")
            .line("confirm", CorridorParts.CONFIRM_TICKS)
            .line("keep")
            .end();

        book.page("line.collect", station)
            .operation()
            .related(shears, power, membrane)
            .line("cost", plan.route.peakPower, plan.route.ticks)
            .line("total", plan.route.energy * 2)
            .line("cancel")
            .line("take")
            .end();

        book.page("line.reuse", station)
            .transfer()
            .inputs(CorridorParts.material(false, 2), CorridorParts.material(true, pair))
            .outputs(CorridorParts.material(false, 2), CorridorParts.material(true, pair))
            .related(membrane, mould, paper)
            .line("first")
            .line("bins", plan.sideLimit, plan.overflowLimit)
            .line("reserve")
            .line("repeat")
            .end();

        book.page("line.root", root)
            .transfer()
            .related(input, output)
            .line("path")
            .line("source")
            .line("target")
            .line("sample")
            .end();

        book.page("line.bud", bud)
            .transfer()
            .inputs(CorridorParts.material(false, 1), CorridorParts.material(true, plan.pieces + 1))
            .related(station, input, output, mould)
            .line("source")
            .line("target")
            .line("stage")
            .line("refill", plan.pieces)
            .end();

        book.page("line.honey", membrane)
            .transfer()
            .inputs(CorridorParts.material(false, 2), CorridorParts.material(true, pair))
            .outputs(CorridorParts.material(false, 2), CorridorParts.material(true, pair))
            .related(station, output)
            .line("source")
            .line("east")
            .line("north")
            .line("blocked")
            .end();

        book.page("line.window", window)
            .operation()
            .related(station)
            .line("place")
            .line("read")
            .line("inner")
            .line("outer")
            .end();

        book.page("line.valve", valve)
            .operation()
            .at(0, 0, valve)
            .at(-1, 0, input)
            .at(1, 0, station)
            .at(0, -1, output)
            .related(mould, paper, manual, stick)
            .line("place")
            .line("source")
            .line("north")
            .line("select")
            .end();

        book.page("line.stage", valve)
            .transfer()
            .inputs(CorridorParts.material(false, 2), CorridorParts.material(true, pair + 1))
            .related(station, stick, paper, manual)
            .line("draw")
            .line("feed", plan.pieces + 1, pair + 1)
            .line("return")
            .line("order")
            .end();

        book.page("line.change", valve)
            .operation()
            .related(station, paper, manual, shears, output)
            .line("pause")
            .line("repeat")
            .line("refund")
            .line("cancel")
            .end();

        book.page("line.tools", tools)
            .transfer()
            .inputs(mould)
            .outputs(mould)
            .related(station, paper, manual)
            .line("place")
            .line("clear")
            .line("inspect")
            .line("move")
            .end();

        book.page("line.service", molt)
            .operation()
            .at(0, 0, molt)
            .at(-1, 0, input)
            .at(1, 0, output)
            .at(0, -1, bud)
            .at(-1, -1, input)
            .at(1, -1, station)
            .at(0, -2, output)
            .related(valve)
            .line("place")
            .line("feed")
            .line("stock")
            .line("salvage")
            .end();

        book.page("line.molt", molt)
            .transfer()
            .inputs(valve)
            .outputs(bud)
            .related(station, paper, bud)
            .line("clear")
            .line("preview", CorridorParts.CONFIRM_TICKS)
            .line("replace")
            .line("keep")
            .end();
    }
}
