package biotech.platform.gtnh.tidal;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.nbt.NBTTagCompound;

import biotech.content.gtnh.tidal.TidalParts;
import biotech.core.power.PowerGrid;
import biotech.core.power.PowerGrid.Flow;
import biotech.core.power.PowerGrid.Transfer;
import biotech.core.power.ResonanceGuard;
import biotech.core.power.StationBook;
import biotech.core.power.TidalLungs;
import biotech.core.power.TidalLungs.Lease;
import biotech.core.power.TidalLungs.Rack;
import biotech.core.power.TidalRecovery;
import biotech.core.power.TideDuty;
import biotech.platform.gtnh.grid.GridArchive;
import biotech.platform.gtnh.persistence.ProjectWorld;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;

/** One manually switched EV port. Both pods use its meter and sequence but each owns its conversion residues. */
final class TidalGrid {

    // One active lease per actual running ledger. A reloaded tile may resume the same stationary backplane.
    private static final Map<TidalLungs, Lease> LEASES = new WeakHashMap<>();

    final UUID network;
    TidalRecovery recovery;
    private final UUID bank, branchBank, dispatcher, port;
    private final Rack rack;
    private Rack branch;
    private boolean selectedBranch;
    private final boolean backup;
    private final GridArchive archive;
    private final PowerGrid grid;
    private final TidalLungs lungs;
    private Lease lease;

    TidalGrid(ProjectWorld.Record record, UUID team, UUID network, TidalStructure site, boolean create) {
        this.network = network;
        this.backup = site.shape.backup();
        TidalTile tile = site.tile;
        String address = network + "/"
            + site.world.provider.dimensionId
            + "/"
            + tile.xCoord
            + "/"
            + tile.yCoord
            + "/"
            + tile.zCoord
            + "/"
            + site.shape.facing.name()
            + "/"
            + site.shape.sections;
        bank = id(address, "bank");
        branchBank = id(address, "branch");
        dispatcher = id(address, "backplane");
        port = id(address, "port");
        rack = backup ? Rack.backup(TidalParts.CELL_EU) : Rack.pod(site.shape.sections, TidalParts.CELL_EU);
        if (create && !record.installGrid(network, start(team)))
            throw new IllegalStateException("Duplicate power network");
        archive = record.grid(network);
        if (archive == null || !archive.available() || !archive.deployed())
            throw new IllegalStateException("Missing deployment");
        grid = archive.grid();
        lungs = archive.lungs();
        verify(team);
        recovery = new TidalRecovery(grid, bank, archive.guard());
    }

    private static UUID id(String address, String role) {
        return UUID.nameUUIDFromBytes(("biotech:tidal/" + role + "/" + address).getBytes(StandardCharsets.UTF_8));
    }

    static UUID recoveryReceipt(Transfer transfer) {
        return id(transfer.network + "/" + transfer.sequence, "recovery");
    }

    private NBTTagCompound start(UUID team) {
        PowerGrid initial = new PowerGrid(network, TidalParts.EFFICIENCY, TidalParts.EFFICIENCY);
        TidalLungs site = new TidalLungs(team, initial);
        if (!site.install(bank, rack, 0, TidalParts.BUS_LIMIT, TidalParts.VOLTAGE)
            || !site.relay(dispatcher, TidalParts.BUS_LIMIT)
            || !site.port(port, dispatcher, TidalParts.VOLTAGE, TidalParts.BUS_LIMIT, backup)) {
            throw new IllegalStateException("Tidal installation failed");
        }
        ResonanceGuard guard = new ResonanceGuard(
            port,
            TidalParts.LOW_PERMILLE,
            TidalParts.RECOVERY_PERMILLE,
            TidalParts.GUARD_STABLE_TICKS);
        return GridArchive.saveDeployed(team, initial, new StationBook(1000), guard, site);
    }

    private void verify(UUID team) {
        TidalLungs.Snapshot wiring = lungs.snapshot();
        PowerGrid.Snapshot power = grid.snapshot();
        Rack stored = wiring.racks.get(bank);
        branch = wiring.racks.get(branchBank);
        TidalLungs.Port endpoint = wiring.ports.get(port);
        if (!team.equals(lungs.team) || !network.equals(grid.network)
            || wiring.paused
            || (wiring.controller != null && !dispatcher.equals(wiring.controller))
            || wiring.racks.size() != (branch == null ? 1 : 2)
            || stored == null
            || !rack.kind.equals(stored.kind)
            || rack.capacity != stored.capacity
            || rack.sections != stored.sections
            || !rated(power.banks.get(bank))
            || (branch != null && (backup || !TidalLungs.POD.equals(branch.kind)
                || branch.perCell != TidalParts.CELL_EU
                || !rated(power.banks.get(branchBank))))
            || wiring.relays.size() != 1
            || wiring.relays.getOrDefault(dispatcher, 0L) != TidalParts.BUS_LIMIT
            || wiring.ports.size() != 1
            || endpoint == null
            || !dispatcher.equals(endpoint.relay)
            || endpoint.voltage != TidalParts.VOLTAGE
            || endpoint.rate != TidalParts.BUS_LIMIT
            || endpoint.emergency != backup
            || power.efficiencyIn != TidalParts.EFFICIENCY
            || power.efficiencyOut != TidalParts.EFFICIENCY) {
            throw new IllegalStateException("Mismatched tidal installation");
        }
    }

    private static boolean rated(PowerGrid.Balance balance) {
        return balance != null && balance.seal == null
            && balance.reserve == 0
            && balance.intake == TidalParts.BUS_LIMIT
            && balance.discharge == TidalParts.VOLTAGE;
    }

