package biotech.platform.gtnh.street;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.core.industry.street.StreetVisit;
import biotech.core.industry.street.StreetVisit.Pair;

/**
 * A private, bounded record of successful transfers. Call once after the complete transaction commits.
 * Never consults a world, inventory, online player list or team ledger. No replay or settlement path.
 */
public final class StreetNotes {

    static final String KEY = "biotech_street_visits";
    private static final String PERSISTED = EntityPlayer.PERSISTED_NBT_TAG;
    private static final int VERSION = 1;

    public final StreetVisit latest;
    public final List<StreetVisit> latestTransfers;
    public final Pair completed;
    /** True only on the append that links two visits. Reading a prior pair never signals a new match. */
    public final boolean unlocked;

    private StreetNotes(List<StreetVisit> transfers, Pair completed, boolean unlocked) {
        this.latestTransfers = transfers;
        latest = transfers.isEmpty() ? null : transfers.get(0);
        this.completed = completed;
        this.unlocked = unlocked;
    }

    /** The moved quantity comes from the successful transaction, not the held sample's stack size. */
    public static final class Move {

        private final ForgeDirection from, to;
        private final ItemStack sample;
        private final int amount;

        public Move(ForgeDirection from, ForgeDirection to, ItemStack sample, int amount) {
            this.from = from;
            this.to = to;
            this.sample = sample == null || sample.hasTagCompound() ? null : sample.copy();
            this.amount = amount;
        }

        private boolean valid() {
            return from != null && to != null
                && from != to
                && from != ForgeDirection.UNKNOWN
                && to != ForgeDirection.UNKNOWN
                && from.offsetY == 0
                && to.offsetY == 0
                && sample != null
                && sample.getItem() != null
                && sample.stackSize > 0
                && amount > 0;
        }

        /** Two lanes are either a split or a merge. Reject a duplicate lane and disconnected pairs. */
        private boolean sharesOneEnd(Move other) {
            return (from == other.from) != (to == other.to);
        }
    }

    /** Blank and other-team saves yield an empty view. Future, corrupted and foreign-owner data is read-only. */
    public static StreetNotes read(NBTTagCompound root, UUID owner, UUID team) {
        if (root == null || owner == null
            || team == null
            || root.hasKey(PERSISTED) && !root.hasKey(PERSISTED, NBT.TAG_COMPOUND)) return null;
        NBTTagCompound persisted = root.getCompoundTag(PERSISTED);
        StreetNotes blank = new StreetNotes(Collections.emptyList(), null, false);
        if (!persisted.hasKey(KEY)) return blank;
        if (!persisted.hasKey(KEY, NBT.TAG_COMPOUND)) return null;
        NBTTagCompound data = persisted.getCompoundTag(KEY);
        if (data.getInteger("version") != VERSION || !owner.equals(id(data, "owner"))) return null;
        UUID savedTeam = id(data, "team");
        try {
            List<StreetVisit> sent = new ArrayList<>(2);
            sent.add(decode(owner, savedTeam, data.getCompoundTag("sent")));
            if (data.hasKey("split")) sent.add(decode(owner, savedTeam, data.getCompoundTag("split")));
            Pair completed = null;
            if (data.hasKey("first") || data.hasKey("second")) {
                StreetVisit first = decode(owner, savedTeam, data.getCompoundTag("first"));
                StreetVisit second = decode(owner, savedTeam, data.getCompoundTag("second"));
                completed = StreetVisit.link(Collections.singletonList(first), Collections.singletonList(second));
                if (completed == null) return null;
            }
            StreetNotes notes = new StreetNotes(StreetVisit.ports(sent), completed, false);
            if (!notes.encode()
                .equals(data)) return null;
            return team.equals(savedTeam) ? notes : blank;
        } catch (IllegalArgumentException | ArithmeticException invalid) {
            return null;
        }
    }

