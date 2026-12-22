package biotech.content.gtnh.guide;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.resonance.ResonanceParts;
import biotech.content.gtnh.tidal.TidalParts;
import biotech.content.plan.FlytrapDrawing;
import biotech.core.structure.ResonanceShape;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.MetaTileEntityIDs;

/** In-world work only. Assembly recipes live in GT. A completed structure never leaves the site as an item. */
final class PortPages {

    private PortPages() {}

    static void add(GuideBook book) {
        construction(book);
        tidal(book);
        resonance(book);
    }

    private static ItemStack count(ItemStack part, int amount) {
        if (part == null) return null;
        ItemStack stack = part.copy();
        stack.stackSize = amount;
        return stack;
    }

    private static void construction(GuideBook book) {
        ItemStack terminal = book.part("construction_terminal");
        ItemStack nursery = book.part("industrial_nursery");
        ItemStack desk = book.part("nesting_desk");
        ItemStack frame = book.part("flytrap_frame");
        ItemStack glass = book.part("flytrap_glass");
        ItemStack stem = book.part("flytrap_stem");
        ItemStack controller = book.part("platinum_flytrap");
        ItemStack input = ItemList.Hatch_Input_Bus_LV.get(1);
        ItemStack power = ItemList.Hatch_Energy_EV.get(1);
        // The terminal faces south. These two outward-facing construction ports are separate from the flytrap.
        book.page("port.site", terminal)
            .operation()
            .at(-1, 0, input)
            .at(0, 0, terminal)
            .at(1, 0, power)
            .related(nursery)
            .line("owner")
            .line("bus")
            .line("power")
            .line("plot")
            .end();
        book.page("port.plan", terminal)
            .operation()
            .related(nursery)
            .line("open")
            .line("project")
            .line("power", FlytrapDrawing.STEP_EU)
            .line("start")
            .end();
        book.page("port.crown", terminal)
            .operation()
            .inputs(count(frame, 8), count(glass, 4))
            .related(nursery)
            .line("plan")
            .line("pack")
            .line("inspect", 12 * FlytrapDrawing.STEP_EU)
            .line("next")
            .end();
        book.page("port.shell", terminal)
            .operation()
            .inputs(count(frame, 34), count(glass, 9), count(stem, 4))
            .related(nursery)
            .line("plot")
            .line("bill", 47 * FlytrapDrawing.STEP_EU)
            .line("manual")
            .line("inspect")
            .end();
        book.page("port.extend", terminal)
            .operation()
            .inputs(count(frame, 26), count(glass, 5), count(stem, 4))
            .related(nursery)
            .line("next")
            .line("reuse")
            .line("bill", 35 * FlytrapDrawing.STEP_EU)
            .line("manual")
            .end();
        book.page("port.fit", terminal)
            .operation()
            .inputs(
                controller,
                ItemList.Hatch_Input_Bus_LV.get(2),
                ItemList.Hatch_Output_Bus_LV.get(1),
                ItemList.Hatch_Energy_EV.get(1),
                ItemList.Hatch_Maintenance.get(1))
            .related(nursery)
            .line("controller")
            .line("bus")
            .line("hatch")
            .line("inspect")
            .end();
        book.page("port.returns", terminal)
            .operation()
            .related(nursery)
            .line("pause")
            .line("bus")
            .line("cancel")
            .line("keep")
            .end();
        // Face the nursery north towards the existing plant. The two ports turn with it.
        book.page("port.parent", nursery)
            .operation()
            .at(0, -3, controller)
            .at(-1, 0, power)
            .at(0, 0, nursery)
            .at(1, 0, input)
            .line("mother")
            .line("distance")
            .line("face")
            .line("ports")
            .end();
        book.page("port.child", nursery)
            .operation()
            .inputs(count(frame, 34), count(glass, 9), count(stem, 4))
            .line("plot")
            .line("plan", FlytrapDrawing.STEP_EU)
            .line("manual")
            .line("inspect")
            .end();
        book.page("port.commission", nursery)
            .operation()
            .related(controller)
            .line("empty")
            .line("inspect")
            .line("copy")
            .line("resume")
            .end();
        book.page("port.estimate", desk)
            .operation()
            .at(0, 0, desk)
            .voxel(-1, -1, 0, input)
            .voxel(0, -1, 0, terminal)
            .voxel(1, -1, 0, power)
            .related(terminal, nursery)
            .line("place")
            .line("owner")
            .line("read")
            .line("next")
            .end();
        book.page("port.sign", desk)
            .operation()
            .inputs(new ItemStack(Items.paper))
            .related(terminal, nursery)
            .line("inspect")
            .line("click")
            .line("read")
            .line("keep")
            .end();
    }

