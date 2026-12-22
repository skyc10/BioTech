package biotech.platform.gtnh;

import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.api.IGuiHolder;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.gtnewhorizon.gtnhlib.teams.Team;
import com.gtnewhorizon.gtnhlib.teams.TeamManager;

import biotech.content.gtnh.SifterOrgans;
import biotech.content.gtnh.lunar.LunarProgram;
import biotech.content.plan.FlytrapStrain;
import biotech.core.batch.BatchOutlook;
import biotech.core.batch.Talent;
import biotech.core.batch.WorkOrder.Stage;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.platform.gtnh.construction.SiteTile;
import biotech.platform.gtnh.lunar.LunarStation;
import biotech.platform.gtnh.machine.FlytrapStructure;
import biotech.platform.gtnh.order.CommittedBatch;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.ui.FlytrapPanel;
import biotech.presentation.FlytrapAction;
import biotech.presentation.FlytrapView;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Binding, server-authorized interaction and the lifetime of a single placed controller. */
public final class FlytrapTile extends TileEntity implements IGuiHolder<PosGuiData> {

    private FlytrapState data = new FlytrapState();
    private FlytrapProcess process = new FlytrapProcess(this, data);
    private boolean dismantled;

    @Override
    public void updateEntity() {
        if (worldObj.isRemote || dismantled || isInvalid() || data.frozen()) return;
        try {
            process.tick();
        } catch (RuntimeException error) {
            freeze(error);
        }
    }

    private void freeze(RuntimeException error) {
        data.fault = error.getClass()
            .getSimpleName() + ": "
            + error.getMessage();
        if (data.batch != null) data.batch.order.freeze();
        BioTech.LOG.error("Frozen flytrap at {}, batch {}", location(), data.batchId(), error);
        markDirty();
    }

    String location() {
        return worldObj.provider.dimensionId + "@" + xCoord + "," + yCoord + "," + zCoord;
    }

    void placed(EntityPlayer player, ForgeDirection front) {
        if (worldObj.isRemote || data.team != null || data.frozen()) return;
        data.front = front;
        data.team = teamOf(player);
        markDirty();
    }

