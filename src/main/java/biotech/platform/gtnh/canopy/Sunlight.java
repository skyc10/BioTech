package biotech.platform.gtnh.canopy;

import static biotech.platform.gtnh.canopy.CanopyStation.message;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.WorldServer;

import biotech.content.gtnh.EdenCrop;
import biotech.content.plan.CanopyPlan;
import biotech.platform.gtnh.machine.AttendedJob.Step;
import biotech.platform.gtnh.machine.ShiftManager;
import gregtech.api.enums.TierEU;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;

/** Natural sky is sampled at the mirrors, never at the farm's lamps. The GT hatch owns every accepted EU. */
final class Sunlight {

    private static final Map<WorldServer, Sunlight> FRAMES = new WeakHashMap<>();
    private final Set<ChunkPosition> used = new HashSet<>();
    private long tick = -1;

    private Sunlight() {}

    /** A second player or a replaced controller cannot spend the same exposure twice in one world tick. */
    private boolean claim(CanopyStation site) {
        long now = site.world.getTotalWorldTime();
        if (now < tick || now < 0) return false;
        if (now != tick) {
            used.clear();
            tick = now;
        }
        return used.add(new ChunkPosition(site.x, site.y, site.z));
    }

    /** A shift follows the original GT tile and hatch, never a saved EU balance or a future packet. */
    static final class Link {

        private final MTEHatchEnergy hatch;
        private final IGregTechTileEntity base;
        private final long voltage;

        private Link(MTEHatchEnergy hatch) {
            this.hatch = hatch;
            base = hatch.getBaseMetaTileEntity();
            voltage = base.getInputVoltage();
        }

        private boolean matches(MTEHatchEnergy current) {
            return current == hatch && current.getBaseMetaTileEntity() == base && base.getInputVoltage() == voltage;
        }
    }

    static Link inspect(CanopyStation site) {
        if (site.world.provider.dimensionId != 0 || site.world.provider.hasNoSky) return null;
        MTEHatchEnergy hatch = receiver(site);
        return hatch == null || exposure(site) < 0 ? null : new Link(hatch);
    }

    /** Only the manual button renders this reply. The shift counts committed packets, including partial top-ups. */
    static final class Result {

        final Step step;
        private final String key;
        private final Object[] args;

        private Result(Step step, String key, Object... args) {
            this.step = step;
            this.key = key;
            this.args = args;
        }

        ChatComponentTranslation chat() {
            return message(key, args);
        }
    }

    static Result charge(CanopyStation site, Link link) {
        if (site.owner.getHeldItem() != null) return new Result(Step.WAIT, "array");
        // Check the whole installation even when waiting for sunshine or for Eden to use its stored charge.
        MTEHatchEnergy hatch = receiver(site);
        if (hatch == null) return new Result(Step.STOP, "port");
        boolean attended = link != null;
        if (link == null) link = new Link(hatch);
        else if (!link.matches(hatch)) return new Result(Step.STOP, "changed");
        int mask = exposure(site);
        if (mask < 0) return new Result(Step.STOP, "mirror");
        if (!clearDay(site.world)) return new Result(Step.WAIT, "weather");
        if (mask == 0) return new Result(Step.WAIT, "shade");
        long before = hatch.getEUVar();
        if (before < 0) return new Result(Step.STOP, "review");
        if (before >= EdenCrop.EU_PER_BED) return new Result(Step.WAIT, "ready");
        long amount = CanopyPlan.offer(mask, before, EdenCrop.EU_PER_BED);
        IGregTechTileEntity base = link.base;
        if (amount <= 0 || !site.current()
            || site.owner.getHeldItem() != null
            || exposure(site) != mask
            || !clearDay(site.world)
            || !link.matches(receiver(site))
            || !base.canAccessData()
            || base.getMetaTileEntity() != hatch
            || base.getInputVoltage() < amount
            || base.getEUCapacity() - before < amount
            || hatch.getEUVar() != before) return new Result(Step.STOP, "changed");
        if (!FRAMES.computeIfAbsent(site.world, unused -> new Sunlight())
            .claim(site)) return new Result(Step.WAIT, "wait");
        // Respect sided packet acceptance and GT's per-tick amperage. Never retry an uncertain credit.
        if (attended && !ShiftManager.current(site.world, site.x, site.y, site.z, site.owner))
            return new Result(Step.STOP, "changed");
        long amps;
        try {
            amps = base.injectEnergyUnits(WEST, amount, 1);
        } finally {
            base.markDirty();
        }
        if (!link.matches(receiver(site))) return new Result(Step.STOP, "review");
        if (amps == 0 && hatch.getEUVar() == before) return new Result(Step.WAIT, "wait");
        if (amps != 1 || hatch.getEUVar() != before + amount) return new Result(Step.STOP, "review");
        return new Result(Step.SENT, "charge", Integer.bitCount(mask), amount, before + amount, EdenCrop.EU_PER_BED);
    }

    private static boolean clearDay(WorldServer world) {
        return world.provider.dimensionId == 0 && !world.provider.hasNoSky
            && world.isDaytime()
            && !world.isRaining()
            && !world.isThundering();
    }

    private static MTEHatchEnergy receiver(CanopyStation site) {
        if (!site.part(1, 1, 0, "eden") || !site.part(1, 1, -1, "solar_field")) return null;
        MTEHatchEnergy hatch = site.port(1, WEST, MTEHatchEnergy.class);
        if (hatch == null) return null;
        IGregTechTileEntity base = hatch.getBaseMetaTileEntity();
        return base.getInputVoltage() >= TierEU.HV && base.getInputAmperage() == 2 ? hatch : null;
    }

    private static int exposure(CanopyStation site) {
        int mask = 0;
        for (int i = 0; i < CanopyPlan.PETALS; i++) {
            int dx = CanopyPlan.east(i), dz = CanopyPlan.south(i);
            if (!site.part(dx, 0, dz, CanopyPlan.mirror(i))) return -1;
            int x = (site.x + dx) & 15, z = (site.z + dz) & 15;
            if (site.chunk.canBlockSeeTheSky(x, site.y + 1, z)
                && site.chunk.getSavedLightValue(EnumSkyBlock.Sky, x, site.y + 1, z) == 15) mask |= 1 << i;
        }
        return mask;
    }
}
