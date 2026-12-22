package biotech.platform.gtnh.resonance;

import java.util.UUID;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;

import biotech.content.gtnh.resonance.ResonanceParts;
import biotech.core.power.Resonance;
import biotech.core.power.ResonanceBranch;

/** Loss or duplication of a partial VP is avoided by deriving it from the lifetime EU count on every load. */
final class ResonanceState {

    UUID team;
    ResonanceBranch branch = new ResonanceBranch(UUID.randomUUID(), ResonanceParts.EFFICIENCY);
    NBTTagCompound pending;
    boolean frozen;
    private NBTBase original;

    NBTBase write() {
        if (frozen) return original == null ? null : original.copy();
        NBTTagCompound out = new NBTTagCompound();
        out.setString("id", Resonance.ID);
        boolean fast = branch.steps != branch.payments;
        out.setInteger("version", fast ? 2 : 1);
        if (fast) out.setLong("payments", branch.payments);
        out.setString("team", team == null ? "" : team.toString());
        out.setString("hub", branch.hub.toString());
        out.setInteger("efficiency", branch.efficiency);
        out.setString("station", branch.station == null ? "" : branch.station.toString());
        out.setString("order", branch.order == null ? "" : branch.order.toString());
        out.setLong("tick", branch.tick);
        out.setInteger("progress", branch.progress);
        out.setLong("steps", branch.steps);
        out.setLong("eu", branch.eu);
        out.setLong("vp", branch.vp);
        if (pending != null) out.setTag("unsettled", pending.copy());
        return out;
    }

    static ResonanceState read(NBTBase raw) {
        ResonanceState state = new ResonanceState();
        try {
            NBTTagCompound data = (NBTTagCompound) raw;
            state.team = optional(data.getString("team"));
            state.branch = ResonanceBranch.restore(
                UUID.fromString(data.getString("hub")),
                ResonanceParts.EFFICIENCY,
                optional(data.getString("station")),
                optional(data.getString("order")),
                data.getLong("tick"),
                data.getInteger("progress"),
                data.getLong("steps"),
                data.getLong("eu"),
                data.getLong("vp"),
                data.getInteger("version") == 1 ? data.getLong("steps") : data.getLong("payments"));
            if ((state.team != null || state.branch.steps == 0) && raw.equals(state.write())) return state;
        } catch (RuntimeException bad) {
            // A partial receipt, unknown version or malformed record is never an empty new hub.
        }
        state.frozen = true;
        state.original = raw == null ? null : raw.copy();
        return state;
    }

    private static UUID optional(String value) {
        return value.isEmpty() ? null : UUID.fromString(value);
    }
}
