package biotech.platform.gtnh.neural;

import static biotech.content.gtnh.neural.NeuralLayout.NORTH;
import static biotech.content.gtnh.neural.NeuralLayout.SOUTH;

import java.util.function.Supplier;

import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.corridor.CorridorParts;
import biotech.core.industry.corridor.CorridorSession.Status;
import biotech.core.industry.neural.NeuralPolicy;
import biotech.core.industry.neural.NeuralPolicy.Assignment;
import biotech.core.industry.neural.NeuralPolicy.Demand;
import biotech.platform.gtnh.corridor.CorridorTile;
import biotech.platform.gtnh.corridor.NeuralAccess;
import biotech.platform.gtnh.machine.AttendedJob.Step;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/** One turn may settle one load. No items, production windows, parcels or future reservations survive a turn. */
final class HiveShift {

    private final MTEHatchInputBus bus;
    private final IGregTechTileEntity inlet;
    private final int busId;
    private final Lane north, south;
    private final Turns turns = new Turns();

    private HiveShift(MTEHatchInputBus bus, Lane north, Lane south) {
        this.bus = bus;
        inlet = bus.getBaseMetaTileEntity();
        busId = inlet.getMetaTileID();
        this.north = north;
        this.south = south;
    }

    static HiveShift open(NeuralSite site) {
        MTEHatchInputBus bus = site.stock();
        if (bus == null || bus.getStackInSlot(bus.getCircuitSlot()) != null) return null;
        Lane north = Lane.capture(site, NORTH), south = Lane.capture(site, SOUTH);
        if (north == null || south == null
            || north.station == south.station
            || north.hatch == south.hatch
            || north.assignment == null && south.assignment == null) return null;
        HiveShift shift = new HiveShift(bus, north, south);
        return shift.connected(site) ? shift : null;
    }

    private boolean connected(NeuralSite site) {
        return site.permitted() && site.stock() == bus
            && bus.getBaseMetaTileEntity() == inlet
            && inlet.getMetaTileID() == busId
            && bus.getStackInSlot(bus.getCircuitSlot()) == null
            && north.installed(site)
            && south.installed(site);
    }

    Step attempt(NeuralSite site) {
        if (site.held != null || !connected(site)) return Step.STOP;
        NeuralAccess a = north.observe(site), b = south.observe(site);
        return turns
            .attempt(north.demand(a), south.demand(b), () -> dispatch(site, north, a), () -> dispatch(site, south, b));
    }

    /** A shortage may yield to the other request, but only a real hand-off advances the rotation. */
    static final class Turns {

        private boolean southFirst;

        Step attempt(Demand north, Demand south, Supplier<Step> sendNorth, Supplier<Step> sendSouth) {
            if (north == Demand.STOP || south == Demand.STOP) return Step.STOP;
            if (north == Demand.DONE && south == Demand.DONE) return Step.DONE;
            boolean useSouth = southFirst;
            for (int index = 0; index < 2; ++index, useSouth = !useSouth) {
                if ((useSouth ? south : north) != Demand.LOAD) continue;
                Step result = (useSouth ? sendSouth : sendNorth).get();
                if (result == Step.SENT) southFirst = !useSouth;
                if (result != Step.WAIT) return result;
            }
            return Step.WAIT;
        }
    }

    private Step dispatch(NeuralSite site, Lane lane, NeuralAccess bench) {
        if (bench.request == null || site.supply(lane.offset) == null) return connected(site) ? Step.WAIT : Step.STOP;
        NeuralAccess.Result result = bench.send(
            bus,
            () -> connected(site) && site.supply(lane.offset) == lane.hatch
                && north.observe(site) != null
                && south.observe(site) != null
                && site.currentShift());
        if (result == NeuralAccess.Result.SHORT) return Step.WAIT;
        return result == NeuralAccess.Result.SENT ? Step.SENT : Step.STOP;
    }

    private static final class Lane {

        private final int offset, hatchId;
        private final CorridorTile station;
        private final MTEHatchEnergy hatch;
        private final IGregTechTileEntity base;
        private final ForgeDirection face;
        private final Object placement;
        private final boolean paired;
        private final Assignment assignment;

        private Lane(int offset, CorridorTile station, MTEHatchEnergy hatch, NeuralAccess initial) {
            this.offset = offset;
            this.station = station;
            this.hatch = hatch;
            base = hatch.getBaseMetaTileEntity();
            hatchId = base.getMetaTileID();
            face = base.getFrontFacing();
            placement = initial.placement();
            paired = initial.view.paired;
            assignment = NeuralPolicy.assign(placement, initial.view, CorridorParts.PLAN.pieces);
        }

        static Lane capture(NeuralSite site, int offset) {
            CorridorTile station = site.sorter(offset);
            MTEHatchEnergy power = site.hatch(offset);
            if (station == null || power == null) return null;
            NeuralAccess initial = NeuralAccess.observe(station, site.actor);
            return ready(initial) ? new Lane(offset, station, power, initial) : null;
        }

        private static boolean ready(NeuralAccess sample) {
            return sample != null && sample.view.mounted
                && sample.view.status != Status.TOOL
                && !sample.view.changing
                && sample.view.unresolved == 0;
        }

        boolean installed(NeuralSite site) {
            return site.sorter(offset) == station && site.hatch(offset) == hatch
                && hatch.getBaseMetaTileEntity() == base
                && base.getMetaTileID() == hatchId
                && base.getFrontFacing() == face;
        }

        NeuralAccess observe(NeuralSite site) {
            NeuralAccess sample = NeuralAccess.observe(station, site.actor);
            return ready(sample) && sample.placement() == placement && sample.view.paired == paired ? sample : null;
        }

        Demand demand(NeuralAccess sample) {
            if (sample == null) return Demand.STOP;
            return assignment == null ? Demand.DONE : assignment.demand(sample.placement(), sample.view);
        }
    }
}
