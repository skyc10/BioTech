package biotech.platform.gtnh.construction;

import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;

import com.cleanroommc.modularui.api.IGuiHolder;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;

import biotech.content.plan.FlytrapDrawing;
import biotech.content.plan.FlytrapDrawing.Type;
import biotech.content.plan.FlytrapStrain;
import biotech.core.construction.BuildOrder;
import biotech.core.construction.BuildOrder.Receipt;
import biotech.core.construction.BuildOrder.State;
import biotech.core.construction.BuildPlan;
import biotech.core.construction.SiteBudget;
import biotech.core.construction.SiteBudget.Reason;
import biotech.integrations.serverutilities.StudyClaims;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.ui.SitePanel;
import biotech.presentation.SiteAction;
import biotech.presentation.SiteView;
import biotech.presentation.construction.CompletionView;
import biotech.presentation.construction.NestingView;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One authenticated operator, two physical ports and one non-overlapping order in this loaded chunk. */
public final class SiteTile extends TileEntity implements IGuiHolder<PosGuiData> {

    private static final SiteBudget SHARED = new SiteBudget();
    private SiteData data;
    private NBTBase unreadable;
    private boolean busy;
    private Reason waiting = Reason.READY;
    private String detail = "";
    private int lights;

    public static void stopped() {
        SHARED.clear();
    }

    private static long tick() {
        return Integer.toUnsignedLong(
            MinecraftServer.getServer()
                .getTickCounter());
    }

    void placed(EntityPlayer player, ForgeDirection front) {
        UUID team = FlytrapTile.teamOf(player);
        if (worldObj.isRemote || data != null || unreadable != null || team == null) return;
        data = new SiteData(player.getUniqueID(), team, front, worldObj.provider.dimensionId, xCoord, yCoord, zCoord);
        data.nursery = ((SiteBlock) getBlockType()).nursery;
        markDirty();
    }

    boolean authorized(EntityPlayer player, boolean near) {
        if (worldObj == null || worldObj.isRemote
            || data == null
            || isInvalid()
            || !(player instanceof EntityPlayerMP)
            || player instanceof FakePlayer
            || player.isDead
            || !player.capabilities.allowEdit
            || !data.owner.equals(player.getUniqueID())
            || player.worldObj != worldObj
            || data.x != xCoord
            || data.y != yCoord
            || data.z != zCoord
            || worldObj.provider.dimensionId != data.dimension
            || player.dimension != data.dimension
            || (near && !(player.getDistanceSq(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5) <= 64))
            || !SitePorts.online(worldObj, (EntityPlayerMP) player)
            || !StudyClaims.allowed(data.owner, data.dimension, xCoord >> 4, zCoord >> 4)) return false;
        Chunk chunk = SiteClaims.loaded(worldObj, xCoord, zCoord);
        if (SiteClaims.tile(chunk, xCoord, yCoord, zCoord) != this || !(getBlockType() instanceof SiteBlock)
            || ((SiteBlock) getBlockType()).nursery != data.nursery
            || (getBlockMetadata() & 7) != data.front.ordinal()
            || !worldObj.canMineBlock(player, xCoord, yCoord, zCoord)
            || !player.canPlayerEdit(xCoord, yCoord, zCoord, 1, null)) return false;
        FlytrapLedger ledger = FlytrapLedger.get(worldObj);
        UUID current = FlytrapTile.teamOf(player);
        return current != null && ledger.available() && current.equals(ledger.resolve(data.team));
    }

    boolean protectedOrder() {
        return unreadable != null || busy
            || (data != null && data.order != null && !data.released)
            || SiteClaims.references(this);
    }

    boolean holdsPort(int x, int y, int z) {
        if (data == null || data.released || data.order == null || data.y != y) return false;
        ForgeDirection left = data.front.getRotation(ForgeDirection.UP);
        return (x == data.x + left.offsetX && z == data.z + left.offsetZ)
            || (x == data.x - left.offsetX && z == data.z - left.offsetZ);
    }

    boolean canRemove(EntityPlayer player) {
        if (protectedOrder()) return false;
        return data == null || authorized(player, true) && data.fault.isEmpty();
    }

    boolean overlaps(FlytrapDrawing other) {
        if (unreadable != null) return true;
        if (data == null || data.order == null || data.released) return false;
        return data.drawing()
            .overlaps(other);
    }

    /** A manually installed new controller cannot start a batch in the short window before child acceptance. */
    public static boolean reserved(FlytrapTile machine) {
        return nursery(machine) != null;
    }

