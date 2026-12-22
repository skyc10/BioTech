package biotech.content.plan;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import biotech.core.industry.corridor.MachineBlueprint;
import biotech.core.progress.TeamProgress;
import biotech.core.structure.FlytrapShape.Facing;

/** The two IDs are provenance only. A cutting exports neither a controller image nor a usable identity. */
public final class FlytrapStrain {

    public final UUID parent, delivery;
    public final MachineBlueprint blueprint;

    public FlytrapStrain(UUID parent, UUID delivery, Facing facing, boolean leaves, boolean spare) {
        this.parent = Objects.requireNonNull(parent);
        this.delivery = Objects.requireNonNull(delivery);
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(
            "direction",
            "biotech:" + facing.name()
                .toLowerCase(Locale.ROOT));
        fields.put("use_leaves", Boolean.toString(leaves));
        fields.put("spare_tail", Boolean.toString(spare));
        blueprint = MachineBlueprint.restore(MachineBlueprint.VERSION, TeamProgress.SPECIES, fields);
    }

    public Facing facing() {
        return Facing.valueOf(
            blueprint.settings.get("direction")
                .substring("biotech:".length())
                .toUpperCase(Locale.ROOT));
    }

    public boolean leaves() {
        return Boolean.parseBoolean(blueprint.settings.get("use_leaves"));
    }

    public boolean spare() {
        return Boolean.parseBoolean(blueprint.settings.get("spare_tail"));
    }

    public String profile() {
        return parent + "/" + delivery + "/" + facing().name() + "/" + leaves() + "/" + spare();
    }
}
