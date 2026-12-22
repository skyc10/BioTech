package biotech.content.gtnh.bill;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.command.CommandException;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;

import biotech.content.gtnh.SifterOrgans;
import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.gtnh.bamboo.BambooParts;
import biotech.content.gtnh.flowerbed.FlowerRackParts;
import biotech.content.gtnh.foundry.FoundryRecipes;
import biotech.content.gtnh.gallery.GalleryParts;
import biotech.content.gtnh.platinum.PlatinumRecipes;
import biotech.content.gtnh.street.CargoItems;
import biotech.content.gtnh.street.SplitMaterials;
import biotech.content.gtnh.swarm.SwarmRecipes;
import biotech.content.gtnh.water.WaterParts;
import biotech.content.plan.Era;
import biotech.content.plan.StructureKit;
import biotech.content.plan.StructureKit.Piece;
import biotech.content.plan.StructureKit.Section;
import biotech.core.genesis.Genesis;
import biotech.core.industry.flowerbed.FlowerRackShape;
import biotech.core.industry.gallery.GallerySpan;
import biotech.core.industry.water.WaterLayout;
import biotech.core.structure.BambooShape.Part;
import biotech.platform.gtnh.Works;
import biotech.presentation.bill.BatchBill;
import biotech.presentation.bill.BillRequest;
import gregtech.api.enums.ItemList;

/** Private placement quote. Standard port examples follow the NEI assembly views, not every possible substitute. */
public final class BillStructures {

    private static final String PREFIX = "biotech.bill.set.";

    private BillStructures() {}

    @FunctionalInterface
    public interface Missing {

        void link(IChatComponent line, ItemStack sample, long amount);
    }

    public static List<String> complete(String[] args) {
        if (args.length < 2 || !"set".equalsIgnoreCase(args[0])) return Collections.emptyList();
        List<String> options = new ArrayList<>();
        if (args.length == 2) {
            for (StructureKit kit : StructureKit.values()) options.add(kit.id);
        } else if (args.length == 3 && StructureKit.named(args[1]) != null) {
            Collections.addAll(options, "1", "4", "16", "64");
        }
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(
            option -> !option.toLowerCase(Locale.ROOT)
                .startsWith(prefix));
        return options;
    }

    /** BillCommand has already checked that this is the live, authorized requesting player. */
    public static void show(EntityPlayerMP actor, String[] args, Missing links) {
        if (args.length < 2 || args.length > 3 || !"set".equalsIgnoreCase(args[0]))
            throw new WrongUsageException(PREFIX + "usage");
        BillRequest request;
        try {
            request = new BillRequest(Arrays.copyOfRange(args, 1, args.length));
        } catch (IllegalArgumentException invalid) {
            throw new WrongUsageException(PREFIX + "usage");
        }
        StructureKit kit = StructureKit.named(request.name);
        if (kit == null) throw new WrongUsageException(PREFIX + "usage");

        List<Section> sections = kit.sections();
        Map<Piece, ItemStack> samples = new EnumMap<>(Piece.class);
        for (Section section : sections) {
            for (Piece piece : section.parts()
                .keySet()) samples.computeIfAbsent(piece, part -> sample(kit, part));
        }
        BatchBill bill = inventory(
            sections,
            request.quantity,
            samples,
            actor.inventory.mainInventory,
            actor.inventory.getInventoryStackLimit());
        List<IChatComponent> lines = new ArrayList<>();
        int row = 0;
        long required = 0, missing = 0;
        for (Section section : sections) {
            IChatComponent line = text(section.key);
            for (Piece piece : section.parts()
                .keySet()) {
                BatchBill.Line item = bill.lines.get(row++);
                if (!section.optional) {
                    required += item.required;
                    missing += item.missing;
                }
                IChatComponent name = text(
                    "part." + piece.name()
                        .toLowerCase(Locale.ROOT));
                IChatComponent entry = item.missing == 0
                    ? new ChatComponentTranslation("biotech.bill.ready", name, item.required)
                    : new ChatComponentTranslation("biotech.bill.missing", name, item.required, item.missing);
                if (item.missing > 0) links.link(entry, samples.get(piece), item.missing);
                line.appendText(" · ")
                    .appendSibling(entry);
            }
            lines.add(line);
        }
        actor.addChatMessage(
            text("title", kit.id, request.quantity, required, missing == 0 ? text("ready") : text("missing", missing)));
        for (IChatComponent line : lines) actor.addChatMessage(line);
    }

    /** Read no data from an unrelated item beyond its identity. Never retain or mutate a live stack. */
    static BatchBill inventory(List<Section> sections, int sets, Map<Piece, ItemStack> samples, ItemStack[] main,
        int limit) {
        int[] stock = new int[Math.min(36, main.length)];
        Piece[] slots = new Piece[stock.length];
        for (int i = 0; i < slots.length; ++i) {
            ItemStack held = main[i];
            if (held == null || held.hasTagCompound() || held.stackSize < 1 || held.stackSize > Math.min(64, limit))
                continue;
            for (Map.Entry<Piece, ItemStack> row : samples.entrySet()) {
                ItemStack expected = row.getValue();
                if (expected.getItem() != held.getItem()) continue;
                if (row.getKey() == Piece.SIFTER ? !SifterOrgans.accepts(held) : !expected.isItemEqual(held)) continue;
                if (held.stackSize > held.getMaxStackSize()) break;
                slots[i] = row.getKey();
                stock[i] = held.stackSize;
                break;
            }
        }
        return StructureKit.quote(sections, sets, slots, stock);
    }

