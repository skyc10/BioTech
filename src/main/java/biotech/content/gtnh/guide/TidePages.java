package biotech.content.gtnh.guide;

import static biotech.content.gtnh.tidal.TideRecipes.BLACK;
import static biotech.content.gtnh.tidal.TideRecipes.DUAL;
import static biotech.content.gtnh.tidal.TideRecipes.LUNG;
import static biotech.content.gtnh.tidal.TideRecipes.PORT;
import static biotech.content.gtnh.tidal.TideRecipes.STORAGE;
import static biotech.content.gtnh.tidal.TideRecipes.TOWERS;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.tidal.TidalParts;
import biotech.content.gtnh.tidal.TideRecipes;
import biotech.content.gtnh.tidal.TowerBill;
import biotech.core.power.TideDuty;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.TidalShape;
import biotech.core.structure.TidalShape.Cell;
import biotech.core.structure.TidalShape.Role;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.MetaTileEntityIDs;

/** South-facing examples use the same positions and controller offsets as the live EV backplane. */
final class TidePages {

    private TidePages() {}

    static void add(GuideBook book) {
        ItemStack dust = new ItemStack(Items.redstone), lever = new ItemStack(Blocks.lever),
            stick = new ItemStack(Items.stick), board = book.part("tidal_backplane");
        book.page("tide.port", book.part(PORT))
            .operation()
            .inputs(dust, stick)
            .related(board)
            .line("install")
            .line("read")
            .line("limits", TidalParts.BUS_LIMIT, TidalParts.VOLTAGE)
            .line("stop")
            .end();
        book.page("tide.black", book.part(BLACK))
            .operation()
            .inputs(dust, stick, lever)
            .related(board)
            .line("install")
            .line("start")
            .line("capacity", TidalParts.CELL_EU / 1000000)
            .line("separate")
            .end();
        book.page("tide.storage", book.part(STORAGE))
            .operation()
            .inputs(dust, lever, stick, book.part("tidal_bus"))
            .related(board, book.part(DUAL))
            .line("charge")
            .line("stop")
            .line("select")
            .line("supply")
            .end();
        book.page("tide.dual", book.part(DUAL))
            .operation()
            .inputs(lever, stick)
            .related(board, book.part(STORAGE))
            .line("setup")
            .line("turn", TideDuty.RUN)
            .line("early")
            .line("stop")
            .end();
        book.page("tide.lung", book.part(LUNG))
            .operation()
            .inputs(lever, stick)
            .related(board, book.part(STORAGE))
            .line("meter")
            .line("start")
            .line("floor", TidalParts.LOW_PERMILLE / 10)
            .line("stop")
            .end();
        placements(book);
        towers(book);
    }

    private static void placements(GuideBook book) {
        Map<Role, ItemStack> parts = new EnumMap<>(Role.class);
        parts.put(Role.FRAME, book.part("frame_tidal"));
        parts.put(Role.GLASS, book.part("glass_tidal"));
        parts.put(Role.RELAY, book.part("tidal_relay"));
        parts.put(Role.BUS, book.part("tidal_bus"));
        parts.put(Role.BACKPLANE, book.part("tidal_backplane"));
        parts.put(
            Role.CELL,
            TidalParts.cell() == null ? null : new ItemStack(TidalParts.cell(), 1, TidalParts.CELL_META));
        parts.put(Role.INPUT, ItemList.Hatch_Energy_EV.get(1));
        parts.put(
            Role.OUTPUT,
            GregTechAPI.sBlockMachines == null ? null
                : new ItemStack(GregTechAPI.sBlockMachines, 1, MetaTileEntityIDs.DYNAMO_HATCH_EV.ID));

        model(book, "tide.district", PORT, parts).line("join")
            .line("height")
            .line("ports")
            .line("team")
            .end();
        model(book, "tide.box", BLACK, parts).line("own")
            .line("height")
            .line("ports")
            .line("core")
            .end();
        model(book, "tide.pod", STORAGE, parts).localLayout()
            .line("height")
            .line("size")
            .line("cell")
            .line("loss", TidalParts.EFFICIENCY / 10)
            .end();
        model(book, "tide.pair", DUAL, parts).line("height", TideRecipes.height(DUAL))
            .line("offset", TidalShape.BRANCH_OFFSET)
            .line("link", TidalShape.BRANCH_OFFSET)
            .line("fault")
            .end();
        model(book, "tide.reserve", LUNG, parts).localLayout()
            .line("height", TideRecipes.height(LUNG))
            .line("floor", TideDuty.floor(9 * TidalParts.CELL_EU, TidalParts.LOW_PERMILLE) / 1000000)
            .line("bank")
            .line("reset")
            .end();
    }

