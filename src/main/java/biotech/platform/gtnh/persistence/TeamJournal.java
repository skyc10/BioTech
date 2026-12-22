package biotech.platform.gtnh.persistence;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.Constants.NBT;

import biotech.content.plan.Era;
import biotech.core.campaign.Progression;
import biotech.core.campaign.Progression.Proof;
import biotech.core.farm.NamedLot;
import biotech.core.farm.SeedAtlas;
import biotech.core.symbiosis.GreenMilestones;
import biotech.core.symbiosis.GreenMilestones.Task;
import biotech.platform.gtnh.farm.AtlasCodec;
import biotech.platform.gtnh.farm.NurseryNaming;
import biotech.platform.gtnh.symbiosis.GreenCodec;

/** Independent of spendable EP. The three logs merge as a unit or leave both teams untouched. */
final class TeamJournal {

    static final int VERSION = 3;
    static final String GARDEN_ORIGIN = "biotech:observation/garden_origin";
    static final String HOME = "minecraft:overworld";
    private static final Set<Task> DELIVERIES = EnumSet.of(Task.RECOVERY, Task.POLLINATION, Task.GARDEN, Task.RESUMED);
    final Progression story;
    final GreenMilestones green;
    final SeedAtlas atlas;
    NamedLot firstLot;
    UUID veteran;
    ProjectLine project;

    TeamJournal(UUID team) {
        this(new Progression(team), new GreenMilestones(team), new SeedAtlas(team));
    }

    private TeamJournal(Progression story, GreenMilestones green, SeedAtlas atlas) {
        this.story = story;
        this.green = green;
        this.atlas = atlas;
        project = ProjectLine.original(story);
    }

    /** A later crop or a supplementary green task may have no entry in the fifteen main milestones. */
    boolean spent(UUID id) {
        return story.used(id) || inAtlas(id) || green.delivered(id);
    }

    /** A merger may keep different first deliveries in the green tasks and the EV chapter. */
    boolean hasDelivery(UUID id) {
        if (green.delivered(id)) return true;
        if (!story.used(id)) return false;
        Proof first = story.proof(Era.EV.goal);
        if (first == null) return false;
        if (first.receipt.equals(id)) return true;
        for (Proof proof : story.superseded()) {
            if (proof.receipt.equals(id)) return Era.EV.goal.equals(proof.milestone);
        }
        return false;
    }

    boolean reserved(UUID id) {
        return spent(id) || green.blockedOrders()
            .contains(id);
    }

    private boolean inAtlas(UUID id) {
        for (SeedAtlas.Entry entry : atlas.entries()) {
            if (id.equals(entry.firstHarvest) || id.equals(entry.origin)) return true;
        }
        return atlas.retiredEvidence()
            .containsKey(id);
    }

    private boolean sameProof(TeamJournal other, Era step) {
        Proof a = story.proof(step.goal), b = other.story.proof(step.goal);
        return a != null && b != null && a.receipt.equals(b.receipt);
    }

    TeamJournal inherit(TeamJournal source) {
        if ((sameProof(source, Era.MV) && !NurseryNaming.write(firstLot)
            .equals(NurseryNaming.write(source.firstLot)))
            || (sameProof(source, Era.EV) && !Objects.equals(veteran, source.veteran))) {
            throw new IllegalArgumentException("Conflicting first delivery details");
        }
        TeamJournal result = new TeamJournal(
            story.inherit(source.story),
            green.merged(source.green),
            atlas.inherit(source.atlas));
        result.firstLot = result.sameProof(this, Era.MV) ? firstLot : source.firstLot;
        result.veteran = result.sameProof(this, Era.EV) ? veteran : source.veteran;
        result.verify();
        return result;
    }

    private void verify() {
        Set<String> seeds = new HashSet<>(), harvests = new HashSet<>();
        Map<String, String> tasks = green.evidence();
        String harvested = tasks.get(Task.FIRST_HARVEST.id);
        Proof lot = story.proof(Era.MV.goal);
        List<SeedAtlas.Entry> entries = atlas.entries();
        for (SeedAtlas.Entry e : entries) {
            seeds.add(e.crop.species);
            if (e.firstHarvest != null) harvests.add(e.crop.species);
        }
        if (seeds.isEmpty() == story.has(Era.ULV.goal) || harvests.isEmpty() == story.has(Era.LV.goal)
            || (harvested == null ? !harvests.isEmpty() : !harvests.contains(harvested))
            || (firstLot != null) != (lot != null)
            || (lot != null && !firstLot.species.equals(lot.source))
            || (veteran != null && !green.completed(Task.NAMEPLATE))
            || (green.completed(Task.NAMEPLATE) && !green.completed(Task.POLLINATION))
            || story.has(Era.EV.goal) != green.completed(Task.RECOVERY)) {
            throw new IllegalArgumentException("Unpaired milestone evidence");
        }
        for (UUID id : green.blockedOrders()) {
            if (spent(id)) throw new IllegalArgumentException("Spent order is still pending");
        }
        for (Task task : DELIVERIES) {
            if (green.completed(task) && inAtlas(UUID.fromString(tasks.get(task.id))))
                throw new IllegalArgumentException("Crop receipt reused for delivery");
        }
        List<Proof> all = new ArrayList<>(story.history());
        all.addAll(story.superseded());
        Map<UUID, SeedAtlas.Receipt> retiredEvidence = atlas.retiredEvidence();
        for (Proof proof : all) {
            verifySource(proof);
            if ((Era.ULV.goal.equals(proof.milestone) && !seeds.contains(proof.source))
                || (Era.MV.goal.equals(proof.milestone) && !harvests.contains(proof.source)))
                throw new IllegalArgumentException("Unobserved seed group");
            if (!Era.EV.goal.equals(proof.milestone) && green.delivered(proof.receipt))
                throw new IllegalArgumentException("Reused green receipt");
            boolean sameHarvest = false;
            for (SeedAtlas.Entry entry : entries) {
                if (proof.receipt.equals(entry.origin)) throw new IllegalArgumentException("Reused origin receipt");
                if (proof.receipt.equals(entry.firstHarvest)) {
                    if (!entry.crop.species.equals(proof.source))
                        throw new IllegalArgumentException("Harvest changed species");
                    sameHarvest = true;
                }
            }
            SeedAtlas.Receipt retired = retiredEvidence.get(proof.receipt);
            if (retired != null) {
                if (retired.delivered <= 0 || !proof.source.equals(retired.species))
                    throw new IllegalArgumentException("Invalid inherited evidence");
                sameHarvest = true;
            }
            if (sameHarvest != Era.LV.goal.equals(proof.milestone))
                throw new IllegalArgumentException("Missing or repeated harvest");
        }
    }

