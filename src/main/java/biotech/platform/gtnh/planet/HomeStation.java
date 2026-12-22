package biotech.platform.gtnh.planet;

import static biotech.platform.gtnh.planet.HomeSupplies.line;

import java.util.EnumSet;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.DimensionManager;

import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.gtnh.lunar.LunarProgram;
import biotech.content.gtnh.planet.HomeRecipe;
import biotech.content.plan.Era;
import biotech.core.campaign.Progression.Proof;
import biotech.core.planet.HomeRoute;
import biotech.core.planet.HomeRoute.Pass;
import biotech.core.planet.HomeRoute.Site;
import biotech.core.planet.PlanetArchive;
import biotech.core.planet.PlanetArchive.Event;
import biotech.core.planet.StarGarden.Target;
import biotech.integrations.serverutilities.StudyClaims;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.lunar.LunarTrial;
import biotech.platform.gtnh.lunar.LunarTrial.Progress;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.persistence.ProjectWorld;
import cpw.mods.fml.common.registry.GameRegistry;

/** A physical visit can issue a personal map reference. The item cannot move a player or submit an order. */
public final class HomeStation {

    private static boolean busy;
    private final World world;
    private final int x, y, z;
    private final EntityPlayerMP actor;
    private final UUID team, traveller;
    private final FlytrapLedger ledger;
    private final ItemStack[] slots;
    private final int hand;
    private final ItemStack held;
    private final boolean remote;

