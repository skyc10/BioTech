package biotech.content.plan;

import biotech.content.plan.AssemblyPlan.Cell;
import biotech.content.plan.LayoutView.Face;
import biotech.content.plan.StructureKit.Piece;
import biotech.core.industry.bamboo.BambooSpan;
import biotech.core.industry.flowerbed.FlowerRackShape;
import biotech.core.industry.gallery.GallerySpan;

/** Construction hints only. These never certify a machine, its owners, inventory or loaded chunks. */
public final class AssemblyFaces {

    private AssemblyFaces() {}

    /** For single-block GT machines this is the panel. The gallery mixer also discharges upwards. */
    public static Face front(AssemblyPlan plan, Cell cell) {
        switch (plan.kit) {
            case T02:
                return cell.piece == Piece.CONTROLLER ? Face.valueOf(plan.front.name()) : Face.ANY;
            case BAMBOO:
                return cell.piece == Piece.INPUT || cell.piece == Piece.RODS ? Face.SOUTH : Face.ANY;
            case LOTUS_SEAT:
                return cell.piece == Piece.OUTPUT ? Face.UP : Face.ANY;
            case FLOWER_RACK:
                if (cell.piece == Piece.INPUT) return Face.NORTH;
                if (cell.piece == Piece.OUTPUT) return "SAMPLE".equals(cell.role) ? Face.WEST : Face.EAST;
                return Face.ANY;
            case RETURN_GALLERY:
                return gallery(cell.role);
            case STREET:
            case TRADE:
            case CARGO:
                return cell.piece == Piece.INPUT ? Face.UP : Face.ANY;
            case WINDOW:
            case METAL_GARDEN:
            case PLATINUM_COLONY:
                // The four ports of each cross face outwards. The centre has no enforced facing.
                if (cell.x != 0) return cell.x < 0 ? Face.WEST : Face.EAST;
                if (cell.z != 0) return cell.z < 0 ? Face.NORTH : Face.SOUTH;
                return Face.ANY;
            case CLEAN_POOL:
            case WORLD_KIDNEY:
                if ("SOURCE".equals(cell.role)) return Face.NORTH;
                if ("BUFFER".equals(cell.role)) return Face.SOUTH;
                return Face.ANY;
            case SWARM_DISPATCHER:
            case PLATINUM_DEVOURER:
                if (cell.piece == Piece.ZPM_ENERGY) return Face.NORTH;
                if (cell.piece == Piece.OUTPUT) return Face.SOUTH;
                if (cell.x != 0) return cell.x < 0 ? Face.WEST : Face.EAST;
                return Face.ANY;
            default:
                return Face.ANY;
        }
    }

    private static Face gallery(String role) {
        switch (role) {
            case "BUFFER":
            case "IN_BUS":
                return Face.WEST;
            case "MIXER":
            case "RETURN":
                return Face.SOUTH;
            case "RECEIVER":
                return Face.DOWN;
            case "FEED":
                return Face.NORTH;
            case "OUT_BUS":
                return Face.EAST;
            default:
                return Face.ANY;
        }
    }

    /** Check only fixed limits of the selected build, including required clearance and existing supports. */
    public static boolean fits(AssemblyPlan plan, int x, int y, int z, int height, boolean withExtras) {
        int top = Math.min(height, 256);
        // Validate the anchor before adding the small, bounded offsets of a closed set of plans.
        if (!inside(x, y, z, top)) return false;
        int chunkZ = z >> 4;
        boolean oneChunk = true;
        switch (plan.kit) {
            case WALKWAY:
                if (!BambooSpan.fits(x, y, z, top)) return false;
                oneChunk = false;
                break;
            case T02:
            case ARK:
            case SAIL:
                oneChunk = false;
                break;
            case STREET:
                // Only the two benches and their shared buses must be together. The plaque can move.
                chunkZ = (z - 1) >> 4;
                break;
            case BAMBOO:
                // The old blast furnace extends four blocks north, even with both towers hidden.
                if ((z & 15) < 4 || y + 3 >= top) return false;
                break;
            case LOTUS_SEAT:
                // The seat covers the full footprint below the bench. Allow space for the furnace above.
                if (y + 3 >= top) return false;
                break;
            case EDEN:
                // EdenStation requires the lit corner over its eastern crop bed to exist, even across chunks.
                if (!inside(x + 2, y + 1, z + 1, top)) return false;
                break;
            case SWARM_DISPATCHER:
                // Even reservation alone requires room in this chunk for the later delivery and its south bus.
                if ((z & 15) > 12) return false;
                break;
            case FLOWER_RACK:
                return FlowerRackShape.fits(x, y, z, top);
            case RETURN_GALLERY:
                return GallerySpan.fits(x, y, z, top);
            default:
                break;
        }
        for (Cell cell : plan.cells) {
            if (cell.optional && !withExtras) continue;
            // Gallery references were accounted for by GallerySpan. Existing water cutters are optional.
            if (cell.piece == null && !cell.air) continue;
            if (plan.kit == StructureKit.STREET && cell.piece == Piece.DISTRICT_SIGN) continue;
            int wx = x + cell.x, wz = z + cell.z;
            if (!inside(wx, y + cell.y, wz, top)) return false;
            if (oneChunk && ((wx >> 4) != (x >> 4) || (wz >> 4) != chunkZ)) return false;
        }
        return true;
    }

    private static boolean inside(int x, int y, int z, int top) {
        return x >= -30_000_000 && x < 30_000_000 && z >= -30_000_000 && z < 30_000_000 && y >= 0 && y < top;
    }
}
