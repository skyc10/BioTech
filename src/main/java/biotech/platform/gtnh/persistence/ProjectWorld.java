package biotech.platform.gtnh.persistence;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.storage.MapStorage;
import net.minecraftforge.common.util.Constants.NBT;

import org.apache.logging.log4j.LogManager;

import com.gtnewhorizon.gtnhlib.teams.TeamManager;

import biotech.content.gtnh.lunar.LunarProgram;
import biotech.content.plan.Era;
import biotech.core.genesis.Genesis;
import biotech.core.genesis.Universe;
import biotech.core.genesis.ark.LaunchPad;
import biotech.core.planet.PlanetRecipe;
import biotech.core.planet.StellarRanch.Berth;
import biotech.core.planet.TidalGate.Cargo;
import biotech.core.planet.TidalGate.Receipt;
import biotech.platform.gtnh.ark.ArkStation;
import biotech.platform.gtnh.genesis.GenesisCodec;
import biotech.platform.gtnh.grid.GridArchive;
import biotech.platform.gtnh.industry.IndustryArchive;
import biotech.platform.gtnh.persistence.ProjectLine.Phase;
import biotech.platform.gtnh.planet.HarbourData;
import biotech.platform.gtnh.planet.PlanetData;

/**
 * Shared server storage for late projects. The industrial ledger and its port are serialized in the same record.
 * Definitions and ownership must come from the server at the time of use. Consoles never create records here.
 * Keep early discoveries and EP in the independent flytrap ledger, even if a future archive is unreadable.
 */
public final class ProjectWorld extends WorldSavedData {

    private static final String KEY = "biotech_projects";
    private static final int VERSION = 1;
    private static final String INDUSTRY = "biotech:industry";
    private static final String PLANET = "biotech:planet_record";
    private static final String HARBOUR = "biotech:harbour";
    private static final String ARK = Genesis.ARK;
    private static final String HANDOFF = "biotech:project_succession";
    private final Map<UUID, Record> teams = new LinkedHashMap<>();
    private final Map<UUID, Record> networks = new LinkedHashMap<>();
    private NBTTagCompound original = new NBTTagCompound();
    private Genesis.Reservations leases;
    private boolean available;

    public ProjectWorld(String name) {
        super(name);
    }

    /** Only an active owner's server controller may request a writable record. Re-resolve on every operation. */
    public static Record edit(World world, UUID owner) {
        if (world == null || world.isRemote
            || owner == null
            || world.mapStorage == null
            || TeamManager.getTeamById(owner) == null) return null;
        FlytrapLedger ledger = FlytrapLedger.get(world);
        if (!ledger.available() || !owner.equals(ledger.resolve(owner))) return null;
        return load(world.mapStorage).record(owner);
    }

    /** A deployment keeps its original owner. Neither a copied tag nor a claimant can create a network here. */
    public static Record gridRecord(World world, UUID owner, UUID network) {
        if (world == null || world.isRemote || world.mapStorage == null || owner == null || network == null)
            return null;
        FlytrapLedger ledger = FlytrapLedger.existing(world.mapStorage);
        if (ledger == null || !ledger.available()) return null;
        UUID team = ledger.resolve(owner);
        if (TeamManager.getTeamById(team) == null) return null;
        ProjectWorld data = existing(world.mapStorage);
        return data == null ? null : data.registeredGrid(ledger, team, network);
    }

    Record registeredGrid(FlytrapLedger ledger, UUID activeTeam, UUID network) {
        Record record = networks.get(network);
        if (!available || record == null
            || !ledger.available()
            || !activeTeam.equals(ledger.resolve(record.owner))
            || !record.grid(network)
                .available())
            return null;
        markDirty();
        return record;
    }

    private static ProjectWorld existing(MapStorage storage) {
        WorldSavedData loaded = storage.loadData(ProjectWorld.class, KEY);
        return loaded instanceof ProjectWorld ? (ProjectWorld) loaded : null;
    }