    /** A fresh example of a placement part for both the direct set view and upstream ingredient quotes. */
    public static ItemStack sample(StructureKit kit, Piece piece) {
        ItemStack result = resolve(kit, piece);
        if (result == null || result.getItem() == null || result.stackSize != 1 || result.hasTagCompound())
            throw new CommandException(PREFIX + "unavailable");
        return result;
    }

    /** Reuse the production part lookups. A shared bill row may stand for two identical GT ports. */
    private static ItemStack resolve(StructureKit kit, Piece piece) {
        if (kit == StructureKit.RETURN_GALLERY) {
            for (GallerySpan.Part part : GallerySpan.Part.values()) {
                if (StructureKit.piece(part) == piece) return GalleryParts.stack(part);
            }
            return null;
        }
        if (kit == StructureKit.FLOWER_RACK) {
            for (FlowerRackShape.Part part : FlowerRackShape.Part.values()) {
                if (StructureKit.piece(part) != piece) continue;
                if (piece == Piece.INPUT || piece == Piece.OUTPUT) return FlowerRackParts.bus(part);
                return Works.stack("biotech:" + FlowerRackParts.material(part));
            }
            return null;
        }
        switch (piece) {
            case CONTROLLER:
                return Works.device("platinum_flytrap");
            case FRAME:
                return Works.device("flytrap_frame");
            case GLASS:
                return Works.device("flytrap_glass");
            case STEM:
                return Works.device("flytrap_stem");
            case DESK:
                return Works.device(BambooParts.KEY);
            case CRYSTAL_FRAME:
                return Works.stack(BambooParts.material(Part.FRAME));
            case RIB:
                return Works.stack(BambooParts.material(Part.RIB));
            case PANE:
                return Works.stack(BambooParts.material(Part.GLASS));
            case LAMP:
                return Works.stack(BambooParts.material(Part.LAMP));
            case INPUT:
                return gt(ItemList.Hatch_Input_Bus_LV);
            case OUTPUT:
                return gt(ItemList.Hatch_Output_Bus_LV);
            case RODS:
                return gt(ItemList.Hatch_Output_Bus_ULV);
            case ENERGY:
                return gt(ItemList.Hatch_Energy_EV);
            case HV_ENERGY:
                return gt(ItemList.Hatch_Energy_HV);
            case ZPM_ENERGY:
                return gt(ItemList.Hatch_Energy_ZPM);
            case UV_ENERGY:
                return gt(ItemList.Hatch_Energy_UV);
            case UHV_ENERGY:
                return gt(ItemList.Hatch_Energy_UHV);
            case UEV_ENERGY:
                return gt(ItemList.Hatch_Energy_UEV);
            case MAINTENANCE:
                return gt(ItemList.Hatch_Maintenance);
            case SIFTER:
                return gt(ItemList.Machine_LV_Sifter);
            case CUTTER:
                return gt(ItemList.Machine_EV_Cutter);
            case HOT:
                return gt(ItemList.Casing_HeatProof);
            case COLD:
                return gt(ItemList.Casing_FrostProof);
            case DISTRICT_SIGN:
                return Works.device(StructureKit.STREET.device);
            case WORKER_NEST:
                return Works.device(SplitMaterials.NEST);
            case PRISM_BENCH:
                return Works.device(SplitMaterials.PRISM);
            case COLORED_WINDOW:
                return Works.device(FoundryRecipes.WINDOW);
            case LV_CUTTER:
                return gt(ItemList.Machine_LV_Cutter);
            case EV_ASSEMBLER:
                return gt(ItemList.Machine_EV_Assembler);
            case METAL_GARDEN:
            case PLATINUM_COLONY:
                return Works.stack(PlatinumRecipes.station(piece == Piece.PLATINUM_COLONY));
            case FLUID_INPUT:
                return gt(ItemList.Hatch_Input_LV);
            case FLUID_OUTPUT:
                return gt(ItemList.Hatch_Output_LV);
            case LIFE_ARK:
                return Works.stack(Genesis.ARK);
            case MYRIAD_BRAIN:
                return Works.stack(Era.UMV.machine);
            case SERPENT:
            case VINE:
            case RANCH:
            case OBSERVER:
            case CROWN:
            case WOMB:
                return Works.stack(Genesis.Role.valueOf(piece.name()).id);
            case UXV_ENERGY:
                return gt(ItemList.Hatch_Energy_UXV);
            case UIV_ENERGY:
                return gt(ItemList.Hatch_Energy_UIV);
            case TIDE_WHARF:
                return Works.device(CargoItems.WHARF);
            case WATCH_EYE:
                return Works.device(CargoItems.EYE);
            case STAR_LOOM:
                return Works.stack(Era.UIV.machine);
            case DYSON_TREE:
                return Works.stack(ArkRecipes.TREE);
            case CLEAN_POOL:
                return WaterParts.stack(WaterLayout.Part.POOL);
            case WORLD_KIDNEY:
                return WaterParts.stack(WaterLayout.Part.KIDNEY);
            case EDEN:
                return Works.stack(Era.HV.machine);
            case SWARM_DISPATCHER:
            case PLATINUM_DEVOURER:
                // A delivery kit also contains the original reservation station.
                return Works.stack(SwarmRecipes.station(piece == Piece.PLATINUM_DEVOURER));
            case PLANET_ARRAY:
                return Works.stack(Era.UHV.machine);
            case GOLDEN_REALM:
                return Works.stack(Era.UEV.machine);
            case COSMIC_DISH:
                return Works.stack(Era.MAX.machine);
            default:
                throw new IllegalStateException("Unknown kit piece " + piece);
        }
    }

    private static ItemStack gt(ItemList part) {
        return part.hasBeenSet() ? part.get(1) : null;
    }

    private static ChatComponentTranslation text(String key, Object... args) {
        return new ChatComponentTranslation(PREFIX + key, args);
    }
}
