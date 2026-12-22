package biotech.platform.gtnh.tidal;

import static biotech.content.gtnh.tidal.TideRecipes.BLACK;
import static biotech.content.gtnh.tidal.TideRecipes.DUAL;
import static biotech.content.gtnh.tidal.TideRecipes.LUNG;
import static biotech.content.gtnh.tidal.TideRecipes.PORT;
import static biotech.platform.gtnh.tidal.TideStation.tell;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;

import com.gtnewhorizon.gtnhlib.teams.TeamManager;

import biotech.content.gtnh.tidal.TidalParts;
import biotech.content.plan.Era;
import biotech.core.power.PowerGrid.Transfer;
import biotech.core.power.TideDuty;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.grid.GridArchive;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.persistence.ProjectWorld;
import biotech.platform.gtnh.tidal.TideStation.Command;

/** A physical, explicitly enabled EV backplane. It owns no energy and never autonomously replaces a missing grid. */
public final class TidalTile extends TileEntity {

    private static final String KEY = "biotech:tidal";

    private enum Mode {
        OFF,
        CHARGE,
        SUPPLY
    }

    private TidalState state = new TidalState();
    private Mode mode = Mode.OFF;
    private TidalGrid grid;
    private TidalStructure release;
    private UUID operator;
    private String issue, location;
    // Like the original switch, these settings never survive unloading the backplane.
    private String panel;
    private int delivered;
    private boolean isolated;

    void placed(EntityPlayer player) {
        if (state.team == null && !state.frozen) {
            state.team = FlytrapTile.teamOf(player);
            markDirty();
        }
    }

    private boolean inReach(EntityPlayer player) {
        return !worldObj.isRemote && !isInvalid()
            && !player.isDead
            && player.worldObj == worldObj
            && player.getDistanceSq(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5) <= 64;
    }

    private boolean near(EntityPlayer player) {
        return inReach(player) && InteractionAccess.online(worldObj, player)
            && InteractionAccess.editable(worldObj, player, xCoord, yCoord, zCoord)
            && worldObj.getTileEntity(xCoord, yCoord, zCoord) == this;
    }

    private boolean member(EntityPlayer player) {
        UUID team = FlytrapTile.teamOf(player);
        return team != null && team.equals(activeTeam());
    }

    /** A merge changes authority, never the identity of an existing network or its receipts. */
    private UUID activeTeam() {
        if (state.team == null) return null;
        FlytrapLedger ledger = FlytrapLedger.get(worldObj);
        if (!ledger.available()) return null;
        UUID active = ledger.resolve(state.team);
        return active != null && TeamManager.getTeamById(active) != null ? active : null;
    }

    /** The caller already checked the live chunk's tile map. No tile lookup, registration or repair here. */
    public boolean canInspect(EntityPlayer player, int sections) {
        return !state.frozen && sections >= -1
            && sections <= 8
            && (state.sections < 0 || (sections < 0 ? state.sections > 0 : sections == state.sections))
            && inReach(player)
            && member(player);
    }

    void interact(EntityPlayer player) {
        if (!near(player)) return;
        if (state.frozen) {
            message(player, "ledger");
            return;
        }
        placed(player);
        if (!near(player) || !member(player)) {
            message(player, "denied");
            return;
        }
        ItemStack held = player.getCurrentEquippedItem();
        boolean change = player.isSneaking() && held == null;
        boolean select = !player.isSneaking() && held != null
            && held.stackSize > 0
            && held.getItem() == Item.getItemFromBlock(TidalModule.bus)
            && held.getItemDamage() == 0
            && !held.hasTagCompound();
        try {
            TidalStructure site = inspect(change, player.getUniqueID());
            if (site == null) {
                halt();
                message(player, issue, location);
                return;
            }
            if (state.network == null) {
                message(player, "ready");
                return;
            }
            if (select) {
                if (site.shape.backup() || mode != Mode.OFF) {
                    message(player, "selector_stop");
                    return;
                }
                // Returning to A is always possible, even when the branch bus or its chunk is gone.
                if (!grid.onBranch() && !connect(site)) {
                    message(player, issue, location);
                    return;
                }
                grid.switchPod();
            } else if (grid.onBranch() && !branchReady(site, state.branch, state.network)) {
                halt();
                message(player, issue, location);
                message(player, "branch_offline", grid.stored());
                return;
            }
            if (change) {
                if (mode == Mode.SUPPLY) halt();
                else {
                    panel = null;
                    operator = player.getUniqueID();
                    mode = mode == Mode.OFF ? Mode.CHARGE : Mode.SUPPLY;
                    grid.enable(mode == Mode.CHARGE);
                }
            } else if (mode == Mode.SUPPLY && !DUAL.equals(panel)
                && !LUNG.equals(panel)
                && !player.isSneaking()
                && held != null
                && held.stackSize > 0
                && held.getItem() == Item.getItemFromBlock(Blocks.lever)
                && grid.recovery.protect()) {
                    // A deliberate cut keeps the remaining energy in this pod. Never draw from the black-start unit.
                    panel = null;
                    operator = player.getUniqueID();
                    mode = Mode.CHARGE;
                    grid.enable(true);
                }
            display(player, site);
        } catch (RuntimeException bad) {
            fault(bad);
            message(player, "ledger");
        }
    }