    boolean current(ProjectWorld.Record record, long sequence) {
        return record != null && record.grid(network) == archive
            && grid.lastSequence() == sequence
            && grid.pending(bank) == null
            && (branch == null || grid.pending(branchBank) == null);
    }

    int branchSections() {
        return branch == null ? 0 : branch.sections;
    }

    /** Called only after proving the whole route and every new physical claim. Never recreate a lost bank. */
    boolean connect(int sections) {
        if (lease != null || backup || branch != null) return false;
        Rack extension = Rack.pod(sections, TidalParts.CELL_EU);
        if (!lungs.install(branchBank, extension, 0, TidalParts.BUS_LIMIT, TidalParts.VOLTAGE)) return false;
        lungs.online(branchBank, false);
        branch = extension;
        return true;
    }

    boolean onBranch() {
        return selectedBranch;
    }

    void switchPod() {
        if (lease != null || branch == null) throw new IllegalStateException("Cannot switch a live or missing pod");
        selectedBranch = !selectedBranch;
        recovery = new TidalRecovery(grid, selected(), archive.guard());
    }

    private UUID selected() {
        return selectedBranch ? branchBank : bank;
    }

    long stored() {
        return grid.stored(selected());
    }

    long capacity() {
        return selectedBranch ? branch.capacity : rack.capacity;
    }

    long isolated() {
        if (branch == null) return 0;
        return grid.stored(selectedBranch ? bank : branchBank);
    }

    boolean empty() {
        return stored() == 0 && isolated() == 0;
    }

    long reserve() {
        return TideDuty.floor(capacity(), TidalParts.LOW_PERMILLE);
    }

    long safeOffer() {
        return TideDuty.offer(stored(), reserve(), TidalParts.EFFICIENCY);
    }

    void enable(boolean charge) {
        if (!charge) recovery.reset();
        lungs.link(dispatcher, true);
        lungs.link(port, true);
        lungs.online(selected(), true);
        lease = LEASES.computeIfAbsent(lungs, active -> active.elect(dispatcher));
        if (lease == null || !dispatcher.equals(lease.controller)) throw new IllegalStateException("Lost tidal lease");
        if (backup) grid.arm(bank, !charge);
    }

    void offline() {
        recovery.reset();
        lungs.online(bank, false);
        if (branch != null) lungs.online(branchBank, false);
        lungs.link(port, false);
        lungs.link(dispatcher, false);
        lease = null;
    }

    /** Never replay a physical change on an ambiguous result. The unmatched pending transfer is retained. */
    Transfer transfer(TidalStructure site, boolean charge, long tick, long wireLimit) {
        if (selectedBranch && (site.branch == null || site.branch.sections != branch.sections))
            throw new IllegalStateException("Missing physical branch");
        MTEHatch hatch = charge ? site.input : site.output;
        IGregTechTileEntity host = hatch.getBaseMetaTileEntity();
        long voltage = charge ? host.getInputVoltage() : host.getOutputVoltage();
        long amps = charge ? host.getInputAmperage() : host.getOutputAmperage();
        long before = hatch.getEUVar();
        if (before < 0 || voltage != TidalParts.VOLTAGE || amps <= 0 || lease == null) {
            throw new IllegalStateException("Invalid GT endpoint");
        }
        // GT's input may be slightly over capacity after accepting a full packet. Its public reading is clamped.
        long endpoint = charge ? host.getStoredEU() : host.getEUCapacity() - before;
        if (endpoint <= 0) return null;
        long limit = Math.min(wireLimit, Math.min(endpoint, Math.multiplyExact(voltage, amps)));
        Flow flow = charge ? Flow.CHARGE : backup ? Flow.BLACK_START : Flow.SUPPLY;
        Transfer transfer = lungs.prepare(
            flow == Flow.BLACK_START ? null : lease,
            Math.incrementExact(grid.lastSequence()),
            tick,
            selected(),
            port,
            flow,
            voltage,
            amps,
            limit,
            limit);
        if (transfer == null) return null;
        // GT may mark its chunk dirty before mutating EU. A save from a callback inside the write must not
        // look like a completed older transfer. Only a verified endpoint and settled ledger get a positive stamp.
        TidalClaims.update(site, network, -transfer.sequence, true);
        long amount = transfer.offered;
        // increaseStoredEnergyUnits(false) does not check the whole write fits. The free-space cap above is essential.
        boolean accepted = amount == 0
            || (charge ? host.decreaseStoredEnergyUnits(amount, false) : host.increaseStoredEnergyUnits(amount, false));
        long expected = accepted ? amount : 0;
        if (!host.canAccessData() || host.getMetaTileEntity() != hatch
            || !hatch.isValid()
            || !site.world.blockExists(host.getXCoord(), host.getYCoord(), host.getZCoord())
            || site.world.getTileEntity(host.getXCoord(), host.getYCoord(), host.getZCoord()) != host
            || hatch.getEUVar() != (charge ? before - expected : before + expected)
            || !TidalClaims.matches(site, network, -transfer.sequence)
            || !grid.receipt(transfer.sequence, expected)) {
            throw new IllegalStateException("Uncertain tidal transfer " + network + "/" + transfer.sequence);
        }
        // The signed receipt, not the original offer, determines whether this tick counts toward a shift.
        Transfer receipt = grid.pending(selected());
        if (receipt == null || receipt.sequence != transfer.sequence || !grid.commit(transfer.sequence))
            throw new IllegalStateException("Missing tidal receipt " + network + "/" + transfer.sequence);
        TidalClaims.update(site, network, transfer.sequence, true);
        return receipt;
    }
}
