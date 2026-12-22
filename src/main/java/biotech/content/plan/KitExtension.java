package biotech.content.plan;

import static biotech.core.industry.water.WaterLayout.PITCH;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import biotech.content.plan.AssemblyPlan.Cell;
import biotech.content.plan.StructureKit.Piece;
import biotech.content.plan.StructureKit.Section;
import biotech.core.structure.FlytrapShape.Facing;

/** Extra parts assuming a specific earlier layout. This quote never inspects or certifies a site. */
public enum KitExtension {

    SWARM("swarm", StructureKit.PLATINUM_DEVOURER, StructureKit.SWARM_DISPATCHER, 0),
    POOL("pool", StructureKit.WORLD_KIDNEY, StructureKit.CLEAN_POOL, -PITCH),
    PAIR("pair", StructureKit.WORLD_KIDNEY, StructureKit.CLEAN_POOL, -PITCH, PITCH),
    WEST("west", "west"),
    EAST("east", "east"),
    TOWERS("towers", "west", "east");

    public final String id;
    public final StructureKit kit;
    private final Map<Piece, Integer> parts;

    KitExtension(String id, StructureKit kit, StructureKit earlier, int... columns) {
        this.id = id;
        this.kit = kit;
        AssemblyPlan target = AssemblyPlan.of(kit, Facing.SOUTH);
        AssemblyPlan old = AssemblyPlan.of(earlier, Facing.SOUTH);
        Cell console = old.cells.stream()
            .filter(cell -> cell.x == 0 && cell.y == 0 && cell.z == 0 && cell.piece != null)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("Missing console for " + earlier));
        List<Cell> remaining = new ArrayList<>(target.cells);
        for (int x : columns) {
            Cell anchor = origin(target, console.piece, x);
            for (Cell part : old.cells) {
                if (part.piece == null) continue;
                if (!remaining.removeIf(cell -> reusable(old, part, target, anchor, cell))) {
                    throw new IllegalStateException(id + " cannot retain " + part.role + " at column " + x);
                }
            }
        }
        Map<Piece, Integer> added = new LinkedHashMap<>();
        for (Cell cell : remaining) if (cell.piece != null) added.merge(cell.piece, 1, Integer::sum);
        parts = Collections.unmodifiableMap(added);
    }

    /** Each tower already has a distinct optional section. EAST assumes the west tower is present. */
    KitExtension(String id, String... towers) {
        this.id = id;
        kit = StructureKit.BAMBOO;
        Map<Piece, Integer> added = new LinkedHashMap<>();
        List<Section> sections = kit.sections();
        for (String tower : towers) {
            Section section = sections.stream()
                .filter(s -> s.optional && tower.equals(s.key))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing bamboo section " + tower));
            section.parts()
                .forEach((piece, count) -> added.merge(piece, count, Integer::sum));
        }
        parts = Collections.unmodifiableMap(added);
    }

    private static Cell origin(AssemblyPlan target, Piece console, int x) {
        for (Cell cell : target.cells) if (cell.piece == console && cell.x == x) return cell;
        throw new IllegalStateException(target.kit + " lacks " + console + " at column " + x);
    }

    static boolean reusable(AssemblyPlan old, Cell part, AssemblyPlan target, Cell anchor, Cell cell) {
        return part.piece != null && cell.x == anchor.x + part.x
            && cell.y == anchor.y + part.y
            && cell.z == anchor.z + part.z
            && cell.piece == part.piece
            && AssemblyFaces.front(old, part) == AssemblyFaces.front(target, cell);
    }

    public Map<Piece, Integer> parts() {
        return parts;
    }

    public static KitExtension named(String id) {
        for (KitExtension extension : values()) if (extension.id.equalsIgnoreCase(id)) return extension;
        return null;
    }
}
