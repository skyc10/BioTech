package biotech.platform.gtnh.machine;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.event.ClickEvent;
import net.minecraft.event.ClickEvent.Action;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

import biotech.platform.gtnh.machine.ShiftManager.Watch;

/** Player-only controls for the caller's current login. There is deliberately no player selector. */
public final class WatchCommand extends CommandBase {

    private static final String PREFIX = "biotech.watch.";

    @Override
    public String getCommandName() {
        return "biowatch";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return PREFIX + "usage";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public boolean canCommandSenderUseCommand(ICommandSender sender) {
        return sender instanceof EntityPlayerMP && ShiftManager.canWatch((EntityPlayerMP) sender)
            && super.canCommandSenderUseCommand(sender);
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args) {
        if (!canCommandSenderUseCommand(sender)) return null;
        if (args.length == 1) return getListOfStringsMatchingLastWord(args, "list", "stop");
        if (args.length != 2 || !"stop".equals(args[0])) return null;
        List<String> options = new ArrayList<>();
        for (Watch watch : ShiftManager.watches((EntityPlayerMP) sender)) options.add(watch.number);
        options.add("all");
        return getListOfStringsFromIterableMatchingLastWord(args, options);
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (!canCommandSenderUseCommand(sender)) throw new CommandException("commands.generic.permission");
        EntityPlayerMP actor = (EntityPlayerMP) sender;
        if (args.length == 0 || (args.length == 1 && "list".equals(args[0]))) {
            List<Watch> shifts = ShiftManager.watches(actor);
            if (shifts.isEmpty()) {
                actor.addChatMessage(tr("none"));
                return;
            }
            actor.addChatMessage(
                tr("title", shifts.size()).appendText(" ")
                    .appendSibling(open())
                    .appendText(" ")
                    .appendSibling(stop("all")));
            for (Watch watch : shifts) {
                actor.addChatMessage(
                    tr(
                        "row",
                        watch.number,
                        new ChatComponentTranslation("tile.biotech." + watch.name + ".name"),
                        watch.x,
                        watch.y,
                        watch.z,
                        watch.sent,
                        watch.limit,
                        time(watch.remaining),
                        tr(watch.state)).appendText(" ")
                            .appendSibling(stop(watch.number)));
            }
            return;
        }
        if (args.length != 2 || !"stop".equals(args[0]) || !validTarget(args[1]))
            throw new WrongUsageException(getCommandUsage(sender));
        int stopped = ShiftManager.cancel(actor, args[1]);
        IChatComponent response;
        if (stopped == 0) response = tr("missing");
        else if ("all".equals(args[1])) response = tr("stoppedAll", stopped);
        else response = tr("stopped", args[1]);
        actor.addChatMessage(
            response.appendText(" ")
                .appendSibling(open()));
    }

    static boolean validTarget(String text) {
        return "all".equals(text) || text.matches("[1-9][0-9]{0,18}");
    }

    static String time(int ticks) {
        int seconds = (ticks + 19) / 20;
        return seconds / 60 + (seconds % 60 < 10 ? ":0" : ":") + seconds % 60;
    }

    private static IChatComponent tr(String key, Object... args) {
        return new ChatComponentTranslation(PREFIX + key, args);
    }

    static IChatComponent open() {
        return button("open", EnumChatFormatting.AQUA, Action.RUN_COMMAND, "/biowatch list");
    }

    static IChatComponent stop(String target) {
        // A stale "all" button could cancel newer shifts. Require the caller to confirm the command.
        if ("all".equals(target))
            return button("all", EnumChatFormatting.GOLD, Action.SUGGEST_COMMAND, "/biowatch stop all");
        return button("stop", EnumChatFormatting.RED, Action.RUN_COMMAND, "/biowatch stop " + target);
    }

    private static IChatComponent button(String key, EnumChatFormatting color, Action action, String command) {
        return tr(key).setChatStyle(
            new ChatStyle().setColor(color)
                .setUnderlined(true)
                .setChatClickEvent(new ClickEvent(action, command)));
    }
}