    /** Only the selected, complete chain is writable. Never infer ownership from a sample or fill in a lost slot. */
    public static Record project(World world, UUID team, boolean edit) {
        if (world == null || world.isRemote
            || world.mapStorage == null
            || team == null
            || TeamManager.getTeamById(team) == null) return null;
        FlytrapLedger ledger = FlytrapLedger.existing(world.mapStorage);
        if (ledger == null) return null;
        ProjectLine line = ledger.project(team);
        if (line.owner == null) return null;
        boolean fresh = edit && team.equals(line.owner) && line.proof(Era.UHV) == null;
        ProjectWorld data = fresh ? load(world.mapStorage) : existing(world.mapStorage);
        return data == null ? null : data.selected(line, team, edit);
    }

    Record selected(ProjectLine line, UUID team, boolean edit) {
        if (!available || line.owner == null) return null;
        Record record = teams.get(line.owner);
        Phase phase = phase(line, record, team);
        if (phase == Phase.INVALID || (phase == Phase.EMPTY && !team.equals(line.owner))) return null;
        if (record == null || !record.hasPlanet()) {
            if (!edit || !team.equals(line.owner)) return null;
            if (record == null) record = record(team);
        }
        if (edit) markDirty();
        return record;
    }

    private static Phase phase(ProjectLine line, Record record, UUID team) {
        if (record == null) return line.phase(null, null);
        // Both original records name the winner. Substituting retired but genuinely paid proofs is insufficient.
        boolean bound = record.raw.hasKey(HANDOFF) ? line.matches(team, record.raw.getCompoundTag(HANDOFF))
            : team.equals(line.owner);
        if (!bound) return Phase.INVALID;
        PlanetData planet = record.hasPlanet() ? record.lunar() : null;
        return line.phase(
            planet,
            record.ark == null ? null
                : record.ark.value()
                    .snapshot());
    }

    /** Decide before mutating either account. Only a successful journal merger may release a losing ground pad. */
    static Succession choose(MapStorage storage, FlytrapLedger ledger, UUID consumed, UUID surviving) {
        ProjectWorld data = storage == null ? null : existing(storage);
        ProjectLine old = ledger.project(consumed), keep = ledger.project(surviving);
        if (data != null && !data.available) return new Succession(new ProjectLine(null), null, null);
        Record oldRecord = data == null ? null : data.teams.get(old.owner);
        Record keepRecord = data == null ? null : data.teams.get(keep.owner);
        Phase former = phase(old, oldRecord, consumed), current = phase(keep, keepRecord, surviving);
        if (former == Phase.INVALID || current == Phase.INVALID
            || (former == Phase.EMPTY && !consumed.equals(old.owner))
            || (current == Phase.EMPTY && !surviving.equals(keep.owner))) {
            // Preserve all slots and reservations. Unrelated EP, plates and earliest observations can still merge.
            return new Succession(new ProjectLine(null), null, null);
        }
        boolean inherit = former.compareTo(current) > 0 || (former == Phase.CREATED && current == Phase.CREATED
            && oldRecord.ark.value()
                .universe().work
                > keepRecord.ark.value()
                    .universe().work);
        return inherit ? new Succession(old, oldRecord, keepRecord) : new Succession(keep, keepRecord, oldRecord);
    }

    static final class Succession {

        final ProjectLine selected;
        private final Record winner, retired;

        private Succession(ProjectLine selected, Record winner, Record retired) {
            this.selected = selected;
            this.winner = winner;
            this.retired = retired;
        }

        void commit(UUID surviving) {
            if (winner != null && winner.hasPlanet()) winner.handoff(selected, surviving, false);
            if (retired != null && retired.hasPlanet()) retired.handoff(selected, surviving, true);
        }
    }

    /** Immutable receipt status, no private text or mutating ark handle. */
    public static Universe correspondence(World world, UUID owner) {
        Record record = project(world, owner, false);
        return record == null || record.ark == null ? null
            : record.ark.value()
                .universe();
    }

    /** Only called by a currently authorized reader. Opening an already acknowledged letter is per-person. */
    public static boolean letter(World world, UUID owner, UUID recipient, boolean send) {
        Record record = project(world, owner, false);
        return record != null && record.letter(recipient, send);
    }

