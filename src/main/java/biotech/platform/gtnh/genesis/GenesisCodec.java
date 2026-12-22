package biotech.platform.gtnh.genesis;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraftforge.common.util.Constants.NBT;

import biotech.core.genesis.Civilization;
import biotech.core.genesis.Genesis;
import biotech.core.genesis.Genesis.Module;
import biotech.core.genesis.Genesis.Snapshot;
import biotech.core.genesis.Universe;
import biotech.core.progress.TeamProgress;

/** One team record for server-side world storage. The codec never reads or writes the text of the final letter. */
public final class GenesisCodec {

    private static final String ASSEMBLING = "biotech:ark_assembly";
    private static final String RESERVED = "biotech:ignition_reserved";
    private static final String LAUNCHED = "biotech:ark_launched";

    private GenesisCodec() {}

    /** Only for a known-new team slot. A missing field in an existing record must go through read instead. */
    public static Entry create(UUID team, long fullSailSections, Genesis.Reservations leases) {
        return new Entry(new Genesis(team, fullSailSections, leases), null);
    }

    /** A frozen slot is still occupied. Do not initialize a new team account over its original payload. */
    public static final class Entry {

        private final Genesis value;
        private final NBTBase original;

        private Entry(Genesis value, NBTBase original) {
            this.value = value;
            this.original = original == null ? null : original.copy();
        }

        public boolean available() {
            return value != null;
        }

        public Genesis value() {
            return value;
        }

        /** A missing source stays absent. Malformed sources, including non-compounds, round-trip untouched. */
        public NBTBase write() {
            if (available()) return GenesisCodec.write(value);
            return original == null ? null : original.copy();
        }
    }

    /** Share a fresh reservation index across all records in a world load. The map key supplies the expected owner. */
    public static Entry read(UUID expectedTeam, NBTBase source, Genesis.Reservations leases) {
        Objects.requireNonNull(leases, "world reservations");
        if (!(source instanceof NBTTagCompound)) return new Entry(null, source);
        try {
            NBTTagCompound tag = (NBTTagCompound) source;
            if (tag.getInteger("version") != Genesis.VERSION || !Genesis.ARK.equals(tag.getString("kind"))
                || expectedTeam == null
                || !expectedTeam.toString()
                    .equals(tag.getString("team"))) {
                return new Entry(null, source);
            }
            Snapshot snapshot = decode(expectedTeam, tag);
            // Vanilla silently supplies zero/empty defaults and casts numeric tags. Compare the entire record
            // against the known schema before acquiring any shared module, including a completed ark's claims.
            Genesis isolated = Genesis.restore(snapshot);
            if (!tag.equals(write(isolated))) return new Entry(null, source);
            return new Entry(Genesis.restore(snapshot, leases), null);
        } catch (RuntimeException invalid) {
            return new Entry(null, source);
        }
    }

    public static NBTTagCompound write(Genesis genesis) {
        Snapshot data = genesis.snapshot();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", data.version);
        tag.setString("kind", Genesis.ARK);
        tag.setString("team", data.team.toString());
        tag.setLong("fullSailSections", data.fullSailSections);
        tag.setLong("sequence", data.sequence);
        tag.setLong("woven", data.woven);
        tag.setLong("tree", data.tree);
        NBTTagCompound modules = new NBTTagCompound();
        for (Module module : data.modules) {
            NBTTagCompound part = new NBTTagCompound();
            part.setString("id", module.id.toString());
            part.setLong("builtAt", module.builtAt);
            modules.setTag(module.role, part);
        }
        tag.setTag("modules", modules);
        tag.setTag("cancelled", strings(data.cancelled));
        tag.setTag("loadout", strings(data.loadout));
        tag.setTag("achievements", strings(genesis.achievements()));
        if (data.launch != null) {
            tag.setString("state", LAUNCHED);
            tag.setString("plan", data.launch.toString());
            tag.setTag("civilization", writeCivilization(data.civilization));
        } else if (data.activePlan != null) {
            tag.setString("state", RESERVED);
            tag.setString("plan", data.activePlan.toString());
        } else {
            tag.setString("state", ASSEMBLING);
        }
        tag.setBoolean("hasUniverse", data.universe != null);
        if (data.universe != null) tag.setTag("universe", writeUniverse(data.universe, genesis.reply(data.team)));
        return tag;
    }

    private static Snapshot decode(UUID team, NBTTagCompound tag) {
        List<Module> modules = new ArrayList<>();
        NBTTagCompound parts = tag.getCompoundTag("modules");
        for (String role : parts.func_150296_c()) {
            NBTTagCompound part = parts.getCompoundTag(role);
            modules.add(new Module(role, uuid(part, "id"), part.getLong("builtAt")));
        }
        String state = tag.getString("state");
        UUID active = RESERVED.equals(state) ? uuid(tag, "plan") : null;
        UUID launch = LAUNCHED.equals(state) ? uuid(tag, "plan") : null;
        Civilization archive = launch == null ? null : readCivilization(tag.getCompoundTag("civilization"));
        Universe universe = tag.getBoolean("hasUniverse") ? readUniverse(tag.getCompoundTag("universe")) : null;
        return new Snapshot(
            tag.getInteger("version"),
            team,
            tag.getLong("fullSailSections"),
            tag.getLong("sequence"),
            tag.getLong("woven"),
            tag.getLong("tree"),
            modules,
            ids(tag, "cancelled"),
            active,
            launch,
            ids(tag, "loadout"),
            archive,
            universe);
    }