    private static SiteTile nursery(FlytrapTile machine) {
        Chunk chunk = SiteClaims.loaded(machine.getWorldObj(), machine.xCoord, machine.zCoord);
        if (chunk == null) return null;
        for (TileEntity tile : chunk.chunkTileEntityMap.values()) {
            if (!(tile instanceof SiteTile) || tile.isInvalid()) continue;
            SiteTile site = (SiteTile) tile;
            SiteData data = site.data;
            if (site.yCoord != machine.yCoord) continue;
            if (data == null || data.order == null) {
                // With damaged records only reserve a possible child, never the older plant on the front side.
                if (site.getBlockType() instanceof SiteBlock && ((SiteBlock) site.getBlockType()).nursery
                    && site.protectedOrder()) {
                    ForgeDirection front = ForgeDirection.getOrientation(site.getBlockMetadata() & 7);
                    ForgeDirection face = ForgeDirection.getOrientation(machine.getBlockMetadata());
                    if (machine.xCoord == site.xCoord - 5 * front.offsetX + 2 * face.offsetX
                        && machine.zCoord == site.zCoord - 5 * front.offsetZ + 2 * face.offsetZ) return site;
                }
                continue;
            }
            if (data.type != Type.CHILD || data.order.closed()) continue;
            FlytrapDrawing drawing = data.drawing();
            if (drawing.kx == machine.xCoord && drawing.kz == machine.zCoord) return site;
        }
        return null;
    }

    public static boolean authorizesChild(FlytrapTile machine, EntityPlayerMP actor, UUID job, FlytrapStrain strain) {
        SiteTile terminal = nursery(machine);
        return terminal != null && terminal.authorized(actor, true)
            && terminal.data.order != null
            && terminal.data.job.equals(job)
            && terminal.data.strain == strain
            && terminal.data.order.state() == State.INSPECTION
            && terminal.data.nursery
            && machine.siteOwner(actor, terminal.data.face);
    }

    private void freeze(RuntimeException failure) {
        data.fault = failure.getClass()
            .getSimpleName();
        LogManager.getLogger(BioTech.ID)
            .error("Paused construction {} at {},{},{} for review", data.job, xCoord, yCoord, zCoord, failure);
        markDirty();
    }

    private void lamp(int ticks) {
        lights = Math.max(0, ticks);
        int meta = getBlockMetadata();
        int updated = (meta & 7) | (lights > 0 && (lights / 5) % 2 == 0 ? 8 : 0);
        if (updated != meta) worldObj.setBlockMetadataWithNotify(xCoord, yCoord, zCoord, updated, 2);
    }

    @Override
    public void updateEntity() {
        if (worldObj.isRemote || isInvalid() || data == null || busy || !data.fault.isEmpty()) return;
        if (lights > 0 || (getBlockMetadata() & 8) != 0) lamp(lights - 1);
        BuildOrder order = data.order;
        if (order == null || data.released || order.state() == State.REVIEW) return;
        EntityPlayer player = null;
        for (EntityPlayer online : worldObj.playerEntities) {
            if (data.owner.equals(online.getUniqueID())) {
                player = online;
                break;
            }
        }
        if (!authorized(player, false)) {
            waiting = Reason.DENIED;
            return;
        }
        busy = true;
        try {
            SiteWorld site = new SiteWorld(this, data, (EntityPlayerMP) player);
            if ((site.snapshot == null && site.ports != null && site.ports.conflict())
                || (site.snapshot != null && !data.job.equals(site.snapshot.plan))) {
                if (!order.quarantine()) throw new IllegalStateException("Missing or conflicting final port receipt");
                waiting = Reason.CONFLICT;
                changed();
                return;
            }
            if (site.snapshot == null) {
                waiting = Reason.OFFLINE;
                return;
            }
            if (!order.closed()) {
                State previous = order.state();
                long cost = order.spentEU();
                waiting = order.advance(site, SHARED, tick());
                detail = site.issue;
                if (order.spentEU() != cost) lamp(4);
                if (previous != order.state()) changed();
            }
            if (order.closed()) release(site);
        } catch (RuntimeException failure) {
            freeze(failure);
        } finally {
            busy = false;
        }
    }

    private void release(SiteWorld site) {
        BuildOrder order = data.order;
        if (data.released || !order.closed()) return;
        if (site.ports == null || !order.last()
            .matches(site.read()) || !site.ports.release(data.job, order.last().sequence)) return;
        data.released = true;
        SHARED.forget(data.job);
        changed();
    }

    private void changed() {
        data.controls = Math.incrementExact(data.controls);
        markDirty();
    }

    /** Stable diagnostics shared by in-game controls and isolated operation tests. */
    public String orderState(EntityPlayer actor) {
        if (!authorized(actor, true)) return null;
        if (!data.fault.isEmpty()) return "FROZEN";
        return data.order == null ? "PREVIEW"
            : data.order.state()
                .name();
    }

    public Receipt receipt(EntityPlayer actor) {
        return authorized(actor, true) && data.order != null ? data.order.last() : null;
    }

    /** Shift-use requests an authorized view only. It never binds, takes, starts or completes a job. */
    public int[] projection(EntityPlayer actor) {
        if (!authorized(actor, true) || busy || !data.fault.isEmpty()) return new int[0];
        return new SiteWorld(this, data, (EntityPlayerMP) actor).projection();
    }

    public SiteView view(EntityPlayer actor) {
        if (busy || !authorized(actor, true)) return null;
        // Keep controls and readouts on the same job while calling protection hooks, as in estimate().
        busy = true;
        try {
            SiteWorld site = new SiteWorld(this, data, (EntityPlayerMP) actor);
            SiteView controls = display(site);
            SiteView frame = controls.withPreview(SiteDisplay.forecast(data, site));
            return authorized(actor, true) ? frame : null;
        } finally {
            busy = false;
        }
    }

