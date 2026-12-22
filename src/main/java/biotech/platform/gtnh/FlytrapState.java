package biotech.platform.gtnh;

import static net.minecraftforge.common.util.Constants.NBT.TAG_COMPOUND;
import static net.minecraftforge.common.util.Constants.NBT.TAG_STRING;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.SifterOrgans;
import biotech.core.batch.Talent;
import biotech.core.batch.WorkOrder.Stage;
import biotech.core.progress.TeamProgress;
import biotech.platform.gtnh.order.CommittedBatch;
import biotech.platform.gtnh.order.ItemStackTag;

/** Controller data only. No port references, GUI objects or numeric registry IDs survive a world reload. */
final class FlytrapState {

    private static final String KEY = "BioTech";
    private static final int VERSION = 3;

    UUID device = UUID.randomUUID();
    UUID team;
    UUID lastDelivery, parent, parentDelivery, birthSite;
    ForgeDirection front = ForgeDirection.SOUTH;
    String skin = "biotech:grove";
    String selection = Talent.NONE.id;
    boolean paused;
    boolean useLeaves = true;
    boolean spareTail = true;
    boolean commissioned;
    int maintenance;
    ItemStack organ;
    UUID plate;
    CommittedBatch batch;
    String fault = "";
    private NBTBase unreadable;

    String batchId() {
        if (batch != null) return batch.order.id.toString();
        if (unreadable instanceof NBTTagCompound) {
            NBTTagCompound saved = (NBTTagCompound) unreadable;
            if (saved.hasKey("batch", TAG_COMPOUND)) {
                NBTTagCompound record = saved.getCompoundTag("batch");
                if (record.hasKey("id", TAG_STRING)) return record.getString("id");
            }
        }
        return "";
    }

    boolean frozen() {
        return unreadable != null || !fault.isEmpty() || (batch != null && batch.order.stage() == Stage.FROZEN);
    }

    void write(NBTTagCompound tile) {
        tile.setTag(KEY, unreadable == null ? encode(VERSION) : unreadable.copy());
    }

