package biotech.platform.gtnh.client.layout;

import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraftforge.client.ClientCommandHandler;

import biotech.content.plan.LayoutRequest;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** ClientCommandHandler consumes the entire local command, including invalid argument lists. */
@SideOnly(Side.CLIENT)
public final class LayoutCommand extends CommandBase {

    private static final String PREFIX = "biotech.layout.command.";

    private LayoutCommand() {}

    public static void register() {
        ClientCommandHandler.instance.registerCommand(new LayoutCommand());
    }

    @Override
    public String getCommandName() {
        return "biolayout";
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
        // The local handler must never fall back to a server permission or selector lookup.
        return true;
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args) {
        return LayoutRequest.complete(args);
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        LayoutRequest request;
        try {
            request = LayoutRequest.parse(args);
        } catch (IllegalArgumentException invalid) {
            sender.addChatMessage(new ChatComponentTranslation(PREFIX + "invalid"));
            return;
        }
        if (request.kind == LayoutRequest.Kind.HELP) {
            for (String line : new String[] { "usage", "origin", "layers", "options", "safety" })
                sender.addChatMessage(new ChatComponentTranslation(PREFIX + line));
            return;
        }
        LayoutSession.run(request);
    }
}
