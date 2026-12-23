package biotech.content.gtnh.guide;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import net.minecraft.command.CommandException;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.gtnh.bill.BillStructures;
import biotech.content.plan.StructureKit;
import biotech.content.plan.StructureKit.Cell;
import biotech.content.plan.StructureKit.Piece;
import biotech.core.genesis.ark.LaunchPad;

/** The same placed blocks as the loom and ignition kits, viewed from the station under the cursor. */
final class ArkLayouts {

    private final List<Cell> cells;
    private final Map<Piece, ItemStack> samples = new EnumMap<>(Piece.class);

    private ArkLayouts(StructureKit kit, BiFunction<StructureKit, Piece, ItemStack> lookup) {
        cells = kit.layout();
        for (Cell cell : cells) {
            if (cell.piece == null) continue;
            try {
                samples.put(cell.piece, lookup.apply(kit, cell.piece));
            } catch (CommandException unavailable) {
                // GuideBook will skip an incomplete diagram. Keep unrelated stations and their operations.
                samples.put(cell.piece, null);
            }
        }
    }

    static void add(GuideBook book) {
        add(book, BillStructures::sample, book.part("genesis_engine"));
    }

    static void add(GuideBook book, BiFunction<StructureKit, Piece, ItemStack> lookup, ItemStack engine) {
        ArkLayouts loom = new ArkLayouts(StructureKit.SAIL, lookup);
        loom.view(book, "ark.tree", Piece.DYSON_TREE)
            .localLayout()
            .line("west")
            .line("hatch")
            .line("sail", ArkRecipes.WEAVE)
            .line("fruit", ArkRecipes.GROW)
            .end();

        ArkLayouts pier = new ArkLayouts(StructureKit.ARK, lookup);
        pier.view(book, "ark.layout", Piece.MYRIAD_BRAIN)
            .line("view")
            .line("north")
            .line("hatches")
            .line("south")
            .related(engine)
            .end();
        for (LaunchPad berth : LaunchPad.BERTHS) {
            String id = berth.role.id;
            String name = id.substring(id.indexOf(':') + 1);
            pier.view(book, "ark." + name, Piece.valueOf(berth.role.name()))
                .localLayout()
                .line("site")
                .line("neighbor")
                .line("rehearse")
                .line("launch")
                .end();
        }

        // ArkStation.budget inspects the pad from one block south of the brain, on the same level.
        if (!GuideBook.exists(engine)) return;
        Cell brain = pier.position(Piece.MYRIAD_BRAIN);
        GuideBook.Builder budget = book.page("ark.budget", engine)
            .operation()
            .localLayout()
            .at(0, 0, engine);
        pier.draw(budget, brain.x, brain.z + 1)
            .line("site")
            .line("click")
            .line("power")
            .line("next")
            .end();
    }

    private Cell position(Piece origin) {
        for (Cell cell : cells) if (cell.piece == origin) return cell;
        throw new IllegalArgumentException("Unknown launch station " + origin);
    }

    private GuideBook.Builder view(GuideBook book, String id, Piece origin) {
        Cell station = position(origin);
        return draw(
            book.page(id, samples.get(origin))
                .operation(),
            station.x,
            station.z);
    }

    private GuideBook.Builder draw(GuideBook.Builder page, int originX, int originZ) {
        for (Cell cell : cells) {
            if (cell.piece == null) continue;
            ItemStack block = samples.get(cell.piece);
            if (cell.y == 0) page.at(cell.x - originX, cell.z - originZ, block);
            else page.voxel(cell.x - originX, cell.y, cell.z - originZ, block);
        }
        return page;
    }
}
