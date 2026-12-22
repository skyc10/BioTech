package biotech.platform.gtnh.persistence;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraftforge.common.util.Constants.NBT;

import biotech.content.plan.Era;
import biotech.core.batch.Talent;
import biotech.core.progress.MachineRegistry;
import biotech.core.progress.MachineRegistry.Plate;
import biotech.core.progress.TeamProgress;
import biotech.core.symbiosis.GreenMilestones.Task;
import biotech.core.symbiosis.OrganGrowth;
import biotech.platform.gtnh.symbiosis.OrganCodec;

/** Versioned world codec. Decode into a fresh object so no partially loaded account can issue a reward. */
final class LedgerData {

    static final int VERSION = 3;
    boolean upgradeRequired;
    final Map<UUID, TeamJournal> journals = new LinkedHashMap<>();
    final Map<UUID, OrganGrowth.State> frames = new LinkedHashMap<>();
    final Map<UUID, TeamProgress> teams = new LinkedHashMap<>();
    final Map<UUID, UUID> successors = new LinkedHashMap<>();
    final MachineRegistry machines = new MachineRegistry();

    UUID resolve(UUID team) {
        while (successors.containsKey(team)) {
            team = successors.get(team);
        }
        return team;
    }

    static LedgerData read(NBTTagCompound root) {
        require(root, "version", NBT.TAG_INT);
        int version = root.getInteger("version");
        if (version < 0 || version > VERSION) {
            throw new IllegalArgumentException("Unsupported ledger version " + version);
        }
        LedgerData result = new LedgerData();
        result.upgradeRequired = version != VERSION;
        NBTTagCompound accounts = compound(root, "teams");
        for (String key : accounts.func_150296_c()) {
            NBTTagCompound account = compound(accounts, key);
            require(account, "ep", NBT.TAG_INT);
            // Format 0 is the single-species import fixture. No earlier version shipped with team data.
            String species = version == 0 && !account.hasKey("species") ? TeamProgress.SPECIES
                : string(account, "species");
            List<String> story = version == 0 && !account.hasKey("story") ? Collections.emptyList()
                : strings(account, "story");
            UUID owner = uuid(key);
            // V0 through V2 have no journal. Do not infer completion times or grant retrospective discoveries.
            if (version < 3 && account.hasKey("journal")) throw new IllegalArgumentException("Unversioned journal");
            if (version < 3) {
                result.journals.put(owner, new TeamJournal(owner));
            } else {
                NBTTagCompound journal = compound(account, "journal");
                result.journals.put(owner, TeamJournal.read(owner, journal));
                result.upgradeRequired |= journal.getInteger("version") != TeamJournal.VERSION;
            }
            result.teams.put(
                owner,
                new TeamProgress(
                    species,
                    account.getInteger("ep"),
                    strings(account, "talents"),
                    strings(account, "milestones"),
                    story));
        }

        if (version >= 2) {
            NBTTagCompound links = compound(root, "teamMerges");
            for (String key : links.func_150296_c()) {
                UUID from = uuid(key);
                UUID to = uuid(string(compound(links, key), "into"));
                // Validate before inserting each edge. Every partial graph remains acyclic in any NBT key order.
                if (result.teams.containsKey(from) || from.equals(result.resolve(to))) {
                    throw new IllegalArgumentException("Invalid team inheritance: " + key);
                }
                result.successors.put(from, to);
            }
        } else if (root.hasKey("teamMerges")) {
            throw new IllegalArgumentException("Unrecognized legacy team inheritance");
        }

        NBTTagCompound plates = compound(root, "plates");
        for (String key : plates.func_150296_c()) {
            NBTTagCompound plate = compound(plates, key);
            require(plate, "firstSeen", NBT.TAG_LONG);
            require(plate, "units", NBT.TAG_LONG);
            require(plate, "sequence", NBT.TAG_LONG);
            UUID team = uuid(string(plate, "team"));
            if (result.successors.containsKey(team)) {
                throw new IllegalArgumentException("Plate owned by a retired team: " + key);
            }
            result.machines.restore(
                uuid(key),
                team,
                plate.hasKey("host") ? uuid(string(plate, "host")) : null,
                string(plate, "name"),
                plate.getLong("firstSeen"),
                plate.getLong("units"),
                plate.getLong("sequence"),
                strings(plate, "locations"));
            if (version >= 3) {
                require(plate, "tracked", NBT.TAG_BYTE);
                if (plate.getBoolean("tracked") != plate.hasKey("growth")) {
                    throw new IllegalArgumentException("Missing or orphaned growth record");
                }
                if (plate.getBoolean("tracked")) {
                    UUID id = uuid(key);
                    OrganGrowth.State growth = OrganCodec.read(id, compound(plate, "growth"));
                    if (growth.display != null && !growth.display.equals(
                        result.machines.plate(id)
                            .host()))
                        throw new IllegalArgumentException("Unbound exhibit");
                    result.frames.put(id, growth);
                }
            } else if (plate.hasKey("tracked") || plate.hasKey("growth")) {
                throw new IllegalArgumentException("Unversioned organ");
            }
        }
        result.journals.forEach(result::verifyJournal);
        return result;
    }

