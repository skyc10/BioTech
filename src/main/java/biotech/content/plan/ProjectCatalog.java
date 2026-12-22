package biotech.content.plan;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Small fixed mapping shared by the standalone planner and the 1.7.10 registry.
 * The bank and metadata select a physical variant. Only the logical id travels with a project.
 */
public final class ProjectCatalog {

    public enum Style {
        SOLID,
        LAMP,
        GLASS,
        CONSOLE
    }

    public static final class Part {

        public final String bank, name, id, symbol, color, commission;
        public final int meta;
        public final Style style;
        public final Era era;

        private Part(String[] row, boolean station) {
            bank = (station ? "station_" : "") + local(row[0]);
            meta = Integer.parseInt(row[1]);
            if (meta < 0 || meta > 15) throw new IllegalArgumentException("Invalid slot " + meta);
            name = local(row[2]);
            id = "biotech:" + name;
            symbol = station ? "K" : row[3];
            color = station ? "-" : row[4];
            commission = station ? row[5] : "-";
            style = station ? Style.CONSOLE : Style.valueOf(row[5].toUpperCase(java.util.Locale.ROOT));
            era = !station || "-".equals(row[3]) ? null : tier(row[3]);
            if (!symbol.matches("[A-Z]") || !(color.matches("[0-9a-f]{6}") || "-".equals(color))
                || !(commission.matches("[ABCT][0-9]{2}") || "-".equals(commission))
                || station != (style == Style.CONSOLE)) {
                throw new IllegalArgumentException("Malformed variant " + id);
            }
        }

        public String texture() {
            return "biotech:works/" + name;
        }

        /** The old layout markers still have IDs in saved worlds. They never became machine inputs. */
        public boolean marker() {
            return "resonance_root".equals(name) || "resonance_hub".equals(name) || "flytrap_guide".equals(name);
        }

        public String device() {
            return "flytrap_guide".equals(name) ? "platinum_flytrap" : name;
        }

        private static String local(String value) {
            if (!value.matches("[a-z][a-z0-9_]*")) throw new IllegalArgumentException("Invalid name " + value);
            return value;
        }

        private static Era tier(String value) {
            for (Era era : Era.values()) if (era.label.equals(value)) return era;
            throw new IllegalArgumentException("Unknown tier " + value);
        }
    }

    private final Map<String, Map<Integer, Part>> banks = new LinkedHashMap<>();
    private final Map<String, Part> byId = new LinkedHashMap<>();
    private final Map<String, Part> commissions = new LinkedHashMap<>();

    private ProjectCatalog() {}

    public static ProjectCatalog load() {
        ProjectCatalog catalog = new ProjectCatalog();
        catalog.read("materials.tsv", false);
        catalog.read("stations.tsv", true);
        return catalog;
    }

    private void read(String path, boolean station) {
        InputStream input = ProjectCatalog.class.getResourceAsStream("/biotech/plan/" + path);
        if (input == null) throw new IllegalStateException("Missing " + path);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null;) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] columns = line.split("\t", -1);
                if (columns.length != (station ? 10 : 6)) throw new IllegalArgumentException("Column count in " + line);
                for (String value : columns) if (value.trim()
                    .isEmpty()) throw new IllegalArgumentException("Missing value in " + line);
                Part part = new Part(columns, station);
                Map<Integer, Part> bank = banks.computeIfAbsent(part.bank, key -> new LinkedHashMap<>());
                if (!bank.isEmpty() && bank.values()
                    .iterator()
                    .next().style != part.style) throw new IllegalArgumentException("Mixed rendering in " + part.bank);
                if (byId.put(part.id, part) != null || bank.put(part.meta, part) != null
                    || (!"-".equals(part.commission) && commissions.put(part.commission, part) != null))
                    throw new IllegalArgumentException("Duplicate ID, commission or slot at " + part.id);
            }
        } catch (IOException error) {
            throw new IllegalStateException("Unable to read " + path, error);
        }
    }

    public Collection<String> banks() {
        return Collections.unmodifiableSet(banks.keySet());
    }

    public Collection<Part> parts() {
        return Collections.unmodifiableCollection(byId.values());
    }

    public Map<Integer, Part> variants(String bank) {
        Map<Integer, Part> parts = banks.get(bank);
        return parts == null ? Collections.emptyMap() : Collections.unmodifiableMap(parts);
    }

    public Part part(String id) {
        return byId.get(id);
    }

    public Part commission(String code) {
        return commissions.get(code);
    }
}
