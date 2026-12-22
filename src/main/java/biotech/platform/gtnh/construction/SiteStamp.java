package biotech.platform.gtnh.construction;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.Constants.NBT;

/** The latest acknowledged action, duplicated on the two physical endpoints. No stack or charge is recoverable here. */
final class SiteStamp {

    final UUID plan;
    final long sequence, eu;
    final String action;
    final int x, y, z;
    final Map<String, Long> items;

    SiteStamp(UUID plan, long sequence, String action, int x, int y, int z, long eu, Map<String, Long> items) {
        this.plan = plan;
        this.sequence = sequence;
        this.action = action;
        this.x = x;
        this.y = y;
        this.z = z;
        this.eu = eu;
        this.items = Collections.unmodifiableMap(new LinkedHashMap<>(items));
    }

    boolean next(UUID id, long step) {
        return plan != null && plan.equals(id) && sequence < Long.MAX_VALUE && sequence + 1 == step;
    }

    NBTTagCompound encode(NBTTagCompound site) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", 1);
        tag.setTag("site", site.copy());
        tag.setString("plan", plan.toString());
        tag.setLong("sequence", sequence);
        tag.setString("action", action);
        tag.setInteger("x", x);
        tag.setInteger("y", y);
        tag.setInteger("z", z);
        tag.setLong("eu", eu);
        NBTTagCompound amounts = new NBTTagCompound();
        items.forEach(amounts::setLong);
        tag.setTag("items", amounts);
        return tag;
    }

    /** Missing on both means unused. Any disagreement, unsupported field or pending write stops the site. */
    static SiteStamp read(NBTTagCompound site, NBTBase left, NBTBase right) {
        int tx = site.getInteger("x"), ty = site.getInteger("y"), tz = site.getInteger("z");
        if (left == null && right == null) return new SiteStamp(null, 0, null, tx, ty, tz, 0, Collections.emptyMap());
        if (!(left instanceof NBTTagCompound) || !left.equals(right)) return null;
        NBTTagCompound tag = (NBTTagCompound) left;
        if (!tag.hasKey("items", NBT.TAG_COMPOUND) || !tag.hasKey("plan", NBT.TAG_STRING)
            || !tag.hasKey("action", NBT.TAG_STRING)
            || tag.hasKey("pending")) return null;
        UUID plan;
        try {
            plan = UUID.fromString(tag.getString("plan"));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
        long step = tag.getLong("sequence"), eu = tag.getLong("eu");
        String action = tag.getString("action");
        int x = tag.getInteger("x"), y = tag.getInteger("y"), z = tag.getInteger("z");
        NBTTagCompound amounts = tag.getCompoundTag("items");
        if (amounts.func_150296_c()
            .size() > 3) return null;
        Map<String, Long> items = new LinkedHashMap<>();
        for (String id : amounts.func_150296_c()) items.put(id, amounts.getLong(id));
        if ("pay".equals(action)) {
            if (step <= 0 || !items.isEmpty()
                || eu <= 0
                || y < 0
                || y >= 256
                || (x >> 4) != (tx >> 4)
                || (z >> 4) != (tz >> 4)) return null;
        } else {
            if (x != tx || y != ty || z != tz || eu != 0) return null;
            if ("bind".equals(action)) {
                if (step != 0 || !items.isEmpty()) return null;
            } else if (!("take".equals(action) || "refund".equals(action)) || step <= 0 || !SiteStock.valid(items)) {
                return null;
            }
        }
        SiteStamp result = new SiteStamp(plan, step, action, x, y, z, eu, items);
        return tag.equals(result.encode(site)) ? result : null;
    }
}
