package biotech.content.gtnh.guide;

import java.util.function.BiFunction;
import java.util.function.Function;

import net.minecraft.command.CommandException;
import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.EdenCrop;
import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.gtnh.bill.BillStructures;
import biotech.content.plan.AssemblyPlan;
import biotech.content.plan.Era;
import biotech.content.plan.StructureKit;
import biotech.content.plan.StructureKit.Piece;
import biotech.core.structure.FlytrapShape.Facing;

/** Fill missing station perspectives after the hand-authored guides. Only the original layouts index shared seats. */
final class KitPages {

    private KitPages() {}

    static void add(GuideBook book) {
        add(book, book::part, BillStructures::sample);
    }

    static void add(GuideBook book, Function<String, ItemStack> station,
        BiFunction<StructureKit, Piece, ItemStack> sample) {
        // The last five normally have views, but WindowPages and MillPages depend on live recipe lookups.
        for (StructureKit kit : new StructureKit[] { StructureKit.EDEN, StructureKit.PLANET_ARRAY,
            StructureKit.GOLDEN_REALM, StructureKit.SAIL, StructureKit.ARK, StructureKit.COSMIC_DISH,
            StructureKit.WINDOW, StructureKit.METAL_GARDEN, StructureKit.PLATINUM_COLONY, StructureKit.SWARM_DISPATCHER,
            StructureKit.PLATINUM_DEVOURER }) {
            ItemStack machine = station.apply(kit.device);
            if (!GuideBook.exists(machine) || book.hasAssembly(machine)) continue;
            try {
                GuideBook.Builder plan = book.page("kit." + kit.id, machine)
                    .operation();
                if (kit == StructureKit.ARK) plan.localLayout();
                for (AssemblyPlan.Cell cell : AssemblyPlan.of(kit, Facing.SOUTH).cells) {
                    if (cell.piece == null || cell.optional) continue;
                    ItemStack block = sample.apply(kit, cell.piece);
                    if (cell.y == 0) plan.at(cell.x, cell.z, block);
                    else plan.voxel(cell.x, cell.y, cell.z, block);
                }
                describe(plan, kit);
                plan.end();
            } catch (CommandException unavailable) {
                // A missing GT hatch cannot invalidate another machine's layout.
                LogManager.getLogger("biotech")
                    .warn("Unavailable field guide part for {}", kit.id);
            }
        }
    }

    private static void describe(GuideBook.Builder plan, StructureKit kit) {
        switch (kit) {
            case EDEN:
                plan.line("power")
                    .line("field")
                    .line("light", EdenCrop.LIGHT)
                    .line("crop");
                break;
            case PLANET_ARRAY:
                plan.line("power")
                    .line("home")
                    .line("charge", Era.UHV.voltage)
                    .line("moon");
                break;
            case GOLDEN_REALM:
                plan.line("power")
                    .line("home")
                    .line("charge", Era.UEV.voltage)
                    .line("sample");
                break;
            case SAIL:
                plan.line("power")
                    .line("tree")
                    .line("wire", ArkRecipes.WIRE)
                    .line("charge", ArkRecipes.WEAVE);
                break;
            case ARK:
                plan.line("power")
                    .line("backup")
                    .line("clear")
                    .line("seats");
                break;
            case COSMIC_DISH:
                plan.line("power")
                    .line("charge", ArkRecipes.CREATION)
                    .line("fruit")
                    .line("reuse");
                break;
            case WINDOW:
                plan.line("west")
                    .line("east")
                    .line("machines")
                    .line("scope");
                break;
            case METAL_GARDEN:
            case PLATINUM_COLONY:
                plan.line("items")
                    .line("fluid")
                    .line("faces")
                    .line("scope");
                break;
            case SWARM_DISPATCHER:
                plan.line("power")
                    .line("west")
                    .line("east")
                    .line("space");
                break;
            case PLATINUM_DEVOURER:
                plan.line("north")
                    .line("power")
                    .line("output")
                    .line("stock");
                break;
            default:
                throw new IllegalArgumentException("Unspecified layout " + kit.id);
        }
    }
}
