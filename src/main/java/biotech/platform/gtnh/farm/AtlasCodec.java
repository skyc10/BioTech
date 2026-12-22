package biotech.platform.gtnh.farm;

import static net.minecraftforge.common.util.Constants.NBT.TAG_COMPOUND;
import static net.minecraftforge.common.util.Constants.NBT.TAG_INT;
import static net.minecraftforge.common.util.Constants.NBT.TAG_STRING;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import biotech.core.farm.Crop;
import biotech.core.farm.SeedAtlas;
import biotech.core.farm.SeedAtlas.Entry;
import biotech.core.farm.SeedAtlas.Receipt;

/** Strict, team-bound atlas snapshots. Keep the original NBT outside this codec if validation fails. */
public final class AtlasCodec {

    private AtlasCodec() {}

    public static NBTTagCompound write(SeedAtlas atlas) {
        if (atlas == null) throw new IllegalArgumentException("Missing atlas");
        NBTTagCompound raw = new NBTTagCompound();
        raw.setInteger("version", SeedAtlas.VERSION);
        raw.setString("team", atlas.team.toString());
        raw.setBoolean("trialUsed", atlas.trialUsed());
        NBTTagCompound entries = new NBTTagCompound();
        for (Entry entry : atlas.entries()) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("seed", entry.crop.seed);
            tag.setString("produce", entry.crop.produce);
            tag.setLong("delivered", entry.delivered);
            tag.setLong("compressed", entry.compressed);
            if (entry.firstHarvest != null) tag.setString("firstHarvest", entry.firstHarvest.toString());
            if (entry.origin != null) tag.setString("origin", entry.origin.toString());
            entries.setTag(entry.crop.species, tag);
        }
        raw.setInteger(
            "entryCount",
            entries.func_150296_c()
                .size());
        raw.setTag("entries", entries);
        NBTTagCompound retired = new NBTTagCompound();
        atlas.retiredEvidence()
            .forEach((id, receipt) -> {
                NBTTagCompound tag = new NBTTagCompound();
                tag.setString("species", receipt.species);
                tag.setLong("delivered", receipt.delivered);
                tag.setLong("compressed", receipt.compressed);
                retired.setTag(id.toString(), tag);
            });
        raw.setInteger(
            "retiredCount",
            retired.func_150296_c()
                .size());
        raw.setTag("retired", retired);
        return raw;
    }

    public static SeedAtlas read(UUID team, NBTTagCompound raw) {
        if (team == null || raw == null
            || !raw.hasKey("version", TAG_INT)
            || raw.getInteger("version") != SeedAtlas.VERSION
            || !raw.hasKey("team", TAG_STRING)
            || !team.toString()
                .equals(raw.getString("team"))
            || !raw.hasKey("entries", TAG_COMPOUND)
            || !raw.hasKey("retired", TAG_COMPOUND)) {
            throw new IllegalArgumentException("Missing, incompatible or foreign atlas");
        }
        List<Entry> records = new ArrayList<>();
        NBTTagCompound entries = raw.getCompoundTag("entries");
        for (String species : entries.func_150296_c()) {
            if (!entries.hasKey(species, TAG_COMPOUND)) throw new IllegalArgumentException("Invalid species record");
            NBTTagCompound tag = entries.getCompoundTag(species);
            Crop crop = new Crop(species, tag.getString("seed"), tag.getString("produce"));
            records.add(
                new Entry(
                    crop,
                    receipt(tag, "firstHarvest"),
                    tag.getLong("delivered"),
                    receipt(tag, "origin"),
                    tag.getLong("compressed")));
        }
        Map<UUID, Receipt> retired = new LinkedHashMap<>();
        NBTTagCompound spent = raw.getCompoundTag("retired");
        for (String id : spent.func_150296_c()) {
            if (!spent.hasKey(id, TAG_COMPOUND)) throw new IllegalArgumentException("Invalid retired receipt");
            NBTTagCompound tag = spent.getCompoundTag(id);
            retired.put(
                UUID.fromString(id),
                new Receipt(tag.getString("species"), tag.getLong("delivered"), tag.getLong("compressed")));
        }
        SeedAtlas atlas = SeedAtlas.restore(SeedAtlas.VERSION, team, records, raw.getBoolean("trialUsed"), retired);
        // Vanilla coerces several primitive types and fills missing fields with defaults. Never accept data loss.
        if (!raw.equals(write(atlas))) throw new IllegalArgumentException("Unexpected or incomplete atlas fields");
        return atlas;
    }

    private static UUID receipt(NBTTagCompound tag, String key) {
        if (!tag.hasKey(key)) return null;
        if (!tag.hasKey(key, TAG_STRING)) throw new IllegalArgumentException("Invalid evidence type");
        return UUID.fromString(tag.getString(key));
    }
}
