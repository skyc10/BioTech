package biotech.platform.gtnh.ui;

import java.nio.charset.StandardCharsets;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.network.PacketBuffer;

import com.google.gson.Gson;

import biotech.presentation.SiteAction;
import biotech.presentation.SiteView;

/** Per-container server cursor. Its only client input is a fixed action and the exact displayed revision. */
final class SiteChannel {

    // StringSyncValue would truncate an oversized UTF-8 frame in the middle of its JSON text.
    static final int MAX_BYTES = Short.MAX_VALUE - 74;
    private static final Gson JSON = new Gson();
    private final Supplier<SiteView> view;
    private final BooleanSupplier access;
    private final BiPredicate<SiteAction, String> action;
    private SiteView shown;
    private String payload;
    private int sample;
    private boolean closed;

    SiteChannel(Supplier<SiteView> view, BooleanSupplier access, BiPredicate<SiteAction, String> action) {
        this.view = view;
        this.access = access;
        this.action = action;
    }

    boolean allowed() {
        if (!closed && access.getAsBoolean()) return true;
        close();
        return false;
    }

    void close() {
        closed = true;
        clear();
    }

    private void clear() {
        shown = null;
        payload = null;
    }

    String poll(int tick) {
        if (!allowed()) return "";
        int now = tick / 4;
        if (payload == null || sample != now) {
            sample = now;
            shown = view.get();
            payload = shown == null ? "" : JSON.toJson(shown);
            if (!allowed() || payload.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
                clear();
                return "";
            }
        }
        return payload;
    }

    boolean press(SiteAction request, PacketBuffer packet) {
        if (!allowed() || shown == null || !shown.enabled.contains(request)) return false;
        String expected = revision(packet);
        if (!shown.revision.equals(expected)) return false;
        // A second queued click cannot reuse this frame, including after a rejected server operation.
        clear();
        SiteView current = view.get();
        return allowed() && current != null
            && expected.equals(current.revision)
            && current.enabled.contains(request)
            && action.test(request, expected);
    }

    static SiteView read(String value) {
        if (value.isEmpty()) return null;
        SiteView frame = JSON.fromJson(value, SiteView.class);
        // Gson may allocate a mutable Set while decoding. Rebuild the immutable view at the transport boundary.
        return new SiteView(
            frame.revision,
            frame.title,
            frame.status,
            frame.stage,
            frame.done,
            frame.total,
            frame.location,
            frame.ports,
            frame.materials,
            frame.balance,
            frame.limits,
            frame.notes,
            frame.enabled,
            frame.preview == null ? null : frame.preview.copy());
    }

    static void write(PacketBuffer packet, String revision) {
        if (!SiteView.validRevision(revision)) throw new IllegalArgumentException("Invalid construction revision");
        packet.writeBytes(revision.getBytes(StandardCharsets.US_ASCII));
    }

    private static String revision(PacketBuffer packet) {
        int length = packet.readableBytes();
        if (length < 1 || length > SiteView.MAX_REVISION) return null;
        byte[] bytes = new byte[length];
        packet.readBytes(bytes);
        // Printable ASCII is the entire token alphabet. Any decoder replacement character fails validation.
        String value = new String(bytes, StandardCharsets.US_ASCII);
        return SiteView.validRevision(value) ? value : null;
    }
}
