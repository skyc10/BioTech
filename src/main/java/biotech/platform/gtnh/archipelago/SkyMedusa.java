package biotech.platform.gtnh.archipelago;

import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.archipelago.MedusaRecipes;
import biotech.content.gtnh.archipelago.ReefRecipes;
import biotech.core.industry.archipelago.MedusaPool;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.util.GTUtility;

/** One local, owner-operated sorting arm. The two ghost selectors authorize only the attached physical queues. */
public final class SkyMedusa {

    private static boolean registered, busy;
    private final WorldServer world;
    private final int x, y, z;
    private final EntityPlayerMP owner;
    private final UUID team;
    private final FlytrapLedger ledger;
    private MTEHatchInputBus ordinary, urgent, receiver;
    private MedusaPool turn;
    private ItemStack rod;

    private SkyMedusa(WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team, FlytrapLedger ledger) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.owner = owner;
        this.team = team;
        this.ledger = ledger;
    }

    public static void register() {
        if (registered) return;
        MinecraftForge.EVENT_BUS.register(MedusaTurns.INSTANCE);
        registered = true;
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!MedusaRecipes.STATION.equals(name)) return false;
        if (busy || !(world instanceof WorldServer) || world.isRemote || !(player instanceof EntityPlayerMP))
            return true;
        busy = true;
        try {
            SkyMedusa station = new SkyMedusa((WorldServer) world, x, y, z, (EntityPlayerMP) player, team, ledger);
            String result;
            try {
                result = station.use();
            } catch (RuntimeException failure) {
                LogManager.getLogger("biotech")
                    .error("Medusa stopped at {},{},{}", x, y, z, failure);
                result = "review";
            }
            player.addChatMessage(new ChatComponentTranslation("biotech.medusa." + result));
            return true;
        } finally {
            busy = false;
        }
    }

    private boolean accessible() {
        return TwinPearls.allowed("biotech:" + MedusaRecipes.STATION, world, x, y, z, owner, team, ledger);
    }

    private MTEHatchInputBus input(ForgeDirection face) {
        if (face == NORTH) {
            if (!TwinPearls.allowed("biotech:" + ReefRecipes.STATION, world, x, y, z + 2, owner, team, ledger))
                return null;
            return ArtisanReef.ownedInput(world, owner, x, y, z + 2, NORTH);
        }
        return ArtisanReef.ownedInput(world, owner, x, y, z, face);
    }

    private static boolean selected(MTEHatchInputBus bus, int number) {
        ItemStack ghost = bus.getStackInSlot(bus.getCircuitSlot());
        return ghost != null && ghost.stackSize == 0
            && ItemStack.areItemStacksEqual(ghost, GTUtility.getIntegratedCircuit(number));
    }

    private boolean authorized() {
        return selected(ordinary, 1) && selected(urgent, 2);
    }

    private boolean extractable() {
        return ArtisanReef.extractable(ordinary, rod, WEST) && ArtisanReef.extractable(urgent, rod, EAST)
            && ArtisanReef.extractable(receiver, rod, NORTH);
    }

    private String use() {
        if (!accessible()) return "denied";
        ItemStack held = owner.getHeldItem();
        if (held != null && held.getItem() != Items.paper) return "layout";
        if ((x & 15) == 0 || (x & 15) == 15 || (z & 15) > 13) return "chunk";
        ordinary = input(WEST);
        urgent = input(EAST);
        receiver = input(NORTH);
        if (ordinary == null || urgent == null
            || receiver == null
            || ordinary == urgent
            || ordinary == receiver
            || urgent == receiver) return "layout";
        if (!registered || (turn = MedusaTurns.INSTANCE.current(receiver)) == null) return "turn";
        if (!authorized()) return "selector";
        rod = ReefRecipes.rods(1);
        if (rod == null || rod.stackSize != 1 || rod.hasTagCompound() || !extractable()) return "blocked";
        MedusaTransfer transfer = new MedusaTransfer(
            turn,
            new BusPlan(ordinary, ordinary::isValidSlot),
            new BusPlan(urgent, urgent::isValidSlot),
            new BusPlan(receiver, receiver::isValidSlot),
            rod,
            authorized());
        boolean preview = held != null;
        if (preview) {
            owner.addChatMessage(
                new ChatComponentTranslation(
                    "biotech.medusa.counts",
                    transfer.plan.ordinary,
                    transfer.plan.urgent,
                    turn.ordinaryDue));
        }
        int amount = transfer.plan.amount;
        if (amount == 0) return transfer.status();
        ItemStack load = rod.copy();
        load.stackSize = amount;
        int seat = seat(load);
        if (seat < 0) return "blocked";
        if (preview) return "next_" + transfer.status();
        return transfer.send(
            i -> i == seat ? receiver.getStackSizeLimit(i, load) : 0,
            () -> connected() && seat(load) == seat,
            this::connected,
            next -> MedusaTurns.INSTANCE.sent(receiver, turn, next));
    }

    /** Merge into one existing reserve stack so the GT single-stack filter stays authoritative. */
    private int seat(ItemStack load) {
        for (int i = 0; i < receiver.getSizeInventory(); i++) {
            if (!receiver.isValidSlot(i)) continue;
            ItemStack stack = receiver.getStackInSlot(i);
            if (stack != null && stack.isItemEqual(load)
                && !stack.hasTagCompound()
                && receiver.getStackSizeLimit(i, load) - stack.stackSize >= load.stackSize
                && receiver.getBaseMetaTileEntity()
                    .canInsertItem(i, load, NORTH.ordinal()))
                return i;
        }
        return -1;
    }

    private boolean connected() {
        return accessible() && owner.getHeldItem() == null
            && input(WEST) == ordinary
            && input(EAST) == urgent
            && input(NORTH) == receiver
            && authorized()
            && extractable()
            && MedusaTurns.INSTANCE.current(receiver) == turn;
    }
}