    private NBTTagCompound encode(int version) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", version);
        tag.setString("machine", TeamProgress.SPECIES);
        tag.setString("device", device.toString());
        // V1 stored optional fields only when present. V2 detects a dropped record even if it was optional.
        if (version >= 2) {
            tag.setBoolean("hasTeam", team != null);
            tag.setBoolean("hasOrgan", organ != null);
            tag.setBoolean("hasBatch", batch != null);
            if (plate != null) tag.setString("plate", plate.toString());
        }
        if (version >= 3) {
            tag.setBoolean("hasDelivery", lastDelivery != null);
            if (lastDelivery != null) tag.setString("lastDelivery", lastDelivery.toString());
            tag.setBoolean("hasParent", parent != null);
            if (parent != null) {
                tag.setString("parent", parent.toString());
                tag.setString("parentDelivery", parentDelivery.toString());
                tag.setString("birthSite", birthSite.toString());
            }
        }
        if (team != null) tag.setString("team", team.toString());
        tag.setString(
            "front",
            front.name()
                .toLowerCase(Locale.ROOT));
        tag.setString("skin", skin);
        tag.setString("talent", selection);
        tag.setBoolean("paused", paused);
        tag.setBoolean("useLeaves", useLeaves);
        tag.setBoolean("spareTail", spareTail);
        tag.setBoolean("commissioned", commissioned);
        tag.setInteger("maintenance", maintenance);
        tag.setString("fault", fault);
        if (organ != null) tag.setTag("organ", ItemStackTag.save(organ));
        if (batch != null) tag.setTag("batch", batch.save());
        return tag;
    }

    static FlytrapState read(NBTTagCompound tile) {
        return read(tile, SifterOrgans::accepts);
    }

    static FlytrapState read(NBTTagCompound tile, Predicate<ItemStack> acceptsOrgan) {
        FlytrapState data = new FlytrapState();
        if (!tile.hasKey(KEY)) return data;
        try {
            if (!tile.hasKey(KEY, TAG_COMPOUND)) throw new IllegalArgumentException("Invalid controller root");
            NBTTagCompound tag = tile.getCompoundTag(KEY);
            int version = tag.getInteger("version");
            if ((version < 1 || version > VERSION) || !TeamProgress.SPECIES.equals(tag.getString("machine"))) {
                throw new IllegalArgumentException("Unknown controller format or machine");
            }
            data.device = UUID.fromString(tag.getString("device"));
            if (tag.hasKey("team")) data.team = UUID.fromString(tag.getString("team"));
            data.front = ForgeDirection.valueOf(
                tag.getString("front")
                    .toUpperCase(Locale.ROOT));
            data.skin = tag.getString("skin");
            data.selection = tag.getString("talent");
            data.paused = tag.getBoolean("paused");
            data.useLeaves = tag.getBoolean("useLeaves");
            data.spareTail = tag.getBoolean("spareTail");
            data.commissioned = tag.getBoolean("commissioned");
            data.maintenance = tag.getInteger("maintenance");
            data.fault = tag.getString("fault");
            if (data.front == ForgeDirection.UNKNOWN || data.front.offsetY != 0
                || data.maintenance < 0
                || data.maintenance > 63) {
                throw new IllegalArgumentException("Invalid orientation or maintenance state");
            }
            if (data.team == null && data.commissioned) {
                throw new IllegalArgumentException("Commissioned controller has no team");
            }
            if (version >= 3) {
                if (tag.getBoolean("hasDelivery")) {
                    data.lastDelivery = UUID.fromString(tag.getString("lastDelivery"));
                    if (!data.commissioned) throw new IllegalArgumentException("Uncommissioned delivery");
                }
                if (tag.getBoolean("hasParent")) {
                    data.parent = UUID.fromString(tag.getString("parent"));
                    data.parentDelivery = UUID.fromString(tag.getString("parentDelivery"));
                    data.birthSite = UUID.fromString(tag.getString("birthSite"));
                    if (data.team == null || data.parent.equals(data.device)
                        || data.parentDelivery.equals(data.lastDelivery)) {
                        throw new IllegalArgumentException("Invalid lineage");
                    }
                }
            }
            if (tag.hasKey("organ", TAG_COMPOUND)) {
                data.organ = ItemStackTag.load(tag.getCompoundTag("organ"));
                NBTTagCompound organData = data.organ.getTagCompound();
                if (data.team == null || data.organ.stackSize != 1
                    || organData == null
                    || !organData.hasKey(SifterOrgans.PLATE_KEY, TAG_STRING)
                    || !acceptsOrgan.test(data.organ)) {
                    throw new IllegalArgumentException("Invalid organ");
                }
                data.plate = UUID.fromString(organData.getString(SifterOrgans.PLATE_KEY));
            }
            if (tag.hasKey("batch", TAG_COMPOUND)) {
                data.batch = CommittedBatch.load(tag.getCompoundTag("batch"));
                Stage stage = data.batch.order.stage();
                if (!data.commissioned || !Objects.equals(data.batch.plate, data.plate)
                    || data.batch.order.id.equals(data.lastDelivery)
                    || (!data.fault.isEmpty() && stage != Stage.FROZEN)
                    || (stage != Stage.RUNNING && stage != Stage.OUTPUT && stage != Stage.FROZEN)) {
                    throw new IllegalArgumentException("Batch has no matching controller");
                }
            }
            // Validate against the stored schema before upgrading. Reject numeric casts and missing default fields.
            if (!tag.equals(data.encode(version))) throw new IllegalArgumentException("Incompatible controller fields");
            return data;
        } catch (RuntimeException badData) {
            FlytrapState stopped = new FlytrapState();
            stopped.unreadable = tile.getTag(KEY)
                .copy();
            stopped.fault = "Invalid save: " + badData.getMessage();
            BioTech.LOG.error("Frozen controller, batch {}. Original NBT retained.", stopped.batchId(), badData);
            return stopped;
        }
    }
}
