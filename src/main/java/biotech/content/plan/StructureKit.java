package biotech.content.plan;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import biotech.core.genesis.ark.LaunchPad;
import biotech.core.industry.bamboo.BambooSpan;
import biotech.core.industry.flowerbed.FlowerRackShape;
import biotech.core.industry.gallery.GallerySpan;
import biotech.core.industry.water.WaterLayout;
import biotech.core.structure.BambooShape;
import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Role;
import biotech.core.structure.LotusShape;
import biotech.presentation.bill.BatchBill;

/** Placement parts from production geometry. A section never includes the ingredients used to craft its blocks. */
public enum StructureKit {

    T02("T02", "platinum_flytrap"),
    WALKWAY("walkway", "crystal_bench"),
    BAMBOO("bamboo", "crystal_bench"),
    LOTUS_SEAT("lotus_seat", "twin_lotus"),
    FLOWER_RACK("flower_rack", "flower_rack"),
    RETURN_GALLERY("return_gallery", "return_gallery"),
    STREET("street", "district_sign"),
    TRADE("trade", "district_sign"),
    WINDOW("window", "colored_window"),
    METAL_GARDEN("metal_garden", "metal_garden"),
    PLATINUM_COLONY("platinum_colony", "platinum_colony"),
    ARK("ark", "life_ark"),
    CARGO("cargo", "watch_eye"),
    SAIL("sail", "star_loom"),
    CLEAN_POOL("clean_pool", "clean_pool"),
    WORLD_KIDNEY("world_kidney", "world_kidney"),
    EDEN("eden", "eden"),
    SWARM_DISPATCHER("swarm_dispatcher", "swarm_dispatcher"),
    PLATINUM_DEVOURER("platinum_devourer", "platinum_devourer"),
    PLANET_ARRAY("planet_array", "planet_array"),
    GOLDEN_REALM("golden_realm", "golden_realm"),
    COSMIC_DISH("cosmic_dish", "cosmic_dish");

    public enum Piece {
        CONTROLLER,
        FRAME,
        GLASS,
        STEM,
        INPUT,
        OUTPUT,
        ENERGY,
        MAINTENANCE,
        SIFTER,
        DESK,
        RODS,
        CRYSTAL_FRAME,
        RIB,
        PANE,
        LAMP,
        CUTTER,
        HOT,
        COLD,
        FLOWER_RACK,
        RETURN_GALLERY,
        GROVE_FRAME,
        GROVE_RIB,
        GROVE_GLASS,
        GROVE_LAMP,
        GROVE_TRACE,
        GROVE_BUS,
        GROVE_SHELL,
        GROVE_INLET,
        GROVE_OUTLET,
        FLUID_INPUT,
        MIXER,
        DISTRICT_SIGN,
        WORKER_NEST,
        PRISM_BENCH,
        COLORED_WINDOW,
        LV_CUTTER,
        EV_ASSEMBLER,
        METAL_GARDEN,
        PLATINUM_COLONY,
        FLUID_OUTPUT,
        LIFE_ARK,
        MYRIAD_BRAIN,
        SERPENT,
        VINE,
        RANCH,
        OBSERVER,
        CROWN,
        WOMB,
        UXV_ENERGY,
        UIV_ENERGY,
        TIDE_WHARF,
        WATCH_EYE,
        STAR_LOOM,
        DYSON_TREE,
        CLEAN_POOL,
        WORLD_KIDNEY,
        EDEN,
        SWARM_DISPATCHER,
        PLATINUM_DEVOURER,
        PLANET_ARRAY,
        GOLDEN_REALM,
        COSMIC_DISH,
        HV_ENERGY,
        ZPM_ENERGY,
        UV_ENERGY,
        UHV_ENERGY,
        UEV_ENERGY
    }

    /** Relative to the selected device. Positive X is east, positive Z south. Null denotes required air. */
    public static final class Cell {

        public final int x, y, z;
        public final Piece piece;

        private Cell(int x, int z, Piece piece) {
            this(x, 0, z, piece);
        }