    public static StreetNotes append(NBTTagCompound root, UUID owner, UUID team, int dimension, int x, int y, int z,
        long tick, String station, List<Move> moves) {
        StreetNotes prior = read(root, owner, team);
        if (prior == null || moves == null || moves.isEmpty() || moves.size() > 2 || tick < 0) return null;
        if (prior.latest != null && prior.latest.dimension == dimension && prior.latest.tick >= tick) return prior;
        List<StreetVisit> sent = new ArrayList<>(2);
        List<StreetVisit> taken = new ArrayList<>(2);
        Move first = moves.get(0);
        try {
            for (Move move : moves) {
                if (move == null || !move.valid()) return null;
                if (!sent.isEmpty() && !first.sharesOneEnd(move)) return null;
                Item item = move.sample.getItem();
                String key = Item.itemRegistry.getNameForObject(item);
                int meta = move.sample.getItemDamage();
                if (key == null || Item.itemRegistry.getObject(key) != item) return null;
                for (ForgeDirection side : new ForgeDirection[] { move.from, move.to }) {
                    StreetVisit visit = new StreetVisit(
                        owner,
                        team,
                        dimension,
                        x,
                        y,
                        z,
                        tick,
                        station,
                        Math.addExact(x, side.offsetX),
                        Math.addExact(z, side.offsetZ),
                        key,
                        meta,
                        move.amount);
                    validate(visit);
                    (side == move.to ? sent : taken).add(visit);
                }
            }
            Pair pair = StreetVisit.link(prior.latestTransfers, StreetVisit.ports(taken));
            StreetNotes next = new StreetNotes(
                StreetVisit.ports(sent),
                pair == null ? prior.completed : pair,
                pair != null);
            NBTTagCompound persisted = root.getCompoundTag(PERSISTED);
            persisted.setTag(KEY, next.encode());
            if (!root.hasKey(PERSISTED)) root.setTag(PERSISTED, persisted);
            return next;
        } catch (IllegalArgumentException | ArithmeticException invalid) {
            return null;
        }
    }

    private static boolean inside(int coord) {
        return coord >= -30000000 && coord < 30000000;
    }

    private static void validate(StreetVisit record) {
        if (!inside(record.x) || !inside(record.z)
            || record.y < 0
            || record.y >= 256
            || !inside(record.busX)
            || !inside(record.busZ)
            || record.meta >= Short.MAX_VALUE
            || record.item.length() > 192
            || record.item.indexOf(':') <= 0) throw new IllegalArgumentException("Invalid street entry");
        Object item = Item.itemRegistry.getObject(record.item);
        if (!(item instanceof Item) || !record.item.equals(Item.itemRegistry.getNameForObject(item)))
            throw new IllegalArgumentException("Unknown street material");
    }

    private static UUID id(NBTTagCompound tag, String key) {
        return new UUID(tag.getLong(key + "Most"), tag.getLong(key + "Least"));
    }

    private static void id(NBTTagCompound tag, String key, UUID id) {
        tag.setLong(key + "Most", id.getMostSignificantBits());
        tag.setLong(key + "Least", id.getLeastSignificantBits());
    }

    private static StreetVisit decode(UUID owner, UUID team, NBTTagCompound tag) {
        StreetVisit result = new StreetVisit(
            owner,
            team,
            tag.getInteger("dimension"),
            tag.getInteger("x"),
            tag.getInteger("y"),
            tag.getInteger("z"),
            tag.getLong("tick"),
            tag.getString("station"),
            tag.getInteger("busX"),
            tag.getInteger("busZ"),
            tag.getString("item"),
            tag.getInteger("meta"),
            tag.getInteger("amount"));
        validate(result);
        return result;
    }

    private static NBTTagCompound encode(StreetVisit visit) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("station", visit.station);
        tag.setString("item", visit.item);
        tag.setInteger("meta", visit.meta);
        tag.setInteger("amount", visit.amount);
        tag.setInteger("dimension", visit.dimension);
        tag.setInteger("x", visit.x);
        tag.setInteger("y", visit.y);
        tag.setInteger("z", visit.z);
        tag.setInteger("busX", visit.busX);
        tag.setInteger("busZ", visit.busZ);
        tag.setLong("tick", visit.tick);
        return tag;
    }

    private NBTTagCompound encode() {
        NBTTagCompound data = new NBTTagCompound();
        data.setInteger("version", VERSION);
        id(data, "owner", latest.owner);
        id(data, "team", latest.team);
        data.setTag("sent", encode(latest));
        if (latestTransfers.size() > 1) data.setTag("split", encode(latestTransfers.get(1)));
        if (completed != null) {
            data.setTag("first", encode(completed.first));
            data.setTag("second", encode(completed.second));
        }
        return data;
    }
}