    private HomeStation(World world, int x, int y, int z, EntityPlayerMP actor, UUID team, FlytrapLedger ledger,
        boolean remote) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.actor = actor;
        this.team = team;
        this.ledger = ledger;
        this.remote = remote;
        traveller = actor.getUniqueID();
        slots = actor.inventory.mainInventory;
        hand = actor.inventory.currentItem;
        held = ItemStack.copyItemStack(actor.getHeldItem());
    }

    public static void register() {
        GameRegistry.registerItem(HomePass.ITEM, HomePass.NAME);
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        if (!HomeRecipe.NAME.equals(name)) return false;
        use(world, x, y, z, actor, team, ledger, false);
        return true;
    }

    static void read(World world, EntityPlayer actor) {
        if (InteractionAccess.online(world, actor))
            use(world, 0, 0, 0, actor, FlytrapTile.teamOf(actor), FlytrapLedger.get(world), true);
    }

    private static void use(World world, int x, int y, int z, EntityPlayer actor, UUID team, FlytrapLedger ledger,
        boolean remote) {
        if (busy || !InteractionAccess.online(world, actor)
            || actor.inventory.currentItem < 0
            || actor.inventory.currentItem >= 9
            || actor.inventory.mainInventory.length < 36) return;
        busy = true;
        try {
            new HomeStation(world, x, y, z, (EntityPlayerMP) actor, team, ledger, remote).run();
        } finally {
            busy = false;
        }
    }

    private void say(String key, Object... args) {
        actor.addChatMessage(line(key, args));
    }

    private boolean session() {
        if (!InteractionAccess.online(world, actor) || actor.theItemInWorldManager.getGameType() != GameType.SURVIVAL
            || actor.capabilities.isCreativeMode
            || !actor.capabilities.allowEdit
            || actor.isSneaking()
            || actor.openContainer != actor.inventoryContainer
            || actor.inventory.getItemStack() != null
            || team == null
            || !team.equals(FlytrapTile.teamOf(actor))
            || !traveller.equals(actor.getUniqueID())
            || ledger == null
            || ledger != FlytrapLedger.get(world)
            || !ledger.available()
            || !team.equals(ledger.resolve(team))) return false;
        if (!remote) {
            ItemStack expected = Works.stack("biotech:" + HomeRecipe.NAME);
            double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
            if (expected == null || !(reach > 0)
                || actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) > reach * reach
                || !InteractionAccess.editable(world, actor, x, y, z)
                || world.getBlock(x, y, z) != Block.getBlockFromItem(expected.getItem())
                || world.getBlockMetadata(x, y, z) != expected.getItemDamage()
                || world.getTileEntity(x, y, z) != null) return false;
        }
        return actor.inventory.mainInventory == slots && actor.inventory.currentItem == hand
            && actor.getHeldItem() == slots[hand]
            && ItemStack.areItemStacksEqual(held, slots[hand]);
    }

    private void run() {
        boolean using = remote || held != null && held.getItem() == HomePass.ITEM;
        UUID token = using ? HomePass.token(held) : null;
        if (!session() || using && token == null) {
            say("denied");
            return;
        }
        if (!using && held != null && !ItemStack.areItemStacksEqual(held, new ItemStack(Items.paper))) {
            say("guide");
            return;
        }
        WorldServer clock = DimensionManager.getWorld(0);
        ProjectWorld.Record record = ProjectWorld.project(world, team, false);
        if (clock == null || clock.getTotalWorldTime() < 0
            || record == null
            || !record.owner()
                .equals(ledger.projectOwner(team))) {
            say(using ? "denied" : "missing");
            return;
        }
        long now = clock.getTotalWorldTime();
        UUID project = record.owner();
        PlanetData planet = record.lunar();
        Progress stage = LunarTrial.progress(planet, project);
        if (stage == null || stage == Progress.EMPTY || stage == Progress.VISITED) {
            if (using) say("denied");
            else if (stage == Progress.VISITED) actor.addChatMessage(new HomeSupplies(slots).study());
            else say("missing");
            return;
        }
        PlanetArchive archive = planet.archive();
        String home = archive.home();
        int dimension = Integer.parseInt(home.substring(LunarProgram.SITE.length()));
        Event registration = null;
        for (Event event : archive.history()) {
            if (event.at > now) {
                say("denied");
                return;
            }
            if (PlanetArchive.HOME.equals(event.id) || PlanetArchive.PRIVATE_HOME.equals(event.id))
                registration = event;
        }
        if (registration == null || !home.equals(registration.subject)) {
            say("denied");
            return;
        }
        if (!using && (world.provider.dimensionId != dimension || LunarProgram.PROVIDER.equals(
            world.provider.getClass()
                .getName()))) {
            say("away");
            return;
        }
        HomeData data = HomeData.find(world.mapStorage, project, team);
        HomeRoute route = data == null ? null : data.route(project, team, home, registration.at, now);
        if (data != null && route == null) {
            say("denied");
            return;
        }
        Site destination = null;
        if (using) {
            destination = route == null ? null : route.read(data.latest(traveller), team, traveller, token, now);
            if (destination == null || !allowed(dimension, destination)) {
                say("denied");
                return;
            }
        }
        Era last = null;
        int paid = 0;
        for (Era era : EnumSet.range(Era.UHV, Era.MAX)) {
            Proof receipt = ledger.projectEvidence(team, era);
            if (receipt == null) break;
            if (receipt.at > now || !era.machine.equals(receipt.source)) {
                say("denied");
                return;
            }
            last = era;
            paid++;
        }
        Target fruit = planet.garden()
            .target(LunarProgram.FRUIT.output);
        Site first = route == null ? null : route.first;
        boolean visible = first != null && allowed(dimension, first);
        if (!session() || record != ProjectWorld.project(world, team, false)) {
            say("denied");
            return;
        }
        // ProjectWorld validated this slot on the selected UIV branch. Never create it on an earlier account.
        Proof sail = ledger.projectEvidence(team, Era.UIV);
        boolean booked = sail != null && record.ark(ArkRecipes.SECTIONS)
            .value()
            .snapshot().activePlan != null;
        boolean seed = ledger.evidence(team, Era.ULV.goal) != null;
        if (!using && held != null) {
            destination = new Site(home, x, y, z, now);
            Pass next = new Pass(team, traveller, UUID.randomUUID(), destination);
            ItemStack result = HomePass.create(next.token);
            if (!HomeData.issue(world.mapStorage, project, registration.at, next)) {
                say("denied");
                return;
            }
            slots[hand] = result;
            actor.inventory.markDirty();
            if (first == null) {
                first = destination;
                visible = true;
            }
            say("issued");
        }
        say(
            "progress",
            dimension,
            registration.at,
            last == null ? line("research") : last.label,
            paid,
            fruit == null ? 0L : fruit.delivered);
        if (visible) say("first", first.x, first.y, first.z, first.at);
        if (destination != null) {
            say("mark", destination.x, destination.y, destination.z, destination.at);
            if (dimension == world.provider.dimensionId) say(
                "direction",
                destination.x - (long) Math.floor(actor.posX),
                destination.y - (long) Math.floor(actor.posY),
                destination.z - (long) Math.floor(actor.posZ));
        }
        actor.addChatMessage(new HomeSupplies(slots).next(project, last, sail, seed, booked, record.hasHarbour()));
        if (held == null) say("guide");
    }

    private boolean allowed(int dimension, Site site) {
        // Claim lookup by chunk key, including for unloaded or remote locations. No dimension is opened here.
        return StudyClaims.allowed(traveller, dimension, site.x >> 4, site.z >> 4);
    }
}
