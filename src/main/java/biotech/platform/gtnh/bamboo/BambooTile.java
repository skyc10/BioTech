package biotech.platform.gtnh.bamboo;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.util.FakePlayer;

import org.apache.logging.log4j.LogManager;

import biotech.core.industry.bamboo.BambooTillers;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;

/** The bench authorizes one nearby operator. GT maintains its own power, progress, tanks and delivery state. */
public final class BambooTile extends TileEntity {

    static final String KEY = "biotech:crystal_bench";
    private UUID owner, team;
    private String site;
    private boolean automatic, busy;
    private int turn;
    private NBTBase unknown;
    private long checked = Long.MIN_VALUE, quotedAt;
    private String quote;
    private BambooWalkway.Offer offer;
    // All GT bus setters run on the server thread. A callback must not re-enter either linked workshop.
    private static boolean bridging;

    private String location() {
        return worldObj.provider.dimensionId + "@" + xCoord + "," + yCoord + "," + zCoord;
    }

    void placed(EntityPlayerMP actor) {
        if (!(worldObj instanceof WorldServer) || actor instanceof FakePlayer
            || actor.worldObj != worldObj
            || owner != null
            || unknown != null) return;
        UUID group = FlytrapTile.teamOf(actor);
        if (group == null) return;
        owner = actor.getUniqueID();
        team = group;
        site = location();
        markDirty();
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        if (unknown != null) tag.setTag(KEY, unknown.copy());
        else if (owner != null) {
            NBTTagCompound record = new NBTTagCompound();
            record.setInteger("version", turn == 0 ? 1 : 2);
            if (turn != 0) record.setInteger("turn", turn);
            record.setString("owner", owner.toString());
            record.setString("team", team.toString());
            record.setString("site", site);
            record.setBoolean("automatic", automatic);
            tag.setTag(KEY, record);
        } else tag.removeTag(KEY);
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        owner = team = null;
        site = null;
        automatic = false;
        turn = 0;
        quote = null;
        offer = null;
        checked = Long.MIN_VALUE;
        unknown = tag.hasKey(KEY) ? tag.getTag(KEY)
            .copy() : null;
        if (!(unknown instanceof NBTTagCompound)) return;
        NBTTagCompound record = (NBTTagCompound) unknown;
        if (!record.hasKey("version", 3) || !record.hasKey("automatic", 1)
            || (record.getByte("automatic") & ~1) != 0
            || record.getString("site")
                .isEmpty())
            return;
        int version = record.getInteger("version");
        int savedTurn = 0;
        if (version == 2) {
            if (!record.hasKey("turn", 3)) return;
            savedTurn = record.getInteger("turn");
            if (savedTurn < 1 || savedTurn > BambooTillers.PLACES) return;
        } else if (version != 1 || record.hasKey("turn")) return;
        try {
            UUID id = UUID.fromString(record.getString("owner"));
            UUID group = UUID.fromString(record.getString("team"));
            if (!id.toString()
                .equals(record.getString("owner"))
                || !group.toString()
                    .equals(record.getString("team")))
                return;
            owner = id;
            team = group;
            site = record.getString("site");
            automatic = record.getBoolean("automatic");
            turn = savedTurn;
            unknown = null;
        } catch (IllegalArgumentException invalid) {
            // Preserve a malformed identity. Never assign a loaded bench to the first passerby.
        }
    }

    int turn() {
        return turn;
    }

    boolean automatic() {
        return automatic;
    }

    boolean authorized(EntityPlayerMP actor) {
        if (isInvalid() || owner == null
            || !owner.equals(actor.getUniqueID())
            || !InteractionAccess.online(worldObj, actor)
            || !site.equals(location())
            || actor.theItemInWorldManager.getGameType() != GameType.SURVIVAL
            || actor.capabilities.isCreativeMode
            || !actor.capabilities.allowEdit
            || !(actor.getDistanceSq(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5) <= 64)
            || !InteractionAccess.editable(worldObj, actor, xCoord, yCoord, zCoord)
            || worldObj.getBlock(xCoord, yCoord, zCoord) != BambooStation.block
            || worldObj.getTileEntity(xCoord, yCoord, zCoord) != this) return false;
        FlytrapLedger ledger = FlytrapLedger.get(worldObj);
        return ledger.available() && team.equals(ledger.resolve(team)) && team.equals(FlytrapTile.teamOf(actor));
    }

    boolean reachable(EntityPlayerMP actor) {
        if (!authorized(actor)) return false;
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        return actor.openContainer == actor.inventoryContainer && actor.inventory.getItemStack() == null
            && reach > 0
            && actor.getDistanceSq(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5) <= reach * reach;
    }