    private void display(EntityPlayer player, TidalStructure site) {
        if (state.branch > 0) {
            message(player, "selector", grid.onBranch() ? "B" : "A", grid.onBranch() ? "A" : "B", grid.isolated());
        } else if (mode == Mode.OFF && !site.shape.backup()) message(player, "branch_hint");
        if (grid.recovery.protecting()) {
            message(player, "protecting", grid.stored(), grid.capacity(), state.sequence, grid.recovery.resumeAt);
            return;
        }
        String label;
        if (mode == Mode.OFF) label = "off";
        else if (mode == Mode.CHARGE) label = "charge";
        else if (site.shape.backup()) label = "backup";
        else if (grid.onBranch()) label = grid.recovery.canProtect() ? "branch_low" : "branch_supply";
        else label = grid.recovery.canProtect() ? "low" : "supply";
        message(player, label, grid.stored(), grid.capacity(), state.sequence);
        if (isolated) tell(player, "isolated");
        else if (DUAL.equals(panel)) tell(player, "rotate", delivered, TideDuty.RUN);
        if (LUNG.equals(panel)) tell(player, "guard", grid.reserve());
    }

    /** A local command uses the same registration, membership, physical checks and meter as the original switch. */
    void control(String name, EntityPlayer player, Command command) {
        if (state.frozen || !near(player) || !member(player)) {
            message(player, state.frozen ? "ledger" : "denied");
            return;
        }
        try {
            boolean backup = BLACK.equals(name);
            if (state.network != null && backup != (state.sections == 0)) {
                tell(player, "kind");
                return;
            }
            if (command == Command.STOP) {
                halt();
                tell(player, "stopped");
                return;
            }
            UUID actor = player.getUniqueID();
            TidalStructure site = inspect(false, actor);
            if (site == null) {
                message(player, issue, location);
                return;
            }
            if (backup != site.shape.backup()) {
                tell(player, "kind");
                return;
            }
            if (state.network == null) {
                if (command != Command.REGISTER && command != Command.CHARGE) {
                    tell(player, backup ? "register_box" : "register");
                    return;
                }
                site = inspect(true, actor);
                if (site == null) {
                    message(player, issue, location);
                    return;
                }
                halt();
            }
            if (command == Command.SELECT) {
                if (mode != Mode.OFF) {
                    message(player, "selector_stop");
                    return;
                }
                if (!grid.onBranch() && !connect(site)) {
                    message(player, issue, location);
                    return;
                }
                grid.switchPod();
            } else if (command == Command.CHARGE || command == Command.SUPPLY) {
                if (mode != Mode.OFF) {
                    tell(player, "stop_first");
                    return;
                }
                if (DUAL.equals(name) && state.branch == 0) {
                    tell(player, "pair");
                    return;
                }
                if ((DUAL.equals(name) || grid.onBranch()) && !branchReady(site, state.branch, state.network)) {
                    message(player, issue, location);
                    return;
                }
                if (LUNG.equals(name) && grid.safeOffer() == 0) {
                    tell(player, "floor", grid.reserve());
                    return;
                }
                if (DUAL.equals(name) && grid.empty()) {
                    tell(player, "empty");
                    return;
                }
                operator = actor;
                panel = name;
                mode = command == Command.CHARGE ? Mode.CHARGE : Mode.SUPPLY;
                grid.enable(mode == Mode.CHARGE);
            }
            if (PORT.equals(name)) {
                tell(
                    player,
                    "rate",
                    TidalParts.BUS_LIMIT,
                    TidalParts.VOLTAGE,
                    site.input.getBaseMetaTileEntity()
                        .getStoredEU(),
                    site.output.getBaseMetaTileEntity()
                        .getStoredEU());
            }
            boolean available = !grid.onBranch() || site.branch != null
                || branchReady(site, state.branch, state.network);
            if (LUNG.equals(name)) {
                boolean live = mode != Mode.OFF && available;
                tell(
                    player,
                    "meter",
                    live ? grid.stored() : 0,
                    live ? grid.capacity() : 0,
                    grid.isolated() + (live ? 0 : grid.stored()),
                    grid.reserve());
            }
            if (!available) {
                message(player, issue, location);
                message(player, "branch_offline", grid.stored());
                return;
            }
            display(player, site);
            if (command == Command.READ) tell(player, "controls." + name);
        } catch (RuntimeException bad) {
            fault(bad);
            message(player, "ledger");
        }
    }

