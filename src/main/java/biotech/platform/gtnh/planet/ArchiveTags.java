package biotech.platform.gtnh.planet;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraftforge.common.util.Constants.NBT;

import biotech.core.planet.PlanetArchive;
import biotech.core.planet.PlanetArchive.Event;
import biotech.core.planet.PlanetRecipe;

/** Primitive records only. Decoding must never call actions that consume a specimen or unlock a new reward. */
final class ArchiveTags {

    private ArchiveTags() {}

    static NBTTagCompound save(PlanetArchive archive) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", PlanetArchive.VERSION);
        tag.setString("level", text(archive.level()));
        NBTTagList origins = strings(archive.origins());
        tag.setInteger("originCount", origins.tagCount());
        tag.setTag("origins", origins);
        NBTTagList history = new NBTTagList();
        for (Event event : archive.history()) {
            NBTTagCompound row = new NBTTagCompound();
            row.setString("id", event.id);
            row.setString("subject", event.subject);
            row.setString("evidence", event.evidence);
            row.setLong("at", event.at);
            row.setString("plate", text(event.plate));
            row.setString("host", text(event.host));
            row.setLong("sequence", event.sequence);
            history.appendTag(row);
        }
        tag.setInteger("eventCount", history.tagCount());
        tag.setTag("history", history);
        return tag;
    }

    static PlanetArchive read(UUID team, NBTTagCompound tag, Predicate<String> known) {
        String level = optional(tag, "level");
        if (level != null) require(known, level);
        List<String> origins = strings(tag, "origins");
        for (String id : origins) require(known, id);
        List<Event> events = new ArrayList<>();
        NBTTagList list = tag.getTagList("history", NBT.TAG_COMPOUND);
        for (int i = 0; i < list.tagCount(); ++i) {
            NBTTagCompound row = list.getCompoundTagAt(i);
            Event event = new Event(
                row.getString("id"),
                row.getString("subject"),
                row.getString("evidence"),
                row.getLong("at"),
                uuid(row, "plate"),
                uuid(row, "host"),
                row.getLong("sequence"));
            validate(event, known);
            events.add(event);
        }
        PlanetArchive result = PlanetArchive.restore(tag.getInteger("version"), team, level, origins, events);
        if (level != null && !result.supports(level)) throw new IllegalArgumentException("Unrecognized planet stage");
        return result;
    }

    private static void validate(Event event, Predicate<String> known) {
        require(known, event.subject);
        boolean machine = false;
        switch (event.id) {
            case PlanetArchive.HOME:
            case PlanetArchive.PRIVATE_HOME:
            case PlanetArchive.LANDING:
            case PlanetArchive.BACKFILL:
            case PlanetArchive.ARCHIVE:
            case PlanetArchive.FOUND:
            case PlanetArchive.STUDIED:
            case PlanetArchive.LOCAL_PRODUCT:
            case "biotech:first_elevator":
                require(known, event.evidence);
                break;
            case PlanetArchive.MOONLIGHT:
                machine = true;
                require(known, event.evidence);
                break;
            case PlanetArchive.NEW_SKY:
            case PlanetArchive.CROSSING:
            case PlanetArchive.RETURN:
            case PlanetArchive.ELEVATOR_PART:
            case PlanetArchive.CONNECTED:
                machine = true;
                // The evidence in a machine memory is a player-supplied name, not a content key.
                break;
            case PlanetArchive.LOCAL_POD:
                String prefix = PlanetRecipe.SOIL_POD + "/";
                if (!event.evidence.startsWith(prefix)) throw new IllegalArgumentException("Unknown pod");
                require(known, PlanetRecipe.SOIL_POD);
                canonicalId(event.evidence.substring(prefix.length()));
                break;
            case PlanetArchive.STAY_HOME:
                canonicalId(event.evidence);
                break;
            default:
                throw new IllegalArgumentException("Unknown planet event");
        }
        if (machine != (event.plate != null) || machine != (event.sequence > 0)) {
            throw new IllegalArgumentException("Invalid machine evidence");
        }
    }

    static void require(Predicate<String> known, String id) {
        if (!known.test(id)) throw new IllegalArgumentException("Unavailable planet mapping: " + id);
    }

    static String text(Object value) {
        return value == null ? "" : value.toString();
    }

    static String optional(NBTTagCompound tag, String key) {
        String value = tag.getString(key);
        return value.isEmpty() ? null : value;
    }

    static UUID uuid(NBTTagCompound tag, String key) {
        String value = optional(tag, key);
        return value == null ? null : canonicalId(value);
    }

    private static UUID canonicalId(String value) {
        UUID id = UUID.fromString(value);
        if (!id.toString()
            .equals(value)) throw new IllegalArgumentException("Invalid planet UUID");
        return id;
    }

    static List<String> strings(NBTTagCompound tag, String key) {
        NBTTagList list = tag.getTagList(key, NBT.TAG_STRING);
        List<String> result = new ArrayList<>();
        for (int i = 0; i < list.tagCount(); ++i) result.add(list.getStringTagAt(i));
        return result;
    }

    static NBTTagList strings(Collection<String> values) {
        NBTTagList result = new NBTTagList();
        for (String value : values) result.appendTag(new NBTTagString(value));
        return result;
    }
}
