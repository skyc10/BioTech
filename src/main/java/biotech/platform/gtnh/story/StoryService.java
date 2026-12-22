package biotech.platform.gtnh.story;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.FakePlayer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import biotech.content.plan.Era;
import biotech.content.plan.story.EvePath;
import biotech.content.plan.story.Operations;
import biotech.content.plan.story.Reader;
import biotech.content.plan.story.ShiftBook;
import biotech.core.campaign.Progression;
import biotech.core.genesis.Universe;
import biotech.core.story.ReadingLog;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.persistence.ProjectWorld;
import biotech.platform.gtnh.ui.ArchivePanel;
import biotech.presentation.ArchivePage;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** All text, navigation, membership and replies are resolved on the logical server. */
public final class StoryService extends CommandBase {

    private static final Logger LOG = LogManager.getLogger("biotech");
    private static final String PREFIX = "biotech.book.";
    private static Path manuscript;
    private static ShiftBook catalogue;
    private static Operations equipment;
    private static EvePath path;
    private int ticks;

    private StoryService() {}

    public static void register(File config) {
        manuscript = config.toPath()
            .resolve("biotech")
            .resolve("zh_CN.book");
        FMLCommonHandler.instance()
            .bus()
            .register(new StoryService());
        ArchivePanel.register();
    }

    /** Called once for each logical server. An optional local book never survives between worlds. */
    public static StoryService start() {
        return start(manuscript);
    }

    static StoryService start(Path file) {
        stop();
        if (Files.isRegularFile(file)) {
            try (java.io.Reader input = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                if (Files.size(file) > 1024 * 1024) throw new IOException("Catalogue too large");
                catalogue = ShiftBook.load(input);
            } catch (IOException | RuntimeException bad) {
                catalogue = null;
                LOG.warn("Invalid config/biotech/zh_CN.book. Story features disabled for this server.");
            }
        } else LOG.info("Optional shift book absent. Production and team history remain available.");
        if (catalogue != null) {
            equipment = catalogue.manual();
            LOG.info("BioTech shift book ready: 15 milestones, 6 asides, 11 album entries");
        } else {
            try {
                equipment = new Operations();
                LOG.info("BioTech equipment manual ready. No story catalogue loaded.");
            } catch (IOException | RuntimeException bad) {
                LOG.warn("BioTech equipment manual unavailable. Production and team history remain available.");
            }
        }
        if (equipment != null) {
            try {
                path = new EvePath(equipment);
            } catch (IOException | RuntimeException bad) {
                LOG.warn("Public EVE route unavailable. The regular manual is still available.", bad);
            }
        }
        return new StoryService();
    }

    public static void stop() {
        catalogue = null;
        equipment = null;
        path = null;
    }

