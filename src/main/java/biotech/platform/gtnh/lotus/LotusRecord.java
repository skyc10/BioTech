package biotech.platform.gtnh.lotus;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

import net.minecraft.nbt.NBTTagCompound;

import biotech.core.industry.lotus.LotusBuffer;
import biotech.core.industry.lotus.LotusPair;
import biotech.core.industry.lotus.LotusResearch;
import biotech.core.industry.lotus.LotusResearch.Proof;
import biotech.core.industry.lotus.TwinLotus.Organ;
import biotech.platform.gtnh.industry.IndustryArchive;

/** A bench owns only its local qualifications. GT retains the entire operation and all physical contents. */
final class LotusRecord {

    final UUID owner, team;
    final String site;
    final LotusResearch history;

    LotusRecord(UUID owner, UUID team, String site, LotusResearch history) {
        this.owner = Objects.requireNonNull(owner);
        this.team = Objects.requireNonNull(team);
        this.site = Objects.requireNonNull(site);
        this.history = history;
        if (history != null && !team.equals(history.team)) throw new IllegalArgumentException("Unrelated research");
    }

    NBTTagCompound write() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", 1);
        tag.setString("owner", owner.toString());
        tag.setString("team", team.toString());
        tag.setString("site", site);
        if (history != null) {
            tag.setTag("contract", LotusArchive.contract(history.pair));
            tag.setTag("hot", write(history.hot));
            if (history.cold != null) tag.setTag("cold", write(history.cold));
        }
        IndustryArchive.seal(tag);
        return tag;
    }

    private static NBTTagCompound write(Proof proof) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("machine", proof.organ.machine.toString());
        tag.setString("receipt", proof.organ.receipt.toString());
        tag.setLong("count", proof.count);
        tag.setLong("clock", proof.clock);
        tag.setLong("voltage", proof.voltage);
        tag.setLong("power", proof.power);
        tag.setInteger("duration", proof.duration);
        tag.setInteger("kelvin", proof.kelvin);
        return tag;
    }

    private static Proof read(NBTTagCompound tag) {
        return new Proof(
            new Organ(UUID.fromString(tag.getString("machine")), UUID.fromString(tag.getString("receipt"))),
            tag.getLong("count"),
            tag.getLong("clock"),
            tag.getLong("voltage"),
            tag.getLong("power"),
            tag.getInteger("duration"),
            tag.getInteger("kelvin"));
    }

    /** A slot witness names the approved station and completed run. It contains no material to restore. */
    NBTTagCompound shipment(int slot, Proof delivery) {
        if (slot < 0 || slot >= LotusBuffer.CAPACITY
            || history == null
            || history.cold == null
            || !history.canForward(team, history.cold.organ.machine, delivery))
            throw new IllegalArgumentException("Unqualified lotus shipment");
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", 1);
        tag.setInteger("slot", slot);
        tag.setString("owner", owner.toString());
        tag.setString("team", team.toString());
        tag.setString("site", site);
        tag.setString("pair", history.pair.id);
        tag.setString("hot", history.hot.organ.receipt.toString());
        tag.setString("cold", history.cold.organ.receipt.toString());
        tag.setTag("delivery", write(delivery));
        IndustryArchive.seal(tag);
        return tag;
    }

    Proof decode(int slot, NBTTagCompound tag) {
        Proof proof = read(tag.getCompoundTag("delivery"));
        if (!shipment(slot, proof).equals(tag)) throw new IllegalArgumentException("Unrelated lotus shipment");
        return proof;
    }

    static LotusRecord read(String site, NBTTagCompound tag, Function<String, LotusPair> catalog) {
        UUID owner = UUID.fromString(tag.getString("owner"));
        UUID team = UUID.fromString(tag.getString("team"));
        LotusResearch history = null;
        if (tag.hasKey("hot")) {
            String id = tag.getCompoundTag("contract")
                .getString("pair");
            history = new LotusResearch(
                catalog.apply(id),
                team,
                read(tag.getCompoundTag("hot")),
                tag.hasKey("cold") ? read(tag.getCompoundTag("cold")) : null);
        }
        LotusRecord result = new LotusRecord(owner, team, site, history);
        if (!tag.equals(result.write())) throw new IllegalArgumentException("Unknown or damaged lotus bench");
        return result;
    }
}
