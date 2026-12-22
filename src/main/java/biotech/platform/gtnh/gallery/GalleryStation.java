package biotech.platform.gtnh.gallery;

import static net.minecraftforge.common.util.ForgeDirection.DOWN;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.gallery.GalleryParts;
import biotech.content.gtnh.gallery.GalleryRecipe;
import biotech.content.plan.Era;
import biotech.core.campaign.Progression.Proof;
import biotech.core.industry.AttendedShift;
import biotech.core.industry.gallery.GallerySpan.Cell;
import biotech.core.industry.gallery.GallerySpan.Part;
import biotech.core.industry.gallery.GalleryTransfer;
import biotech.core.industry.gallery.GalleryTransfer.Phase;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.gallery.GalleryWatch.State;
import biotech.platform.gtnh.machine.AttendedJob;
import biotech.platform.gtnh.machine.AttendedJob.Step;
import biotech.platform.gtnh.machine.ShiftManager;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEBasicTank;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.util.GTUtility;

/** Only moves an existing charge. GT owns the nitric cell, energy, progress, empty cell and product. */
public final class GalleryStation implements GalleryTransfer.Ports {

    private static boolean busy;

    private final WorldServer world;
    private final int x, y, z;
    private final EntityPlayerMP owner;
    private final NetHandlerPlayServer connection;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final ItemStack hand;
    private final GalleryMount mount;
    private final boolean supply;
    private GalleryWatch watch;
    private GalleryRecipe recipe;
    private MTEHatchInput source;
    private MTEBasicTank destination;
    private FluidStack original;
    private FluidStack moved;
    private FluidStack stock;