    @Override
    public String getCommandName() {
        return "biobook";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return catalogue == null && path != null ? "biotech.hints.help" : PREFIX + "usage";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    private static boolean online(EntityPlayer actor) {
        return actor != null && InteractionAccess.online(actor.worldObj, actor);
    }

    @Override
    public boolean canCommandSenderUseCommand(ICommandSender sender) {
        return sender instanceof EntityPlayerMP && online((EntityPlayerMP) sender);
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (!canCommandSenderUseCommand(sender)) throw new CommandException("commands.generic.permission");
        EntityPlayerMP player = (EntityPlayerMP) sender;
        EveHints.Setting setting = EveHints.Setting.parse(args);
        if (setting != null) {
            if (catalogue != null) player.addChatMessage(new ChatComponentTranslation("biotech.hints.book"));
            else if (path == null) player.addChatMessage(new ChatComponentTranslation(PREFIX + "offline"));
            else player.addChatMessage(EveHints.configure(player.getEntityData(), player.getUniqueID(), setting));
            return;
        }
        open(player, Lookup.parse(args));
    }

    public static void open(EntityPlayer actor) {
        open(actor, Lookup.DEFAULT);
    }

    /** A plain sheet at the habitat is a reusable shortcut. All old interactions keep the default destination. */
    public static void habitat(EntityPlayer actor) {
        ItemStack held = actor == null ? null : actor.getHeldItem();
        boolean paper = held != null && held.getItem() == Items.paper
            && held.getItemDamage() == 0
            && !held.hasTagCompound()
            && held.stackSize > 0
            && held.stackSize <= 64;
        open(actor, paper ? Lookup.PATH : Lookup.DEFAULT);
    }

    /** Direct destinations are public guides only. Private IDs and arbitrary resource names fail. */
    static final class Lookup {

        static final Lookup DEFAULT = new Lookup(null, false, false);
        static final Lookup PATH = new Lookup(null, false, true);
        final Era tier;
        final boolean english, route;

        private Lookup(Era tier, boolean english, boolean route) {
            this.tier = tier;
            this.english = english;
            this.route = route;
        }

        static Lookup parse(String... args) {
            if (args.length == 0) return DEFAULT;
            boolean en = "en".equalsIgnoreCase(args[args.length - 1]);
            if (args.length == 1 && en) return new Lookup(null, true, false);
            if (args.length == (en ? 2 : 1)) {
                if ("path".equalsIgnoreCase(args[0])) return en ? new Lookup(null, true, true) : PATH;
                for (Era era : Era.values()) if (era.label.equalsIgnoreCase(args[0])) return new Lookup(era, en, false);
            }
            throw new WrongUsageException(PREFIX + "usage");
        }
    }

    private static void open(EntityPlayer actor, Lookup lookup) {
        if (!online(actor)) return;
        EntityPlayerMP player = (EntityPlayerMP) actor;
        if (player.openContainer != player.inventoryContainer || player.inventory.getItemStack() != null) {
            player.addChatMessage(new ChatComponentTranslation(PREFIX + "busy"));
            return;
        }
        ArchivePage.Session session = session(player, () -> online(player), false, lookup);
        if (session == null) player.addChatMessage(new ChatComponentTranslation(PREFIX + "offline"));
        else ArchivePanel.open(player, session);
    }

    static ArchivePage.Session manual(BooleanSupplier allowed, Predicate<String> earned, Lookup lookup) {
        Operations current = equipment;
        return current == null || lookup.route ? null
            : current.openAt(() -> current == equipment && allowed.getAsBoolean(), earned, lookup.tier, lookup.english);
    }

    static ArchivePage.Session path(BooleanSupplier allowed, Supplier<EvePath.State> status, Lookup lookup) {
        EvePath current = path;
        return current == null || !lookup.route ? null
            : current.open(() -> current == path && allowed.getAsBoolean(), status, lookup.english);
    }

    /** Story callers must never treat an equipment-only session as a reader. */
    static Reader reader(EntityPlayerMP actor, BooleanSupplier connected, boolean preview) {
        if (catalogue == null) return null;
        ArchivePage.Session result = session(actor, connected, preview, Lookup.DEFAULT);
        return result instanceof Reader ? (Reader) result : null;
    }

    /** All UI callers require a live connection. The disconnected test actor uses this same domain boundary. */
    static ArchivePage.Session session(EntityPlayerMP actor, BooleanSupplier connected, boolean preview,
        Lookup lookup) {
        ShiftBook book = catalogue;
        if (actor == null || actor instanceof FakePlayer
            || !connected.getAsBoolean()
            || !(actor.worldObj instanceof WorldServer)
            || actor.worldObj.isRemote
            || actor.isDead) return null;
        UUID team = FlytrapTile.teamOf(actor);
        World world = actor.worldObj;
        FlytrapLedger ledger = FlytrapLedger.get(world);
        if (team == null || !ledger.available() || !team.equals(ledger.resolve(team))) return null;
        UUID id = actor.getUniqueID();
        if (id == null) return null;
        BooleanSupplier allowed = () -> connected.getAsBoolean() && !actor.isDead
            && actor.worldObj == world
            && id.equals(actor.getUniqueID())
            && team.equals(FlytrapTile.teamOf(actor))
            && ledger.available()
            && ledger == FlytrapLedger.get(world)
            && team.equals(ledger.resolve(team));
        // The public manual must not create personal reader records or gain access to story actions.
        if (lookup.route) return path(allowed, () -> PathProgress.read(world, team, ledger), lookup);
        if (book == null || lookup != Lookup.DEFAULT)
            return manual(allowed, key -> ledger.evidence(team, key) != null, lookup);
        ReaderData data = ReaderData.get(world);
        ReadingLog log = data == null ? null : preview ? data.peek(id) : data.find(id);
        if (log == null) return null;
        return new Reader(book, log, id, new Reader.Access() {

            @Override
            public boolean allowed() {
                return catalogue == book && allowed.getAsBoolean() && data == ReaderData.get(world);
            }

            @Override
            public boolean earned(String key) {
                return ledger.evidence(team, key) != null;
            }

            @Override
            public boolean veteran() {
                return ledger.veteran(team) != null;
            }

            @Override
            public boolean stillWorking() {
                return ledger.activeVeteran(team);
            }

            private Universe current() {
                if (!allowed()) return null;
                Progression.Proof proof = ledger.projectEvidence(team, Era.MAX);
                if (proof == null || !proof.source.equals(Era.MAX.machine)) return null;
                Universe value = ProjectWorld.correspondence(world, team);
                return value != null && value.work == value.cost.total && proof.receipt.equals(value.id) ? value : null;
            }

            @Override
            public UUID incoming() {
                Universe value = current();
                return value == null ? null : value.id;
            }

            @Override
            public boolean sent(UUID to) {
                Universe value = current();
                return value != null && value.id.equals(to) && value.replied;
            }

            @Override
            public boolean open(UUID to) {
                return !preview && to != null && to.equals(incoming()) && ProjectWorld.letter(world, team, to, false);
            }

            @Override
            public boolean send(UUID to) {
                return !preview && to != null && to.equals(incoming()) && ProjectWorld.letter(world, team, to, true);
            }

            @Override
            public void dirty() {
                if (!preview) data.markDirty();
            }
        });
    }

    @SubscribeEvent
    public void login(PlayerLoggedInEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) return;
        EntityPlayerMP actor = (EntityPlayerMP) event.player;
        if (catalogue == null) {
            if (path == null || !online(actor)) return;
            World clock = DimensionManager.getWorld(0);
            if (clock == null) return;
            if (EveHints.welcome(actor.getEntityData(), actor.getUniqueID(), clock.getTotalWorldTime()))
                actor.addChatMessage(EveHints.message("welcome"));
            return;
        }
        Reader reader = reader(actor, () -> online(actor), true);
        if (reader == null) return;
        ReadingLog log = ReaderData.get(actor.worldObj)
            .peek(actor.getUniqueID());
        int count = reader.unread();
        if (count > 0 && !log.muted()) actor.addChatMessage(new ChatComponentTranslation(PREFIX + "unread", count));
    }

