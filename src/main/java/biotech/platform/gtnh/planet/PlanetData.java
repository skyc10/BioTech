package biotech.platform.gtnh.planet;

import java.util.Collection;
import java.util.Collections;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;

import biotech.core.planet.PlanetArchive;
import biotech.core.planet.PlanetRecipe;
import biotech.core.planet.StarGarden;

/**
 * One indivisible team record. The enclosing world store supplies its own authoritative team ID, verified recipes
 * and a server-side allowlist of locations, capabilities, research evidence, crop, planet and material keys.
 * Never replace an unavailable or absent record with a fresh account during recovery.
 */
public final class PlanetData {

    public static final int VERSION = 1;
    private static final String KIND = "biotech:planet_record";

    private final PlanetArchive archive;
    private final StarGarden garden;
    private final NBTBase retained;
    private final String fault;

    private PlanetData(PlanetArchive archive, StarGarden garden, NBTBase retained, String fault) {
        this.archive = archive;
        this.garden = garden;
        this.retained = retained;
        this.fault = fault;
    }

    /** Explicit creation for a new team. This supplies no research, items, capabilities or paid batches. */
    public static PlanetData create(UUID team, Collection<PlanetRecipe> definitions) {
        PlanetArchive archive = new PlanetArchive(team);
        return new PlanetData(archive, new StarGarden(archive, definitions), null, "");
    }

    public static PlanetData read(UUID expectedTeam, NBTBase raw, Collection<PlanetRecipe> definitions,
        Predicate<String> recognizedKey) {
        return read(expectedTeam, raw, definitions, recognizedKey, Collections.emptyList());
    }

    /** Previous rules are eligible solely as receipts for already charged work, never for starting new jobs. */
    public static PlanetData read(UUID expectedTeam, NBTBase raw, Collection<PlanetRecipe> definitions,
        Predicate<String> recognizedKey, Collection<PlanetRecipe> paidRevisions) {
        try {
            if (!(raw instanceof NBTTagCompound)) throw new IllegalArgumentException("Absent or invalid planet record");
            NBTTagCompound root = (NBTTagCompound) raw;
            if (root.getInteger("version") != VERSION || !KIND.equals(root.getString("kind"))
                || !expectedTeam.toString()
                    .equals(root.getString("team"))) {
                throw new IllegalArgumentException("Unknown planet format or team");
            }
            PlanetArchive archive = ArchiveTags.read(expectedTeam, root.getCompoundTag("archive"), recognizedKey);
            StarGarden garden = GardenTags
                .read(archive, root.getCompoundTag("garden"), definitions, paidRevisions, recognizedKey);
            PlanetData result = new PlanetData(archive, garden, null, "");
            // Vanilla getters coerce numeric widths and default absent values. Re-encoding must match the entire
            // tree, including zeroes, false flags, empty lists and nullable fields. No partial object escapes.
            if (!root.equals(result.save())) throw new IllegalArgumentException("Incompatible planet fields");
            return result;
        } catch (RuntimeException error) {
            return new PlanetData(null, null, raw == null ? null : raw.copy(), "Frozen planet record: " + error);
        }
    }

    public boolean available() {
        return archive != null;
    }

    public String fault() {
        return fault;
    }

    public PlanetArchive archive() {
        if (!available()) throw new IllegalStateException(fault);
        return archive;
    }

    public StarGarden garden() {
        if (!available()) throw new IllegalStateException(fault);
        return garden;
    }

    /** Always returns an independent copy. A genuinely absent input stays absent. */
    public NBTBase save() {
        if (!available()) return retained == null ? null : retained.copy();
        NBTTagCompound root = new NBTTagCompound();
        root.setString("kind", KIND);
        root.setInteger("version", VERSION);
        root.setString("team", archive.team.toString());
        root.setTag("archive", ArchiveTags.save(archive));
        root.setTag("garden", GardenTags.save(garden));
        return root;
    }
}
