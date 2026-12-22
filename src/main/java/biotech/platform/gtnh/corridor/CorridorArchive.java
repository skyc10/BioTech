package biotech.platform.gtnh.corridor;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import biotech.core.industry.corridor.CorridorPlan;
import biotech.core.industry.corridor.CorridorSession;
import biotech.core.industry.corridor.CorridorState;
import biotech.core.industry.corridor.SeasonValve;
import biotech.core.industry.corridor.ToolWall.Tool;
import biotech.platform.gtnh.industry.IndustryArchive;

/** A single tile owns its physical gauge, material counts, two lanes and receipts. No second warehouse copy. */
final class CorridorArchive {

    private CorridorArchive() {}

    static NBTTagCompound write(CorridorPlan plan, UUID owner, String site, CorridorSession session, UUID tool,
        NBTTagCompound item) {
        CorridorState state = session.snapshot();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", state.version);
        tag.setString("profile", state.profile);
        tag.setString("owner", owner.toString());
        tag.setString("site", site);
        tag.setString("station", state.station.toString());
        tag.setLong("revision", state.revision);
        tag.setLong("pairs", state.pairs);
        tag.setLong("delivered", state.delivered);
        tag.setLong("cancelled", state.cancelled);
        tag.setLong("withdrawals", state.withdrawals);
        tag.setLong("lastPaidTick", state.lastPaidTick);
        // Existing version-one stations never used a tool wall. Preserve their original encoding exactly.
        if (state.lastHandoff >= 0) tag.setLong("lastHandoff", state.lastHandoff);
        // A version-one sorter upgrades only on its first selection. No second material ledger lives in the wall.
        if (state.version >= 2) {
            NBTTagCompound valve = new NBTTagCompound();
            valve.setInteger("version", SeasonValve.VERSION);
            valve.setString("active", state.valve.active());
            valve.setString("standby", state.valve.standby());
            valve.setLong("revision", state.valve.revision());
            valve.setBoolean("changing", state.changing);
            IndustryArchive.seal(valve);
            tag.setTag("season", valve);
        }
        tag.setLong("energy", state.energy);
        tag.setLong("unresolved", state.unresolved);
        tag.setLong("enteredMain", state.enteredMain);
        tag.setLong("enteredSmall", state.enteredSmall);
        tag.setLong("takenMain", state.takenMain);
        tag.setLong("takenSmall", state.takenSmall);
        tag.setInteger("main", state.main);
        tag.setInteger("side", state.side);
        tag.setInteger("overflow", state.overflow);
        tag.setBoolean("review", state.review);
        if (state.lastPort != null) tag.setString("lastPort", state.lastPort);
        if (state.lastBlocked != null) tag.setString("lastBlocked", state.lastBlocked);
        Tool mounted = state.ledger.toolWall()
            .snapshot()
            .get(plan.slot);
        if (mounted == null ? tool != null || item != null : !mounted.id.equals(tool) || item == null)
            throw new IllegalArgumentException("Missing physical gauge or mismatched custody");
        if (tool != null) {
            tag.setString("tool", tool.toString());
            tag.setTag("item", item.copy());
        }
        tag.setTag(
            "pool",
            IndustryArchive.create(owner, state.ledger, state.lanes)
                .write());
        return tag;
    }

    /** The caller retains the entire original tag on failure. A new, empty session is only for a fresh placement. */
    static CorridorSession read(CorridorPlan plan, UUID owner, String site, NBTTagCompound expectedItem,
        NBTTagCompound tag) {
        CorridorState state = new CorridorState();
        state.version = tag.getInteger("version");
        state.profile = tag.getString("profile");
        state.station = UUID.fromString(tag.getString("station"));
        state.revision = tag.getLong("revision");
        state.pairs = tag.getLong("pairs");
        state.delivered = tag.getLong("delivered");
        state.cancelled = tag.getLong("cancelled");
        state.withdrawals = tag.getLong("withdrawals");
        state.lastPaidTick = tag.getLong("lastPaidTick");
        if (tag.hasKey("lastHandoff")) state.lastHandoff = tag.getLong("lastHandoff");
        if (state.version >= 2) {
            NBTTagCompound valve = tag.getCompoundTag("season");
            state.valve = SeasonValve.restore(
                valve.getInteger("version"),
                valve.getString("active"),
                valve.getString("standby"),
                valve.getLong("revision"));
            state.changing = valve.getBoolean("changing");
        }
        state.energy = tag.getLong("energy");
        state.unresolved = tag.getLong("unresolved");
        state.enteredMain = tag.getLong("enteredMain");
        state.enteredSmall = tag.getLong("enteredSmall");
        state.takenMain = tag.getLong("takenMain");
        state.takenSmall = tag.getLong("takenSmall");
        state.main = tag.getInteger("main");
        state.side = tag.getInteger("side");
        state.overflow = tag.getInteger("overflow");
        state.review = tag.getBoolean("review");
        if (tag.hasKey("lastPort")) state.lastPort = tag.getString("lastPort");
        if (tag.hasKey("lastBlocked")) state.lastBlocked = tag.getString("lastBlocked");
        IndustryArchive archive = IndustryArchive.read(tag.getCompoundTag("pool"), owner, plan::known);
        if (!archive.available() || !archive.valves()
            .isEmpty()) throw new IllegalArgumentException("Invalid pool");
        state.ledger = archive.ledger();
        state.lanes.putAll(archive.zones());
        CorridorSession session = CorridorSession.restore(plan, state);
        UUID tool = tag.hasKey("tool") ? UUID.fromString(tag.getString("tool")) : null;
        if (!tag.equals(write(plan, owner, site, session, tool, tool == null ? null : expectedItem)))
            throw new IllegalArgumentException("Lossy or misplaced corridor");
        return session;
    }
}