    private boolean branchReady(TidalStructure site, int sections, UUID network) {
        if (!site.inspectBranch(sections)) {
            issue = site.issue;
            location = site.location();
            return false;
        }
        if (!TidalClaims.matchesBranch(site, network)) {
            issue = "receipt";
            return false;
        }
        return true;
    }

    /** Existing banks must have every original claim. An unclaimed new bank always starts empty. */
    private boolean connect(TidalStructure site) {
        if (state.branch != 0) return branchReady(site, state.branch, state.network);
        if (!branchReady(site, 0, null) || !grid.connect(site.branch.sections)) return false;
        state.branch = grid.branchSections();
        TidalClaims.update(site, state.network, state.sequence, false);
        markDirty();
        return true;
    }

    @Override
    public void updateEntity() {
        if (worldObj.isRemote || isInvalid() || mode == Mode.OFF) return;
        try {
            if (panel != null && !TideStation.attached(this, panel)) {
                halt();
                return;
            }
            TidalStructure site = inspect(false, operator);
            if (site != null && DUAL.equals(panel)) site = selectDuty(site);
            else if (site != null && grid.onBranch() && !branchReady(site, state.branch, state.network)) site = null;
            long limit = site != null && LUNG.equals(panel) ? grid.safeOffer() : Long.MAX_VALUE;
            if (site == null || limit == 0) {
                halt();
                return;
            }
            Transfer next = grid.transfer(site, mode == Mode.CHARGE, worldObj.getTotalWorldTime(), limit);
            if (next != null) {
                state.sequence = next.sequence;
                markDirty();
                if (DUAL.equals(panel)) delivered = TideDuty.advance(delivered, next.received);
                else if (grid.recovery.settled(next)) recordRecovery(next);
            }
        } catch (RuntimeException bad) {
            fault(bad);
        }
    }

    /** A physical selector changes between ticks. A broken B lead stays isolated until a new explicit start. */
    private TidalStructure selectDuty(TidalStructure site) {
        if (!isolated && !branchReady(site, state.branch, state.network)) {
            if ("receipt".equals(issue)) return null;
            isolated = true;
            // Discard the partial B scan. A alone must still be valid before moving any power.
            site = inspect(false, operator);
            if (site == null) return null;
        }
        if (isolated ? grid.onBranch() : TideDuty.change(delivered, grid.stored(), grid.isolated())) {
            grid.offline();
            grid.switchPod();
            grid.enable(false);
            delivered = 0;
        }
        return grid.stored() > 0 ? site : null;
    }

    private void recordRecovery(Transfer transfer) {
        try {
            FlytrapLedger.get(worldObj)
                .aside(state.team, Era.LUV, TidalGrid.recoveryReceipt(transfer), transfer.tick);
        } catch (RuntimeException bad) {
            // Power and both endpoint receipts are final. A journal fault must not interrupt or repeat a transfer.
            LogManager.getLogger(BioTech.ID)
                .warn("Could not record tidal recovery {}/{}", transfer.network, transfer.sequence, bad);
        }
    }

