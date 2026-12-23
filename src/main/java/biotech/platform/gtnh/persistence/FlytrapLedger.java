package biotech.platform.gtnh.persistence;

import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.storage.MapStorage;

import org.apache.logging.log4j.LogManager;

import biotech.content.plan.Era;
import biotech.content.plan.IntroCrops;
import biotech.content.plan.SifterGrowth;
import biotech.core.batch.Talent;
import biotech.core.batch.WorkOrder;
import biotech.core.campaign.Progression;
import biotech.core.farm.Crop;
import biotech.core.farm.NamedLot;
import biotech.core.genesis.Civilization;
import biotech.core.progress.MachineRegistry.Plate;
import biotech.core.progress.TeamProgress;
import biotech.core.symbiosis.OrganGrowth;
import biotech.core.symbiosis.OrganRules.Frame;
import biotech.platform.gtnh.farm.NurseryNaming;

/** Server-thread entry point. The controller resolves membership and supplies the persistent team and host IDs. */
public final class FlytrapLedger extends WorldSavedData {

    private static final String KEY = "biotech_flytrap";
    private LedgerData data;
    // Keep discoveries outside the versioned progress journal. Old readers preserve unknown root fields.
    private NBTTagCompound discoveries = new NBTTagCompound();

    public int discoveries(UUID team, String species) {
        if (!available() || team == null) return 0;
        return discoveries.getCompoundTag(resolve(team).toString())
            .getInteger(species);
    }

    public void discover(UUID team, String species, int flags) {
        if (!available() || team == null || flags <= 0) return;
        String id = resolve(team).toString();
        NBTTagCompound notes = discoveries.getCompoundTag(id);
        int before = notes.getInteger(species);
        if ((before | flags) == before) return;
        notes.setInteger(species, before | flags);
        discoveries.setTag(id, notes);
        markDirty();
    }

    private void inheritNotes(UUID consumed, UUID owner) {
        String id = consumed.toString();
        NBTTagCompound notes = discoveries.getCompoundTag(id);
        for (String species : notes.func_150296_c()) {
            discover(owner, species, notes.getInteger(species));
        }
        // Keep unknown fields on the original team record for forward compatibility.
    }

    private MapStorage storage;
    private final Map<UUID, EnumSet<Era>> notifications = new LinkedHashMap<>();

    /** Ephemeral cues. Never serialize, replay on login or invoke a renderer during an inventory commit. */
    public Map<UUID, EnumSet<Era>> takeNotices() {
        if (notifications.isEmpty()) return Collections.emptyMap();
        Map<UUID, EnumSet<Era>> result = new LinkedHashMap<>(notifications);
        notifications.clear();
        return result;
    }

    private boolean note(TeamJournal entry, Era step, UUID receipt, String source, long tick) {
        UUID owner = entry.story.team();
        if (!entry.story.record(owner, step.goal, receipt, source, tick)) return false;
        entry.project.note(step, entry.story.proof(step.goal));
        notifications.computeIfAbsent(owner, id -> EnumSet.noneOf(Era.class))
            .add(step);
        return true;
    }

    /** Evidence of a previous home-world lot. No existing save is assumed to have produced it. */
    public boolean gardenOrigin(UUID team, UUID receipt, long tick) {
        TeamJournal entry = log(team);
        if (entry == null || receipt == null
            || tick < 0
            || entry.reserved(receipt)
            || !entry.story.has(Era.IV.goal)
            || entry.story.proof(Era.IV.goal).at > tick) return false;
        return changed(
            entry.story.record(entry.story.team(), TeamJournal.GARDEN_ORIGIN, receipt, TeamJournal.HOME, tick));
    }

    /** Check an existing team's optional inspection before asking the operator to spend an input. */
    public boolean canAside(UUID team, Era step, UUID receipt, long tick) {
        if (team == null || step == null || receipt == null || tick < 0 || step.aside() == null) return false;
        TeamJournal entry = log(team);
        return entry != null && !entry.reserved(receipt) && !entry.story.has(step.aside());
    }

