package biotech.platform.gtnh.corridor;

import java.util.function.BooleanSupplier;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.corridor.CorridorParts;
import biotech.core.industry.corridor.CorridorSession.Parcel;
import biotech.core.industry.corridor.CorridorSession.Status;
import biotech.core.industry.corridor.CorridorSession.Window;
import biotech.core.industry.neural.NeuralPolicy;
import biotech.core.industry.neural.NeuralPolicy.Difference;
import biotech.platform.gtnh.platinum.BusPlan;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/** A single authorized observation. No access to a station's session, die, or unbacked stock writes. */
public final class NeuralAccess {

    public enum Result {
        SENT,
        SHORT,
        CHANGED
    }

    public enum Copy {
        APPLIED,
        STALE,
        WAITING
    }

    public final Window view;
    public final Parcel request;
    private final CorridorTile tile;
    private final EntityPlayerMP actor;
    private final Object placement;

    private NeuralAccess(CorridorTile tile, EntityPlayerMP actor, Window view) {
        this.tile = tile;
        this.actor = actor;
        this.view = view;
        placement = tile.serviceIdentity();
        request = NeuralPolicy.requestsLoad(view) ? tile.seasonOffer(actor) : null;
    }

    /** A read must not initialize a pending tile, change its paper quote, or refresh a stale production sample. */
    public static NeuralAccess read(CorridorTile tile, EntityPlayerMP actor) {
        NeuralAccess observed = observe(tile, actor);
        return observed == null || observed.view.status == Status.STALE ? null : observed;
    }

    /** A freshly signed order may be waiting for its first production tick. It cannot issue a load while stale. */
    public static NeuralAccess observe(CorridorTile tile, EntityPlayerMP actor) {
        Window view = tile.serviceStatus(actor, false);
        if (view == null || view.status == Status.REVIEW
            || view.status == Status.DENIED
            || view.status == Status.OFFLINE) return null;
        return new NeuralAccess(tile, actor, view);
    }

    public Object placement() {
        return placement;
    }

    private boolean fresh() {
        Window now = tile.serviceStatus(actor, false);
        return now != null && placement == tile.serviceIdentity()
            && view.revision == now.revision
            && view.status == now.status;
    }

    public static BusPlan extractable(MTEHatchInputBus bus) {
        return new BusPlan(bus, slot -> {
            if (!bus.isValidSlot(slot)) return false;
            ItemStack stack = bus.getStackInSlot(slot);
            return (CorridorParts.input(stack, false) || CorridorParts.input(stack, true))
                && stack.stackSize <= bus.getStackSizeLimit(slot, stack)
                && bus.getBaseMetaTileEntity()
                    .canExtractItem(slot, stack, ForgeDirection.WEST.ordinal());
        });
    }

    /** Debit the bus in the same chunk before accepting this exact session's single-use offer. */
    public Result send(MTEHatchInputBus bus, BooleanSupplier connected) {
        if (request == null || !connected.getAsBoolean() || !fresh()) return Result.CHANGED;
        BusPlan stock = extractable(bus);
        if (!stock.extract(CorridorParts.material(false, 1), request.main)
            || !stock.extract(CorridorParts.material(true, 1), request.small)) return Result.SHORT;
        boolean accepted = CorridorExchange.commit(() -> connected.getAsBoolean() && fresh(), () -> {
            tile.markDirty();
            return tile.settle(actor, request);
        }, stock);
        return accepted ? Result.SENT : Result.CHANGED;
    }

    public Difference compare(NeuralAccess south, long tick) {
        return actor == south.actor ? NeuralPolicy.compare(placement, view, south.placement, south.view, tick) : null;
    }

    /** Apply only the paired flag through the ordinary empty-valve transition, never a cloned NBT record. */
    public Copy copyTo(NeuralAccess south, Difference difference, long tick) {
        if (difference == null || actor != south.actor
            || !fresh()
            || !south.fresh()
            || !difference.matches(placement, view, south.placement, south.view, tick, CorridorParts.CONFIRM_TICKS))
            return Copy.STALE;
        south.tile.markDirty();
        Window change = south.tile.requestSeason(actor, south.view, difference.after);
        if (change == null) return Copy.STALE;
        // A lost permission in the second check preserves the ordinary pending change. The owner can abort it.
        return south.tile.finishSeason(actor, change) ? Copy.APPLIED : Copy.WAITING;
    }
}
