package biotech.content.plan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import biotech.content.plan.StructureKit.Piece;
import biotech.core.industry.bamboo.BambooSpan;
import biotech.core.industry.flowerbed.FlowerRackShape;
import biotech.core.industry.gallery.GallerySpan;
import biotech.core.industry.water.WaterLayout;
import biotech.core.structure.BambooShape;
import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.FlytrapShape.Role;
import biotech.core.structure.LotusShape;

/** Shared coordinates for an assembly overlay and the offline guide. No world access or production checks. */
public final class AssemblyPlan {

    public final StructureKit kit;
    public final Facing front;
    public final List<Cell> cells;

    /** A null piece with air=false is a nearby reference. Neither the bill nor placement checks consume it. */
    public static final class Cell {

        public final int x, y, z;
        public final Piece piece;
        public final String role;
        public final boolean air, optional;

        private Cell(int x, int y, int z, Enum<?> role, Piece piece, boolean optional) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.piece = piece;
            this.role = role.name();
            this.air = role == Role.AIR || role == FlowerRackShape.Part.AIR || role == GallerySpan.Part.AISLE;
            this.optional = optional;
        }
    }

    private AssemblyPlan(StructureKit kit, Facing front, List<Cell> cells) {
        this.kit = kit;
        this.front = front;
        this.cells = Collections.unmodifiableList(cells);
    }

    /** Fixed layouts follow world axes. The flytrap alone uses the production controller's rotation. */
    public static AssemblyPlan of(StructureKit kit, Facing front) {
        if (kit == null || front == null || kit != StructureKit.T02 && front != Facing.SOUTH)
            throw new IllegalArgumentException("Invalid kit orientation");
        List<Cell> cells = new ArrayList<>();
        switch (kit) {
            case T02:
                for (FlytrapShape.Cell c : FlytrapShape.cells(front)) {
                    cells.add(new Cell(c.dx, c.dy, c.dz, c.role, StructureKit.piece(c.role), false));
                }
                break;
            case BAMBOO:
                bamboo(cells, BambooShape.DESK, false);
                bamboo(cells, BambooShape.STALK, true);
                bamboo(cells, BambooShape.SLICER, true);
                break;
            case WALKWAY:
                for (BambooSpan.Cell c : BambooSpan.BLOCKS) {
                    cells.add(new Cell(c.x, c.y, c.z, c.part, StructureKit.piece(c.part), false));
                }
                for (BambooSpan.Cell c : BambooSpan.WALK) {
                    cells.add(new Cell(c.x, c.y, c.z, Role.AIR, null, false));
                }
                break;
            case LOTUS_SEAT:
                for (LotusShape.Cell c : LotusShape.SEAT) {
                    cells.add(new Cell(c.x, c.y, c.z, c.part, StructureKit.piece(c.part), false));
                }
                break;
            case FLOWER_RACK:
                for (FlowerRackShape.Cell c : FlowerRackShape.CELLS) {
                    cells.add(new Cell(c.x, c.y, c.z, c.part, StructureKit.piece(c.part), false));
                }
                break;
            case RETURN_GALLERY:
                gallery(cells, GallerySpan.BLOCKS);
                gallery(cells, GallerySpan.AISLE);
                gallery(cells, GallerySpan.COLONY);
                break;
            case CLEAN_POOL:
            case WORLD_KIDNEY:
                for (WaterLayout.Cell c : kit == StructureKit.CLEAN_POOL ? WaterLayout.POOL : WaterLayout.KIDNEY) {
                    cells.add(new Cell(c.x, c.y, c.z, c.part, StructureKit.piece(c.part), false));
                    if (c.part == WaterLayout.Part.POOL) {
                        cells.add(new Cell(c.x, c.y, WaterLayout.CUTTER_Z, Piece.CUTTER, null, false));
                    }
                }
                break;
            default:
                for (StructureKit.Cell c : kit.layout()) {
                    cells.add(new Cell(c.x, c.y, c.z, c.piece == null ? Role.AIR : c.piece, c.piece, false));
                }
        }
        if (cells.isEmpty()) throw new IllegalStateException("No assembly layout for " + kit.id);
        return new AssemblyPlan(kit, front, cells);
    }

    private static void bamboo(List<Cell> cells, List<BambooShape.Cell> source, boolean optional) {
        for (BambooShape.Cell c : source) {
            cells.add(new Cell(c.x, c.y, c.z, c.part, StructureKit.piece(c.part), optional));
        }
    }

    private static void gallery(List<Cell> cells, List<GallerySpan.Cell> source) {
        for (GallerySpan.Cell c : source) {
            cells.add(new Cell(c.x, c.y, c.z, c.part, StructureKit.piece(c.part), false));
        }
    }
}
