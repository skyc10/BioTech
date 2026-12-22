package biotech.platform.gtnh.client;

import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.function.BiFunction;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import biotech.content.plan.KitCard;
import biotech.content.plan.LayoutView.Face;
import biotech.content.plan.StructureKit;
import biotech.content.plan.StructureKit.Piece;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Shift guide for new placements. Localize the immutable cards on each hover, including after a resource reload. */
@SideOnly(Side.CLIENT)
public final class KitTooltip {

    private static final String PREFIX = "biotech.kit17.";
    private final BiFunction<String, Object[], String> translate;
    private final List<String> lines;

    private KitTooltip(List<String> lines, BiFunction<String, Object[], String> translate) {
        this.lines = lines;
        this.translate = translate;
    }

    public static boolean supports(String name) {
        return !KitCard.forDevice(name)
            .isEmpty();
    }

    public static boolean append(String name, List<String> lines) {
        return append(name, lines, StatCollector::translateToLocalFormatted);
    }

    static boolean append(String name, List<String> lines, BiFunction<String, Object[], String> translate) {
        List<KitCard> cards = KitCard.forDevice(name);
        if (cards.isEmpty()) return false;
        KitTooltip tooltip = new KitTooltip(lines, translate);
        tooltip.main(cards.get(0));
        for (int i = 1; i < cards.size(); i++) tooltip.alternate(cards.get(i));
        lines.add(EnumChatFormatting.GRAY + tooltip.text("biotech.bill.structure", cards.get(0).kit.id));
        return true;
    }

    private void main(KitCard card) {
        StructureKit kit = card.kit;
        lines.add(EnumChatFormatting.AQUA + text(PREFIX + scope(kit), text("biotech.quote.set." + kit.id)));
        if (card.air == 0) line("size", size(card.size), card.blocks);
        else line("clear", size(card.size), card.blocks, card.air);
        int columns = card.parts.size() >= 10 ? 3 : 2;
        StringJoiner row = new StringJoiner(" · ");
        int entries = 0;
        for (Piece piece : card.parts.keySet()) {
            row.add(part(card, piece));
            if (++entries % columns == 0 || entries == card.parts.size()) {
                lines.add(EnumChatFormatting.GRAY + row.toString());
                row = new StringJoiner(" · ");
            }
        }
        switch (kit) {
            case T02:
                line("flytrap");
                line("slot", card.extra("organ"));
                break;
            case BAMBOO:
                line("furnace");
                line("towers", size(card.expanded), card.extra("west"), card.extra("east"));
                break;
            case RETURN_GALLERY:
                line("gallery");
                line("mixer");
                break;
            case CLEAN_POOL:
            case WORLD_KIDNEY:
                line("water");
                break;
            case LOTUS_SEAT:
            case FLOWER_RACK:
            case STREET:
            case ARK:
            case CARGO:
            case SAIL:
            case EDEN:
            case SWARM_DISPATCHER:
            case PLATINUM_DEVOURER:
            case PLANET_ARRAY:
            case GOLDEN_REALM:
            case COSMIC_DISH:
                line(kit.id);
                break;
            default:
                break;
        }
    }

    private void alternate(KitCard card) {
        String name = text("biotech.quote.set." + card.kit.id);
        if (card.kit == StructureKit.WALKWAY) line("walkway", name, size(card.size), card.blocks, card.air);
        else if (card.kit == StructureKit.TRADE)
            line("trade", name, size(card.size), card.blocks, part(card, Piece.INPUT));
        line("alternate", card.kit.id);
    }

    private String part(KitCard card, Piece piece) {
        String item = text(label(piece)) + "×" + card.parts.get(piece);
        StringJoiner faces = new StringJoiner("/");
        for (Face face : card.fronts(piece)) faces.add(front(face));
        return faces.length() == 0 ? item : item + " " + faces;
    }

    private static String scope(StructureKit kit) {
        switch (kit) {
            case LOTUS_SEAT:
                return "optional";
            case RETURN_GALLERY:
                return "extension";
            case STREET:
            case WINDOW:
            case ARK:
            case CARGO:
            case SAIL:
            case WORLD_KIDNEY:
            case PLATINUM_DEVOURER:
                return "joint";
            default:
                return "assembly";
        }
    }

    private static String label(Piece piece) {
        String id = piece.name()
            .toLowerCase(Locale.ROOT);
        if (id.startsWith("grove_")) return PREFIX + id;
        switch (piece) {
            case INPUT:
            case OUTPUT:
            case RODS:
            case FLUID_INPUT:
            case FLUID_OUTPUT:
            case CLEAN_POOL:
            case RETURN_GALLERY:
                return PREFIX + id;
            default:
                return "biotech.bill.set.part." + id;
        }
    }

    private String front(Face face) {
        String prefix = face == Face.UP || face == Face.DOWN ? "biotech.layout.hud." : "biotech.ui.facing.";
        return text(
            prefix + face.name()
                .toLowerCase(Locale.ROOT));
    }

    private static String size(KitCard.Size size) {
        return size.width + "×" + size.depth + "×" + size.height;
    }

    private void line(String key, Object... args) {
        lines.add(EnumChatFormatting.GRAY + text(PREFIX + key, args));
    }

    private String text(String key, Object... args) {
        return translate.apply(key, args);
    }
}
