package biotech.content.plan;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.FlytrapShape.Role;
import biotech.core.structure.StudyShape;

/**
 * Compact read-only counterpart of tools/compile_studies.py. Metadata for BioTech parts comes from the live catalog.
 */
public final class StudyPlan {

    public final String code;
    public final StudyShape shape;
    private final Part[] parts;

    public static final class Part {

        public final String symbol, id, original, appearance;
        public final int originalMeta, appearanceMeta;
        public final Role machine;

        private Part(DataInputStream data, ProjectCatalog catalog, boolean flytrap) throws IOException {
            symbol = label(data);
            id = label(data);
            original = label(data);
            originalMeta = data.readUnsignedByte();
            if (!original.matches("minecraft:[a-z0-9_]+") || originalMeta > 15) throw new IOException("Original");
            ProjectCatalog.Part part = catalog.part(id);
            if (part != null) {
                if (!symbol.equals(part.symbol) && !symbol.endsWith("/" + part.symbol)) throw new IOException(id);
                appearance = "biotech:" + part.bank;
                appearanceMeta = part.meta;
            } else {
                if (!id.equals("vanilla:" + original.substring(10) + "/" + originalMeta)) throw new IOException(id);
                appearance = original;
                appearanceMeta = originalMeta;
            }
            machine = flytrap ? role(symbol) : null;
        }

        private static Role role(String symbol) throws IOException {
            for (Role role : Role.values()) {
                if (role != Role.AIR && symbol.equals(String.valueOf(role.symbol))) return role;
            }
            throw new IOException("Unknown T02 symbol " + symbol);
        }
    }

    /** Slot zero represents a clearance, independent of the original card's preserve policy. */
    public Part part(int slot) {
        return parts[slot];
    }

    private StudyPlan(DataInputStream data, ProjectCatalog catalog) throws IOException {
        code = label(data);
        if (!code.matches("[ACT][0-9]{2}(-0[1-8])?")) throw new IOException("Invalid study code");
        int width = data.readUnsignedByte(), height = data.readUnsignedByte(), depth = data.readUnsignedByte();
        int ax = data.readUnsignedByte(), ay = data.readUnsignedByte(), az = data.readUnsignedByte();
        int count = data.readUnsignedByte();
        parts = new Part[count + 1];
        for (int i = 1; i <= count; i++) parts[i] = new Part(data, catalog, code.equals("T02"));
        byte[][] layers = new byte[height][];
        for (int i = 0; i < height; i++) {
            int runs = data.readUnsignedShort();
            if (runs > width * depth) throw new IOException("Too many runs");
            layers[i] = new byte[4 * runs];
            data.readFully(layers[i]);
        }
        shape = new StudyShape(width, depth, ax, ay, az, count, layers);
        if (code.equals("T02")) checkFlytrap();
    }

    /** A changed model must never silently become a new production contract. */
    private void checkFlytrap() throws IOException {
        if (shape.width != 5 || shape.height != 5
            || shape.depth != 5
            || shape.anchorX != 2
            || shape.anchorY != 0
            || shape.anchorZ != 4) throw new IOException("T02 extent or controller");
        StudyShape.Placement placement = shape.place(2, 0, 4, Facing.SOUTH);
        for (int layer = 0; layer < shape.height; layer++) {
            StudyShape.Report report = placement.inspect(layer, 1, 2, 0, 4, (x, y, z, slot) -> {
                Role role = slot == 0 ? Role.AIR : part(slot).machine;
                return role.symbol == FlytrapShape.row(y, z)
                    .charAt(x) ? StudyShape.Status.MATCH : StudyShape.Status.MISMATCH;
            });
            if (report.matched != 25) throw new IOException("T02 disagrees with FlytrapShape");
        }
    }

    private static String label(DataInputStream data) throws IOException {
        int length = data.readUnsignedByte();
        if (length == 0 || length >= 128) throw new IOException("Study label length");
        byte[] raw = new byte[length];
        data.readFully(raw);
        return new String(raw, StandardCharsets.US_ASCII);
    }

    private static final String RESOURCE = "/biotech/study/studies.bin.gz";

    public static boolean available() {
        return StudyPlan.class.getResource(RESOURCE) != null;
    }

    public static Map<String, StudyPlan> load() {
        InputStream input = StudyPlan.class.getResourceAsStream(RESOURCE);
        if (input == null) throw new IllegalStateException("Missing compiled studies");
        ProjectCatalog catalog = ProjectCatalog.load();
        Map<String, StudyPlan> plans = new LinkedHashMap<>();
        try (InputStream source = input;
            DataInputStream data = new DataInputStream(new BufferedInputStream(new GZIPInputStream(source)))) {
            if (data.readInt() != 0x42535431 || data.readUnsignedByte() != 19) throw new IOException("Expected BST1");
            for (int i = 0; i < 19; i++) {
                StudyPlan plan = new StudyPlan(data, catalog);
                if (plans.put(plan.code, plan) != null) throw new IOException("Duplicate study");
            }
            if (data.read() != -1) throw new IOException("Trailing bytes");
        } catch (IOException error) {
            throw new IllegalStateException("Invalid study data", error);
        }
        return Collections.unmodifiableMap(plans);
    }
}