    private void verifySource(Proof proof) {
        if (GARDEN_ORIGIN.equals(proof.milestone)) {
            Proof garden = story.proof(Era.IV.goal);
            if (garden == null || garden.at > proof.at || !HOME.equals(proof.source))
                throw new IllegalArgumentException("Invalid home-world observation");
            return;
        }
        for (Era era : Era.values()) {
            if (proof.milestone.equals(era.aside())
                || (era != Era.ULV && era != Era.LV && era != Era.MV && era.goal.equals(proof.milestone))) {
                if (!era.machine.equals(proof.source)) throw new IllegalArgumentException("Invalid milestone source");
                return;
            }
        }
    }

    NBTTagCompound write() {
        return write(VERSION);
    }

    private NBTTagCompound write(int version) {
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger("version", version);
        root.setString(
            "team",
            story.team()
                .toString());
        root.setTag("atlas", AtlasCodec.write(atlas));
        root.setTag("green", GreenCodec.write(green));
        NBTTagCompound receipts = new NBTTagCompound();
        for (Proof proof : story.history()) {
            NBTTagCompound record = proofData(proof);
            record.setString("id", proof.receipt.toString());
            receipts.setTag(proof.milestone, record);
        }
        root.setInteger("storyVersion", version == 1 ? 1 : Progression.VERSION);
        root.setInteger(
            "count",
            receipts.func_150296_c()
                .size());
        root.setTag("proofs", receipts);
        if (version >= 2) {
            NBTTagCompound spent = new NBTTagCompound();
            for (Proof proof : story.superseded()) {
                NBTTagCompound record = proofData(proof);
                record.setString("milestone", proof.milestone);
                spent.setTag(proof.receipt.toString(), record);
            }
            root.setTag("superseded", spent);
            root.setInteger(
                "retiredCount",
                spent.func_150296_c()
                    .size());
            if (firstLot != null) root.setTag("firstLot", NurseryNaming.write(firstLot));
            if (veteran != null) root.setString("veteran", veteran.toString());
        }
        if (version >= 3) root.setTag("project", project.write());
        return root;
    }

    private static NBTTagCompound proofData(Proof proof) {
        NBTTagCompound out = new NBTTagCompound();
        out.setString("source", proof.source);
        out.setLong("at", proof.at);
        return out;
    }

    static TeamJournal read(UUID team, NBTTagCompound root) {
        int version = root.getInteger("version");
        if (!root.hasKey("version", NBT.TAG_INT) || version < 1
            || version > VERSION
            || !team.toString()
                .equals(root.getString("team"))) {
            throw new IllegalArgumentException("Invalid team journal");
        }
        NBTTagCompound records = field(root, "proofs");
        List<Proof> history = new ArrayList<>(), retired = new ArrayList<>();
        for (String id : records.func_150296_c()) {
            NBTTagCompound tag = field(records, id);
            history
                .add(new Proof(id, UUID.fromString(tag.getString("id")), tag.getString("source"), tag.getLong("at")));
        }
        if (version >= 2) {
            NBTTagCompound spent = field(root, "superseded");
            for (String id : spent.func_150296_c()) {
                NBTTagCompound tag = field(spent, id);
                retired.add(
                    new Proof(
                        tag.getString("milestone"),
                        UUID.fromString(id),
                        tag.getString("source"),
                        tag.getLong("at")));
            }
        }
        TeamJournal result = new TeamJournal(
            Progression.restore(root.getInteger("storyVersion"), team, history, retired),
            GreenCodec.read(team, field(root, "green")),
            AtlasCodec.read(team, field(root, "atlas")));
        if (root.hasKey("firstLot")) result.firstLot = NurseryNaming.read(field(root, "firstLot"));
        if (root.hasKey("veteran")) result.veteran = UUID.fromString(root.getString("veteran"));
        if (version >= 3) result.project = ProjectLine.read(field(root, "project"), result.story);
        if (!result.write(version)
            .equals(root)) throw new IllegalArgumentException("Lossy team journal");
        result.verify();
        return result;
    }

    private static NBTTagCompound field(NBTTagCompound tag, String key) {
        if (!tag.hasKey(key, NBT.TAG_COMPOUND)) throw new IllegalArgumentException("Invalid journal field: " + key);
        return tag.getCompoundTag(key);
    }
}
