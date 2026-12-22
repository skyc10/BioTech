package biotech.content.plan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import biotech.content.plan.ProjectCatalog.Part;
import biotech.content.plan.ProjectCatalog.Style;

/** Related architectural samples in catalogue order. Neither list implies a valid recipe substitution. */
public final class MaterialPalette {

    public final Part focus;
    public final List<Part> family, variants;

    private MaterialPalette(ProjectCatalog catalog, Part focus) {
        this.focus = focus;
        List<Part> matches = new ArrayList<>();
        for (Part part : catalog.parts()) {
            if (part.style != Style.CONSOLE && part.meta == focus.meta) matches.add(part);
        }
        family = Collections.unmodifiableList(matches);
        // A drawing's symbol can change meaning between buildings. Only the part bank identifies the same role.
        variants = Collections.unmodifiableList(
            new ArrayList<>(
                catalog.variants(focus.bank)
                    .values()));
    }

    public static MaterialPalette lookup(ProjectCatalog catalog, String id) {
        Part focus = catalog.part(id);
        return focus == null || focus.style == Style.CONSOLE ? null : new MaterialPalette(catalog, focus);
    }
}
