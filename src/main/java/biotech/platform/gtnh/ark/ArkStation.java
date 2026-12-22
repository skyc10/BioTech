package biotech.platform.gtnh.ark;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.DimensionManager;

import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.plan.Era;
import biotech.content.plan.IntroCrops;
import biotech.core.campaign.Progression.Proof;
import biotech.core.genesis.Civilization;
import biotech.core.genesis.Genesis;
import biotech.core.genesis.Genesis.Checks;
import biotech.core.genesis.Genesis.Role;
import biotech.core.genesis.Genesis.Snapshot;
import biotech.core.genesis.Universe;
import biotech.core.genesis.ark.LaunchPad;
import biotech.core.genesis.ark.Watch;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.genesis.GenesisCodec;
import biotech.platform.gtnh.lunar.LunarStation;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.persistence.ProjectWorld;
import biotech.presentation.genesis.ArkHistory;

/** Local prototype on the team's actual, registered home world. Never dispenses GT products or simulates a voyage. */
public final class ArkStation {

    // Server thread only. No player, world or Genesis reference escapes via a value. A reload ends the invitation.
    private static final Map<Genesis, Watch> WATCHES = new WeakHashMap<>();
    private static boolean busy;
    private final String station;
    private final World world;
    private final int x, y, z;
    private final EntityPlayerMP player;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final ArkPack pack;
    private final ItemStack held;
    private ProjectWorld.Record record;
    private String home;
    private Genesis ark;
    private Snapshot state;
    private Proof sail;
    private long tick;

    private ArkStation(String station, World world, int x, int y, int z, EntityPlayerMP player, UUID team,
        FlytrapLedger ledger) {
        this.station = station;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.player = player;
        this.team = team;
        this.ledger = ledger;
        pack = new ArkPack(player.inventory.mainInventory, player.inventory.currentItem);
        held = ItemStack.copyItemStack(player.getHeldItem());
    }

    /** Team succession invalidates pending signatures, even if the same pad remains booked. */
    public static void endWatch(Genesis ark) {
        WATCHES.remove(ark);
    }

