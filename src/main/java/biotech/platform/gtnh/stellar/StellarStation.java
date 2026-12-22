package biotech.platform.gtnh.stellar;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.DimensionManager;

import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.gtnh.stellar.StellarRecipes;
import biotech.content.gtnh.stellar.StellarRecipes.Site;
import biotech.content.plan.Era;
import biotech.core.campaign.Progression.Proof;
import biotech.core.genesis.Genesis;
import biotech.core.genesis.Genesis.Role;
import biotech.core.genesis.ark.LaunchPad;
import biotech.core.stellar.StellarPlan;
import biotech.core.stellar.StellarPlan.Move;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.ark.ArkPower;
import biotech.platform.gtnh.ark.ArkStation;
import biotech.platform.gtnh.genesis.GenesisCodec;
import biotech.platform.gtnh.lunar.LunarStation;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.persistence.ProjectWorld;

/** Optional, synchronous ground services. There is no token balance or second copy of the launch record. */
public final class StellarStation {

    private static boolean busy;
    private final Site station;
    private final World world;
    private final int x, y, z;
    private final EntityPlayerMP actor;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final int hand;
    private final ItemStack[] slots;
    private final ItemStack held;
    private Proof sail;
    private ProjectWorld.Record record;
    private Genesis ark;

    private StellarStation(Site station, World world, int x, int y, int z, EntityPlayerMP actor, UUID team,
        FlytrapLedger ledger) {
        this.station = station;
        this.world = world;
        this.x = x - station.x;
        this.y = y;
        this.z = z - station.z;
        this.actor = actor;
        this.team = team;
        this.ledger = ledger;
        hand = actor.inventory.currentItem;
        slots = actor.inventory.mainInventory;
        held = ItemStack.copyItemStack(slots[hand]);
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        Site station = Site.EAST.name.equals(name) ? Site.EAST
            : Site.GARDEN.name.equals(name) ? Site.GARDEN
                : Site.RING.name.equals(name) ? Site.RING : Site.SEA.name.equals(name) ? Site.SEA : null;
        if (station == null) return false;
        if (busy || !InteractionAccess.online(world, player)
            || player.inventory.currentItem < 0
            || player.inventory.currentItem >= 9
            || player.inventory.mainInventory.length < 36) return true;
        busy = true;
        try {
            new StellarStation(station, world, x, y, z, (EntityPlayerMP) player, team, ledger).run();
        } finally {
            busy = false;
        }
        return true;
    }

    private void say(String key, Object... args) {
        actor.addChatMessage(new ChatComponentTranslation("biotech.stellar." + key, args));
    }

    private void hint() {
        actor.addChatMessage(new ChatComponentTranslation("biotech.project." + station.name + ".hint"));
    }

    private boolean reachable(Site place) {
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        return reach > 0 && actor.getDistanceSq(x + place.x + 0.5, y + 0.5, z + place.z + 0.5) <= reach * reach;
    }

    private boolean valid() {
        return InteractionAccess.online(world, actor) && actor.theItemInWorldManager.getGameType() == GameType.SURVIVAL
            && !actor.isSneaking()
            && !actor.capabilities.isCreativeMode
            && actor.capabilities.allowEdit
            && actor.openContainer == actor.inventoryContainer
            && actor.inventory.getItemStack() == null
            && actor.inventory.mainInventory == slots
            && actor.inventory.currentItem == hand
            && ItemStack.areItemStacksEqual(held, actor.getHeldItem())
            && team != null
            && team.equals(FlytrapTile.teamOf(actor))
            && ledger != null
            && ledger == FlytrapLedger.get(world)
            && ledger.available()
            && team.equals(ledger.resolve(team))
            && reachable(station)
            && block(station);
    }

    private boolean block(Site site) {
        return block(site.x, site.z, "biotech:" + site.name);
    }

    private boolean block(int dx, int dz, String id) {
        ItemStack sample = Works.stack(id);
        return sample != null && InteractionAccess.editable(world, actor, x + dx, y, z + dz)
            && world.getBlock(x + dx, y, z + dz) == Block.getBlockFromItem(sample.getItem())
            && world.getBlockMetadata(x + dx, y, z + dz) == sample.getItemDamage()
            && world.getTileEntity(x + dx, y, z + dz) == null;
    }

    private boolean clear(int dz) {
        return InteractionAccess.editable(world, actor, x, y, z + dz) && world.getBlock(x, y, z + dz) == Blocks.air
            && world.getTileEntity(x, y, z + dz) == null;
    }