    private static GuideBook.Builder model(GuideBook book, String id, String name, Map<Role, ItemStack> parts) {
        ItemStack station = book.part(name);
        GuideBook.Builder page = book.page(id, station)
            .operation()
            .at(0, 0, station);
        TidalShape shape = TidalShape.of(Facing.SOUTH, BLACK.equals(name) ? 0 : 1);
        int height = TideRecipes.height(name);
        place(page, height, shape.cells, parts);
        if (DUAL.equals(name)) place(page, height, shape.branchCells, parts);
        return page;
    }

    private static void place(GuideBook.Builder page, int height, List<Cell> cells, Map<Role, ItemStack> parts) {
        for (Cell cell : cells) {
            if (cell.role == Role.AIR) continue;
            ItemStack part = parts.get(cell.role);
            int y = cell.dy - height;
            if (y == 0 && Math.abs(cell.dx) <= 2 && cell.dz >= -4 && cell.dz <= 0) page.at(cell.dx, cell.dz, part);
            else page.voxel(cell.dx, y, cell.dz, part);
        }
    }

    private static void towers(GuideBook book) {
        ItemStack station = book.part(TOWERS);
        book.page("tide.towers", station)
            .operation()
            .at(0, 0, station)
            .at(-1, 0, ItemList.Hatch_Input_Bus_LV.get(1))
            .at(1, 0, ItemList.Hatch_Output_Bus_LV.get(1))
            .line("own")
            .line("buses")
            .line("keep")
            .line("stock")
            .end();
        book.page("tide.shell", station)
            .operation()
            .inputs(book.part("frame_lung"), book.part("bus_lung"), book.part("glass_lung"))
            .line("classic", TowerBill.CLASSIC_FRAMES, TowerBill.CLASSIC_BUSES, TowerBill.CLASSIC_GLASS)
            .line("leaves", TowerBill.LEAF_FRAMES, TowerBill.LEAF_BUSES, TowerBill.LEAF_GLASS)
            .line("extra", TowerBill.FRAMES, TowerBill.BUSES)
            .line("surplus", TowerBill.RETURNED)
            .end();
        lot(book, station, "tide.paper", TowerBill.STACK, TowerBill.STACK).related(new ItemStack(Items.paper))
            .line("paper")
            .line("batches", TowerBill.PAIRS)
            .line("full")
            .line("end")
            .end();
        lot(book, station, "tide.trim", TowerBill.TAIL_FRAMES, TowerBill.TAIL_BUSES)
            .related(new ItemStack(Items.shears))
            .line("tail")
            .line("keep")
            .line("real")
            .line("exclude")
            .end();
    }

    private static GuideBook.Builder lot(GuideBook book, ItemStack station, String id, int frames, int buses) {
        ItemStack frame = book.part("frame_lung"), bus = book.part("bus_lung");
        if (frame != null) frame.stackSize = frames;
        if (bus != null) bus.stackSize = buses;
        return book.page(id, station)
            .transfer()
            .inputs(frame, bus)
            .outputs(frame, bus);
    }
}