    private TidalStructure inspect(boolean register, UUID actor) {
        issue = "ledger";
        location = "";
        ForgeDirection front = ForgeDirection.getOrientation(worldObj.getBlockMetadata(xCoord, yCoord, zCoord));
        if (state.frozen || state.team == null || front == ForgeDirection.UNKNOWN || front.offsetY != 0) return null;
        UUID active = activeTeam();
        if (active == null || !TidalStructure.member(active, actor)) return null;
        TidalStructure site = new TidalStructure(this, active, state.sections, actor);
        if (site.problem != null) {
            issue = site.issue;
            location = site.location();
            return null;
        }
        if (!TidalClaims.matches(site, state.network, state.sequence)) {
            issue = "receipt";
            if (state.network != null) return null;
            TidalState previous = TidalClaims.recover(site, active);
            if (previous == null) return null;
            // Endpoint stamps carry only the network and sequence. Recover the original owner from the ledger.
            ProjectWorld.Record original = ProjectWorld.gridRecord(worldObj, active, previous.network);
            GridArchive archive = original == null ? null : original.grid(previous.network);
            if (archive == null || !archive.available() || !archive.deployed()) return null;
            previous.team = archive.lungs().team;
            TidalGrid restored = new TidalGrid(original, previous.team, previous.network, site, false);
            if (!restored.current(original, previous.sequence)) return null;
            previous.branch = restored.branchSections();
            if (previous.branch > 0 && !branchReady(site, previous.branch, previous.network)) return null;
            if (register) {
                state = previous;
                grid = restored;
                markDirty();
            }
            return site;
        }
        if (state.network == null && !register) return site;
        ProjectWorld.Record record = state.network == null ? ProjectWorld.edit(worldObj, active)
            : ProjectWorld.gridRecord(worldObj, state.team, state.network);
        if (record == null) return null;
        if (state.network == null) {
            UUID network = UUID.randomUUID();
            grid = new TidalGrid(record, active, network, site, true);
            state.team = active;
            state.network = network;
            state.sections = site.shape.sections;
            TidalClaims.update(site, network, 0, false);
            markDirty();
        } else if (grid == null) {
            grid = new TidalGrid(record, state.team, state.network, site, false);
        }
        if (!grid.current(record, state.sequence) || state.branch != grid.branchSections()) return null;
        return site;
    }

    boolean allowRemoval(EntityPlayer player) {
        release = null;
        if (state.frozen || !near(player) || (state.team != null && !member(player))) {
            message(player, "denied");
            return false;
        }
        if (state.network == null) return true;
        try {
            if (mode == Mode.OFF) {
                TidalStructure site = inspect(false, player.getUniqueID());
                if (site != null && grid.empty()
                    && (state.branch == 0 || branchReady(site, state.branch, state.network))) {
                    release = site;
                    return true;
                }
            }
        } catch (RuntimeException bad) {
            fault(bad);
        }
        message(player, "locked");
        return false;
    }

    void finishRemoval(boolean removed) {
        if (removed && release != null
            && mode == Mode.OFF
            && grid.empty()
            && TidalClaims.matches(release, state.network, state.sequence)) {
            TidalClaims.update(release, null, 0, false);
        }
        release = null;
    }

    private void fault(RuntimeException failure) {
        halt();
        LogManager.getLogger(BioTech.ID)
            .error("Tidal installation stopped at {},{},{}", xCoord, yCoord, zCoord, failure);
    }

    private static void message(EntityPlayer player, String id, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("biotech.tidal." + id, args));
    }

    private void halt() {
        mode = Mode.OFF;
        panel = null;
        delivered = 0;
        isolated = false;
        operator = null;
        if (grid != null) grid.offline();
    }

    @Override
    public void invalidate() {
        halt();
        super.invalidate();
    }

    @Override
    public void onChunkUnload() {
        halt();
        super.onChunkUnload();
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        NBTBase data = state.write();
        if (data != null) tag.setTag(KEY, data);
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        halt();
        grid = null;
        release = null;
        state = TidalState.read(tag.getTag(KEY));
    }
}