    private ArkPower hatch(Site site, Era tier) {
        if (!InteractionAccess.editable(world, actor, x + site.x, y - 1, z + site.z)) return null;
        return ArkPower.of(world, x + site.x, y - 1, z + site.z, actor.getUniqueID(), tier.voltage);
    }

    private boolean current() {
        if (!valid() || record != ProjectWorld.project(world, team, false)) return false;
        Proof now = ledger.projectEvidence(team, Era.UIV);
        return now != null && now.receipt.equals(sail.receipt) && ark.team.equals(ledger.projectOwner(team));
    }

    private void run() {
        if (!valid()) {
            say("denied");
            return;
        }
        sail = ledger.projectEvidence(team, Era.UIV);
        if (sail == null || !Era.UIV.machine.equals(sail.source)
            || DimensionManager.getWorld(0) == null
            || sail.at > DimensionManager.getWorld(0)
                .getTotalWorldTime()
            || LunarStation.homeKey(world, team) == null) {
            say("home");
            return;
        }
        record = ProjectWorld.project(world, team, false);
        GenesisCodec.Entry entry = record == null ? null : record.ark(ArkRecipes.SECTIONS);
        if (entry == null || !entry.available() || !entry.value().team.equals(record.owner())) {
            say("denied");
            return;
        }
        ark = entry.value();
        if (station == Site.EAST) recover();
        else if (station == Site.GARDEN) charge();
        else if (station == Site.RING) gallery();
        else dispatch();
    }

    private boolean fruit(ItemStack item) {
        return ArkRecipes.matches(item, ark.team, sail.receipt);
    }

    private boolean holding(ItemStack sample) {
        return held != null && held.stackSize > 0
            && held.stackSize <= Math.min(64, held.getMaxStackSize())
            && held.isItemEqual(sample)
            && ItemStack.areItemStackTagsEqual(sample, held);
    }

    private void replace(int slot, ItemStack result) {
        slots[slot] = result;
        actor.inventory.markDirty();
    }

    /** Only the explicitly selected action may consume a fruit. A full battery never triggers salvage instead. */
    private void recover() {
        boolean burn = fruit(held);
        if (!burn && !holding(new ItemStack(Items.shears))) {
            hint();
            return;
        }
        ArkPower battery = hatch(station, Era.UEV);
        if (battery == null) {
            say("hatch");
            return;
        }
        if (burn) {
            deposit(station, battery);
            return;
        }
        int next = (hand + 1) % 9;
        if (!fruit(slots[next])) {
            say("slot", next + 1);
            return;
        }
        if (!current() || !battery.sameHatch(hatch(station, Era.UEV))
            || !battery.pay(StellarRecipes.RECLAIM, () -> fruit(slots[next]))) {
            say("salvage", StellarRecipes.RECLAIM);
            return;
        }
        replace(next, new ItemStack(Items.golden_apple));
        say("apple", StellarRecipes.RECLAIM);
    }

    private void deposit(Site destination, ArkPower battery) {
        if (!current() || !fruit(held)
            || !block(destination)
            || !battery.sameHatch(hatch(destination, Era.UEV))
            || !battery.credit(StellarRecipes.YIELD)) {
            say("full", StellarRecipes.YIELD);
            return;
        }
        replace(hand, null);
        say("charge", x + destination.x, y - 1, z + destination.z, StellarRecipes.YIELD, battery.available());
    }

    private static final class Bank {

        final ArkPower[] hatches = new ArkPower[StellarPlan.BANKS];
        final long[] stored = new long[StellarPlan.BANKS], room = new long[StellarPlan.BANKS];
    }

    private Bank bank() {
        if (!block(Site.GARDEN)) {
            say("garden");
            return null;
        }
        Bank result = new Bank();
        for (int i = 0; i < StellarPlan.BANKS; i++) {
            Site site = StellarRecipes.BANKS.get(i);
            ArkPower power = block(site) ? hatch(site, Era.UEV) : null;
            if (power == null) {
                say("bank", x + site.x, y, z + site.z);
                return null;
            }
            result.hatches[i] = power;
            result.stored[i] = power.available();
            result.room[i] = power.room();
        }
        return result;
    }

    private void charge() {
        if (held != null && !fruit(held)) {
            hint();
            return;
        }
        Bank bank = bank();
        if (bank == null) return;
        int index = StellarPlan.charge(bank.stored, bank.room, StellarRecipes.YIELD);
        if (held == null) say("meters", bank.stored[0], bank.stored[1], bank.stored[2]);
        if (index < 0) {
            say("full", StellarRecipes.YIELD);
            return;
        }
        Site next = StellarRecipes.BANKS.get(index);
        if (held == null) say("next", x + next.x, y, z + next.z, StellarRecipes.YIELD);
        else deposit(next, bank.hatches[index]);
    }

