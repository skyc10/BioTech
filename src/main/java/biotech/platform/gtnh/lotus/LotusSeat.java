package biotech.platform.gtnh.lotus;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.lotus.LotusRecipes.Contract;
import biotech.core.industry.lotus.LotusBuffer;
import biotech.core.industry.lotus.LotusResearch.Proof;
import biotech.platform.gtnh.platinum.BusPlan;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;

/** A redstone-authorized session. The real output bus keeps all stock even when this connection is lost. */
final class LotusSeat {

    enum Result {
        WAITING,
        SENT,
        INVALID
    }

    private final LotusPorts ports;
    private final LotusRecord record;
    private final Contract catalog;
    private final LotusCargo cargo;
    private final MTEHatchOutputBus bus;
    private final ItemStack unit;

    private LotusSeat(LotusPorts ports, LotusRecord record, Contract catalog, LotusCargo cargo) {
        this.ports = ports;
        this.record = record;
        this.catalog = catalog;
        this.cargo = cargo;
        bus = cargo.bus;
        unit = catalog.blast.getOutput(0)
            .copy();
    }

    static LotusSeat open(LotusTile tile, LotusPorts ports, LotusRecord record, Contract catalog) {
        MTEHatchOutputBus bus = ports.seatBus();
        if (bus == null || !ports.seatPresent() || !ports.current(record.history, catalog)) return null;
        if (tile.cargo == null || !tile.cargo.attached(bus)) tile.cargo = new LotusCargo(bus);
        LotusSeat seat = new LotusSeat(ports, record, catalog, tile.cargo);
        return seat.attached() && seat.state() != null ? seat : null;
    }

    private LotusBuffer state() {
        return cargo.inspect(record, ports, unit);
    }

    private boolean attached() {
        ItemStack lock = bus.getLockedItem();
        return cargo.attached(ports.seatBus()) && (lock == null || ItemStack.areItemStacksEqual(lock, unit));
    }

    private boolean connected() {
        return ports.connected() && attached() && ports.seatPresent() && ports.current(record.history, catalog);
    }

    /** Only the newly completed operation may send one unit. Never merge with any existing stack. */
    boolean store(Proof delivery) {
        if (!connected()) return false;
        LotusBuffer observed = state();
        if (observed == null || !observed.accepts(delivery, ports.furnace.recipesDone, ports.furnace.getTotalRunTime()))
            return false;
        int target = observed.vacancy;
        if (LotusPorts.units(ports.hot, unit) != 1 || bus.getStackInSlot(target) != null
            || bus.getStackSizeLimit(target, unit) < 1) return false;
        NBTTagCompound receipt = record.shipment(target, delivery);
        BusPlan source = ports.hotOutlet(unit);
        BusPlan destination = new BusPlan(bus, slot -> slot == target && bus.isValidSlot(slot));
        if (!source.move(destination, unit, 1, slot -> 1)) return false;
        return BusPlan.commitChecked(
            () -> connected() && delivery.clock == ports.furnace.getTotalRunTime()
                && delivery.count == ports.furnace.recipesDone
                && LotusPorts.units(ports.hot, unit) == 1
                && bus.getStackInSlot(target) == null,
            () -> connected() && delivery.clock == ports.furnace.getTotalRunTime()
                && delivery.count == ports.furnace.recipesDone
                && LotusPorts.units(ports.hot, null) == 0,
            () -> cargo.received(target, unit, receipt),
            source,
            destination);
    }

    /** A cold stop is ordinary backpressure. Losing authorization or changing an occupied stack ends the link. */
    Result advance(LotusPorts now) {
        if (!ports.same(now) || !attached() || !ports.seatPresent()) return Result.INVALID;
        LotusBuffer before = state();
        if (before == null) return Result.INVALID;
        if (before.oldest < 0 || !ports.canCool(record.history, catalog)) return Result.WAITING;
        int origin = before.oldest;
        ItemStack actual = bus.getStackInSlot(origin);
        BusPlan source = new BusPlan(
            bus,
            slot -> slot == origin && bus.isValidSlot(slot)
                && bus.getBaseMetaTileEntity()
                    .canExtractItem(slot, unit, ForgeDirection.UP.ordinal()));
        BusPlan destination = ports.coldInlet(unit);
        if (!source.move(destination, unit, 1, slot -> ports.inlet.getStackSizeLimit(slot, unit)))
            return Result.WAITING;
        boolean sent = BusPlan.commitChecked(
            () -> connected() && bus.getStackInSlot(origin) == actual && ports.canCool(record.history, catalog),
            () -> connected() && ports.freezer.isAllowedToWork()
                && ports.freezer.mMaxProgresstime == 0
                && LotusPorts.units(ports.inlet, unit) == 1
                && LotusPorts.units(ports.cold, null) == 0
                && ports.freezer.mEnergyHatches.get(0)
                    .getBaseMetaTileEntity()
                    .getStoredEU() >= record.history.cold.power,
            () -> cargo.released(origin),
            source,
            destination);
        return sent ? Result.SENT : Result.INVALID;
    }
}