        private Cell(int x, int y, int z, Piece piece) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.piece = piece;
        }
    }

    public static final class Section {

        public final String key;
        public final boolean optional;
        private final Map<Piece, Integer> counts = new LinkedHashMap<>();

        private Section(String key, boolean optional) {
            this.key = key;
            this.optional = optional;
        }

        public Map<Piece, Integer> parts() {
            return Collections.unmodifiableMap(counts);
        }

        private void add(Piece piece) {
            counts.merge(piece, 1, Integer::sum);
        }
    }

    /** A recipe lookup uses the main device's short ID. Different kits can share that device. */
    public final String id, device;

    StructureKit(String id, String device) {
        this.id = id;
        this.device = device;
    }

    public static StructureKit named(String id) {
        for (StructureKit kit : values()) if (kit.id.equalsIgnoreCase(id)) return kit;
        return null;
    }

    static Piece piece(Role role) {
        if (role == Role.AIR) return null;
        return role == Role.LEAF ? Piece.INPUT : Piece.valueOf(role.name());
    }

    static Piece piece(BambooShape.Part part) {
        switch (part) {
            case BULK:
            case CRYSTAL:
            case DOPANT:
                return Piece.INPUT;
            case FRAME:
                return Piece.CRYSTAL_FRAME;
            case GLASS:
                return Piece.PANE;
            default:
                return Piece.valueOf(part.name());
        }
    }

    static Piece piece(LotusShape.SeatPart part) {
        if (part == LotusShape.SeatPart.HOT_SHELL) return Piece.HOT;
        if (part == LotusShape.SeatPart.COLD_SHELL) return Piece.COLD;
        return Piece.valueOf(part.name());
    }

    /** The six clearances are required air, never a request to bring an item. */
    public static Piece piece(FlowerRackShape.Part part) {
        switch (part) {
            case DESK:
                return Piece.FLOWER_RACK;
            case LEFT:
            case RIGHT:
                return Piece.INPUT;
            case SAMPLE:
            case RECOVERY:
                return Piece.OUTPUT;
            case FRAME:
                return Piece.GROVE_FRAME;
            case RIB:
                return Piece.GROVE_RIB;
            case GLASS:
                return Piece.GROVE_GLASS;
            case LAMP:
                return Piece.GROVE_LAMP;
            case AIR:
                return null;
            default:
                throw new IllegalStateException("Unknown rack piece " + part);
        }
    }

    /** The old colony and the clear aisle are context for a diagram, not parts of a new gallery. */
    public static Piece piece(GallerySpan.Part part) {
        switch (part) {
            case DESK:
                return Piece.RETURN_GALLERY;
            case FRAME:
                return Piece.GROVE_FRAME;
            case RIB:
                return Piece.GROVE_RIB;
            case GLASS:
                return Piece.GROVE_GLASS;
            case TRACE:
                return Piece.GROVE_TRACE;
            case BUS:
                return Piece.GROVE_BUS;
            case LAMP:
                return Piece.GROVE_LAMP;
            case SHELL:
                return Piece.GROVE_SHELL;
            case INLET:
                return Piece.GROVE_INLET;
            case OUTLET:
                return Piece.GROVE_OUTLET;
            case BUFFER:
            case RECEIVER:
                return Piece.FLUID_INPUT;
            case MIXER:
                return Piece.MIXER;
            case COLONY:
            case FEED:
            case IN_BUS:
            case OUT_BUS:
            case RETURN:
            case AISLE:
                return null;
            default:
                throw new IllegalStateException("Unknown gallery piece " + part);
        }
    }

    /** Fixed work groups. The larger assemblies above keep their own detailed shape and section definitions. */
    public List<Cell> layout() {
        switch (this) {
            case STREET:
                // PlaquePages: the east outlet of the nest is the west supply of the prism bench.
                return Arrays.asList(
                    new Cell(0, 0, Piece.DISTRICT_SIGN),
                    new Cell(-1, -1, Piece.WORKER_NEST),
                    new Cell(1, -1, Piece.PRISM_BENCH),
                    new Cell(-2, -1, Piece.INPUT),
                    new Cell(0, -1, Piece.INPUT),
                    new Cell(2, -1, Piece.INPUT),
                    new Cell(-1, -2, Piece.INPUT),
                    new Cell(1, -2, Piece.INPUT));
            case TRADE:
                // WindowPorts: seller gives west, takes north. Buyer gives south, takes east.
                return cross(Piece.DISTRICT_SIGN, Piece.INPUT, Piece.INPUT, Piece.INPUT, Piece.INPUT);
            case WINDOW:
                // WindowPages: the finished window also goes into an input bus.
                return cross(Piece.COLORED_WINDOW, Piece.INPUT, Piece.LV_CUTTER, Piece.INPUT, Piece.EV_ASSEMBLER);
            case METAL_GARDEN:
            case PLATINUM_COLONY:
                boolean colony = this == PLATINUM_COLONY;
                return cross(
                    colony ? Piece.PLATINUM_COLONY : Piece.METAL_GARDEN,
                    Piece.INPUT,
                    Piece.FLUID_INPUT,
                    Piece.OUTPUT,
                    colony ? Piece.FLUID_INPUT : Piece.FLUID_OUTPUT);
            case ARK:
                List<Cell> launch = new ArrayList<>();
                launch.add(new Cell(0, 0, Piece.LIFE_ARK));
                launch.add(new Cell(0, 1, Piece.MYRIAD_BRAIN));
                for (LaunchPad berth : LaunchPad.BERTHS) {
                    launch.add(new Cell(berth.x, berth.z, Piece.valueOf(berth.role.name())));
                }
                launch.add(new Cell(0, -1, 0, Piece.UXV_ENERGY));
                launch.add(new Cell(0, -1, 1, Piece.UIV_ENERGY));
                launch.add(new Cell(0, -1, null));
                return Collections.unmodifiableList(launch);
            case CARGO:
                // CargoPages shows a pair of wharves around the eye. Each keeps its own two buses.
                List<Cell> cargo = new ArrayList<>();
                cargo.add(new Cell(0, 0, Piece.WATCH_EYE));
                for (int z : new int[] { -1, 1 }) {
                    cargo.add(new Cell(0, z, Piece.TIDE_WHARF));
                    cargo.add(new Cell(-1, z, Piece.INPUT));
                    cargo.add(new Cell(1, z, Piece.INPUT));
                }
                return Collections.unmodifiableList(cargo);
            case SAIL:
                return Arrays.asList(
                    new Cell(0, 0, Piece.STAR_LOOM),
                    new Cell(1, 0, Piece.DYSON_TREE),
                    new Cell(0, -1, 0, Piece.UIV_ENERGY));
            case CLEAN_POOL:
            case WORLD_KIDNEY:
                List<Cell> water = new ArrayList<>();
                for (WaterLayout.Cell cell : this == CLEAN_POOL ? WaterLayout.POOL : WaterLayout.KIDNEY) {
                    water.add(new Cell(cell.x, cell.y, cell.z, piece(cell.part)));
                }
                return Collections.unmodifiableList(water);
            case EDEN:
                // EdenStation reads the live crops east of the console. They are outside the hardware bill.
                return powered(Piece.EDEN, Piece.HV_ENERGY);
            case SWARM_DISPATCHER:
            case PLATINUM_DEVOURER:
                return swarm(this == PLATINUM_DEVOURER);
            case PLANET_ARRAY:
                // Homeworld production only. The lunar survey is a separate visit on moon rock.
                return powered(Piece.PLANET_ARRAY, Piece.UHV_ENERGY);
            case GOLDEN_REALM:
                return powered(Piece.GOLDEN_REALM, Piece.UEV_ENERGY);
            case COSMIC_DISH:
                // ArkStation.dish charges a UXV hatch, including the first MAX order.
                return powered(Piece.COSMIC_DISH, Piece.UXV_ENERGY);
            default:
                return Collections.emptyList();
        }
    }

    private static List<Cell> powered(Piece console, Piece energy) {
        return Arrays.asList(new Cell(0, 0, console), new Cell(0, -1, 0, energy));
    }

    /** SwarmLine's ordinary order uses the original two inputs throughout reservation and delivery. */
    private static List<Cell> swarm(boolean delivery) {
        List<Cell> cells = new ArrayList<>();
        if (delivery) {
            cells.add(new Cell(0, 0, Piece.PLATINUM_DEVOURER));
            cells.add(new Cell(0, 1, Piece.OUTPUT));
            cells.add(new Cell(1, 0, Piece.UV_ENERGY));
        }
        int z = delivery ? -2 : 0;
        cells.add(new Cell(0, z, Piece.SWARM_DISPATCHER));
        cells.add(new Cell(-1, z, Piece.INPUT));
        cells.add(new Cell(1, z, Piece.INPUT));
        cells.add(new Cell(0, z - 1, Piece.ZPM_ENERGY));
        return Collections.unmodifiableList(cells);
    }

    static Piece piece(WaterLayout.Part part) {
        switch (part) {
            case POOL:
                return Piece.CLEAN_POOL;
            case KIDNEY:
                return Piece.WORLD_KIDNEY;
            case SOURCE:
            case BUFFER:
                return Piece.FLUID_INPUT;
            default:
                throw new IllegalStateException("Unknown water layout piece " + part);
        }
    }

    private static List<Cell> cross(Piece center, Piece west, Piece north, Piece east, Piece south) {
        return Arrays.asList(
            new Cell(0, 0, center),
            new Cell(-1, 0, west),
            new Cell(0, -1, north),
            new Cell(1, 0, east),
            new Cell(0, 1, south));
    }

    /** Mandatory sections first, with the west rack before the east cutter that depends on it. */
    public List<Section> sections() {
        switch (this) {
            case T02:
                Section shell = new Section("shell", false);
                shell.counts.put(Piece.CONTROLLER, FlytrapShape.count(Role.CONTROLLER));
                shell.counts.put(Piece.FRAME, FlytrapShape.count(Role.FRAME));
                shell.counts.put(Piece.GLASS, FlytrapShape.count(Role.GLASS));
                shell.counts.put(Piece.STEM, FlytrapShape.count(Role.STEM));
                Section ports = new Section("ports", false);
                ports.counts.put(Piece.INPUT, FlytrapShape.count(Role.INPUT) + FlytrapShape.count(Role.LEAF));
                ports.counts.put(Piece.OUTPUT, FlytrapShape.count(Role.OUTPUT));
                ports.counts.put(Piece.ENERGY, FlytrapShape.count(Role.ENERGY));
                ports.counts.put(Piece.MAINTENANCE, FlytrapShape.count(Role.MAINTENANCE));
                Section organ = new Section("organ", true);
                organ.counts.put(Piece.SIFTER, FlytrapShape.count(Role.CONTROLLER));
                return Arrays.asList(shell, ports, organ);
            case WALKWAY:
                Section span = new Section("span", false);
                for (BambooSpan.Cell cell : BambooSpan.BLOCKS) span.add(piece(cell.part));
                return Collections.singletonList(span);
            case BAMBOO:
                Section desk = new Section("desk", false);
                Section west = new Section("west", true);
                Section east = new Section("east", true);
                for (BambooShape.Cell cell : BambooShape.DESK) desk.add(piece(cell.part));
                for (BambooShape.Cell cell : BambooShape.STALK) west.add(piece(cell.part));
                for (BambooShape.Cell cell : BambooShape.SLICER) east.add(piece(cell.part));
                return Arrays.asList(desk, west, east);
            case LOTUS_SEAT:
                Section seat = new Section("seat", false);
                for (LotusShape.Cell cell : LotusShape.SEAT) seat.add(piece(cell.part));
                return Collections.singletonList(seat);
            case FLOWER_RACK:
                Section rack = new Section(id, false);
                for (FlowerRackShape.Cell cell : FlowerRackShape.CELLS) {
                    Piece part = piece(cell.part);
                    if (part != null) rack.add(part);
                }
                return Collections.singletonList(rack);
            case RETURN_GALLERY:
                Section gallery = new Section(id, false);
                for (GallerySpan.Cell cell : GallerySpan.BLOCKS) {
                    Piece part = piece(cell.part);
                    if (part != null) gallery.add(part);
                }
                return Collections.singletonList(gallery);
            default:
                Section kit = new Section(id, false);
                for (Cell cell : layout()) if (cell.piece != null) kit.add(cell.piece);
                if (kit.counts.isEmpty()) throw new IllegalStateException("Unknown assembly " + id);
                return Collections.singletonList(kit);
        }
    }

    /** Each slot has a single exact classification. Shared tower blocks can only be allocated once. */
    public static BatchBill quote(List<Section> sections, int sets, Piece[] slots, int[] stock) {
        int rows = 0;
        for (Section section : sections) rows += section.counts.size();
        boolean[][] matches = new boolean[rows][slots.length];
        long[] units = new long[rows];
        int row = 0;
        for (Section section : sections) {
            for (Map.Entry<Piece, Integer> part : section.counts.entrySet()) {
                units[row] = part.getValue();
                for (int i = 0; i < slots.length; ++i) matches[row][i] = part.getKey() == slots[i];
                ++row;
            }
        }
        return new BatchBill(sets, 1, 0, 0, units, stock, matches);
    }
}