    /** Missing and inaccessible sectors are never reported as built. A rehearsal can have an empty centre. */
    private boolean inspect(boolean report) {
        Map<Role, UUID> observed = new EnumMap<>(Role.class);
        IChatComponent built = new ChatComponentText("");
        for (LaunchPad berth : LaunchPad.BERTHS) {
            if (!block(berth.x, berth.z, berth.role.id)) continue;
            observed.put(berth.role, ArkStation.berthId(berth, world.provider.dimensionId, x, y, z));
            if (report) append(built, berth.role.id.substring(berth.role.id.indexOf(':') + 1));
        }
        boolean brain = block(Site.BRAIN), installed = block(Site.ARK);
        if (report) {
            if (brain) append(built, Site.BRAIN.name);
            if (installed) append(built, Site.ARK.name);
            say("sectors", observed.size() + (brain ? 1 : 0) + (installed ? 1 : 0), built);
        }
        if (!brain || observed.size() != LaunchPad.BERTHS.size() || (!installed && !clear(0)) || !clear(-1)) {
            say("layout");
            return false;
        }
        Genesis.Snapshot state = ark.snapshot();
        if (record.hasHarbour() || state.launch != null) {
            say("closed");
            return false;
        }
        if (state.activePlan != null && !LaunchPad.matches(ark, observed)) {
            say("moved");
            return false;
        }
        if (report) say(state.activePlan == null ? "ready" : "booked");
        return true;
    }

    private static void append(IChatComponent list, String name) {
        list.appendText(" ");
        list.appendSibling(new ChatComponentTranslation("tile.biotech." + name + ".name"));
    }

    private void gallery() {
        if (held == null) {
            inspect(true);
            return;
        }
        if (!holding(new ItemStack(Items.paper))) {
            hint();
            return;
        }
        if (!inspect(false)) return;
        if (!current() || !reachable(Site.BRAIN)) {
            say("near");
            return;
        }
        // The original console retains every authorisation, lease, live power and signing check.
        ArkStation.activate(Site.BRAIN.name, world, x + Site.BRAIN.x, y, z + Site.BRAIN.z, actor, team, ledger);
    }

    private void dispatch() {
        if (held != null && !holding(new ItemStack(Items.redstone))) {
            hint();
            return;
        }
        if (!block(Site.RING)) {
            say("ring");
            return;
        }
        if (!inspect(false)) return;
        Bank bank = bank();
        if (bank == null) return;
        ArkPower cpu = hatch(Site.SEA, Era.UMV);
        ArkPower main = hatch(Site.ARK, Era.UMV);
        ArkPower backup = hatch(Site.BRAIN, Era.UIV);
        if (cpu == null || main == null || backup == null) {
            say("hatches");
            return;
        }
        Move move = StellarPlan.dispatch(
            bank.stored,
            main.available(),
            backup.available(),
            ArkRecipes.IGNITION,
            StellarRecipes.RESERVE,
            StellarRecipes.LIMIT);
        if (move == null) {
            say(
                main.available() >= ArkRecipes.IGNITION && backup.available() >= StellarRecipes.RESERVE ? "balanced"
                    : "empty");
            return;
        }
        Site from = StellarRecipes.BANKS.get(move.source);
        ArkPower source = bank.hatches[move.source], target = move.backup ? backup : main;
        long fee = move.fee(StellarRecipes.UNITS_PER_EU);
        if (held == null) {
            say(move.backup ? "reserve" : "main", x + from.x, y - 1, z + from.z, move.amount, fee);
            return;
        }
        ItemStack remaining = held.copy();
        remaining.stackSize--;
        if (!current() || !block(from)
            || !source.sameHatch(hatch(from, Era.UEV))
            || !cpu.sameHatch(hatch(Site.SEA, Era.UMV))
            || !main.sameHatch(hatch(Site.ARK, Era.UMV))
            || !backup.sameHatch(hatch(Site.BRAIN, Era.UIV))
            || target.room() < move.amount
            || !cpu.pay(fee, () -> source.pay(move.amount, () -> target.credit(move.amount)))) {
            say("failed", fee);
            return;
        }
        replace(hand, remaining.stackSize == 0 ? null : remaining);
        say("moved_eu", move.amount, fee, main.available(), backup.available());
    }
}
