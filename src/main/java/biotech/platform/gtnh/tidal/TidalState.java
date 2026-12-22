package biotech.platform.gtnh.tidal;

import java.util.UUID;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;

/** A backplane remembers only its binding and receipt head. Physical switches and live links start off. */
final class TidalState {

    UUID team, network;
    int sections = -1, branch;
    long sequence;
    boolean frozen;
    private NBTBase original;

    NBTBase write() {
        if (frozen) return original == null ? null : original.copy();
        NBTTagCompound data = new NBTTagCompound();
        // Keep single installations byte-compatible. Only a commissioned second pod needs the extra binding.
        data.setInteger("version", branch == 0 ? 1 : 2);
        if (branch != 0) data.setInteger("branch", branch);
        data.setString("team", team == null ? "" : team.toString());
        data.setString("network", network == null ? "" : network.toString());
        data.setInteger("sections", sections);
        data.setLong("sequence", sequence);
        return data;
    }

    static TidalState read(NBTBase raw) {
        try {
            NBTTagCompound data = (NBTTagCompound) raw;
            TidalState state = new TidalState();
            state.team = optional(data.getString("team"));
            state.network = optional(data.getString("network"));
            state.sections = data.getInteger("sections");
            state.branch = data.getInteger("branch");
            state.sequence = data.getLong("sequence");
            boolean valid = state.network == null ? state.sections == -1 && state.sequence == 0
                : state.team != null && state.sections >= 0 && state.sections <= 8 && state.sequence >= 0;
            boolean paired = state.branch >= 1 && state.branch <= 8 && state.sections > 0;
            if (valid && (state.branch == 0 || paired) && raw.equals(state.write())) return state;
        } catch (RuntimeException bad) {
            // Recover only the original bytes. Never manufacture a fresh empty ledger from an unknown record.
        }
        TidalState state = new TidalState();
        state.frozen = true;
        state.original = raw == null ? null : raw.copy();
        return state;
    }

    private static UUID optional(String value) {
        return value.isEmpty() ? null : UUID.fromString(value);
    }
}
