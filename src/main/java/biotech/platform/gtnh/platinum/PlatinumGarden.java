package biotech.platform.gtnh.platinum;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.platinum.PlatinumRecipes;
import biotech.content.gtnh.platinum.PlatinumRecipes.Delivery;
import biotech.content.plan.Era;
import biotech.core.campaign.Progression.Proof;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.industry.platinum.PairedLot.Status;
import biotech.integrations.personalspace.PersonalSpace;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;

/** Server-side, player-operated sorting only. No process runs here and no item is inferred from a receipt. */
public final class PlatinumGarden {

    private final MTEHatchInputBus source;
    private final MTEHatchOutputBus target;
    private final MTEHatchInput feed;
    private final MTEHatch receiver;

    private PlatinumGarden(World world, int x, int y, int z, EntityPlayer player, boolean colony) {
        source = port(world, x, y, z, player, ForgeDirection.WEST, MTEHatchInputBus.class);
        target = port(world, x, y, z, player, ForgeDirection.EAST, MTEHatchOutputBus.class);
        feed = port(world, x, y, z, player, ForgeDirection.NORTH, MTEHatchInput.class);
        receiver = colony ? port(world, x, y, z, player, ForgeDirection.SOUTH, MTEHatchInput.class)
            : port(world, x, y, z, player, ForgeDirection.SOUTH, MTEHatchOutput.class);
    }