    /** A separate, non-paying receipt. The reader also checks its parent milestone. */
    public boolean aside(UUID team, Era step, UUID receipt, long tick) {
        if (team == null || step == null || receipt == null || tick < 0 || step.aside() == null) return false;
        TeamJournal entry = journal(team);
        return entry != null && !entry.reserved(receipt)
            && changed(entry.story.record(entry.story.team(), step.aside(), receipt, step.machine, tick));
    }

    private NBTTagCompound original = new NBTTagCompound();

    /**
     * MapStorage constructs this before reading the file and can swallow a read failure. Stay unavailable until
     * readFromNBT succeeds, or until get() knows this is a genuinely new record.
     */
    public FlytrapLedger(String name) {
        super(name);
    }

    public static FlytrapLedger get(World world) {
        // Forge shares mapStorage across dimensions. perWorldStorage would let each dimension pay again.
        if (world == null || world.isRemote || world.mapStorage == null) {
            return new FlytrapLedger(KEY);
        }
        return load(world.mapStorage);
    }

    /** Lookup for existing-world attachments only. A missing ledger is not evidence of ownership. */
    static FlytrapLedger existing(MapStorage storage) {
        WorldSavedData found = storage.loadData(FlytrapLedger.class, KEY);
        return found instanceof FlytrapLedger ? (FlytrapLedger) found : null;
    }

    static FlytrapLedger load(MapStorage storage) {
        WorldSavedData found = storage.loadData(FlytrapLedger.class, KEY);
        FlytrapLedger ledger = found instanceof FlytrapLedger ? (FlytrapLedger) found : new FlytrapLedger(KEY);
        // Keep the owning storage with this instance, never a global world handle or a storage supplied by a caller.
        ledger.storage = storage;
        if (found == null) {
            ledger.data = new LedgerData();
            storage.setData(KEY, ledger);
        }
        return ledger;
    }

    public boolean available() {
        return data != null;
    }

    /** Follow recorded team merges for identifiers kept on old or unloaded controllers. */
    public UUID resolve(UUID original) {
        return available() ? data.resolve(original) : original;
    }

    /** Apply one server team merge. A replay along the same path succeeds without touching balances or bindings. */
    public boolean merge(UUID consumed, UUID surviving, int reward, int cost) {
        if (!available() || (storage != null && existing(storage) != this)
            || consumed == null
            || surviving == null
            || consumed.equals(surviving)
            || reward <= 0
            || cost <= 0) {
            return false;
        }
        if (data.successors.containsKey(consumed)) {
            for (UUID next = data.successors.get(consumed); next != null; next = data.successors.get(next)) {
                if (surviving.equals(next)) return true;
            }
            return false;
        }
        UUID owner = resolve(surviving);
        if (consumed.equals(owner)) return false;
        TeamProgress incoming = data.teams.get(consumed);
        TeamProgress current = data.teams.get(owner);
        if ((incoming != null && !incoming.active()) || (current != null && !current.active())) {
            return false;
        }
        ProjectWorld.Succession project = ProjectWorld.choose(storage, this, consumed, owner);
        if (incoming != null) {
            TeamProgress merged = current == null ? incoming : current.merged(incoming, reward, cost);
            if (merged == null) return false;
            TeamJournal incomingLog = data.journals.get(consumed);
            TeamJournal existing = data.journals.getOrDefault(owner, new TeamJournal(owner));
            TeamJournal joined;
            try {
                joined = existing.inherit(incomingLog);
            } catch (IllegalArgumentException conflict) {
                LogManager.getLogger("biotech")
                    .error("Refused inconsistent journal merger {} -> {}", consumed, owner, conflict);
                return false;
            }
            data.journals.put(owner, joined);
            data.journals.remove(consumed);
            data.teams.put(owner, merged);
            data.teams.remove(consumed);
        }
        if (data.journals.containsKey(owner) || !owner.equals(project.selected.owner)) {
            // Landing and the first research can precede a team's first recorded production milestone.
            journal(owner).project = project.selected;
        }
        data.machines.transferTeam(consumed, owner);
        inheritNotes(consumed, owner);
        data.successors.put(consumed, surviving);
        project.commit(owner);
        notifications.remove(consumed);
        markDirty();
        return true;
    }

