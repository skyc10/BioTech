package biotech.platform.gtnh.resonance;

import java.util.UUID;
import java.util.function.BooleanSupplier;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.resonance.ResonanceParts;
import biotech.core.batch.WorkOrder;
import biotech.core.power.Resonance;
import biotech.core.power.ResonanceBranch;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;

/** No independent ticker, simulated work or stored energy. Only a paid flytrap tick may request another step. */
public final class ResonanceTile extends TileEntity {

    private ResonanceState state = new ResonanceState();
    private ResonanceLink active;
    private boolean paying;
    PulseStation pulse;

    @Override
    public boolean canUpdate() {
        return false;
    }

    void placed(EntityPlayer player) {
        if (state.team == null && !state.frozen) {
            state.team = FlytrapTile.teamOf(player);
            markDirty();
        }
    }

    private UUID owner() {
        if (state.team == null || state.frozen || state.pending != null) return null;
        FlytrapLedger ledger = FlytrapLedger.get(worldObj);
        return ledger.available() ? ledger.resolve(state.team) : null;
    }

    ResonanceLink link(UUID team) {
        return active != null && team.equals(owner()) && active.live(team) ? active : null;
    }

    ResonanceBranch meter() {
        return state.branch;
    }

    private void disarm() {
        if (pulse != null) pulse.close();
        active = null;
    }

    void interact(EntityPlayer player) {
        if (paying || !(player instanceof EntityPlayerMP)
            || player.isDead
            || player.worldObj != worldObj
            || isInvalid()
            || player.getDistanceSq(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5) > 64
            || worldObj.getTileEntity(xCoord, yCoord, zCoord) != this) return;
        if (state.frozen || state.pending != null) {
            message(player, "ledger");
            return;
        }
        placed(player);
        UUID team = FlytrapTile.teamOf(player);
        if (team == null || !team.equals(owner())) {
            message(player, "denied");
            return;
        }
        boolean toggle = player.isSneaking() && player.getCurrentEquippedItem() == null;
        if (toggle && active != null) {
            disarm();
        } else {
            ResonanceLink link = ResonanceLink.connect(this, team);
            if (link == null || !link.processor.canInspect(
                (EntityPlayerMP) player,
                ForgeDirection.getOrientation(link.processor.getBlockMetadata()))) {
                disarm();
                message(player, "structure");
                return;
            }
            if (active != null && !active.live(team)) disarm();
            if (toggle) active = link;
        }
        ResonanceBranch meter = state.branch;
        message(player, active == null ? "off" : "on", ResonanceParts.DRAW_LIMIT, meter.steps, meter.eu, meter.vp);
    }

    private static void message(EntityPlayer player, String id, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("biotech.resonance." + id, args));
    }

    int pay(FlytrapTile processor, UUID team, UUID device, WorkOrder order, BooleanSupplier ready) {
        ResonanceLink link = active;
        if (link == null || paying) return 0;
        paying = true;
        try {
            if (processor != link.processor || device == null
                || !device.equals(processor.deviceId())
                || link(team) != link) {
                disarm();
                return 0;
            }
            if (order.plan.additives != 0) return 0;
            long now = worldObj.getTotalWorldTime();
            ResonanceBranch meter = state.branch;
            PulseStation session = pulse;
            MTEHatchEnergy extra = session == null ? null : session.source(this);
            long stock = extra == null ? 0
                : Math.min(
                    session.limit,
                    extra.getBaseMetaTileEntity()
                        .getStoredEU());
            // Choose one physical inlet before the first write. A failed debit never retries on the other inlet.
            boolean boosted = meter.covers(order.plan.power, stock);
            MTEHatchEnergy source = boosted ? extra : link.hatch;
            long available = boosted ? stock
                : Math.min(
                    ResonanceParts.DRAW_LIMIT,
                    source.getBaseMetaTileEntity()
                        .getStoredEU());
            int progress = order.progress();
            ResonanceBranch paid = meter.pay(
                now,
                device,
                order,
                available,
                boosted ? session.speed : 2,
                amount -> ready.getAsBoolean() && active == link
                    && state.branch == meter
                    && order.stage() == WorkOrder.Stage.RUNNING
                    && order.progress() == progress
                    && link(team) == link
                    && (!boosted || pulse == session && session.retains(this, source))
                    && debit(link, source, boosted ? session : null, now, device, order, amount));
            if (paid == null) return 0;
            state.branch = paid;
            state.pending = null;
            markDirty();
            return paid.progress - progress;
        } catch (RuntimeException failure) {
            disarm();
            throw failure;
        } finally {
            paying = false;
        }
    }

    private boolean debit(ResonanceLink link, MTEHatchEnergy source, PulseStation session, long now, UUID device,
        WorkOrder order, long amount) {
        IGregTechTileEntity inlet = source.getBaseMetaTileEntity();
        long before = source.getEUVar();
        if (before < amount || inlet.getStoredEU() < amount || state.pending != null) return false;
        // A save inside GT's write sees an unsettled intent. On reload this is quarantined, never debited again.
        NBTTagCompound intent = new NBTTagCompound();
        intent.setString("station", device.toString());
        intent.setString("order", order.id.toString());
        intent.setInteger("progress", order.progress());
        intent.setLong("tick", now);
        intent.setLong("before", before);
        intent.setLong("amount", amount);
        intent.setInteger("inletX", inlet.getXCoord());
        intent.setInteger("inletY", inlet.getYCoord());
        intent.setInteger("inletZ", inlet.getZCoord());
        state.pending = intent;
        markDirty();
        boolean accepted = inlet.decreaseStoredEnergyUnits(amount, false);
        inlet.markDirty();
        // GT may have accepted a whole input packet beyond the clamped public capacity. Verify its raw delta.
        if (active != link || !link.live(
            FlytrapLedger.get(worldObj)
                .resolve(state.team))
            || (session != null && (pulse != session || !session.retains(this, source)))
            || source.getEUVar() != before - (accepted ? amount : 0)) {
            throw new IllegalStateException("Uncertain resonance payment for " + order.id);
        }
        if (!accepted) {
            state.pending = null;
            markDirty();
        }
        return accepted;
    }

    @Override
    public void invalidate() {
        disarm();
        super.invalidate();
    }

    @Override
    public void onChunkUnload() {
        disarm();
        super.onChunkUnload();
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        NBTBase data = state.write();
        if (data != null) tag.setTag(Resonance.ID, data);
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        disarm();
        super.readFromNBT(tag);
        state = ResonanceState.read(tag.getTag(Resonance.ID));
    }
}