    private static NBTTagCompound writeCivilization(Civilization archive) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("team", archive.team.toString());
        tag.setString("home", archive.homeKey);
        tag.setString("destination", archive.destinationKey);
        tag.setString("seed", archive.seedKey);
        tag.setLong("completed", archive.completedTick);
        TeamProgress progress = archive.progress();
        tag.setBoolean("hasAccount", progress != null);
        if (progress != null) {
            NBTTagCompound account = new NBTTagCompound();
            account.setString("species", progress.species);
            account.setInteger("ep", progress.points());
            account.setTag("talents", strings(progress.talents()));
            account.setTag("milestones", strings(progress.milestones()));
            account.setTag("story", strings(progress.story()));
            tag.setTag("account", account);
        }
        Civilization.Memory machine = archive.firstMachine;
        tag.setBoolean("hasMachine", machine != null);
        if (machine != null) {
            NBTTagCompound memory = new NBTTagCompound();
            memory.setString("team", machine.team.toString());
            memory.setString("id", machine.id.toString());
            memory.setString("name", machine.name);
            memory.setLong("firstSeen", machine.firstSeen);
            memory.setLong("work", machine.work);
            tag.setTag("machine", memory);
        }
        return tag;
    }

    private static Civilization readCivilization(NBTTagCompound tag) {
        TeamProgress progress = null;
        if (tag.getBoolean("hasAccount")) {
            NBTTagCompound account = tag.getCompoundTag("account");
            progress = new TeamProgress(
                account.getString("species"),
                account.getInteger("ep"),
                strings(account, "talents"),
                strings(account, "milestones"),
                strings(account, "story"));
        }
        Civilization.Memory first = null;
        if (tag.getBoolean("hasMachine")) {
            NBTTagCompound machine = tag.getCompoundTag("machine");
            first = new Civilization.Memory(
                uuid(machine, "team"),
                uuid(machine, "id"),
                machine.getString("name"),
                machine.getLong("firstSeen"),
                machine.getLong("work"));
        }
        return new Civilization(
            uuid(tag, "team"),
            tag.getString("home"),
            tag.getString("destination"),
            tag.getString("seed"),
            tag.getLong("completed"),
            progress,
            first);
    }

    private static NBTTagCompound writeUniverse(Universe universe, Genesis.Reply reply) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("id", universe.id.toString());
        tag.setString("stage", universe.stage());
        tag.setLong("sequence", universe.sequence);
        tag.setLong("work", universe.work);
        NBTTagCompound cost = new NBTTagCompound();
        cost.setLong(Universe.STEAM, universe.cost.steam);
        cost.setLong(Universe.ELECTRICITY, universe.cost.electricity);
        cost.setLong(Universe.STORAGE, universe.cost.storage);
        cost.setLong(Universe.DESIGN, universe.cost.design);
        tag.setTag("cost", cost);
        tag.setBoolean("opened", universe.opened);
        tag.setBoolean("replied", universe.replied);
        // This receipt is derived from the archive and universe. A forged recipient or attachment fails comparison.
        if (reply != null) {
            NBTTagCompound receipt = new NBTTagCompound();
            receipt.setString("recipient", reply.recipient.toString());
            receipt.setString("kind", reply.kind);
            receipt.setString("catalogue", reply.catalogueKey);
            receipt.setBoolean("sent", reply.sent);
            tag.setTag("reply", receipt);
        }
        return tag;
    }

    private static Universe readUniverse(NBTTagCompound tag) {
        NBTTagCompound cost = tag.getCompoundTag("cost");
        Universe.Cost rates = new Universe.Cost(
            cost.getLong(Universe.STEAM),
            cost.getLong(Universe.ELECTRICITY),
            cost.getLong(Universe.STORAGE),
            cost.getLong(Universe.DESIGN));
        return new Universe(
            uuid(tag, "id"),
            rates,
            tag.getLong("sequence"),
            tag.getLong("work"),
            tag.getBoolean("opened"),
            tag.getBoolean("replied"));
    }

    private static UUID uuid(NBTTagCompound tag, String key) {
        return UUID.fromString(tag.getString(key));
    }

    private static List<UUID> ids(NBTTagCompound tag, String key) {
        List<UUID> result = new ArrayList<>();
        for (String value : strings(tag, key)) result.add(UUID.fromString(value));
        return result;
    }

    private static List<String> strings(NBTTagCompound tag, String key) {
        NBTTagList list = tag.getTagList(key, NBT.TAG_STRING);
        List<String> values = new ArrayList<>();
        for (int i = 0; i < list.tagCount(); ++i) values.add(list.getStringTagAt(i));
        return values;
    }

    private static NBTTagList strings(Iterable<?> values) {
        NBTTagList list = new NBTTagList();
        for (Object value : values) list.appendTag(new NBTTagString(value.toString()));
        return list;
    }
}