    private GalleryStation(WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team,
        FlytrapLedger ledger) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.owner = owner;
        connection = owner.playerNetServerHandler;
        this.team = team;
        this.ledger = ledger;
        hand = ItemStack.copyItemStack(owner.getHeldItem());
        supply = hand != null;
        mount = new GalleryMount(world, owner, x, y, z);
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        if (!GalleryParts.KEY.equals(name)) return false;
        if (busy || !InteractionAccess.online(world, actor)) return true;
        busy = true;
        try {
            GalleryStation visit = new GalleryStation(
                (WorldServer) world,
                x,
                y,
                z,
                (EntityPlayerMP) actor,
                team,
                ledger);
            ChatComponentTranslation result = visit.use();
            if (visit.connected()) actor.addChatMessage(result);
        } catch (RuntimeException | LinkageError failure) {
            LogManager.getLogger("biotech")
                .error("Gallery transfer stopped at {},{},{}. Inspect tanks.", x, y, z, failure);
            actor.addChatMessage(text("review"));
        } finally {
            busy = false;
        }
        return true;
    }

    private static ChatComponentTranslation text(String key, Object... args) {
        return new ChatComponentTranslation("biotech.gallery." + key, args);
    }

    /** A torch approves only the return-to-buffer leg. Commissioning never even simulates a drain. */
    public static AttendedJob prepare(String name, WorldServer world, int x, int y, int z, EntityPlayerMP owner,
        UUID team, FlytrapLedger ledger) {
        if (busy || !GalleryParts.KEY.equals(name) || !InteractionAccess.online(world, owner)) return null;
        busy = true;
        try {
            GalleryStation first = new GalleryStation(world, x, y, z, owner, team, ledger);
            GalleryWatch approved = first.bind();
            if (approved == null) return null;
            return () -> {
                if (busy || !InteractionAccess.online(world, owner) || owner.getHeldItem() != null) return Step.STOP;
                busy = true;
                try {
                    return new GalleryStation(world, x, y, z, owner, team, ledger).attempt(approved);
                } finally {
                    busy = false;
                }
            };
        } finally {
            busy = false;
        }
    }

    private GalleryWatch bind() {
        if (hand == null || !new ItemStack(Blocks.redstone_torch).isItemEqual(hand)
            || hand.hasTagCompound()
            || hand.stackSize < 1
            || hand.stackSize > Math.min(AttendedShift.MAX_REQUEST, hand.getMaxStackSize())) return null;
        ChatComponentTranslation issue = inspect(true);
        if (issue != null) {
            if (connected()) owner.addChatMessage(issue);
            return null;
        }
        FluidStack acid = recipe.acid();
        GalleryWatch approved = new GalleryWatch(mount.endpoints(), acid.getFluid(), recipe.volume);
        if (storage(approved) == State.INVALID || !allowed() || !confirmed()) return null;
        owner.addChatMessage(text("watch.open", recipe.volume));
        return approved;
    }

    private Step attempt(GalleryWatch approved) {
        watch = approved;
        if (supply || !current() || inspect(false) != null) return Step.STOP;
        State state = storage(approved);
        if (!allowed() || !confirmed() || !current()) return Step.STOP;
        if (state == State.WAIT) return Step.WAIT;
        return state == State.READY && transfer() == null ? Step.SENT : Step.STOP;
    }

    private State storage(GalleryWatch approved) {
        FluidStack acid = recipe.acid();
        if (acid.tag != null || acid.amount != recipe.volume
            || !approved.matches(mount.endpoints(), acid.getFluid(), recipe.volume)) return State.INVALID;
        State state = approved.stock(
            approved.amount(original),
            source.getCapacity(),
            approved.amount(destination.getFillableStack()),
            destination.getCapacity());
        if (state == State.INVALID && connected()) owner.addChatMessage(text("watch.stock", recipe.volume));
        return state;
    }

    private boolean current() {
        return watch == null || !supply && ShiftManager.current(world, x, y, z, owner);
    }

    private ChatComponentTranslation inspect(boolean commissioning) {
        if (!allowed()) return text("denied");
        if (!confirmed()) return text("unlock");
        boolean feed = !commissioning && supply;
        if (feed && (!new ItemStack(Items.stick).isItemEqual(hand) || hand.hasTagCompound()
            || hand.stackSize < 1
            || hand.stackSize > hand.getMaxStackSize())) return text("watch.hand");
        if (!mount.check()) {
            Cell cell = mount.fault;
            if (cell == null) return text("chunk");
            String fault = cell.part == Part.AISLE ? "aisle" : cell.part == Part.MIXER ? "mixer" : "layout";
            return text(fault, x + cell.x, y + cell.y, z + cell.z);
        }

        recipe = GalleryRecipe.discover();
        if (recipe == null) return text("recipe");
        source = mount.tank(feed ? Part.BUFFER : Part.RETURN);
        destination = feed ? mount.mixer() : mount.tank(Part.BUFFER);
        original = snapshot(source);
        return null;
    }

    private ChatComponentTranslation use() {
        ChatComponentTranslation issue = inspect(false);
        if (issue == null) issue = transfer();
        if (issue != null) return issue;
        return supply ? text("sent", recipe.volume, recipe.output) : text("saved", recipe.volume);
    }

    /** The same preflight, exact tank transfer and rollback for a click and one attended attempt. */
    private ChatComponentTranslation transfer() {
        if (original == null || !recipe.acid()
            .isFluidStackIdentical(original) || original.amount > source.getCapacity())
            return text(supply ? "buffer" : "return", recipe.volume);
        if (destination.getFillableStack() != null || destination.getCapacity() < recipe.volume)
            return text(supply ? "busy" : "occupied");
        if (supply) {
            stock = snapshot(mount.tank(Part.RECEIVER));
            String issue = mixerIssue();
            if ("power".equals(issue)) return text(issue, recipe.energy);
            if ("circuit".equals(issue)) return text(issue, GalleryRecipe.CIRCUIT);
            if ("space".equals(issue)) return text(issue, recipe.output);
            if (issue != null) return text(issue);
        }
        FluidStack preview = source.getBaseMetaTileEntity()
            .drain(outward(), original.copy(), false);
        if (preview == null || !original.isFluidStackIdentical(preview)
            || destination.getBaseMetaTileEntity()
                .fill(WEST, preview.copy(), false) != recipe.volume)
            return text("blocked");
        return GalleryTransfer.move(this, recipe.volume) ? null : text("changed");
    }

    private boolean connected() {
        return InteractionAccess.online(world, owner) && owner.playerNetServerHandler == connection
            && connection.netManager != null
            && connection.netManager.isChannelOpen();
    }

    private boolean allowed() {
        if (!connected()) return false;
        double reach = Math.min(8, owner.theItemInWorldManager.getBlockReachDistance());
        return reach > 0 && owner.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach
            && !owner.isSneaking()
            && !owner.capabilities.isCreativeMode
            && owner.theItemInWorldManager.getGameType() == GameType.SURVIVAL
            && owner.openContainer == owner.inventoryContainer
            && owner.inventory.getItemStack() == null
            && owner.inventory.currentItem >= 0
            && owner.inventory.currentItem < 9
            && owner.inventory.mainInventory.length >= 36
            && owner.getHeldItem() == owner.inventory.mainInventory[owner.inventory.currentItem]
            && ItemStack.areItemStacksEqual(hand, owner.getHeldItem())
            && team != null
            && team.equals(FlytrapTile.teamOf(owner))
            && ledger != null
            && ledger.available()
            && ledger == FlytrapLedger.get(world)
            && team.equals(ledger.resolve(team));
    }

    private boolean confirmed() {
        Proof proof = ledger.evidence(team, Era.LUV.goal);
        return proof != null && Era.LUV.machine.equals(proof.source);
    }

    private String mixerIssue() {
        MTEBasicMachineWithRecipe mixer = mount.mixer();
        if (mixer.mProgresstime != 0 || mixer.mMaxProgresstime != 0
            || mixer.mEUt != 0
            || mixer.mStuttering
            || mixer.getBaseMetaTileEntity()
                .isActive()
            || mixer.getDrainableStack() != null
            || mixer.mOutputFluid != null
            || mixer.mOutputItems[0] != null
            || mixer.getStackInSlot(mixer.getOutputSlot()) != null
            || mixer.getStackInSlot(mixer.getSpecialSlotIndex()) != null
            || GTUtility.isDebugItem(mixer.getStackInSlot(mixer.dechargerSlotStartIndex()))) return "busy";
        if (!recipe.selected(mixer.getStackInSlot(mixer.getCircuitSlot()))) return "circuit";
        boolean found = false;
        for (int i = 0; i < mixer.mInputSlotCount; i++) {
            ItemStack input = mixer.getStackInSlot(mixer.getInputSlot() + i);
            if (input == null) continue;
            if (found || !ItemStack.areItemStacksEqual(recipe.cell(), input)) return "cell";
            found = true;
        }
        if (!found) return "cell";
        if (mixer.getBaseMetaTileEntity()
            .getStoredEU() < Math.max(recipe.energy, mixer.getMinimumStoredEU() / 2)) return "power";

        MTEHatchInput receiver = mount.tank(Part.RECEIVER);
        FluidStack product = recipe.product();
        if (!exact(receiver, stock) || mixer.getCapacity() < product.amount
            || stock != null && (stock.amount <= 0 || !stock.isFluidEqual(product))
            || receiver.getCapacity() - (stock == null ? 0 : stock.amount) < product.amount
            || receiver.getBaseMetaTileEntity()
                .fill(DOWN, product, false) != recipe.output)
            return "space";
        return null;
    }

    private ForgeDirection outward() {
        return supply ? WEST : SOUTH;
    }

    @Override
    public boolean matches(Phase phase) {
        return current() && allowed()
            && confirmed()
            && mount.check()
            && (!supply || mixerIssue() == null)
            && exact(source, phase == Phase.AT_SOURCE ? original : null)
            && exact(destination, phase == Phase.DELIVERED ? original : null)
            && allowed()
            && confirmed()
            && current();
    }

    @Override
    public int drain(int volume) {
        if (volume != original.amount) return 0;
        moved = source.getBaseMetaTileEntity()
            .drain(outward(), original.copy(), true);
        return moved != null && original.isFluidStackIdentical(moved) ? moved.amount : 0;
    }

    @Override
    public int fill(int volume) {
        if (moved == null || moved.amount != volume || !original.isFluidStackIdentical(moved)) return 0;
        return destination.getBaseMetaTileEntity()
            .fill(WEST, moved.copy(), true);
    }

    @Override
    public boolean undoFill() {
        return restore(destination, null);
    }

    @Override
    public boolean undoDrain() {
        return restore(source, original);
    }

    private static FluidStack snapshot(MTEBasicTank tank) {
        FluidStack fluid = tank.getFillableStack();
        return fluid == null ? null : fluid.copy();
    }

    private static boolean exact(MTEBasicTank tank, FluidStack expected) {
        FluidStack current = tank.getFillableStack();
        return expected == null ? current == null : current != null && expected.isFluidStackIdentical(current);
    }

    /** Undo on the exact tank that was written. Do not fetch a replacement by coordinates. */
    private boolean restore(MTEBasicTank tank, FluidStack target) {
        if (!tank.isValid() || tank.getBaseMetaTileEntity() == null
            || tank.getBaseMetaTileEntity()
                .getMetaTileEntity() != tank)
            return false;
        if (exact(tank, target)) return true;
        FluidStack current = tank.getFillableStack();
        if (current != null
            && (!original.isFluidEqual(current) || current.amount < 0 || current.amount > original.amount))
            return false;
        tank.setFillableStack(target == null ? null : target.copy());
        tank.markDirty();
        return exact(tank, target);
    }
}
