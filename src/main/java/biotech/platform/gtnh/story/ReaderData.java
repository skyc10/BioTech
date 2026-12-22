package biotech.platform.gtnh.story;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.storage.MapStorage;
import net.minecraftforge.common.util.Constants.NBT;

import org.apache.logging.log4j.LogManager;

import biotech.core.story.ReadingLog;

/**
 * One reader belongs to the player, never the team, dimension, or terminal. A corrupt album cannot block production.
 */
public final class ReaderData extends WorldSavedData {

    private static final String KEY = "biotech_readers";
    private final Map<UUID, ReadingLog> readers = new LinkedHashMap<>();
    private boolean available;
    private NBTTagCompound original = new NBTTagCompound();

    public ReaderData(String name) {
        super(name);
    }

    static ReaderData get(World world) {
        if (world == null || world.isRemote || world.mapStorage == null) return null;
        return load(world.mapStorage);
    }

    static ReaderData load(MapStorage storage) {
        WorldSavedData existing = storage.loadData(ReaderData.class, KEY);
        if (existing instanceof ReaderData) return (ReaderData) existing;
        if (existing != null) return null;
        ReaderData made = new ReaderData(KEY);
        made.available = true;
        storage.setData(KEY, made);
        return made;
    }

    ReadingLog peek(UUID id) {
        return !available || id == null ? null : readers.getOrDefault(id, new ReadingLog(id));
    }

    ReadingLog find(UUID id) {
        return !available || id == null ? null : readers.computeIfAbsent(id, ReadingLog::new);
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        original = (NBTTagCompound) tag.copy();
        setDirty(false);
        available = false;
        readers.clear();
        try {
            NBTTagCompound logs = compound(tag, "readers");
            for (String key : logs.func_150296_c()) {
                UUID owner = UUID.fromString(key);
                NBTTagCompound entry = compound(logs, key);
                List<String> seen = new ArrayList<>();
                Map<String, String> answers = new LinkedHashMap<>();
                NBTTagCompound pages = compound(entry, "pages");
                for (String id : pages.func_150296_c()) {
                    seen.add(id);
                    String answer = pages.getString(id);
                    if (!answer.isEmpty()) answers.put(id, answer);
                }
                readers.put(
                    owner,
                    ReadingLog.restore(entry.getInteger("version"), owner, seen, answers, entry.getBoolean("muted")));
            }
            if (!snapshot().equals(tag)) throw new IllegalArgumentException("Invalid reader archive");
            available = true;
        } catch (RuntimeException failure) {
            readers.clear();
            LogManager.getLogger("biotech")
                .error("Reader archive frozen. Preserving the original, no changes to industrial data.");
        }
    }

    private static NBTTagCompound compound(NBTTagCompound parent, String key) {
        if (!parent.hasKey(key, NBT.TAG_COMPOUND)) throw new IllegalArgumentException("Invalid reader record");
        return parent.getCompoundTag(key);
    }

    private NBTTagCompound snapshot() {
        NBTTagCompound root = new NBTTagCompound();
        NBTTagCompound logs = new NBTTagCompound();
        readers.forEach((owner, log) -> {
            NBTTagCompound record = new NBTTagCompound(), pages = new NBTTagCompound();
            for (String id : log.read()) pages.setString(
                id,
                log.choices()
                    .getOrDefault(id, ""));
            record.setInteger("version", ReadingLog.VERSION);
            record.setString("owner", owner.toString());
            record.setBoolean("muted", log.muted());
            record.setInteger(
                "count",
                log.read()
                    .size());
            record.setInteger(
                "decisions",
                log.choices()
                    .size());
            record.setTag("pages", pages);
            logs.setTag(owner.toString(), record);
        });
        root.setInteger("version", 1);
        root.setInteger("count", readers.size());
        root.setTag("readers", logs);
        return root;
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        NBTTagCompound saved = available ? snapshot() : (NBTTagCompound) original.copy();
        for (String id : saved.func_150296_c()) tag.setTag(id, saved.getTag(id));
    }
}