    /** A change of drawing, rotation or controls revokes local stock loading. Restocking alone does not. */
    long supplyRevision(EntityPlayerMP actor) {
        return authorized(actor, true) && !protectedOrder() && data.order == null && data.fault.isEmpty()
            ? data.controls
            : -1;
    }

    NestingView estimate(EntityPlayerMP actor) {
        if (busy || !authorized(actor, true)) return NestingView.notice(NestingView.Advice.UNAVAILABLE);
        busy = true;
        try {
            return new SiteWorld(this, data, actor).estimate();
        } finally {
            busy = false;
        }
    }

    CompletionView completion(EntityPlayerMP actor) {
        return !busy && authorized(actor, true) ? data.completion() : null;
    }

    /** Acknowledgement is local to this terminal. It never advances the order or changes team/story state. */
    boolean acknowledge(EntityPlayerMP actor, UUID expected) {
        if (busy || !authorized(actor, true) || !data.acknowledge(expected)) return false;
        markDirty();
        return true;
    }

    private SiteView display(SiteWorld site) {
        if (data.order == null) site.survey();
        else if (data.order.state() == State.INSPECTION) site.verify(false);
        return SiteDisplay.show(data, site, waiting, detail, SHARED, tick());
    }

    public boolean action(EntityPlayer actor, SiteAction request, String expected) {
        if (request == null || expected == null || busy || !authorized(actor, true) || !data.fault.isEmpty())
            return false;
        busy = true;
        try {
            SiteWorld site = new SiteWorld(this, data, (EntityPlayerMP) actor);
            SiteView current = display(site);
            if (!expected.equals(current.revision) || !current.enabled.contains(request) || !authorized(actor, true))
                return false;
            if (!operate(site, request)) return false;
            waiting = Reason.READY;
            detail = "";
            changed();
            if (data.order != null && data.order.closed()) release(site);
            return true;
        } catch (RuntimeException failure) {
            freeze(failure);
            return false;
        } finally {
            busy = false;
        }
    }

    private boolean operate(SiteWorld site, SiteAction request) {
        BuildOrder order = data.order;
        switch (request) {
            case BLUEPRINT:
                data.type = Type.values()[(data.type.ordinal() + 1) % Type.values().length];
                data.face = data.type == Type.CHILD ? data.front.getOpposite() : data.front;
                break;
            case ROTATE:
                data.face = data.face.getRotation(ForgeDirection.UP);
                break;
            case FLOOR:
                data.nextFloor();
                break;
            case POWER:
                data.nextPower();
                break;
            case AUTO:
                data.automatic = !data.automatic;
                break;
            case CONFIRM:
                BuildPlan plan = site.quote();
                if (plan == null) return false;
                BuildOrder prepared = new BuildOrder(plan);
                if (!site.ports.bind(data.job, site.snapshot.revision)) return false;
                data.order = prepared;
                data.strain = site.mother;
                if (!prepared.last()
                    .matches(site.read())) throw new IllegalStateException("Unconfirmed port binding");
                break;
            case PAUSE:
                return order.toggle();
            case RETURN:
            case CANCEL:
                return order.giveBack(request == SiteAction.CANCEL);
            case INSPECT:
                if (!data.canAccept() || !order.last()
                    .matches(site.read()) || !site.verify(true) || !data.acceptVerified()) return false;
                lamp(44);
                break;
            case REPLAY:
                lamp(44);
                break;
            case RESET:
                data.reset();
                lamp(0);
                break;
            default:
                return false;
        }
        return true;
    }

    @Override
    public ModularPanel buildUI(PosGuiData gui, PanelSyncManager sync, UISettings settings) {
        return SitePanel.build(
            gui,
            sync,
            settings,
            () -> view(gui.getPlayer()),
            actor -> authorized(actor, true),
            (request, expected) -> action(gui.getPlayer(), request, expected));
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ModularScreen createScreen(PosGuiData data, ModularPanel panel) {
        return new ModularScreen(BioTech.ID, panel);
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        if (unreadable != null) tag.setTag(SiteData.KEY, unreadable.copy());
        else if (data != null) tag.setTag(SiteData.KEY, data.save());
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        data = null;
        unreadable = null;
        lights = 0;
        waiting = Reason.READY;
        detail = "";
        if (!tag.hasKey(SiteData.KEY)) return;
        try {
            data = SiteData.readAt(tag.getTag(SiteData.KEY), xCoord, yCoord, zCoord);
        } catch (RuntimeException invalid) {
            data = null;
            unreadable = tag.getTag(SiteData.KEY)
                .copy();
            LogManager.getLogger(BioTech.ID)
                .error(
                    "Unrecognized construction terminal at {},{},{}; retained raw data",
                    xCoord,
                    yCoord,
                    zCoord,
                    invalid);
        }
    }

    @Override
    public boolean shouldRefresh(Block oldBlock, Block newBlock, int oldMeta, int newMeta, World world, int x, int y,
        int z) {
        return oldBlock != newBlock;
    }
}
