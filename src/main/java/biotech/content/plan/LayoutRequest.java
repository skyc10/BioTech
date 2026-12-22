package biotech.content.plan;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import biotech.core.structure.FlytrapShape.Facing;

/** A local drawing request. No world reference, arbitrary coordinates or player identity. */
public final class LayoutRequest {

    public enum Kind {
        HELP,
        START,
        OFF,
        STATUS,
        LAYER,
        NEXT,
        PREV,
        FILTER,
        EXTRAS
    }

    public final Kind kind;
    public final StructureKit kit;
    public final Facing front;
    public final Integer layer;
    public final boolean above;

    private LayoutRequest(Kind kind, StructureKit kit, Facing front, Integer layer, boolean above) {
        this.kind = kind;
        this.kit = kit;
        this.front = front;
        this.layer = layer;
        this.above = above;
    }

    /** A null layer means all layers. The active drawing decides which relative Y values exist. */
    public static LayoutRequest parse(String[] args) {
        if (args == null || args.length > 3) throw invalid();
        for (String token : args) if (!word(token)) throw invalid();
        String first = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        if ("layer".equals(first)) {
            if (args.length != 2) throw invalid();
            Integer y = null;
            if (!"all".equalsIgnoreCase(args[1])) {
                if (!args[1].matches("-?[0-9]{1,3}")) throw invalid();
                y = Integer.valueOf(args[1]);
                if (y < -255 || y > 255) throw invalid();
            }
            return new LayoutRequest(Kind.LAYER, null, Facing.SOUTH, y, false);
        }
        for (Kind kind : Kind.values()) {
            if (kind == Kind.START || !kind.name()
                .equalsIgnoreCase(first)) continue;
            if (args.length > 1) throw invalid();
            return new LayoutRequest(kind, null, Facing.SOUTH, null, false);
        }
        StructureKit kit = StructureKit.named(first);
        if (kit == null) throw invalid();
        boolean above = "above".equalsIgnoreCase(args[args.length - 1]);
        int end = args.length - (above ? 1 : 0);
        Facing front = Facing.SOUTH;
        if (end == 2 && kit == StructureKit.T02) front = Facing.valueOf(args[1].toUpperCase(Locale.ROOT));
        else if (end != 1) throw invalid();
        return new LayoutRequest(Kind.START, kit, front, null, above);
    }

    private static boolean word(String token) {
        return token != null && token.length() <= 32 && token.matches("[a-zA-Z0-9_-]+");
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid layout request");
    }

    /** No sender or world lookup. The final token can be the empty prefix after a space. */
    public static List<String> complete(String[] args) {
        if (args == null || args.length < 1 || args.length > 3) return Collections.emptyList();
        String last = args[args.length - 1];
        if (last == null || !last.isEmpty() && !word(last)) return Collections.emptyList();
        for (int i = 0; i + 1 < args.length; i++) if (!word(args[i])) return Collections.emptyList();
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            for (Kind kind : Kind.values()) if (kind != Kind.START) options.add(
                kind.name()
                    .toLowerCase(Locale.ROOT));
            for (StructureKit kit : StructureKit.values()) options.add(kit.id);
        } else if (args.length == 2 && "layer".equalsIgnoreCase(args[0])) {
            options.addAll(Arrays.asList("all", "-3", "-2", "-1", "0", "1", "2", "3", "4", "5"));
        } else {
            StructureKit kit = StructureKit.named(args[0]);
            if (kit == null) return Collections.emptyList();
            if (args.length == 2) {
                if (kit == StructureKit.T02) for (Facing face : Facing.values()) options.add(
                    face.name()
                        .toLowerCase(Locale.ROOT));
                options.add("above");
            } else if (kit == StructureKit.T02) {
                for (Facing face : Facing.values()) if (face.name()
                    .equalsIgnoreCase(args[1])) options.add("above");
            }
        }
        String prefix = last.toLowerCase(Locale.ROOT);
        options.removeIf(
            option -> !option.toLowerCase(Locale.ROOT)
                .startsWith(prefix));
        return options;
    }
}
