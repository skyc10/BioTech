package biotech.platform.gtnh.machine;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.BiConsumer;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElementCheckOnly;
import com.gtnewhorizon.structurelib.structure.StructureUtility;

import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Cell;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.FlytrapShape.Role;
import biotech.platform.gtnh.FlytrapTile;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchMaintenance;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.common.config.MachineStats;

/** Server-thread view of the five local GT ports. A new inspection never mutates the previous one or the world. */
public final class FlytrapStructure {

    public final String error;
    private final Ports ports;

    private FlytrapStructure(String error, Ports ports) {
        this.error = error;
        this.ports = ports;
    }

    public static FlytrapStructure inspect(World world, int x, int y, int z, ForgeDirection front, Block frame,
        Block glass, Block stem, Block controller) {
        if (world == null || world.isRemote) return failure("SERVER_ONLY", Role.CONTROLLER, x, y, z);
        if (front == null || front == ForgeDirection.UNKNOWN || front.offsetY != 0) {
            return failure("HORIZONTAL", Role.CONTROLLER, x, y, z);
        }
        if (!world.blockExists(x, y, z)) return failure("UNLOADED", Role.CONTROLLER, x, y, z);
        TileEntity owner = world.getTileEntity(x, y, z);
        if (!(owner instanceof FlytrapTile) || owner.isInvalid()) return failure("EXPECTED", Role.CONTROLLER, x, y, z);

        Ports ports = new Ports(world, (FlytrapTile) owner);
        Map<Role, IStructureElement<Ports>> checks = new EnumMap<>(Role.class);
        checks.put(Role.AIR, StructureUtility.isAir());
        checks.put(Role.FRAME, StructureUtility.ofBlock(frame, 0));
        checks.put(Role.GLASS, StructureUtility.ofBlock(glass, 0));
        checks.put(Role.STEM, StructureUtility.ofBlock(stem, 0));
        checks.put(Role.CONTROLLER, StructureUtility.ofBlockAnyMeta(controller));
        checks.put(Role.INPUT, hatch(MTEHatchInputBus.class, (p, h) -> p.input = h));
        checks.put(Role.LEAF, hatch(MTEHatchInputBus.class, (p, h) -> p.leaves = h));
        checks.put(Role.OUTPUT, hatch(MTEHatchOutputBus.class, (p, h) -> p.output = h));
        checks.put(Role.ENERGY, hatch(MTEHatchEnergy.class, (p, h) -> p.energy = h));
        checks.put(Role.MAINTENANCE, hatch(MTEHatchMaintenance.class, (p, h) -> p.maintenance = h));

        Cell fault = FlytrapShape.firstMismatch(Facing.valueOf(front.name()), cell -> {
            int wx = x + cell.dx;
            int wy = y + cell.dy;
            int wz = z + cell.dz;
            ports.include(wx, wz);
            return world.blockExists(wx, wy, wz) && checks.get(cell.role)
                .check(ports, world, wx, wy, wz);
        });
        if (fault == null) return new FlytrapStructure(null, ports);
        int wx = x + fault.dx;
        int wy = y + fault.dy;
        int wz = z + fault.dz;
        return failure(world.blockExists(wx, wy, wz) ? "EXPECTED" : "UNLOADED", fault.role, wx, wy, wz);
    }

    private static FlytrapStructure failure(String reason, Role role, int x, int y, int z) {
        return new FlytrapStructure(reason + " " + role.symbol + " " + role + " @ " + x + "," + y + "," + z, null);
    }

    private static <H extends MTEHatch> IStructureElementCheckOnly<Ports> hatch(Class<H> expected,
        BiConsumer<Ports, H> bind) {
        return (ports, world, x, y, z) -> {
            H hatch = port(world.getTileEntity(x, y, z), expected);
            if (hatch == null || !ports.owner.acceptsHatch(
                hatch.getBaseMetaTileEntity()
                    .getOwnerUuid()))
                return false;
            bind.accept(ports, hatch);
            return true;
        };
    }

    private static <H extends MTEHatch> H port(TileEntity tile, Class<H> expected) {
        if (!(tile instanceof IGregTechTileEntity) || tile.isInvalid()) return null;
        IGregTechTileEntity base = (IGregTechTileEntity) tile;
        if (!HatchAccess.available(base)) return null;
        IMetaTileEntity meta = base.getMetaTileEntity();
        // ME, compressed, steam and debug subclasses do not have the ordinary local inventory contract.
        if (meta == null || meta.getClass() != expected || meta.getBaseMetaTileEntity() != base) return null;
        if (meta instanceof MTEHatchMaintenance && ((MTEHatchMaintenance) meta).mAuto) return null;
        H hatch = expected.cast(meta);
        return hatch.isValid() && hatch.getMachineCraftingIcon() == null ? hatch : null;
    }

    public static boolean matchesHatch(TileEntity tile, Role role) {
        if (role == null) return false;
        switch (role) {
            case INPUT:
            case LEAF:
                return port(tile, MTEHatchInputBus.class) != null;
            case OUTPUT:
                return port(tile, MTEHatchOutputBus.class) != null;
            case ENERGY:
                return port(tile, MTEHatchEnergy.class) != null;
            case MAINTENANCE:
                return port(tile, MTEHatchMaintenance.class) != null;
            default:
                return false;
        }
    }

