package biotech.content.plan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import biotech.content.plan.AssemblyPlan.Cell;
import biotech.content.plan.LayoutView.Face;
import biotech.content.plan.StructureKit.Piece;
import biotech.core.structure.FlytrapShape.Facing;

/** New placements, not a site check. Existing machines, nearby crops and crafting inputs stay out of the totals. */
public final class KitCard {

    private static final Map<String, List<KitCard>> CARDS = new HashMap<>();

    static {
        for (StructureKit kit : StructureKit.values()) {
            List<KitCard> cards = CARDS.computeIfAbsent(kit.device, key -> new ArrayList<>());
            // The bench itself precedes the walkway, and the shared line precedes the alternate trading layout.
            boolean secondary = kit == StructureKit.WALKWAY || kit == StructureKit.TRADE;
            cards.add(secondary ? cards.size() : 0, new KitCard(kit));
        }
        CARDS.replaceAll((key, cards) -> Collections.unmodifiableList(cards));
    }

    /** Exact device key without namespace. The first card is the default layout. */
    public static List<KitCard> forDevice(String name) {
        return CARDS.getOrDefault(name, Collections.emptyList());
    }

    public static final class Size {

        public final int width, depth, height;

        private Size(AssemblyPlan plan, boolean expanded) {
            int west = Integer.MAX_VALUE, east = Integer.MIN_VALUE;
            int north = Integer.MAX_VALUE, south = Integer.MIN_VALUE;
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (Cell cell : plan.cells) {
                if ((cell.optional && !expanded) || (cell.piece == null && !cell.air)) continue;
                west = Math.min(west, cell.x);
                east = Math.max(east, cell.x);
                north = Math.min(north, cell.z);
                south = Math.max(south, cell.z);
                low = Math.min(low, cell.y);
                high = Math.max(high, cell.y);
            }
            width = east - west + 1;
            depth = south - north + 1;
            height = high - low + 1;
        }
    }

    public final StructureKit kit;
    public final Size size, expanded;
    public final int blocks, air;
    public final Map<Piece, Integer> parts;
    private final Map<Piece, Set<Face>> fronts = new HashMap<>();
    private final Map<String, Integer> extras = new HashMap<>();

    private KitCard(StructureKit kit) {
        this.kit = kit;
        AssemblyPlan plan = AssemblyPlan.of(kit, Facing.SOUTH);
        size = new Size(plan, false);
        expanded = new Size(plan, true);
        int required = 0, clear = 0;
        Map<Piece, Integer> counts = new LinkedHashMap<>();
        for (StructureKit.Section section : kit.sections()) {
            int total = 0;
            for (Map.Entry<Piece, Integer> entry : section.parts()
                .entrySet()) {
                total += entry.getValue();
                if (!section.optional) counts.merge(entry.getKey(), entry.getValue(), Integer::sum);
            }
            if (section.optional) extras.put(section.key, total);
            else required += total;
        }
        for (Cell cell : plan.cells) {
            if (cell.optional) continue;
            if (cell.air) clear++;
            if (cell.piece == null) continue;
            Face face = AssemblyFaces.front(plan, cell);
            if (face != Face.ANY) fronts.computeIfAbsent(cell.piece, key -> new LinkedHashSet<>())
                .add(face);
        }
        blocks = required;
        air = clear;
        parts = Collections.unmodifiableMap(counts);
        fronts.replaceAll((key, faces) -> Collections.unmodifiableSet(faces));
    }

    /** Fixed fronts in drawing order, using the south-facing example only for the rotatable flytrap. */
    public Set<Face> fronts(Piece piece) {
        return fronts.getOrDefault(piece, Collections.emptySet());
    }

    /** Includes optional inventory pieces such as the sifter, not just placed blocks. */
    public int extra(String section) {
        return extras.getOrDefault(section, 0);
    }
}
