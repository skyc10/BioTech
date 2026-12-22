package biotech.core.planet;

import java.util.Collections;
import java.util.Objects;
import java.util.UUID;

import biotech.core.campaign.ProjectGate.Site;
import biotech.core.industry.IndustryLedger;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Resource;

/**
 * A server-owned fruit converter. Only physical fruit in the local ledger may be spent. A mirror forecast
 * supplies neither stock nor permission. Save the two output buffers together with the ledger's shipment receipts.
 */
public final class CoronaFall {

    public static final int VERSION = 1;
    public static final String MACHINE = "biotech:corona_fall";
    public static final String POWER = "biotech:fruit_power";
    public static final String MATERIAL = "biotech:fruit_material";

    public final UUID team;
    public final Resource fruit;
    public final Resource material;
    private final long voltage;
    private final long energyPerFruit;
    private final long materialPerFruit;
    private final long energyCapacity;
    private final long materialCapacity;
    private long energy;
    private long recovered;
    private long transfers;

    /** No platform voltage, fuel value, disassembly yield or buffer size is assumed. */
    public CoronaFall(UUID team, long voltage, String fruit, String material, long energyPerFruit,
        long materialPerFruit, long energyCapacity, long materialCapacity) {
        this.team = Objects.requireNonNull(team);
        this.fruit = ProcessRoute.item(fruit);
        this.material = ProcessRoute.item(material);
        if (fruit.equals(material) || GoldenRealm.isReconstructed(fruit)
            || GoldenRealm.isReconstructed(material)
            || voltage < 1
            || energyPerFruit < 1
            || materialPerFruit < 1
            || energyCapacity < 0
            || materialCapacity < 0) {
            throw new IllegalArgumentException("Invalid stellar fruit mapping");
        }
        this.voltage = voltage;
        this.energyPerFruit = energyPerFruit;
        this.materialPerFruit = materialPerFruit;
        this.energyCapacity = energyCapacity;
        this.materialCapacity = materialCapacity;
    }

    /** This passive generator needs a valid machine and output, but does not draw its own prospective generation. */
    public Result use(IndustryLedger ledger, Site site, UUID receipt, String mode, long count) {
        if (site == null || !team.equals(site.team) || !site.authorized) return Result.DENIED;
        if (!site.loaded) return Result.OFFLINE;
        if (!MACHINE.equals(site.machine) || !site.formed || count <= 0) return Result.NOT_ALLOWED;
        if (site.voltage < voltage) return Result.VOLTAGE;
        if (!site.outputReady) return Result.OUTPUT_BLOCKED;
        boolean burn = POWER.equals(mode);
        if (!burn && !MATERIAL.equals(mode)) return Result.NOT_ALLOWED;
        long room = burn ? energyCapacity - energy : materialCapacity - recovered;
        long rate = burn ? energyPerFruit : materialPerFruit;
        // Check before multiplying, so neither branch can lose its fruit to an unrepresentable result.
        if (count > room / rate) return Result.OUTPUT_BLOCKED;
        Result debit = ledger.ship(receipt, Collections.singletonMap(fruit, count), true);
        if (debit == Result.OK) {
            if (burn) energy += count * rate;
            else recovered += count * rate;
        }
        return debit;
    }

    public long energy() {
        return energy;
    }

    public long materials() {
        return recovered;
    }

    public long transfers() {
        return transfers;
    }

    /** Record only successful local transfers. Repeating the same observation cannot drain another partial lot. */
    public boolean transfer(long sequence, String mode, long before, long accepted) {
        if (sequence <= 0 || sequence - 1 != transfers || accepted <= 0 || accepted > before) return false;
        if (POWER.equals(mode) && energy == before) energy -= accepted;
        else if (MATERIAL.equals(mode) && recovered == before) recovered -= accepted;
        else return false;
        transfers = sequence;
        return true;
    }

    /** Load into a fresh verified definition. A changed product mapping cannot reinterpret outstanding stock. */
    public CoronaFall restore(int version, UUID owner, String fruitId, String materialId, long power, long stock,
        long sequence) {
        if (version != VERSION || !team.equals(owner)
            || !fruit.id.equals(fruitId)
            || !material.id.equals(materialId)
            || power < 0
            || power > energyCapacity
            || stock < 0
            || stock > materialCapacity
            || sequence < 0) {
            throw new IllegalArgumentException("Unrecognized stellar buffers");
        }
        CoronaFall copy = new CoronaFall(
            team,
            voltage,
            fruitId,
            materialId,
            energyPerFruit,
            materialPerFruit,
            energyCapacity,
            materialCapacity);
        copy.energy = power;
        copy.recovered = stock;
        copy.transfers = sequence;
        return copy;
    }
}