    /** Cheap reference check between full inspections. Never fetch a tile from an unloaded chunk. */
    public boolean live() {
        if (ports == null) return false;
        TileEntity owner = ports.owner;
        World world = ports.world;
        // A corner chunk may contain only frames and air, so checking the six tiles alone misses unloads.
        return !owner.isInvalid() && owner.getWorldObj() == world
            && world.checkChunksExist(ports.minX, owner.yCoord, ports.minZ, ports.maxX, owner.yCoord, ports.maxZ)
            && world.blockExists(owner.xCoord, owner.yCoord, owner.zCoord)
            && world.getTileEntity(owner.xCoord, owner.yCoord, owner.zCoord) == owner
            && current(ports.input)
            && current(ports.leaves)
            && current(ports.output)
            && current(ports.energy)
            && current(ports.maintenance);
    }

    private boolean current(MTEHatch hatch) {
        if (!hatch.isValid()) return false;
        IGregTechTileEntity base = hatch.getBaseMetaTileEntity();
        return HatchAccess.available(base) && base.getWorld() == ports.world
            && base.getMetaTileEntity() == hatch
            && hatch.getMachineCraftingIcon() == null
            && ports.owner.acceptsHatch(base.getOwnerUuid())
            && ports.world.blockExists(base.getXCoord(), base.getYCoord(), base.getZCoord())
            && ports.world.getTileEntity(base.getXCoord(), base.getYCoord(), base.getZCoord()) == base;
    }

    /** New child controllers may adopt only empty physical storage. Never clear or copy any real item here. */
    public boolean emptyBuses() {
        if (!live()) return false;
        for (MTEHatch port : new MTEHatch[] { ports.input, ports.leaves, ports.output }) {
            for (int i = 0; i < port.getSizeInventory(); ++i) {
                if (port.isValidSlot(i) && port.getStackInSlot(i) != null) return false;
            }
        }
        return true;
    }

    public int countInput(ItemStack sample) {
        return live() ? LocalBuses.count(ports.input, sample) : 0;
    }

    public int countLeaves(ItemStack sample) {
        return live() ? LocalBuses.count(ports.leaves, sample) : 0;
    }

    /** Counts are physical items. A missing leaf mapping is valid only when no additives are requested. */
    public boolean consume(ItemStack input, int units, ItemStack leaf, int additives) {
        return live() && LocalBuses.consume(ports.input, input, units, ports.leaves, leaf, additives);
    }

    public boolean fits(ItemStack sample, int maximum) {
        return live() && maximum >= 0 && LocalBuses.insert(ports.output, sample, maximum, true) == maximum;
    }

    /** The caller subtracts only this return value from the already rolled balance. */
    public int deliver(ItemStack sample, int count) {
        return live() ? LocalBuses.insert(ports.output, sample, count, false) : 0;
    }

    public long voltage() {
        return live() ? ports.energy.getBaseMetaTileEntity()
            .getInputVoltage() : 0;
    }

    public long powerLimit() {
        if (!live()) return 0;
        IGregTechTileEntity energy = ports.energy.getBaseMetaTileEntity();
        return energy.getInputVoltage() * energy.getInputAmperage();
    }

    public boolean hasPower(long power) {
        return power > 0 && power <= powerLimit()
            && ports.energy.getBaseMetaTileEntity()
                .getStoredEU() >= power;
    }

    /** A failed tick takes no EU. Recipe tier must also be checked against voltage before starting the batch. */
    public boolean drain(long power) {
        return hasPower(power) && ports.energy.getBaseMetaTileEntity()
            .decreaseStoredEnergyUnits(power, false);
    }

    /** Prepare the local inputs and consume the tool flags in GT's maintenance display order. */
    public int service(int priorMask) {
        if (!live()) return priorMask;
        releaseStaleFilter(ports.input);
        releaseStaleFilter(ports.leaves);
        MTEHatchMaintenance hatch = ports.maintenance;
        int repaired = (hatch.mWrench ? 1 : 0) | (hatch.mScrewdriver ? 2 : 0)
            | (hatch.mSoftMallet ? 4 : 0)
            | (hatch.mHardHammer ? 8 : 0)
            | (hatch.mSolderingTool ? 16 : 0)
            | (hatch.mCrowbar ? 32 : 0);
        if (repaired != 0) {
            hatch.mWrench = hatch.mScrewdriver = hatch.mSoftMallet = false;
            hatch.mHardHammer = hatch.mSolderingTool = hatch.mCrowbar = false;
            hatch.markDirty();
        }
        return MachineStats.machines.disableMaintenanceChecks ? 63 : priorMask | repaired;
    }

    private static void releaseStaleFilter(MTEHatchInputBus bus) {
        // GT persists the previous controller's recipe map even after detachment. Such a map can reject automatic
        // leaf delivery. Preserve the player's filter settings and leave buses claimed by another GT controller alone.
        if (bus.mRecipeMap != null && bus.getMachineCraftingIcon() == null) {
            bus.mRecipeMap = null;
            bus.markDirty();
        }
    }

    private static final class Ports {

        private final World world;
        private final FlytrapTile owner;
        private int minX;
        private int minZ;
        private int maxX;
        private int maxZ;
        private MTEHatchInputBus input;
        private MTEHatchInputBus leaves;
        private MTEHatchOutputBus output;
        private MTEHatchEnergy energy;
        private MTEHatchMaintenance maintenance;

        private Ports(World world, FlytrapTile owner) {
            this.world = world;
            this.owner = owner;
            minX = maxX = owner.xCoord;
            minZ = maxZ = owner.zCoord;
        }

        private void include(int x, int z) {
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
        }
    }
}