    private static ItemStack cells(int amount) {
        Block cell = TidalParts.cell();
        return cell == null ? null : new ItemStack(cell, amount, TidalParts.CELL_META);
    }

    private static void tidal(GuideBook book) {
        ItemStack board = book.part("tidal_backplane");
        ItemStack relay = book.part("tidal_relay");
        ItemStack bus = book.part("tidal_bus");
        ItemStack frame = book.part("frame_tidal");
        ItemStack glass = book.part("glass_tidal");
        ItemStack inlet = ItemList.Hatch_Energy_EV.get(1);
        ItemStack outlet = GregTechAPI.sBlockMachines == null ? null
            : new ItemStack(GregTechAPI.sBlockMachines, 1, MetaTileEntityIDs.DYNAMO_HATCH_EV.ID);
        book.page("port.pod", board)
            .operation()
            .inputs(count(frame, 62), count(glass, 34), cells(9), bus, relay)
            .line("size")
            .line("wall")
            .line("cells")
            .line("air")
            .end();
        book.page("port.walls", board)
            .operation()
            .related(bus, relay)
            .line("front")
            .line("relay")
            .line("bus")
            .line("port")
            .end();
        book.page("port.district", board)
            .operation()
            .inputs(count(frame, 21), count(glass, 2), bus, relay, inlet, outlet)
            .line("size")
            .line("core")
            .line("sides")
            .line("inlet")
            .end();
        book.page("port.height", board)
            .operation()
            .inputs(count(frame, 28), count(glass, 36), cells(9))
            .line("limit")
            .line("move")
            .line("section")
            .line("cells")
            .end();
        book.page("port.backup", board)
            .operation()
            .inputs(count(frame, 21), count(glass, 2), cells(1), relay, inlet, outlet)
            .line("case")
            .line("cell")
            .line("board")
            .line("power")
            .end();
        book.page("port.capacity", board)
            .operation()
            .related(cells(1))
            .line("cell")
            .line("backup", TidalParts.CELL_EU / 1000000)
            .line("section", 9 * TidalParts.CELL_EU / 1000000)
            .line("empty")
            .end();
        book.page("port.switch", board)
            .operation()
            .related(bus, relay)
            .line("check")
            .line("toggle")
            .line("cycle")
            .line("restart")
            .end();
        book.page("port.power", board)
            .operation()
            .related(inlet, outlet)
            .line("input", TidalParts.BUS_LIMIT)
            .line("output", TidalParts.VOLTAGE)
            .line("loss", TidalParts.EFFICIENCY / 10)
            .line("remove")
            .end();
        book.page("port.branch", board)
            .operation()
            .inputs(count(frame, 62), count(glass, 34), cells(9), count(bus, 7), relay)
            .line("offset")
            .line("wall")
            .line("join")
            .line("shared")
            .end();
        book.page("port.selector", board)
            .operation()
            .inputs(bus)
            .line("stop")
            .line("click")
            .line("one")
            .line("reset")
            .end();
        book.page("port.reserve", board)
            .operation()
            .inputs(new ItemStack(Blocks.lever))
            .line("low")
            .line("click")
            .line("keep")
            .line("resume")
            .end();
    }

    private static void resonance(GuideBook book) {
        // The project catalogue has planning consoles with these same names. Only the standalone blocks work.
        ItemStack hub = GameRegistry.findItemStack("biotech", "resonance_hub", 1);
        ItemStack root = GameRegistry.findItemStack("biotech", "resonance_root", 1);
        ItemStack bud = book.part("resonance_bud");
        ItemStack controller = book.part("platinum_flytrap");
        ItemStack power = ItemList.Hatch_Energy_EV.get(1);
        book.page("port.column", hub)
            .operation()
            .at(0, 0, hub)
            .voxel(0, ResonanceShape.PROCESSOR.dy, 0, controller)
            .voxel(0, ResonanceShape.BUD.dy, 0, bud)
            .voxel(0, ResonanceShape.ROOT.dy, 0, root)
            .voxel(0, ResonanceShape.INLET.dy, 0, power)
            .related(controller, bud, root, power)
            .line("team")
            .line("order")
            .line("hatch")
            .line("feed")
            .end();
        book.page("port.resonance", hub)
            .operation()
            .inputs(bud, root, power)
            .related(controller)
            .line("check")
            .line("toggle")
            .line("limit", ResonanceParts.DRAW_LIMIT)
            .line("reload")
            .end();
        book.page("port.boost", hub)
            .operation()
            .related(root, bud, controller)
            .line("paid")
            .line("extra")
            .line("skip")
            .line("stock")
            .end();
        book.page("port.conversion", hub)
            .operation()
            .related(root, bud, controller)
            .line("ratio", ResonanceParts.EFFICIENCY / 100)
            .line("base")
            .line("cost")
            .line("idle")
            .end();
    }
}