    static ProjectWorld load(MapStorage storage) {
        WorldSavedData previous = storage.loadData(ProjectWorld.class, KEY);
        if (previous instanceof ProjectWorld) return (ProjectWorld) previous;
        ProjectWorld result = new ProjectWorld(KEY);
        if (previous == null) {
            result.available = true;
            result.leases = new Genesis.Reservations();
            storage.setData(KEY, result);
        }
        return result;
    }

    Record record(UUID owner) {
        if (!available || owner == null) return null;
        markDirty();
        return teams.computeIfAbsent(owner, id -> new Record(id, new NBTTagCompound()));
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        available = false;
        setDirty(false);
        original = (NBTTagCompound) tag.copy();
        teams.clear();
        networks.clear();
        leases = new Genesis.Reservations();
        try {
            NBTTagCompound accounts = compound(tag, "teams");
            if (!tag.hasKey("version", NBT.TAG_INT) || tag.getInteger("version") != VERSION
                || !tag.hasKey("count", NBT.TAG_INT)
                || tag.getInteger("count") != accounts.func_150296_c()
                    .size())
                throw new IllegalArgumentException("Invalid project index");
            for (String id : new TreeSet<>(accounts.func_150296_c())) {
                UUID owner = uuid(id);
                NBTTagCompound account = compound(accounts, id);
                NBTTagCompound slots = compound(account, "slots");
                if (!id.equals(account.getString("owner")) || !account.hasKey("count", NBT.TAG_INT)
                    || slots.func_150296_c()
                        .size() != account.getInteger("count"))
                    throw new IllegalArgumentException("Missing project slots " + id);
                Record record = new Record(owner, slots);
                for (UUID network : record.grids.keySet()) if (networks.putIfAbsent(network, record) != null)
                    throw new IllegalArgumentException("Grid assigned to two teams");
                teams.put(owner, record);
                if (record.ark != null && !record.ark.available()) {
                    // With an undecodable reservation, another team must not claim any uncertain module.
                    throw new IllegalArgumentException("Conflicting or unknown launch reservation " + id);
                }
            }
            available = true;
        } catch (RuntimeException bad) {
            LogManager.getLogger("biotech")
                .error("Project data frozen, preserving original {}", mapName, bad);
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        NBTTagCompound root = (NBTTagCompound) original.copy();
        if (available) {
            root.setInteger("version", VERSION);
            root.setInteger("count", teams.size());
            NBTTagCompound accounts = root.getCompoundTag("teams");
            teams.forEach((team, record) -> {
                String key = team.toString();
                NBTTagCompound account = accounts.getCompoundTag(key);
                NBTTagCompound slots = record.snapshot();
                account.setString("owner", key);
                account.setInteger(
                    "count",
                    slots.func_150296_c()
                        .size());
                account.setTag("slots", slots);
                accounts.setTag(key, account);
            });
            root.setTag("teams", accounts);
        }
        for (String id : root.func_150296_c()) tag.setTag(id, root.getTag(id));
    }

    private static NBTTagCompound compound(NBTTagCompound root, String id) {
        if (!root.hasKey(id, NBT.TAG_COMPOUND)) throw new IllegalArgumentException("Invalid compound " + id);
        return root.getCompoundTag(id);
    }

    private static UUID uuid(String key) {
        UUID id = UUID.fromString(key);
        if (!id.toString()
            .equals(key)) throw new IllegalArgumentException("Non-canonical project key " + key);
        return id;
    }

    /** Server thread only. Resolve the team's live record again after any unload or merge. */
    public final class Record {

        private static final String GRID = "biotech:grid/";
        private final UUID owner;
        private final NBTTagCompound raw;
        private final Map<UUID, GridArchive> grids = new LinkedHashMap<>();
        private GenesisCodec.Entry ark;
        private IndustryArchive industry;
        private PlanetData planet;
        private HarbourData harbour;

        private Record(UUID owner, NBTTagCompound slots) {
            this.owner = owner;
            raw = (NBTTagCompound) slots.copy();
            if (raw.hasKey(ARK)) ark = GenesisCodec.read(owner, raw.getTag(ARK), leases);
            for (String key : raw.func_150296_c()) {
                if (key.startsWith(GRID)) {
                    UUID network = uuid(key.substring(GRID.length()));
                    grids.put(network, GridArchive.read(owner, network, compound(raw, key)));
                }
            }
        }

        public UUID owner() {
            return owner;
        }

        private void handoff(ProjectLine line, UUID surviving, boolean retire) {
            raw.setTag(HANDOFF, line.handoff(surviving));
            markDirty();
            if (ark == null) return;
            Genesis genesis = ark.value();
            ArkStation.endWatch(genesis);
            UUID plan = genesis.snapshot().activePlan;
            if (retire && plan != null) LaunchPad.cancel(genesis, plan);
        }

        boolean letter(UUID recipient, boolean send) {
            if (ark == null || recipient == null) return false;
            Genesis genesis = ark.value();
            Universe before = genesis.universe();
            if (before == null || !before.id.equals(recipient) || before.work != before.cost.total) return false;
            if (!send && before.opened) return true;
            if (!(send ? genesis.sendCopy(owner) : genesis.openLetter(owner))) return false;
            markDirty();
            return true;
        }

        private boolean hasPlanet() {
            return planet != null || raw.hasKey(PLANET);
        }

        public PlanetData lunar() {
            return planet(LunarProgram.RECIPES, LunarProgram::known, Collections.emptyList());
        }

        public boolean hasHarbour() {
            return harbour != null || raw.hasKey(HARBOUR);
        }

        public boolean hasIndustry() {
            return industry != null || raw.hasKey(INDUSTRY);
        }

        /** Existing orders must be reopened with current mapping evidence. Never create over missing ownership. */
        public IndustryArchive industry(BiPredicate<String, String> known) {
            if (industry == null && raw.hasKey(INDUSTRY))
                industry = IndustryArchive.read(compound(raw, INDUSTRY), owner, known);
            return industry;
        }

        public boolean installIndustry(IndustryArchive value) {
            if (value == null || !value.available()
                || hasIndustry()
                || raw.hasKey(HARBOUR)
                || !owner.toString()
                    .equals(
                        value.write()
                            .getString("owner")))
                return false;
            industry = value;
            markDirty();
            return true;
        }

        public PlanetData planet(Collection<PlanetRecipe> definitions, Predicate<String> known,
            Collection<PlanetRecipe> historical) {
            if (planet == null)
                planet = raw.hasKey(PLANET) ? PlanetData.read(owner, raw.getTag(PLANET), definitions, known, historical)
                    : PlanetData.create(owner, definitions);
            return planet;
        }

        public GridArchive grid(UUID network) {
            return grids.get(network);
        }

        /** Register one previously absent, server-created network. Never overwrite an existing balance. */
        public boolean installGrid(UUID network, NBTTagCompound state) {
            if (network == null || networks.containsKey(network) || state == null) return false;
            GridArchive checked = GridArchive.read(owner, network, state);
            if (!checked.available()) return false;
            grids.put(network, checked);
            networks.put(network, this);
            markDirty();
            return true;
        }

        public HarbourData harbour(HarbourData.Layout layout, Predicate<Berth> verifiedWhale,
            Predicate<Cargo> verifiedCargo, Function<UUID, Receipt> receipts) {
            if (industry == null || !industry.available() || !owner.equals(layout.owner())) return null;
            if (harbour == null) {
                harbour = raw.hasKey(HARBOUR)
                    ? HarbourData
                        .read(layout, raw.getTag(HARBOUR), industry.ledger(), verifiedWhale, verifiedCargo, receipts)
                    : HarbourData.create(layout, industry.ledger());
                if (harbour.needsSave()) markDirty();
            }
            if (harbour.available() && !harbour.matches(layout)) return null;
            return harbour;
        }

        public GenesisCodec.Entry ark(long requiredSections) {
            if (ark == null) ark = GenesisCodec.create(owner, requiredSections, leases);
            return ark;
        }

        private NBTTagCompound snapshot() {
            NBTTagCompound slots = (NBTTagCompound) raw.copy();
            if (industry != null) slots.setTag(INDUSTRY, industry.write());
            if (planet != null) slots.setTag(PLANET, planet.save());
            if (harbour != null) slots.setTag(HARBOUR, harbour.save());
            if (ark != null) slots.setTag(ARK, ark.write());
            grids.forEach((network, data) -> slots.setTag(GRID + network, data.write()));
            return slots;
        }
    }
}