    /** A retired machine keeps its history. It need not still have a live host or a fitted frame. */
    private void verifyJournal(UUID team, TeamJournal journal) {
        Map<String, String> evidence = journal.green.evidence();
        TeamProgress account = teams.get(team);
        // The surviving team's green tasks can differ from the earliest inherited chapter proofs.
        // In particular, v1 kept no second receipt for overlapping goals.
        if (!successors.containsValue(team)) {
            if (journal.green.completed(Task.FIRST_HARVEST)
                && !journal.story.proof(Era.LV.goal).source.equals(evidence.get(Task.FIRST_HARVEST.id)))
                throw new IllegalArgumentException("Unpaired first harvest");
            if (journal.green.completed(Task.RECOVERY) && !journal.story.proof(Era.EV.goal).receipt.toString()
                .equals(evidence.get(Task.RECOVERY.id))) throw new IllegalArgumentException("Unpaired first delivery");
            if (journal.veteran != null && (!journal.veteran.toString()
                .equals(evidence.get(Task.NAMEPLATE.id))
                || !evidence.get(Task.RECOVERY.id)
                    .equals(evidence.get(Task.POLLINATION.id))))
                throw new IllegalArgumentException("Unpaired first machine");
        }
        if (account.active() && journal.green.completed(Task.FIRST_CHOICE)
            && !account.learned(Talent.fromId(evidence.get(Task.FIRST_CHOICE.id)))) {
            throw new IllegalArgumentException("Unlearned green talent");
        }
        if (journal.green.completed(Task.NAMEPLATE)) {
            Plate named = machines.plate(uuid(evidence.get(Task.NAMEPLATE.id)));
            if (named == null || !team.equals(named.team) || named.lastSequence() < 1)
                throw new IllegalArgumentException("Missing named work");
        }
        if (journal.veteran != null) {
            Plate veteran = machines.plate(journal.veteran);
            if (veteran == null || !team.equals(veteran.team) || veteran.lastSequence() < 2)
                throw new IllegalArgumentException("Missing prior machine work");
        }
    }

    void write(NBTTagCompound root) {
        root.setInteger("version", VERSION);
        NBTTagCompound accounts = root.getCompoundTag("teams");
        NBTTagCompound links = root.getCompoundTag("teamMerges");
        successors.forEach((consumed, surviving) -> {
            String key = consumed.toString();
            NBTTagCompound link = links.getCompoundTag(key);
            link.setString("into", surviving.toString());
            if (accounts.hasKey(key)) {
                // Archive the last disk record, including fields this version cannot interpret. Only the
                // surviving account is spendable, even if a controller is unloaded throughout the merger.
                link.setTag("original", accounts.getTag(key));
                accounts.removeTag(key);
            }
            links.setTag(key, link);
        });
        root.setTag("teamMerges", links);

        teams.forEach((id, progress) -> {
            String key = id.toString();
            NBTTagCompound account = accounts.getCompoundTag(key);
            account.setString("species", progress.species);
            account.setInteger("ep", progress.points());
            account.setTag("talents", strings(progress.talents()));
            account.setTag("milestones", strings(progress.milestones()));
            account.setTag("story", strings(progress.story()));
            account.setTag(
                "journal",
                journals.get(id)
                    .write());
            accounts.setTag(key, account);
        });
        root.setTag("teams", accounts);

        NBTTagCompound plates = root.getCompoundTag("plates");
        for (Plate plate : machines.entries()) {
            String key = plate.id.toString();
            NBTTagCompound record = plates.getCompoundTag(key);
            record.setString("team", plate.team.toString());
            if (plate.host() == null) {
                record.removeTag("host");
            } else {
                record.setString(
                    "host",
                    plate.host()
                        .toString());
            }
            record.setString("name", plate.name);
            record.setLong("firstSeen", plate.firstSeen);
            record.setLong("units", plate.units());
            record.setLong("sequence", plate.lastSequence());
            record.setTag("locations", strings(plate.locations()));
            OrganGrowth.State state = frames.get(plate.id);
            record.setBoolean("tracked", state != null);
            if (state != null) record.setTag("growth", OrganCodec.write(state));
            plates.setTag(key, record);
        }
        root.setTag("plates", plates);
    }

    private static UUID uuid(String key) {
        UUID id = UUID.fromString(key);
        if (!id.toString()
            .equals(key)) {
            throw new IllegalArgumentException("Non-canonical UUID: " + key);
        }
        return id;
    }

    // Vanilla getters substitute empty/zero values on a type mismatch. That would silently erase ownership or EP.
    private static void require(NBTTagCompound parent, String key, int type) {
        if (!parent.hasKey(key, type)) {
            throw new IllegalArgumentException("Missing or mistyped field: " + key);
        }
    }

    private static NBTTagCompound compound(NBTTagCompound parent, String key) {
        require(parent, key, NBT.TAG_COMPOUND);
        return parent.getCompoundTag(key);
    }

    private static String string(NBTTagCompound parent, String key) {
        require(parent, key, NBT.TAG_STRING);
        return parent.getString(key);
    }

    private static List<String> strings(NBTTagCompound parent, String key) {
        require(parent, key, NBT.TAG_LIST);
        NBTTagList list = (NBTTagList) parent.getTag(key);
        if (list.tagCount() > 0 && list.func_150303_d() != NBT.TAG_STRING) {
            throw new IllegalArgumentException("Expected a list of strings: " + key);
        }
        List<String> entries = new ArrayList<>();
        for (int i = 0; i < list.tagCount(); ++i) {
            entries.add(list.getStringTagAt(i));
        }
        return entries;
    }

    private static NBTTagList strings(Collection<String> entries) {
        NBTTagList list = new NBTTagList();
        for (String id : entries) {
            list.appendTag(new NBTTagString(id));
        }
        return list;
    }
}