    /** The caller passes the bare Works name. Check all metadata and positions again server-side. */
    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        String id = "biotech:" + name;
        if (!supported(id) && !instrument(id)) return false;
        if (busy || !(world instanceof WorldServer)
            || world.isRemote
            || !(player instanceof EntityPlayerMP)
            || player.inventory.currentItem < 0
            || player.inventory.currentItem >= 9
            || player.inventory.mainInventory.length < ArkPack.SIZE) return true;
        busy = true;
        try {
            new ArkStation(id, world, x, y, z, (EntityPlayerMP) player, team, ledger).run();
            return true;
        } finally {
            busy = false;
        }
    }

    private static boolean instrument(String id) {
        return ArkRecipes.HISTORY.equals(id) || ArkRecipes.ENGINE.equals(id);
    }

    /** The original production and berth consoles, without the two optional inspection tools. */
    public static boolean supported(String id) {
        if (id.equals(Era.UIV.machine) || id.equals(ArkRecipes.TREE)
            || id.equals(Era.UMV.machine)
            || id.equals(Era.UXV.machine)
            || id.equals(Era.MAX.machine)) return true;
        for (Role role : Role.values()) if (role.id.equals(id)) return true;
        return false;
    }

    private void notice(String key, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("biotech.ark." + key, args));
    }

    private boolean authorized() {
        return authorized(player);
    }

    private boolean authorized(EntityPlayerMP actor) {
        return InteractionAccess.online(world, actor) && actor.theItemInWorldManager.getGameType() == GameType.SURVIVAL
            && actor.openContainer == actor.inventoryContainer
            && actor.inventory.getItemStack() == null
            && !actor.isSneaking()
            && !actor.capabilities.isCreativeMode
            && actor.capabilities.allowEdit
            && actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= 64
            && team != null
            && team.equals(FlytrapTile.teamOf(actor))
            && ledger != null
            && ledger == FlytrapLedger.get(world)
            && ledger.available()
            && team.equals(ledger.resolve(team));
    }

    private boolean editable(int bx, int by, int bz) {
        return editable(player, bx, by, bz);
    }

    private boolean editable(EntityPlayer actor, int bx, int by, int bz) {
        return InteractionAccess.editable(world, actor, bx, by, bz);
    }

    private boolean block(int bx, int bz, String id) {
        ItemStack sample = Works.stack(id);
        return sample != null && editable(bx, y, bz)
            && world.getBlock(bx, y, bz) == Block.getBlockFromItem(sample.getItem())
            && world.getBlockMetadata(bx, y, bz) == sample.getItemDamage()
            && world.getTileEntity(bx, y, bz) == null;
    }

    private boolean clear(int bx, int bz) {
        return editable(bx, y, bz) && world.getBlock(bx, y, bz) == Blocks.air && world.getTileEntity(bx, y, bz) == null;
    }

    private ArkPower power(int bx, int bz, Era minimum) {
        if (!editable(bx, y - 1, bz)) return null;
        return ArkPower.of(world, bx, y - 1, bz, player.getUniqueID(), minimum.voltage);
    }

    private void run() {
        if (!authorized() || !block(x, z, station)) {
            notice("denied");
            return;
        }
        for (Role role : Role.values()) {
            if (role.id.equals(station)) {
                notice("layout");
                return;
            }
        }
        boolean inspection = instrument(station);
        if (inspection && held != null
            && !(ArkRecipes.HISTORY.equals(station) && pack.held(new ItemStack(Items.book)))) {
            notice("hint." + station.substring(station.indexOf(':') + 1));
            return;
        }
        if (!inspection && held == null) {
            notice("hint." + station.substring(station.indexOf(':') + 1));
            if (station.equals(Era.UMV.machine) || station.equals(Era.UXV.machine)) notice("layout");
            return;
        }
        WorldServer clock = DimensionManager.getWorld(0);
        if (clock == null || (tick = clock.getTotalWorldTime()) < 0
            || !verified(Era.UHV)
            || !verified(Era.UEV)
            || proof(Era.ULV) == null
            || (home = LunarStation.homeKey(world, team)) == null) {
            notice("home");
            return;
        }
        if (inspection && !verified(Era.UIV)) {
            notice("need_sail");
            return;
        }
        // An existing UIV receipt forces ProjectWorld to validate the ark slot before a read-only lookup.
        // Never ask Record.ark to initialise a missing slot for an inspection.
        record = ProjectWorld.project(world, team, !inspection);
        GenesisCodec.Entry entry = record == null ? null : record.ark(ArkRecipes.SECTIONS);
        if (entry == null || !entry.available()) {
            notice("offline");
            return;
        }
        ark = entry.value();
        state = ark.snapshot();
        sail = proof(Era.UIV);
        if (!state.team.equals(ledger.projectOwner(team))) {
            notice("offline");
            return;
        }
        if (station.equals(ArkRecipes.HISTORY)) history();
        else if (station.equals(ArkRecipes.ENGINE)) budget();
        else if (station.equals(Era.UIV.machine)) weave();
        else if (sail == null) notice("need_sail");
        else if (station.equals(ArkRecipes.TREE)) grow();
        else if (station.equals(Era.MAX.machine)) dish();
        else launch(station.equals(Era.UMV.machine));
    }

    /** Only the selected, paid branch contributes dates. Never display team IDs, private player names or mail. */
    private void history() {
        if (!current()) {
            notice("denied");
            return;
        }
        if (held != null) {
            for (Era era : EnumSet.range(Era.UHV, Era.MAX)) {
                Proof paid = proof(era);
                if (paid == null) break;
                String name = era.machine.substring(era.machine.indexOf(':') + 1);
                notice(
                    "history.event",
                    era.label,
                    new ChatComponentTranslation("tile.biotech." + name + ".name"),
                    paid.at);
            }
            return;
        }
        ArkHistory view = new ArkHistory(ark);
        notice(
            "history.team",
            world.provider.dimensionId,
            ledger.completed(team),
            Era.values().length,
            ledger.species(team));
        if (view.departure == null) {
            notice(
                view.reserved ? "history.booked" : "history.waiting",
                view.arkSections,
                view.treeSections,
                view.cancellations);
            return;
        }
        ArkHistory.Departure memory = view.departure;
        String crop = IntroCrops.byId(memory.seed) == null ? "biotech.ark.history.unknown"
            : "biotech.crop." + memory.seed.substring(memory.seed.indexOf(':') + 1);
        notice(
            "history.launch",
            Instant.ofEpochMilli(memory.when)
                .toString(),
            new ChatComponentTranslation(crop));
        if (memory.points != null) notice("history.account", memory.points, memory.talents);
        if (memory.firstSeen != null) notice(
            view.oldFriend ? "history.friend" : "history.machine",
            Instant.ofEpochMilli(memory.firstSeen)
                .toString(),
            memory.work);
        if (!view.created) notice("history.dish", ArkRecipes.CREATION);
        else if (view.nextCost == 0) notice("history.complete", view.paidWork);
        else notice("history.culture", view.paidWork, view.totalWork, view.nextCost);
    }

    private Proof proof(Era stage) {
        return stage == Era.ULV ? ledger.evidence(team, stage.goal) : ledger.projectEvidence(team, stage);
    }

    private boolean verified(Era stage) {
        Proof receipt = proof(stage);
        return receipt != null && stage.machine.equals(receipt.source);
    }

    // Distinct receipts for reserving a plan and igniting it. A later reservation cannot award rehearsal again.
    public static UUID ignition(UUID plan) {
        return UUID.nameUUIDFromBytes((Era.UXV.goal + "/" + plan).getBytes(StandardCharsets.UTF_8));
    }

    private boolean current() {
        return authorized() && block(x, z, station)
            && state.team.equals(ledger.projectOwner(team))
            && pack.valid(player.inventory.mainInventory, player.inventory.currentItem)
            && ItemStack.areItemStacksEqual(held, player.getHeldItem());
    }

    private boolean pay(ArkPower hatch, long cost, BooleanSupplier transaction) {
        if (hatch == null || !current() || !hatch.pay(cost, transaction)) return false;
        pack.commit();
        player.inventory.markDirty();
        return true;
    }

    private void confirm(Era stage, UUID receipt, String message) {
        if (ledger.confirmed(team, stage, receipt, tick)) notice(message);
        else notice("offline");
    }

    private void weave() {
        if (sail != null) {
            notice("woven", state.tree, ark.arkSections());
            return;
        }
        if (!block(x + 1, z, ArkRecipes.TREE) || !LunarStation.ordinary(held, state.team)
            || !pack.useHeld(held, null)
            || !pack.wires(ArkRecipes.wire(), ArkRecipes.WIRE)) {
            notice("hint.star_loom");
            return;
        }
        if (!pay(
            power(x, z, Era.UIV),
            ArkRecipes.WEAVE,
            () -> ark.weave(1, ArkRecipes.SECTIONS + ArkRecipes.TREE_SECTIONS, ArkRecipes.TREE_SECTIONS))) {
            notice("power", Era.UIV.label, ArkRecipes.WEAVE);
            return;
        }
        confirm(Era.UIV, UUID.randomUUID(), "first_sail");
    }

    private void grow() {
        if (state.universe != null) {
            notice("created");
            return;
        }
        if (!block(x - 1, z, Era.UIV.machine)
            || !pack.useHeld(new ItemStack(Items.golden_apple), ArkRecipes.fruit(state.team, sail.receipt))) {
            notice("hint.dyson_tree");
            return;
        }
        if (pay(
            power(x - 1, z, Era.UIV),
            ArkRecipes.GROW,
            () -> pack.valid(player.inventory.mainInventory, player.inventory.currentItem))) notice("fruit");
        else notice("power", Era.UIV.label, ArkRecipes.GROW);
    }

    /** Keep gallery diagnostics and the binding launch check on the exact same saved identity. */
    public static UUID berthId(LaunchPad pad, int dimension, int x, int y, int center) {
        String id = pad.role.id + "/" + dimension + "/" + (x + pad.x) + "/" + y + "/" + (center + pad.z);
        return UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8));
    }

    private void launch(boolean rehearse) {
        if (state.launch != null) {
            notice("ignited");
            return;
        }
        if (rehearse && held.getItem() == Items.shears) {
            if (state.activePlan != null && current() && LaunchPad.cancel(ark, state.activePlan)) {
                WATCHES.remove(ark);
                notice("cancelled");
            } else notice("no_plan");
            return;
        }
        boolean sign = rehearse && pack.held(new ItemStack(Items.feather));
        // GTProxy randomly cancels flint-and-steel clicks before block activation, even on a control panel.
        if (rehearse ? !sign && !pack.held(new ItemStack(Items.paper)) : !pack.held(new ItemStack(Items.flint))) {
            notice(rehearse ? "hint.myriad_brain" : "hint.life_ark");
            return;
        }
        if ((!rehearse || sign) && state.activePlan == null) {
            notice("no_plan");
            return;
        }
        if (record.hasHarbour()) {
            notice("harbour");
            return;
        }
        int center = rehearse ? z - 1 : z;
        Watch watch = null;
        if (sign) {
            if (ledger.evidence(team, Era.UMV.aside()) != null) {
                notice("signed");
                return;
            }
            watch = WATCHES.get(ark);
            if (!leadAccess(center, watch)) {
                notice("watch");
                return;
            }
        }
        Map<Role, UUID> observed = observe(center, rehearse);
        if (observed == null) return;
        if (sign) {
            signWatch(center, watch);
            return;
        }
        Era voltage = rehearse ? Era.UMV : Era.UXV;
        ArkPower main = power(x, center, voltage);
        ArkPower backup = power(x, center + 1, Era.UIV);
        if (main == null || main.available() < ArkRecipes.IGNITION) {
            notice("power", voltage.label, ArkRecipes.IGNITION);
            return;
        }
        if (backup == null || backup.available() < ArkRecipes.INSTRUMENTS + ArkRecipes.PUMP) {
            notice("backup", ArkRecipes.INSTRUMENTS + ArkRecipes.PUMP);
            return;
        }
        Checks checks = checks(center, observed, main, backup);
        if (!current() || record.hasHarbour()) {
            notice("denied");
            return;
        }
        long now = System.currentTimeMillis();
        if (rehearse) {
            UUID next = UUID.randomUUID();
            if (state.activePlan == null && !LaunchPad.rehearse(ark, next, observed, now, checks)) {
                notice("conflict");
                return;
            }
            if (proof(Era.UMV) == null) confirm(Era.UMV, next, "reserved");
            else notice("reserved");
            if (verified(Era.UMV) && ledger.evidence(team, Era.UMV.aside()) == null) {
                WATCHES.put(ark, Watch.offer(ark, player.getUniqueID(), tick));
                notice("watch");
            }
            return;
        }
        Civilization archive = ledger.civilization(team, home, ArkRecipes.DESTINATION, now);
        if (archive == null || !ark.preview(state.activePlan, checks)
            .ready() || !pay(main, ArkRecipes.IGNITION, () -> ark.ignite(state.activePlan, checks, archive))) {
            notice("offline");
            return;
        }
        WATCHES.remove(ark);
        confirm(Era.UXV, ignition(state.activePlan), "ignited");
    }

    private Map<Role, UUID> observe(int center, boolean rehearse) {
        boolean installed = block(x, center, Era.UXV.machine) || (rehearse && clear(x, center));
        if (!block(x, center + 1, Era.UMV.machine) || !installed || !clear(x, center - 1)) {
            notice("layout");
            return null;
        }
        Map<Role, UUID> observed = new EnumMap<>(Role.class);
        for (LaunchPad pad : LaunchPad.BERTHS) {
            if (!block(x + pad.x, center + pad.z, pad.role.id)) {
                String name = pad.role.id.substring(pad.role.id.indexOf(':') + 1);
                notice(
                    "missing",
                    new ChatComponentTranslation("tile.biotech." + name + ".name"),
                    x + pad.x,
                    y,
                    center + pad.z);
                return null;
            }
            observed.put(pad.role, berthId(pad, world.provider.dimensionId, x, y, center));
        }
        if (state.activePlan != null && !LaunchPad.matches(ark, observed)) {
            notice("moved");
            return null;
        }
        return observed;
    }

    private Checks checks(int center, Map<Role, UUID> observed, ArkPower main, ArkPower backup) {
        // No registered harbour means no expedition was dispatched. Only the local, unobstructed route is used.
        // Ground power comes exclusively from the primary hatch, with no synthetic solar or tower production.
        return new Checks(
            observed.values(),
            Collections.emptySet(),
            clear(x, center - 1),
            verified(Era.UIV) && ark.arkSections() == ArkRecipes.SECTIONS,
            0,
            main.available(),
            ArkRecipes.IGNITION,
            backup.available(),
            ArkRecipes.INSTRUMENTS,
            ArkRecipes.PUMP);
    }

    /** Facing north, two blocks south of the ark. The normal flint action always resamples its own live inputs. */
    private void budget() {
        if (state.launch != null) {
            notice("budget.spent");
            return;
        }
        if (record.hasHarbour()) {
            notice("harbour");
            return;
        }
        int center = z - 2;
        if (!block(x, center + 1, Era.UMV.machine)) {
            notice("hint.genesis_engine");
            return;
        }
        if (!block(x, center, Era.UXV.machine)) {
            notice("budget.no_ark");
            return;
        }
        Map<Role, UUID> observed = observe(center, false);
        if (observed == null) return;
        ArkPower main = power(x, center, Era.UXV);
        ArkPower backup = power(x, center + 1, Era.UIV);
        if (main == null || backup == null) {
            if (main == null) notice("budget.main_missing");
            if (backup == null) notice("budget.reserve_missing");
            return;
        }
        Checks checks = checks(center, observed, main, backup);
        if (!current() || record.hasHarbour()) {
            notice("denied");
            return;
        }
        Genesis.Preview preview = ark.preview(state.activePlan, checks);
        notice("budget.main", checks.onlineTowerEnergy, checks.ignitionNeed, preview.ignitionDeficit);
        notice(
            "budget.reserve",
            checks.backupEnergy,
            checks.instrumentNeed,
            preview.instrumentDeficit,
            checks.pumpNeed,
            preview.pumpDeficit);
        if (!preview.reserved) notice("no_plan");
        else if (preview.ready()) notice("budget.ready");
    }

    /** Recheck the host's whole pad before the signer inspects it. Berths can span several claims. */
    private boolean leadAccess(int center, Watch watch) {
        // 1.7.10 only searches players already present in this dimension.
        EntityPlayer lead = watch == null ? null : world.func_152378_a(watch.lead);
        if (watch == null || !watch.accepts(ark, state.team, player.getUniqueID(), tick, ArkRecipes.SIGN_TICKS)
            || !(lead instanceof EntityPlayerMP)
            || !authorized((EntityPlayerMP) lead)
            || !editable(lead, x, y, z)
            || !editable(lead, x, y, center)
            || !editable(lead, x, y, center - 1)
            || !editable(lead, x, y - 1, center)
            || !editable(lead, x, y - 1, z)) return false;
        for (LaunchPad pad : LaunchPad.BERTHS) {
            if (!editable(lead, x + pad.x, y, center + pad.z)) return false;
        }
        return true;
    }

    /** A second player must actually click. Standing nearby alone is never permission to sign. */
    private void signWatch(int center, Watch watch) {
        if (WATCHES.get(ark) != watch || !editable(x, y - 1, center)
            || !editable(x, y - 1, z)
            || !current()
            || record.hasHarbour()) {
            notice("watch");
            return;
        }
        ArkPower primary = ArkPower.of(world, x, y - 1, center, watch.lead, Era.UMV.voltage);
        ArkPower reserve = ArkPower.of(world, x, y - 1, z, watch.lead, Era.UIV.voltage);
        if (primary == null || primary.available() < ArkRecipes.IGNITION
            || reserve == null
            || reserve.available() < ArkRecipes.INSTRUMENTS + ArkRecipes.PUMP) {
            notice("watch");
            return;
        }
        String identity = Era.UMV.aside() + "/" + state.activePlan;
        UUID receipt = UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
        if (ledger.aside(team, Era.UMV, receipt, tick)) {
            WATCHES.remove(ark);
            notice("signed");
        } else notice("offline");
    }

    private void dish() {
        if (state.launch == null) {
            notice("no_launch");
            return;
        }
        Universe universe = state.universe;
        if (universe == null) {
            if (!ArkRecipes.matches(held, state.team, sail.receipt) || !pack.useHeld(held, null)) {
                notice("hint.cosmic_dish");
                return;
            }
            UUID recipient = UUID.randomUUID();
            if (!pay(power(x, z, Era.UXV), ArkRecipes.CREATION, () -> ark.createUniverse(recipient, ArkRecipes.COST))) {
                notice("power", Era.UXV.label, ArkRecipes.CREATION);
                return;
            }
            confirm(Era.MAX, recipient, "created");
            return;
        }
        long cost = LaunchPad.nextCost(universe);
        if (cost == 0) {
            notice("communication");
            return;
        }
        if (!pack.useHeld(new ItemStack(Items.redstone), null)) {
            notice("evolution", cost);
            return;
        }
        if (!pay(power(x, z, Era.UXV), cost, () -> ark.advance(universe.sequence + 1, cost))) {
            notice("power", Era.UXV.label, cost);
            return;
        }
        Universe after = ark.universe();
        notice("advanced", after.work, after.cost.total);
        if (after.unread()) notice("communication");
        else notice("evolution", LaunchPad.nextCost(after));
    }
}
