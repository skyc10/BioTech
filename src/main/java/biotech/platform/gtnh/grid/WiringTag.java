package biotech.platform.gtnh.grid;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants.NBT;

import biotech.core.power.PowerGrid;
import biotech.core.power.TidalLungs;
import biotech.core.power.TidalLungs.Port;
import biotech.core.power.TidalLungs.Rack;

/** Durable installations only. Link observations and controller leases must be obtained again on the server. */
final class WiringTag {

    private static final String KIND = "biotech:tidal_wiring";

    private WiringTag() {}

    static NBTTagCompound write(TidalLungs.Snapshot wiring, PowerGrid.Snapshot power) {
        TidalLungs.verifyWiring(wiring, power);
        NBTTagCompound tag = GridArchive.header(KIND, wiring.version, wiring.team, wiring.network);
        tag.setLong("generation", wiring.generation);
        tag.setLong("sequence", wiring.sequence);
        tag.setBoolean("paused", wiring.paused);
        tag.setString("controller", wiring.controller == null ? "" : wiring.controller.toString());
        tag.setString("previousBank", wiring.previousBank == null ? "" : wiring.previousBank.toString());

        // Preserve the installed order used by round-robin dispatch. A list index is never a bank identity.
        NBTTagList racks = new NBTTagList();
        wiring.racks.forEach((id, rack) -> {
            NBTTagCompound row = new NBTTagCompound();
            row.setString("id", id.toString());
            row.setString("kind", rack.kind);
            row.setInteger("sections", rack.sections);
            row.setLong("perCell", rack.perCell);
            racks.appendTag(row);
        });
        tag.setTag("racks", racks);
        GridArchive.table(tag, "relays", wiring.relays, limit -> {
            NBTTagCompound row = new NBTTagCompound();
            row.setLong("limit", limit);
            return row;
        });
        GridArchive.table(tag, "ports", wiring.ports, port -> {
            NBTTagCompound row = new NBTTagCompound();
            row.setString("relay", port.relay.toString());
            row.setLong("voltage", port.voltage);
            row.setLong("rate", port.rate);
            row.setBoolean("emergency", port.emergency);
            return row;
        });
        return tag;
    }

    static TidalLungs.Snapshot read(NBTTagCompound tag, UUID team, PowerGrid.Snapshot power) {
        GridArchive.verify(tag, KIND, TidalLungs.VERSION, team, power.network);
        Map<UUID, Rack> racks = new LinkedHashMap<>();
        NBTTagList rows = tag.getTagList("racks", NBT.TAG_COMPOUND);
        for (int i = 0; i < rows.tagCount(); ++i) {
            NBTTagCompound row = rows.getCompoundTagAt(i);
            UUID id = GridArchive.uuid(row.getString("id"));
            Rack rack = new Rack(row.getString("kind"), row.getInteger("sections"), row.getLong("perCell"));
            if (racks.put(id, rack) != null) throw new IllegalArgumentException("Duplicate storage rack " + id);
        }
        return new TidalLungs.Snapshot(
            tag.getInteger("version"),
            team,
            power.network,
            optional(tag.getString("controller")),
            optional(tag.getString("previousBank")),
            tag.getLong("generation"),
            tag.getLong("sequence"),
            tag.getBoolean("paused"),
            racks,
            GridArchive.records(tag, "relays", GridArchive::uuid, row -> row.getLong("limit")),
            GridArchive.records(
                tag,
                "ports",
                GridArchive::uuid,
                row -> new Port(
                    GridArchive.uuid(row.getString("relay")),
                    row.getLong("voltage"),
                    row.getLong("rate"),
                    row.getBoolean("emergency"))));
    }

    private static UUID optional(String value) {
        return value.isEmpty() ? null : GridArchive.uuid(value);
    }
}