    private TeamProgress accountFor(UUID id) {
        return available() ? data.teams.get(resolve(id)) : null;
    }

    public int ep(UUID team) {
        TeamProgress account = accountFor(team);
        return account != null && account.active() ? account.points() : 0;
    }

    public boolean learned(UUID team, Talent talent) {
        TeamProgress account = accountFor(team);
        return account != null && account.learned(talent);
    }

    public boolean learn(UUID team, Talent talent, int cost) {
        TeamProgress account = accountFor(team);
        if (account == null || !account.learn(talent, cost)) return false;
        UUID owner = resolve(team);
        data.journals.get(owner).green.learned(owner, account, talent);
        markDirty();
        return true;
    }

    public boolean award(UUID team, boolean boosted, int reward) {
        if (!available() || team == null || reward <= 0) {
            return false;
        }
        UUID owner = resolve(team);
        TeamProgress account = data.teams.computeIfAbsent(owner, ignored -> new TeamProgress());
        data.journals.computeIfAbsent(owner, TeamJournal::new);
        return changed(account.award(boosted, reward));
    }

    private TeamJournal log(UUID team) {
        TeamProgress account = accountFor(team);
        return account == null || !account.active() ? null : data.journals.get(resolve(team));
    }

    private TeamJournal journal(UUID team) {
        if (!available() || team == null) return null;
        UUID owner = resolve(team);
        TeamProgress account = data.teams.computeIfAbsent(owner, ignored -> new TeamProgress());
        return account.active() ? data.journals.computeIfAbsent(owner, TeamJournal::new) : null;
    }

    public int completed(UUID team) {
        TeamJournal entry = log(team);
        return entry == null ? 0 : Era.achieved(entry.story);
    }

    public int greenCount(UUID team) {
        TeamJournal entry = log(team);
        return entry == null ? 0 : entry.green.count();
    }

    public int species(UUID team) {
        TeamJournal entry = log(team);
        return entry == null ? 0
            : entry.atlas.entries()
                .size();
    }

    public Progression.Proof evidence(UUID team, String key) {
        TeamJournal entry = log(team);
        return entry == null ? null : entry.story.proof(key);
    }

    ProjectLine project(UUID team) {
        TeamJournal entry = log(team);
        if (!available() || team == null
            || !team.equals(resolve(team))
            || (entry == null && data.teams.containsKey(team))) return new ProjectLine(null);
        ProjectLine line = entry == null ? new ProjectLine(team) : entry.project;
        return team.equals(resolve(line.owner)) ? line : new ProjectLine(null);
    }

    /** The paid project's original identity. Resolve the live team separately on every use. */
    public UUID projectOwner(UUID team) {
        return project(team).owner;
    }

    /** Only for paid lunar and ark operations. The public timeline continues to use the earliest evidence. */
    public Progression.Proof projectEvidence(UUID team, Era step) {
        return project(team).proof(step);
    }

    /** The name is private. Always use nameFor(author) when producing a player-facing view. */
    public NamedLot firstLot(UUID team) {
        TeamJournal entry = log(team);
        return entry == null ? null : entry.firstLot;
    }

