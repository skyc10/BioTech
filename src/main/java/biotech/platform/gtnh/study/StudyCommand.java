package biotech.platform.gtnh.study;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.WorldServer;

import biotech.content.plan.StudyPlan;
import biotech.content.plan.StudyPlan.Part;
import biotech.content.plan.StudyRequest;
import biotech.content.plan.StudyRequest.Mode;
import biotech.core.structure.StudyShape.Difference;
import biotech.core.structure.StudyShape.Report;
import biotech.platform.gtnh.InteractionAccess;

/** Player-only operator command. No persistent cursor, construction, inventory, ticket or machine lifecycle calls. */
public final class StudyCommand extends CommandBase {

    private static final String PREFIX = "biotech.study.";
    private final Map<String, StudyPlan> plans = StudyPlan.load();
    private final Map<EntityPlayerMP, Integer> last = new WeakHashMap<>();

    @Override
    public String getCommandName() {
        return "biostudy";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return PREFIX + "usage";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public boolean canCommandSenderUseCommand(ICommandSender sender) {
        if (!(sender instanceof EntityPlayerMP)) return false;
        EntityPlayerMP player = (EntityPlayerMP) sender;
        return InteractionAccess.online(player.worldObj, player) && super.canCommandSenderUseCommand(sender);
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args) {
        if (!canCommandSenderUseCommand(sender)) return null;
        if (args.length == 1) {
            List<String> options = new ArrayList<>();
            for (String code : plans.keySet()) {
                options.add(code);
                options.add(code + ":original");
                options.add(code + ":appearance");
                if (StudyRequest.supportsMachine(code)) options.add(code + ":machine");
            }
            return getListOfStringsFromIterableMatchingLastWord(args, options);
        }
        if (args.length == 2) return getListOfStringsMatchingLastWord(args, "south", "west", "north", "east");
        return null;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (!canCommandSenderUseCommand(sender)) throw new CommandException("commands.generic.permission");
        EntityPlayerMP player = (EntityPlayerMP) sender;
        WorldServer world = (WorldServer) player.worldObj;
        Integer previous = last.get(player);
        if (previous != null && player.ticksExisted - previous < 10) throw new CommandException(PREFIX + "cooldown");
        last.put(player, player.ticksExisted);
        StudyRequest request;
        try {
            request = new StudyRequest(plans, args);
        } catch (IllegalArgumentException invalid) {
            throw new WrongUsageException(getCommandUsage(sender));
        }

        Report report;
        try {
            report = new StudyWorld(
                player,
                request,
                (cx, cz) -> world.getPlayerManager()
                    .isPlayerWatchingChunk(player, cx, cz)).inspect();
        } catch (IllegalArgumentException outside) {
            throw new CommandException(PREFIX + "bounds");
        } catch (SecurityException unavailable) {
            if (request.tidal != null) {
                throw new CommandException(PREFIX + "backplane", request.controlX, request.controlY, request.controlZ);
            }
            throw new CommandException(PREFIX + "controller");
        }
        if (request.tidal != null) {
            sender.addChatMessage(
                new ChatComponentTranslation(PREFIX + "anchor", request.controlX, request.controlY, request.controlZ));
        }
        sender.addChatMessage(
            new ChatComponentTranslation(
                PREFIX + "summary",
                request.plan.code,
                new ChatComponentTranslation(
                    PREFIX + request.mode.name()
                        .toLowerCase(Locale.ROOT)),
                request.layer,
                request.page,
                report.pages,
                report.nearby,
                report.total));
        sender.addChatMessage(
            new ChatComponentTranslation(PREFIX + "counts", report.matched, report.different, report.unread));
        for (Difference issue : report.examples) {
            sender.addChatMessage(
                new ChatComponentTranslation(
                    PREFIX + "expected",
                    issue.x,
                    issue.y,
                    issue.z,
                    expected(request, issue.slot)));
        }
        if (request.page < report.pages) {
            sender.addChatMessage(new ChatComponentTranslation(PREFIX + "next", request.layer, request.page + 1));
        }
    }

    private static Object expected(StudyRequest request, int slot) {
        if (slot == 0) return new ChatComponentTranslation(PREFIX + "clear");
        if (request.tidal != null)
            return new ChatComponentTranslation(PREFIX + "tidal." + request.tidal.role(slot).symbol);
        Part part = request.plan.part(slot);
        if (request.mode == Mode.MACHINE) return new ChatComponentTranslation(PREFIX + "part." + part.symbol);
        if (request.mode == Mode.ORIGINAL) return part.original + "@" + part.originalMeta;
        return part.id + " (" + part.appearance + "@" + part.appearanceMeta + ")";
    }
}
