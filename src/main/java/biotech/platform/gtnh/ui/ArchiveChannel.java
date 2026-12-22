package biotech.platform.gtnh.ui;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import net.minecraft.network.PacketBuffer;

import com.google.gson.Gson;

import biotech.presentation.ArchivePage;

/** Private to one server container. The displayed page and its one-use revision change together. */
final class ArchiveChannel {

    private static final Gson JSON = new Gson();
    // StringSyncValue would otherwise truncate the UTF-8 data in the middle of a character or JSON record.
    private static final int MAX_BYTES = Short.MAX_VALUE - 74;
    private ArchivePage.Session session;
    private Frame shown;
    private String payload = "";
    private int sample;

    ArchiveChannel(ArchivePage.Session session) {
        this.session = session;
    }

    boolean allowed() {
        if (session != null && session.allowed()) return true;
        close();
        return false;
    }

    void close() {
        session = null;
        invalidate();
    }

    private void invalidate() {
        shown = null;
        payload = "";
    }

    String poll(int tick) {
        if (!allowed()) return "";
        // MUI can poll several times per tick. Resolve access on every call, even on a cache hit.
        if (shown == null || sample != tick / 5) {
            sample = tick / 5;
            ArchivePage page = session.page();
            if (page == null || !allowed()) {
                close();
                return "";
            }
            if (shown == null || !same(shown.page, page)) {
                shown = new Frame(page);
                payload = JSON.toJson(shown);
                if (payload.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) close();
            }
        }
        return payload;
    }

    boolean press(PacketBuffer packet) {
        if (!allowed() || shown == null || packet.readableBytes() != 2 * Long.BYTES + 1) return false;
        UUID revision = new UUID(packet.readLong(), packet.readLong());
        int button = packet.readUnsignedByte();
        if (!shown.revision.equals(revision) || button > ArchivePage.NEXT || !visible(shown.page.label(button))) {
            return false;
        }
        // Progress or permissions may have changed since the last poll. Never reinterpret an old button.
        ArchivePage expected = shown.page;
        invalidate();
        ArchivePage current = session.page();
        return allowed() && same(expected, current) && session.press(button);
    }

    static boolean visible(String label) {
        if (label == null) return false;
        for (int i = 0; i < label.length(); i++) {
            char c = label.charAt(i);
            if (c == '\u00a7' && i + 1 < label.length()) {
                ++i;
                continue;
            }
            if (!Character.isWhitespace(c) && !Character.isSpaceChar(c)
                && !Character.isISOControl(c)
                && Character.getType(c) != Character.FORMAT) return true;
        }
        return false;
    }

    private static boolean same(ArchivePage left, ArchivePage right) {
        return right != null && left.album == right.album
            && left.illustration == right.illustration
            && left.diagram == right.diagram
            && left.section.equals(right.section)
            && left.title.equals(right.title)
            && left.text.equals(right.text)
            && left.footer.equals(right.footer)
            && left.options.equals(right.options)
            && left.previous.equals(right.previous)
            && left.index.equals(right.index)
            && left.next.equals(right.next);
    }

    /** The only S2C value. No session, action mapping, owner ID or hidden leaf is serialized. */
    static final class Frame {

        final UUID revision;
        final ArchivePage page;

        private Frame(ArchivePage page) {
            revision = UUID.randomUUID();
            this.page = page;
        }

        static Frame read(String data) {
            return data.isEmpty() ? null : JSON.fromJson(data, Frame.class);
        }

        void writeAction(PacketBuffer packet, int button) {
            packet.writeLong(revision.getMostSignificantBits());
            packet.writeLong(revision.getLeastSignificantBits());
            packet.writeByte(button);
        }
    }
}