    public static UUID teamOf(EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP) || player instanceof FakePlayer) return null;
        return memberTeam(player.getUniqueID());
    }

    private static UUID memberTeam(UUID playerId) {
        if (playerId == null) return null;
        Team team = TeamManager.getTeamByPlayer(playerId);
        if (team == null || !(team.isMember(playerId) || team.isOfficer(playerId) || team.isOwner(playerId)))
            return null;
        return team.getTeamId();
    }

    /** A physical GT hatch remains usable only while its owner belongs to this controller's current team. */
    public boolean acceptsHatch(UUID owner) {
        if (worldObj == null || worldObj.isRemote || data.team == null || data.frozen() || isInvalid() || dismantled)
            return false;
        UUID team = memberTeam(owner);
        if (team == null) return false;
        FlytrapLedger ledger = FlytrapLedger.get(worldObj);
        return ledger.available() && team.equals(ledger.resolve(data.team));
    }

    private boolean near(EntityPlayer player) {
        return !worldObj.isRemote && player != null
            && !player.isDead
            && player.worldObj == worldObj
            && !dismantled
            && !isInvalid()
            && player.getDistanceSq(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5) <= 64
            && worldObj.getTileEntity(xCoord, yCoord, zCoord) == this;
    }

    boolean allowed(EntityPlayer player) {
        if (!near(player)) return false;
        UUID current = teamOf(player);
        return current != null && (current.equals(
            FlytrapLedger.get(worldObj)
                .resolve(data.team))
            || (data.frozen() && data.team == null));
    }

    FlytrapView view() {
        return process.view();
    }

    public boolean canInspect(EntityPlayerMP player, ForgeDirection front) {
        return front != null && allowed(player) && !data.frozen() && data.front == front;
    }

    /** The theatre already verified all five ports. Never run service or register a legacy sifter during a read. */
    BatchOutlook outlook(EntityPlayerMP actor, ForgeDirection front, FlytrapLedger ledger, long stored, long limit) {
        if (!canInspect(actor, front) || ledger == null || !ledger.available() || ledger != FlytrapLedger.get(worldObj))
            return null;
        if (!process.matchesCharge(ledger)) return null;
        if (data.batch == null) return BatchOutlook.read(null, data.paused, stored);
        if (data.maintenance != 63
            || (data.batch.order.stage() == Stage.RUNNING && data.batch.order.plan.power > limit)) return null;
        return BatchOutlook.read(data.batch.order, data.paused, stored);
    }

    /** Read-only identities. None of these are accepted as input to a machine command. */
    public UUID deviceId() {
        return data.device;
    }

    public UUID parentId() {
        return data.parent;
    }

    public UUID lastDelivery() {
        return data.lastDelivery;
    }

    private static String label(UUID id) {
        return id == null ? "—"
            : id.toString()
                .substring(0, 8);
    }

    /** Short labels are only for comparing machines in the workshop. This read never claims an unbound tile. */
    boolean showLineage(EntityPlayer viewer) {
        if (data.frozen() || !allowed(viewer)) return reject(viewer, "denied");
        viewer.addChatMessage(
            new ChatComponentTranslation(
                "biotech.site.lineage",
                label(data.device),
                label(data.parent),
                label(data.parentDelivery),
                label(data.lastDelivery)));
        return true;
    }

    /** The terminal already checked reach to its own block and permission for every cell of this machine. */
    public boolean siteOwner(EntityPlayerMP actor, ForgeDirection front) {
        if (actor == null || actor.worldObj != worldObj
            || worldObj.isRemote
            || actor.isDead
            || isInvalid()
            || dismantled
            || data.frozen()
            || data.team == null
            || data.front != front
            || getBlockMetadata() != front.ordinal()
            || worldObj.getTileEntity(xCoord, yCoord, zCoord) != this) return false;
        UUID team = teamOf(actor);
        FlytrapLedger ledger = FlytrapLedger.get(worldObj);
        return team != null && ledger.available()
            && team.equals(ledger.resolve(data.team))
            && (data.plate == null || ledger.bound(data.plate, team, data.device, location()));
    }

    private FlytrapStructure inspectSite() {
        return FlytrapStructure.inspect(
            worldObj,
            xCoord,
            yCoord,
            zCoord,
            data.front,
            BioTech.frame,
            BioTech.glass,
            BioTech.stem,
            BioTech.controller);
    }

    public FlytrapStrain mother(EntityPlayerMP actor, ForgeDirection front) {
        if (!siteOwner(actor, front) || data.lastDelivery == null || data.maintenance != 63 || !inspectSite().live())
            return null;
        return new FlytrapStrain(
            data.device,
            data.lastDelivery,
            Facing.valueOf(front.name()),
            data.useLeaves,
            data.spareTail);
    }

    /** A validated child starts switched off, with only two switches and provenance from its parent. */
    public boolean commissionSite(EntityPlayerMP actor, ForgeDirection front, FlytrapStrain strain, UUID job,
        boolean apply) {
        if (!siteOwner(actor, front) || data.maintenance != 63
            || BioTech.recipe == null
            || BioTech.recipe.error != null) return false;
        FlytrapStructure ports = inspectSite();
        if (!ports.live() || ports.voltage() < BioTech.recipe.power || !ports.hasPower(BioTech.recipe.power))
            return false;
        if (strain == null) return true;
        if (!SiteTile.authorizesChild(this, actor, job, strain) || data.device.equals(strain.parent)
            || data.commissioned
            || data.lastDelivery != null
            || data.parent != null
            || data.plate != null
            || data.organ != null
            || data.batch != null
            || !ports.emptyBuses()) return false;
        if (apply) {
            data.parent = strain.parent;
            data.parentDelivery = strain.delivery;
            data.birthSite = job;
            data.useLeaves = strain.leaves();
            data.spareTail = strain.spare();
            data.selection = Talent.NONE.id;
            data.paused = true;
            process.refresh();
            markDirty();
        }
        return true;
    }

    /** Inspect an idle home sifter. Only the lunar station can use this opaque result in a confirmed study. */
    public LunarStation.Inspection inspectLunar(EntityPlayerMP player, ForgeDirection front) {
        if (!canInspect(player, front) || data.paused
            || data.batch != null
            || data.maintenance != 63
            || data.plate == null
            || !SifterOrgans.accepts(data.organ)
            || !data.organ.hasTagCompound()
            || !data.plate.toString()
                .equalsIgnoreCase(
                    data.organ.getTagCompound()
                        .getString(SifterOrgans.PLATE_KEY))
            || BioTech.recipe == null
            || BioTech.recipe.error != null) return null;
        UUID team = teamOf(player);
        FlytrapLedger ledger = FlytrapLedger.get(worldObj);
        UUID veteran = ledger.veteran(team);
        if (!ledger.bound(data.plate, team, data.device, location())
            || !ledger.stayedHome(data.plate, team, worldObj.provider.dimensionId)
            || (veteran != null && (!data.plate.equals(veteran) || !ledger.activeVeteran(team)))
            || !process.validHost(ledger)) return null;
        FlytrapStructure ports = FlytrapStructure.inspect(
            worldObj,
            xCoord,
            yCoord,
            zCoord,
            front,
            BioTech.frame,
            BioTech.glass,
            BioTech.stem,
            BioTech.controller);
        if (ports.error != null || ports.countInput(BioTech.recipe.input) != 0
            || ports.voltage() < LunarProgram.SURVEY_EU
            || !ports.hasPower(LunarProgram.SURVEY_EU)) return null;
        return new LunarStation.Inspection(this, data.plate, data.device, ports);
    }

    boolean open(EntityPlayer player) {
        // Command-placed or automated controllers stay idle until a real player binds the empty machine.
        if (data.team == null && !data.frozen() && near(player)) {
            ForgeDirection front = ForgeDirection.getOrientation(getBlockMetadata());
            placed(player, front == ForgeDirection.UNKNOWN || front.offsetY != 0 ? ForgeDirection.SOUTH : front);
        }
        if (!allowed(player)) return reject(player, "denied");
        return true;
    }

    @Override
    public ModularPanel buildUI(PosGuiData gui, PanelSyncManager sync, UISettings settings) {
        return FlytrapPanel.build(
            gui,
            sync,
            settings,
            this::view,
            () -> data.organ,
            this::allowed,
            (request, expected) -> act(gui.getPlayer(), request, expected));
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ModularScreen createScreen(PosGuiData gui, ModularPanel panel) {
        return new ModularScreen(BioTech.ID, panel);
    }

    boolean act(EntityPlayer player, FlytrapAction action, String expected) {
        if (!allowed(player) || data.frozen()) return reject(player, "denied");
        FlytrapLedger ledger = FlytrapLedger.get(worldObj);
        if (!ledger.available()) return reject(player, "failed");
        if (!process.validHost(ledger)) return reject(player, "bound");
        try {
            switch (action) {
                case TOGGLE_PAUSE:
                    data.paused = !data.paused;
                    break;
                case TOGGLE_LEAVES:
                    data.useLeaves = !data.useLeaves;
                    break;
                case TOGGLE_SPARE:
                    data.spareTail = !data.spareTail;
                    break;
                case LEARN_GROWTH:
                case LEARN_EFFICIENCY:
                    Talent learnt = action == FlytrapAction.LEARN_GROWTH ? Talent.GROWTH : Talent.EFFICIENCY;
                    if (!ledger.learn(data.team, learnt, BioTech.balance.epCost)) return reject(player, "failed");
                    break;
                case SELECT_GROWTH:
                case SELECT_EFFICIENCY:
                    Talent requested = action == FlytrapAction.SELECT_GROWTH ? Talent.GROWTH : Talent.EFFICIENCY;
                    if (!ledger.learned(data.team, requested)
                        || BioTech.balance.talentCost > BioTech.balance.capacity) {
                        return reject(player, "failed");
                    }
                    data.selection = requested.id;
                    break;
                case SELECT_NONE:
                    data.selection = Talent.NONE.id;
                    break;
                case INSTALL:
                    if (data.batch != null || data.organ != null) return reject(player, "busy");
                    if (!install(player, ledger)) return false;
                    break;
                case TRANSFER:
                    if (data.batch != null) return reject(player, "busy");
                    if (!transfer(player, ledger)) return reject(player, "transfer");
                    break;
                case REMOVE:
                    if (data.batch != null) return reject(player, "busy");
                    if (data.organ == null) return reject(player, "failed");
                    int[] organSlot = refundSlots(player.inventory.mainInventory, 1);
                    if (organSlot == null) return reject(player, "inventory");
                    ItemStack organ = data.organ.copy();
                    if (!ledger.unbind(data.plate, data.team, data.device)) return reject(player, "bound");
                    player.inventory.mainInventory[organSlot[0]] = organ;
                    data.organ = null;
                    data.plate = null;
                    player.inventory.markDirty();
                    break;
                case CANCEL:
                    CommittedBatch charged = data.batch;
                    if (charged == null || !data.batchId()
                        .equals(expected) || charged.order.stage() != Stage.RUNNING || !process.validBatch(ledger)) {
                        return reject(player, "failed");
                    }
                    int[] slots = refundSlots(player.inventory.mainInventory, charged.leaf == null ? 1 : 2);
                    if (slots == null) return reject(player, "inventory");
                    ItemStack input = charged.input.copy();
                    ItemStack leaf = charged.leaf == null ? null : charged.leaf.copy();
                    charged.order.cancel();
                    data.batch = null;
                    data.paused = true;
                    player.inventory.mainInventory[slots[0]] = input;
                    if (leaf != null) player.inventory.mainInventory[slots[1]] = leaf;
                    player.inventory.markDirty();
                    break;
                default:
                    return reject(player, "failed");
            }
            process.refresh();
            markDirty();
            return true;
        } catch (RuntimeException error) {
            freeze(error);
            return false;
        }
    }

    /** Swap only the physical machine. History, host binding and the next work sequence stay with the nameplate. */
    private boolean transfer(EntityPlayer player, FlytrapLedger ledger) {
        ItemStack held = player.getCurrentEquippedItem();
        if (data.organ == null || !SifterOrgans.accepts(held)
            || held.stackSize != 1
            || (held.hasTagCompound() && held.getTagCompound()
                .hasKey(SifterOrgans.PLATE_KEY)))
            return false;
        ItemStack replacement = held.copy();
        replacement.setTagInfo(SifterOrgans.PLATE_KEY, new NBTTagString(data.plate.toString()));
        ItemStack original = data.organ.copy();
        NBTTagCompound old = original.getTagCompound();
        old.removeTag(SifterOrgans.PLATE_KEY);
        if (old.hasNoTags()) original.setTagCompound(null);
        if (!ledger.trackSifter(data.team, data.plate, data.device, location(), SifterOrgans.frame(held), true))
            return false;
        player.inventory.setInventorySlotContents(player.inventory.currentItem, original);
        data.organ = replacement;
        player.inventory.markDirty();
        return true;
    }

    private boolean install(EntityPlayer player, FlytrapLedger ledger) {
        ItemStack held = player.getCurrentEquippedItem();
        if (!SifterOrgans.accepts(held)) return reject(player, "install");
        ItemStack one = held.copy();
        one.stackSize = 1;
        NBTTagCompound tag = one.getTagCompound();
        UUID previous = tag != null && tag.hasKey(SifterOrgans.PLATE_KEY)
            ? UUID.fromString(tag.getString(SifterOrgans.PLATE_KEY))
            : null;
        UUID plate = ledger
            .bind(previous, data.team, data.device, one.getDisplayName(), location(), System.currentTimeMillis());
        if (plate == null) return reject(player, "bound");
        if (!ledger.trackSifter(data.team, plate, data.device, location(), SifterOrgans.frame(one), false)) {
            ledger.unbind(plate, data.team, data.device);
            return reject(player, "bound");
        }
        one.setTagInfo(SifterOrgans.PLATE_KEY, new NBTTagString(plate.toString()));
        player.inventory.decrStackSize(player.inventory.currentItem, 1);
        player.inventory.markDirty();
        data.plate = plate;
        data.organ = one;
        return true;
    }

    private static boolean reject(EntityPlayer player, String reason) {
        if (player instanceof EntityPlayerMP && !(player instanceof FakePlayer)) {
            player.addChatMessage(new ChatComponentTranslation("biotech.message." + reason));
        }
        return false;
    }

    // Backhand appends an offhand slot but can exclude it from getFirstEmptyStack(). Reserve the exact
    // vanilla slots before unbinding or cancelling, then return the whole refund without a second lookup.
    static int[] refundSlots(ItemStack[] inventory, int needed) {
        if (inventory.length < 36 || needed < 1 || needed > 2) return null;
        int[] slots = new int[needed];
        int found = 0;
        for (int i = 0; i < 36; i++) {
            if (inventory[i] != null) continue;
            slots[found++] = i;
            if (found == needed) return slots;
        }
        return null;
    }

    boolean canDismantle(EntityPlayer player) {
        if (data.frozen() || (data.team != null && !allowed(player))) return reject(player, "denied");
        if (data.organ == null && data.batch == null) return true;
        FlytrapLedger ledger = FlytrapLedger.get(worldObj);
        return ledger.available() && process.validBatch(ledger);
    }

    /** Called only by breakBlock. Unloading or querying drops never refunds or redelivers anything. */
    void dismantle() {
        if (worldObj.isRemote || worldObj.restoringBlockSnapshots || dismantled) return;
        dismantled = true;
        if (!data.frozen() && data.batch == null && data.organ == null) return;
        FlytrapLedger ledger = FlytrapLedger.get(worldObj);
        String batchId = data.batchId();
        if (data.frozen() || !ledger.available() || !process.validBatch(ledger)) {
            preserve(batchId, null);
            return;
        }
        CommittedBatch charged = data.batch;
        if (charged != null && charged.order.stage() == Stage.RUNNING) {
            charged.order.cancel();
            data.batch = null;
            drop(charged.input, batchId);
            if (charged.leaf != null) drop(charged.leaf, batchId);
        } else if (charged != null && charged.order.stage() == Stage.OUTPUT) {
            ItemStack due = charged.output.copy();
            due.stackSize = charged.order.remaining();
            ledger.removed(data.team, charged.order.id);
            if (drop(due, batchId)) {
                charged.order.accept(due.stackSize);
                process.finish(ledger);
            }
        }
        if (data.organ != null && ledger.unbind(data.plate, data.team, data.device)) {
            drop(data.organ, batchId);
            data.organ = null;
            data.plate = null;
        }
    }

    private boolean drop(ItemStack stack, String batchId) {
        EntityItem item = new EntityItem(worldObj, xCoord + 0.5, yCoord + 0.5, zCoord + 0.5, stack.copy());
        item.delayBeforeCanPickup = 10;
        if (worldObj.spawnEntityInWorld(item)) return true;
        preserve(batchId, stack);
        return false;
    }

    private void preserve(String batchId, ItemStack item) {
        String key = FlytrapRecovery.retain(worldObj.mapStorage, location(), batchId, data, item);
        BioTech.LOG.error(
            "Unconfirmed removal at {}, batch {}. Reconcile world/data/{}.dat before restoring anything.",
            location(),
            batchId,
            key);
    }

    @Override
    public void writeToNBT(NBTTagCompound tile) {
        super.writeToNBT(tile);
        data.write(tile);
    }

    @Override
    public void readFromNBT(NBTTagCompound tile) {
        super.readFromNBT(tile);
        data = FlytrapState.read(tile);
        process = new FlytrapProcess(this, data);
    }

    @Override
    public void onChunkUnload() {
        process.refresh();
        super.onChunkUnload();
    }

    @Override
    public boolean shouldRefresh(Block oldBlock, Block newBlock, int oldMeta, int newMeta, World world, int x, int y,
        int z) {
        return oldBlock != newBlock;
    }
}