    boolean available(long now) {
        return !busy && checked != now;
    }

    void used(long now) {
        quote = null;
        offer = null;
        checked = now;
    }

    void use(EntityPlayerMP actor) {
        if (busy || bridging) return;
        if (!reachable(actor)) {
            tell(actor, "denied");
            return;
        }
        ItemStack held = actor.getHeldItem();
        long now = worldObj.getTotalWorldTime();
        if (held != null && (held.getItem() == Items.book || held.getItem() == Items.feather)) {
            if (checked == now) {
                tell(actor, "wait");
                return;
            }
            BambooWalkway.Offer previous = offer;
            used(now);
            bridging = true;
            try {
                offer = BambooWalkway.visit(this, actor, previous, now, held.getItem() == Items.feather);
            } catch (RuntimeException | LinkageError failure) {
                LogManager.getLogger(BioTech.ID)
                    .error("Bamboo walkway unavailable at " + site, failure);
                tell(actor, "bridge.failed");
            } finally {
                bridging = false;
            }
            return;
        }
        offer = null;
        if (held == null) {
            String preview = evaluate(actor, false, automatic);
            quote = preview.startsWith("preview.") ? preview : null;
            quotedAt = now;
            tell(actor, automatic ? "auto" : "manual");
            tell(actor, preview);
            tell(actor, "warning");
            tell(actor, "hint");
            return;
        }
        if (held.stackSize <= 0 || held.hasTagCompound() || held.getItemDamage() != 0) {
            tell(actor, "hint");
            return;
        }
        if (held.getItem() == Items.stick) {
            quote = null;
            BambooSurvey.inspect(this, actor);
            return;
        }
        if (held.getItem() == Items.clock) {
            quote = null;
            turn = BambooTillers.next(turn);
            markDirty();
            actor.addChatMessage(BambooSurvey.schedule(turn));
            return;
        }
        if (held.getItem() != Items.redstone && held.getItem() != Items.paper) {
            tell(actor, "hint");
            return;
        }
        // A stop must remain reachable even after a power, extraction or structural fault.
        if (automatic) {
            if (held.getItem() == Items.redstone) {
                automatic = false;
                quote = null;
                markDirty();
                tell(actor, "manual");
            } else tell(actor, "auto");
            return;
        }
        String expected = quote;
        quote = null;
        if (expected == null || now < quotedAt || now - quotedAt > 200) {
            tell(actor, "inspect");
            return;
        }
        boolean repeat = held.getItem() == Items.redstone;
        String current = evaluate(actor, false, repeat);
        if (!expected.equals(current)) {
            tell(actor, current.startsWith("preview.") ? "changed" : current);
            return;
        }
        if (repeat) {
            automatic = true;
            markDirty();
            tell(actor, "auto");
        } else tell(actor, evaluate(actor, true, false));
    }

    private static void tell(EntityPlayerMP actor, String key) {
        actor.addChatMessage(new ChatComponentTranslation("biotech.bamboo." + key));
    }

    @Override
    public void updateEntity() {
        if (offer != null && !offer.valid(worldObj.getTotalWorldTime())) offer = null;
        if (!automatic || busy || !(worldObj instanceof WorldServer) || worldObj.getTotalWorldTime() % 20 != 0) return;
        poll();
    }

    /** One scheduled poll, never a catch-up loop. */
    void poll() {
        if (!automatic || busy || bridging || !(worldObj instanceof WorldServer)) return;
        EntityPlayer player = worldObj.func_152378_a(owner);
        if (player instanceof EntityPlayerMP && authorized((EntityPlayerMP) player)) {
            String result = evaluate((EntityPlayerMP) player, true, true);
            if ("link".equals(result) || "vent".equals(result)
                || "outlet".equals(result)
                || "power".equals(result)
                || "reserve".equals(result)
                || "furnace".equals(result)) {
                automatic = false;
                markDirty();
                tell((EntityPlayerMP) player, result);
                tell((EntityPlayerMP) player, "manual");
            }
        }
    }

    private String evaluate(EntityPlayerMP actor, boolean transfer, boolean continuous) {
        long now = worldObj.getTotalWorldTime();
        if (transfer && checked == now) return "wait";
        if (transfer) checked = now;
        busy = true;
        try {
            return new BambooLine(this, actor).step(transfer, continuous);
        } catch (RuntimeException | LinkageError failure) {
            automatic = false;
            markDirty();
            LogManager.getLogger(BioTech.ID)
                .error("Bamboo link unavailable at " + site, failure);
            return "failed";
        } finally {
            busy = false;
        }
    }
}