    public boolean group(UUID team, UUID author, NamedLot first, long tick) {
        TeamJournal entry = log(team);
        if (entry == null || first == null
            || !first.author.equals(author)
            || entry.firstLot != null
            || tick < 0
            || !harvested(team, first.species)) return false;
        try {
            NurseryNaming.write(first);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        if (!note(entry, Era.MV, UUID.randomUUID(), first.species, tick)) return false;
        entry.firstLot = first;
        markDirty();
        return true;
    }

    /** Only adapters holding a real server receipt may call this, never the reader or a packet handler. */
    public boolean confirmed(UUID team, Era step, UUID receipt, long tick) {
        if (team == null || step == null
            || receipt == null
            || tick < 0
            || step == Era.ULV
            || step == Era.LV
            || step == Era.MV
            || step == Era.EV) return false;
        TeamJournal entry = journal(team);
        return entry != null && !entry.reserved(receipt) && changed(note(entry, step, receipt, step.machine, tick));
    }

    /** Nameplate times are epoch milliseconds. Story milestones use world ticks and are not compared to them. */
    public Civilization civilization(UUID team, String home, String destination, long nowMillis) {
        TeamJournal entry = log(team);
        if (entry == null || !entry.story.team()
            .equals(team) || !entry.story.has(Era.ULV.goal) || nowMillis < 0) return null;
        UUID owner = projectOwner(team);
        if (owner == null) return null;
        Civilization.Memory first = Civilization.earliest(team, data.machines.entries());
        if (first != null && first.firstSeen > nowMillis) return null;
        // The archive uses the paid ark's permanent ID. Live machines and spendable EP stay with the active team.
        if (first != null && !owner.equals(team))
            first = new Civilization.Memory(owner, first.id, first.name, first.firstSeen, first.work);
        return new Civilization(
            owner,
            home,
            destination,
            entry.story.proof(Era.ULV.goal).source,
            nowMillis,
            accountFor(team),
            first);
    }

    public UUID veteran(UUID team) {
        TeamJournal entry = log(team);
        return entry == null ? null : entry.veteran;
    }

    public boolean activeVeteran(UUID team) {
        UUID id = veteran(team);
        Plate plate = plateFor(id);
        OrganGrowth.State frame = available() ? data.frames.get(id) : null;
        return plate != null && plate.team.equals(resolve(team))
            && plate.host() != null
            && frame != null
            && frame.display == null
            && plate.units() > 0;
    }

    public boolean registerSeed(UUID team, String species, long tick) {
        Crop crop = IntroCrops.byId(species);
        if (crop == null || tick < 0) return false;
        TeamJournal entry = journal(team);
        if (entry == null || !entry.atlas.register(crop, crop.seed, 1)) return false;
        note(entry, Era.ULV, UUID.randomUUID(), crop.species, tick);
        markDirty();
        return true;
    }

    /** A recipe preview must not grant research, expose the team journal or confuse a changed seed variant. */
    public boolean registered(UUID team, Crop crop) {
        TeamJournal entry = log(team);
        return entry != null && entry.atlas.registered(crop);
    }

    public boolean harvested(UUID team, String species) {
        TeamJournal entry = log(team);
        Crop crop = IntroCrops.byId(species);
        return entry != null && crop != null && entry.atlas.harvested(crop);
    }

    public boolean canHarvest(UUID team, String species) {
        TeamJournal entry = log(team);
        Crop crop = IntroCrops.byId(species);
        return entry != null && crop != null && entry.atlas.registered(crop) && !entry.atlas.harvested(crop);
    }

    public boolean harvest(UUID team, String species, UUID drop, long quantity, long tick) {
        TeamJournal entry = log(team);
        Crop crop = IntroCrops.byId(species);
        if (entry == null || crop == null
            || tick < 0
            || drop == null
            || entry.reserved(drop)
            || !entry.atlas.harvest(crop, entry.atlas.team, drop, crop.produce, quantity)) return false;
        entry.green.harvest(entry.atlas.team, crop.species, quantity);
        note(entry, Era.LV, drop, crop.species, tick);
        markDirty();
        return true;
    }

    public void stalled(UUID team, WorkOrder order) {
        if (order == null || order.stage() != WorkOrder.Stage.OUTPUT) return;
        TeamJournal entry = journal(team);
        if (entry != null && !entry.reserved(order.id)) changed(entry.green.stalled(entry.green.team, order));
    }

    public void removed(UUID team, UUID batch) {
        TeamJournal entry = log(team);
        if (entry != null) changed(entry.green.abandon(entry.green.team, batch));
    }

    /** Only retained delivery receipts prove a stale controller. A blocked order still owns its balance. */
    public boolean hasDelivery(UUID team, UUID batch) {
        if (!available() || team == null || batch == null) return false;
        TeamJournal entry = data.journals.get(resolve(team));
        return entry != null && entry.hasDelivery(batch);
    }

    /** Called only after the actual order reaches DELIVERED. No UI operation can award points. */
    public void delivered(UUID team, UUID plate, WorkOrder order, long tick, int reward) {
        if (order == null || order.stage() != WorkOrder.Stage.DELIVERED || tick < 0) return;
        TeamJournal entry = journal(team);
        if (entry == null || entry.spent(order.id)
            || (order.rolled() == 0 && entry.green.blockedOrders()
                .contains(order.id)))
            return;
        UUID owner = entry.green.team;
        boolean updated = entry.green.delivery(owner, order);
        if (plate != null && order.plan.hasOrgan) updated |= entry.green.namedWork(data.machines, plate);
        if (note(entry, Era.EV, order.id, Era.EV.machine, tick)) {
            // Merely installing a new sifter confers no history. Only prior work proves a veteran.
            Plate used = plateFor(plate);
            if (order.plan.hasOrgan && used != null && owner.equals(used.team) && used.lastSequence() > 1)
                entry.veteran = plate;
            updated = true;
        }
        updated |= award(owner, order.plan.additives > 0, reward);
        changed(updated);
    }

    /** Read-only. Only a matching physical sifter can use work credited to this slot's plate. */
    public Plate activeSifter(UUID team, UUID plate, UUID host, String location, Frame frame) {
        return available()
            ? SifterGrowth.active(data.machines, data.frames.get(plate), resolve(team), plate, host, location, frame)
            : null;
    }

    /** A quote on a carried machine cannot create a frame, detach a working organ or reuse an exhibition plate. */
    public Plate detachedSifter(UUID team, UUID plate, Frame frame) {
        Plate record = ownedPlate(team, plate);
        return record != null && record.host() == null && SifterGrowth.matches(data.frames.get(plate), plate, frame)
            ? record
            : null;
    }

    /** Register a legacy frame on first use. A replacement keeps the same history and never promotes it. */
    public boolean trackSifter(UUID team, UUID plate, UUID host, String location, Frame frame, boolean replace) {
        if (frame == null || !bound(plate, team, host, location)) return false;
        OrganGrowth.State previous = data.frames.get(plate);
        if (previous != null) {
            if (previous.display != null || !plate.equals(previous.plate)
                || !SifterGrowth.FAMILY.equals(previous.family)
                || !SifterGrowth.REGISTERED.equals(previous.stage)) return false;
            if (previous.frame.equals(frame.id)) return true;
            if (!replace) return false;
            boolean known = false;
            for (Frame candidate : Frame.values()) known |= candidate.id.equals(previous.frame);
            if (!known) return false;
        }
        data.frames.put(
            plate,
            new OrganGrowth.State(
                OrganGrowth.VERSION,
                plate,
                SifterGrowth.FAMILY,
                frame.id,
                SifterGrowth.REGISTERED,
                previous == null ? Collections.emptySet() : previous.achievements,
                null));
        markDirty();
        return true;
    }

    public UUID bind(UUID plateOrNull, UUID team, UUID host, String nickname, String location, long registeredAt) {
        if (!available()) {
            return null;
        }
        OrganGrowth.State state = data.frames.get(plateOrNull);
        if (state != null && state.display != null) return null;
        boolean previouslyBound = bound(plateOrNull, team, host, location);
        UUID id = data.machines.bind(plateOrNull, resolve(team), host, nickname, location, registeredAt);
        if (id != null && !previouslyBound) {
            markDirty();
        }
        return id;
    }

    public boolean bound(UUID plate, UUID team, UUID host) {
        return available() && data.machines.bound(plate, resolve(team), host);
    }

    /** Controllers must supply their actual world position, never a location read from copied item or tile data. */
    public boolean bound(UUID plate, UUID team, UUID device, String location) {
        return available() && data.machines.bound(plate, resolve(team), device, location);
    }

    /** Read-only evidence. An unknown legacy address cannot prove a stay, but remains valid plate history. */
    public boolean stayedHome(UUID plate, UUID team, int dimension) {
        Plate record = plateFor(plate);
        if (record == null || !record.team.equals(resolve(team))
            || record.host() == null
            || record.units() <= 0
            || record.locations()
                .isEmpty())
            return false;
        String prefix = dimension + "@";
        for (String location : record.locations()) {
            if (!location.startsWith(prefix)) return false;
            String[] fields = location.substring(prefix.length())
                .split(",", 4);
            if (fields.length != 3) return false;
            try {
                int x = Integer.parseInt(fields[0]), y = Integer.parseInt(fields[1]), z = Integer.parseInt(fields[2]);
                // Require the exact spelling written by FlytrapTile.location() as well as a valid 1.7.10 block.
                if (x < -30000000 || x >= 30000000
                    || z < -30000000
                    || z >= 30000000
                    || y < 0
                    || y >= 256
                    || !location.equals(prefix + x + "," + y + "," + z)) return false;
            } catch (NumberFormatException malformed) {
                return false;
            }
        }
        return true;
    }

    public boolean unbind(UUID plate, UUID team, UUID host) {
        return available() && changed(data.machines.unbind(plate, resolve(team), host));
    }

    public boolean work(UUID plate, UUID team, UUID host, long sequence, int units) {
        return available() && changed(data.machines.work(plate, resolve(team), host, sequence, units));
    }

    private boolean changed(boolean success) {
        if (success) {
            markDirty();
        }
        return success;
    }

    private Plate plateFor(UUID id) {
        return available() ? data.machines.plate(id) : null;
    }

    /** Read a physical sifter's history only for its current team. A carried UUID alone is not authority. */
    public Plate ownedPlate(UUID team, UUID id) {
        if (!available() || team == null || id == null || !team.equals(resolve(team))) return null;
        Plate plate = plateFor(id);
        return plate != null && team.equals(plate.team) ? plate : null;
    }

    public String name(UUID plate) {
        Plate record = plateFor(plate);
        return record == null ? "" : record.name;
    }

    public long units(UUID plate) {
        Plate record = plateFor(plate);
        return record == null ? 0 : record.units();
    }

    public long firstSeen(UUID plate) {
        Plate record = plateFor(plate);
        return record == null ? -1 : record.firstSeen;
    }

    public long lastSequence(UUID plate) {
        Plate record = plateFor(plate);
        return record == null ? -1 : record.lastSequence();
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        data = null;
        notifications.clear();
        setDirty(false);
        original = (NBTTagCompound) tag.copy();
        try {
            data = LedgerData.read(tag);
            discoveries = (NBTTagCompound) tag.getCompoundTag("fieldNotes")
                .copy();
            if (data.upgradeRequired) {
                markDirty();
            }
        } catch (RuntimeException error) {
            LogManager.getLogger("biotech")
                .error("Frozen flytrap ledger {}. Original NBT retained.", mapName, error);
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        // Overlay known fields on the original records so unknown fields survive even when a team earns EP.
        NBTTagCompound result = (NBTTagCompound) original.copy();
        if (available()) {
            data.write(result);
            if (!discoveries.hasNoTags()) result.setTag("fieldNotes", discoveries.copy());
        }
        for (String key : result.func_150296_c()) {
            tag.setTag(key, result.getTag(key));
        }
    }
}