    /** The caller resolves the team and its journal separately. Only a completed physical transfer returns true. */
    public static boolean interact(World world, int x, int y, int z, EntityPlayer player, boolean colony) {
        if (world == null || world.isRemote
            || !(player instanceof EntityPlayerMP)
            || player instanceof FakePlayer
            || player.worldObj != world
            || player.isDead
            || !InteractionAccess.editable(world, player, x, y, z)
            || player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) > 64) return false;
        ItemStack station = Works.stack(PlatinumRecipes.station(colony));
        if (station == null || world.getBlock(x, y, z) != Block.getBlockFromItem(station.getItem())
            || world.getBlockMetadata(x, y, z) != station.getItemDamage()) return false;
        // The four real inventories must be serialized together. There is no cross-chunk escrow.
        if ((x & 15) == 0 || (x & 15) == 15 || (z & 15) == 0 || (z & 15) == 15) {
            return notice(player, "chunk");
        }
        Delivery delivery = PlatinumRecipes.discover(colony);
        if (delivery.error != null) return notice(player, "recipe", delivery.error);
        String result;
        try {
            PlatinumGarden ports = new PlatinumGarden(world, x, y, z, player, colony);
            if (ports.source == null || ports.target == null || ports.feed == null || ports.receiver == null) {
                return notice(player, colony ? "layout_colony" : "layout_garden");
            }
            result = ports.transfer(delivery);
        } catch (RuntimeException | LinkageError failure) {
            LogManager.getLogger("biotech")
                .error("Platinum transfer rejected at {},{},{}", x, y, z, failure);
            return notice(player, "failed");
        }
        if (result != null) return notice(player, result);
        notice(player, colony ? "reserved" : "sorted");
        return true;
    }

    private static boolean notice(EntityPlayer player, String message, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("biotech.platinum." + message, args));
        return false;
    }

    /** Called only by Works after the four owned IV ports have confirmed a complete physical delivery. */
    public static void recordSite(World world, EntityPlayer player, FlytrapLedger ledger, UUID team) {
        if (!(world instanceof WorldServer) || world.isRemote
            || world.provider == null
            || world.provider.worldObj != world
            || world.captureBlockSnapshots
            || world.restoringBlockSnapshots
            || !(player instanceof EntityPlayerMP)
            || player.worldObj != world
            || player.dimension != world.provider.dimensionId
            || !player.isEntityAlive()
            || !player.capabilities.allowEdit
            || team == null
            || !team.equals(FlytrapTile.teamOf(player))
            || ledger == null
            || ledger != FlytrapLedger.get(world)
            || !ledger.available()
            || !team.equals(ledger.resolve(team))) return;
        // A newly started private world has its own clock. Date both observations on the same server timeline.
        WorldServer overworld = DimensionManager.getWorld(0);
        if (overworld == null || ledger != FlytrapLedger.get(overworld)) return;
        if (world == overworld) {
            // The active dimension-zero server is authoritative, even under a modded terrain provider.
            if (world.provider.dimensionId == 0 && !PersonalSpace.matches(world))
                deliveredAt(ledger, team, overworld.getTotalWorldTime(), false);
        } else if (PersonalSpace.matches(world)) {
            deliveredAt(ledger, team, overworld.getTotalWorldTime(), true);
        }
    }

    static void deliveredAt(FlytrapLedger ledger, UUID team, long tick, boolean personal) {
        Proof garden = ledger.evidence(team, Era.IV.goal);
        if (garden == null || !Era.IV.machine.equals(garden.source)
            || garden.at > tick
            || ledger.evidence(team, Era.IV.aside()) != null) return;
        Proof oldSite = ledger.evidence(team, "biotech:observation/garden_origin");
        if (oldSite == null) {
            if (!personal) ledger.gardenOrigin(team, UUID.randomUUID(), tick);
        } else if (personal && "minecraft:overworld".equals(oldSite.source)
            && garden.at <= oldSite.at
            && oldSite.at < tick) {
                ledger.aside(team, Era.IV, UUID.randomUUID(), tick);
            }
    }

    /** Reject network variants, controllers' filtered inputs, hidden access routes and foreign ownership. */
    public static <T extends MTEHatch> T port(World world, int cx, int y, int cz, EntityPlayer player,
        ForgeDirection side, Class<T> type) {
        int x = cx + side.offsetX;
        int z = cz + side.offsetZ;
        if (!InteractionAccess.editable(world, player, x, y, z)
            || world.getBlock(x, y, z) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (!(tile instanceof IGregTechTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != x
            || tile.yCoord != y
            || tile.zCoord != z) return null;
        IGregTechTileEntity base = (IGregTechTileEntity) tile;
        if (!HatchAccess.available(base) || base.getFrontFacing() != side
            || !player.getUniqueID()
                .equals(base.getOwnerUuid())
            || !base.isUseableByPlayer(player)
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != type)
            return null;
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) {
            if (base.hasCoverAtSide(face)) return null;
        }
        T port = type.cast(base.getMetaTileEntity());
        if (!port.isValid() || port.getBaseMetaTileEntity() != base
            || port.getMachineCraftingIcon() != null
            || (port instanceof MTEHatchInput && ((MTEHatchInput) port).mRecipeMap != null)
            || (port instanceof MTEHatchInputBus && ((MTEHatchInputBus) port).mRecipeMap != null)) return null;
        return port;
    }

    private String transfer(Delivery delivery) {
        BusPlan in = new BusPlan(source, i -> {
            ItemStack stack = source.getStackInSlot(i);
            return source.isValidSlot(i) && stack != null
                && source.getBaseMetaTileEntity()
                    .canExtractItem(i, stack, ForgeDirection.WEST.ordinal());
        });
        BusPlan out = new BusPlan(target, target::isValidSlot);
        Map<Resource, Long> available = new LinkedHashMap<>();
        int index = 0;
        for (Resource item : delivery.lot.items.keySet()) {
            available.put(item, in.count(delivery.item(index++)));
        }
        FluidStack requested = delivery.liquid();
        FluidStack original = snapshot(feed);
        FluidStack held = snapshot(receiver);
        if (held != null && !requested.isFluidEqual(held)) return "blocked";
        if (original != null && original.amount > 0 && requested.isFluidEqual(original)) {
            FluidStack preview = feed.getBaseMetaTileEntity()
                .drain(ForgeDirection.NORTH, requested, false);
            if (preview != null && requested.isFluidStackIdentical(preview)) {
                available.put(delivery.lot.liquid, (long) preview.amount);
            }
        }
        Status status = delivery.lot.check(available, receiver.getFluidAmount(), fill(requested, false));
        if (status == Status.RESERVED) return "occupied";
        if (status == Status.BLOCKED) return "blocked";
        if (status != Status.READY || original == null) return delivery.lot.reserve ? "need_colony" : "need_garden";
        index = 0;
        for (long amount : delivery.lot.items.values()) {
            ItemStack sample = delivery.item(index++);
            ItemStack lock = target.getLockedItem();
            if ((lock != null && !BusPlan.same(lock, sample))
                || !in.move(out, sample, Math.toIntExact(amount), i -> target.getStackSizeLimit(i, sample))) {
                return "blocked";
            }
        }
        boolean transferred = BusPlan.commitChecked(
            () -> unchanged(feed, original) && unchanged(receiver, held),
            () -> unchanged(feed, original) && unchanged(receiver, held),
            () -> transferFluid(requested, original, held, in, out),
            in,
            out);
        return transferred ? null : "failed";
    }

    private boolean transferFluid(FluidStack requested, FluidStack original, FluidStack held, BusPlan in, BusPlan out) {
        boolean committed = false;
        try {
            FluidStack moved = feed.getBaseMetaTileEntity()
                .drain(ForgeDirection.NORTH, requested, true);
            if (moved == null || !requested.isFluidStackIdentical(moved)
                || !unchanged(receiver, held)
                || fill(moved, true) != requested.amount) return false;
            committed = in.matches(true) && out.matches(true)
                && contents(feed, requested, original.amount - requested.amount)
                && contents(receiver, requested, (held == null ? 0 : held.amount) + requested.amount);
            return committed;
        } finally {
            if (!committed) {
                // A failed receiver withdrawal must never be followed by a second issuance at the source.
                restore(receiver, held);
                restore(feed, original);
            }
        }
    }

    private int fill(FluidStack fluid, boolean commit) {
        if (receiver instanceof MTEHatchOutput) {
            MTEHatchOutput output = (MTEHatchOutput) receiver;
            return output.canStoreFluid(fluid) ? output.fill(fluid, commit) : 0;
        }
        return receiver.getBaseMetaTileEntity()
            .fill(ForgeDirection.SOUTH, fluid, commit);
    }

    private static FluidStack snapshot(MTEHatch hatch) {
        return hatch.getFluid() == null ? null
            : hatch.getFluid()
                .copy();
    }

    private static boolean unchanged(MTEHatch hatch, FluidStack expected) {
        return expected == null ? hatch.getFluid() == null : expected.isFluidStackIdentical(hatch.getFluid());
    }

    private static boolean contents(MTEHatch hatch, FluidStack type, int amount) {
        return hatch.getFluidAmount() == amount && (amount == 0 || type.isFluidEqual(hatch.getFluid()));
    }

    private static void restore(MTEHatch hatch, FluidStack before) {
        if (unchanged(hatch, before)) return;
        hatch.setFillableStack(before == null ? null : before.copy());
        hatch.markDirty();
        if (!unchanged(hatch, before)) throw new IllegalStateException("Fluid reversal rejected");
    }
}
