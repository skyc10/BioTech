package biotech.platform.gtnh.planet;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraftforge.common.util.Constants.NBT;

import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.planet.StellarRanch;
import biotech.core.planet.StellarRanch.Berth;
import biotech.core.planet.TidalGate;
import biotech.core.planet.TidalGate.Cargo;

/** Every field, including nullable IDs and zero-valued counters, is checked through a full typed round trip. */
final class HarbourTags {

    private HarbourTags() {}

    static NBTTagCompound save(StellarRanch ranch) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", StellarRanch.VERSION);
        NBTTagList receipts = new NBTTagList();
        for (UUID ticket : ranch.receipts()) receipts.appendTag(new NBTTagString(ticket.toString()));
        tag.setInteger("receiptCount", receipts.tagCount());
        tag.setTag("receipts", receipts);
        NBTTagList berths = new NBTTagList();
        for (Berth berth : ranch.berths()) {
            NBTTagCompound row = new NBTTagCompound();
            row.setString("whale", berth.whale.toString());
            row.setString("mission", ArchiveTags.text(berth.mission));
            row.setString("mode", ArchiveTags.text(berth.mode));
            row.setString("state", berth.state);
            row.setLong("departure", berth.departure);
            row.setLong("due", berth.due);
            row.setLong("docked", berth.docked);
            berths.appendTag(row);
        }
        tag.setInteger("berthCount", berths.tagCount());
        tag.setInteger(
            "awayCount",
            ranch.whalesAway()
                .size());
        tag.setTag("berths", berths);
        return tag;
    }

    static StellarRanch ranch(NBTTagCompound tag, HarbourData.Layout layout) {
        List<UUID> receipts = new ArrayList<>();
        for (String id : ArchiveTags.strings(tag, "receipts")) receipts.add(UUID.fromString(id));
        List<Berth> roster = new ArrayList<>();
        NBTTagList berths = tag.getTagList("berths", NBT.TAG_COMPOUND);
        for (int i = 0; i < berths.tagCount(); ++i) {
            NBTTagCompound row = berths.getCompoundTagAt(i);
            roster.add(
                new Berth(
                    ArchiveTags.uuid(row, "whale"),
                    ArchiveTags.uuid(row, "mission"),
                    ArchiveTags.optional(row, "mode"),
                    row.getString("state"),
                    row.getLong("departure"),
                    row.getLong("due"),
                    row.getLong("docked")));
        }
        return StellarRanch.restore(
            tag.getInteger("version"),
            layout.team,
            layout.berths,
            layout.supplyTicks,
            layout.surveyTicks,
            roster,
            receipts);
    }

    static NBTTagCompound save(TidalGate gate) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", TidalGate.VERSION);
        NBTTagList manifests = new NBTTagList();
        for (Cargo cargo : gate.cargo()) {
            NBTTagCompound row = new NBTTagCompound();
            row.setString("order", cargo.order.toString());
            row.setString("shipment", ArchiveTags.text(cargo.shipment));
            row.setString("stage", cargo.stage);
            row.setInteger("slots", cargo.slots);
            row.setBoolean("urgent", cargo.urgent);
            row.setLong("departure", cargo.departure);
            row.setLong("arrival", cargo.arrival);
            row.setLong("attempt", cargo.attempt);
            NBTTagList manifest = new NBTTagList();
            cargo.contents.forEach((part, quantity) -> {
                NBTTagCompound entry = new NBTTagCompound();
                entry.setString("key", part.id);
                entry.setBoolean("fluid", part.fluid);
                entry.setLong("quantity", quantity);
                manifest.appendTag(entry);
            });
            row.setInteger("partCount", manifest.tagCount());
            row.setTag("parts", manifest);
            manifests.appendTag(row);
        }
        tag.setInteger("manifestCount", manifests.tagCount());
        tag.setTag("manifests", manifests);
        return tag;
    }

    static List<Cargo> cargo(NBTTagCompound tag) {
        List<Cargo> records = new ArrayList<>();
        NBTTagList manifests = tag.getTagList("manifests", NBT.TAG_COMPOUND);
        for (int i = 0; i < manifests.tagCount(); ++i) {
            NBTTagCompound row = manifests.getCompoundTagAt(i);
            NBTTagList manifest = row.getTagList("parts", NBT.TAG_COMPOUND);
            Map<Resource, Long> contents = new LinkedHashMap<>();
            for (int j = 0; j < manifest.tagCount(); ++j) {
                NBTTagCompound entry = manifest.getCompoundTagAt(j);
                String key = entry.getString("key");
                Resource part = entry.getBoolean("fluid") ? ProcessRoute.fluid(key) : ProcessRoute.item(key);
                if (contents.put(part, entry.getLong("quantity")) != null) {
                    throw new IllegalArgumentException("Duplicate manifest entry");
                }
            }
            records.add(
                new Cargo(
                    ArchiveTags.uuid(row, "order"),
                    ArchiveTags.uuid(row, "shipment"),
                    row.getInteger("slots"),
                    row.getBoolean("urgent"),
                    contents,
                    row.getString("stage"),
                    row.getLong("departure"),
                    row.getLong("arrival"),
                    row.getLong("attempt")));
        }
        return records;
    }
}