    @SubscribeEvent
    public void notices(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ++ticks % 20 != 0) return;
        World world = DimensionManager.getWorld(0);
        if (world == null) return;
        FlytrapLedger ledger = FlytrapLedger.get(world);
        Map<UUID, EnumSet<Era>> changed = ledger.takeNotices();
        if (changed.isEmpty() || (catalogue == null && path == null)) return;
        for (Object value : MinecraftServer.getServer()
            .getConfigurationManager().playerEntityList) {
            if (!(value instanceof EntityPlayerMP)) continue;
            EntityPlayerMP player = (EntityPlayerMP) value;
            UUID team = FlytrapTile.teamOf(player);
            EnumSet<Era> cues = changed.get(team);
            // Never interrupt a machine, its safety alerts or an open book. The archive retains all pages.
            if (team == null || cues == null || !online(player) || player.openContainer != player.inventoryContainer)
                continue;
            if (catalogue == null) {
                if (player.inventory.getItemStack() != null || !team.equals(ledger.resolve(team))) continue;
                String hint = EveHints.milestone(
                    player.getEntityData(),
                    player.getUniqueID(),
                    world.getTotalWorldTime(),
                    cues,
                    tier -> ledger.evidence(team, tier.goal) != null);
                if (hint != null) player.addChatMessage(EveHints.message(hint));
                continue;
            }
            ReaderData data = ReaderData.get(world);
            ReadingLog log = data == null ? null : data.peek(player.getUniqueID());
            if (log == null || log.muted()) continue;
            for (Era tier : cues) {
                if (ledger.evidence(team, tier.goal) != null) player.addChatMessage(
                    new ChatComponentText(catalogue.cue(tier, ledger.veteran(team) != null) + "  ·  /biobook"));
            }
        }
    }
}
