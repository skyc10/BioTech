package biotech.platform.gtnh.ui;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.common.util.FakePlayer;

import com.cleanroommc.modularui.api.IGuiHolder;
import com.cleanroommc.modularui.factory.GuiData;
import com.cleanroommc.modularui.factory.GuiFactories;
import com.cleanroommc.modularui.factory.GuiManager;
import com.cleanroommc.modularui.factory.SimpleGuiFactory;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;

import biotech.platform.gtnh.BioTech;
import biotech.presentation.ArchivePage;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One authorized reader per server container, with an initially empty client panel. */
public final class ArchivePanel implements IGuiHolder<GuiData> {

    static final String NAME = "biotech.archive";
    static final String VALUE = "leaf";
    static final String ACTION = "turn";
    private static SimpleGuiFactory window;

    private ArchivePanel() {}

    public static void register() {
        if (window != null) throw new IllegalStateException("Archive panel already registered");
        // SimpleGuiFactory registers itself with GuiManager on both physical sides.
        window = GuiFactories.createSimple(NAME, new ArchivePanel());
    }

    public static void open(EntityPlayerMP actor, ArchivePage.Session session) {
        if (actor == null || actor instanceof FakePlayer
            || actor.isDead
            || actor.worldObj == null
            || actor.worldObj.isRemote
            || actor.playerNetServerHandler == null) return;
        if (session != null && session.allowed()) GuiManager.open(window, new Request(actor, session), actor);
    }

    /**
     * SimpleGuiFactory writes zero bytes and reconstructs plain GuiData from incoming requests. Only a local
     * server open can provide this single-use session, including when a client asks to open the factory directly.
     */
    static final class Request extends GuiData {

        private ArchivePage.Session session;

        Request(EntityPlayerMP actor, ArchivePage.Session session) {
            super(actor);
            this.session = session;
        }

        ArchivePage.Session take() {
            ArchivePage.Session result = session;
            session = null;
            return result;
        }
    }

    @Override
    public ModularPanel buildUI(GuiData data, PanelSyncManager sync, UISettings settings) {
        ArchiveChannel server = !sync.isClient() && data instanceof Request
            ? new ArchiveChannel(((Request) data).take())
            : new ArchiveChannel(null);
        settings.canInteractWith(
            player -> player == data.getPlayer() && !player.isDead && (sync.isClient() || server.allowed()));

        ArchivePaper paper = new ArchivePaper(sync);
        StringSyncValue leaf = new StringSyncValue(() -> {
            if (sync.isClient() || !settings.canPlayerInteractWithUI(data.getPlayer())) return "";
            return server.poll(data.getPlayer().ticksExisted);
        }, value -> { if (sync.isClient()) paper.display(ArchiveChannel.Frame.read(value)); });
        sync.syncValue(VALUE, leaf.allowC2S(false));
        sync.registerServerSyncedAction(ACTION, packet -> {
            if (!sync.isClient() && sync.getModularSyncManager()
                .isOpen()
                && sync.getPlayer().openContainer == sync.getContainer()
                && settings.canPlayerInteractWithUI(sync.getPlayer())) server.press(packet);
        });
        sync.addCloseListener(player -> {
            server.close();
            leaf.setStringValue("", false, false);
            paper.display(null);
        });
        return paper.build();
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ModularScreen createScreen(GuiData gui, ModularPanel panel) {
        return new ModularScreen(BioTech.ID, panel);
    }
}
