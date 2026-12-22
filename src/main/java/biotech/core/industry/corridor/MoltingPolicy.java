package biotech.core.industry.corridor;

import biotech.core.industry.corridor.CorridorSession.Status;
import biotech.core.industry.corridor.CorridorSession.Window;

/** Inspect one freshly authorized server preview. A physical wall swap never consumes the loop seed or die. */
public final class MoltingPolicy {

    private MoltingPolicy() {}

    public static boolean canReplace(Window segment) {
        // TOOL also reports a mismatched physical die. Only an actually empty mount is safe in that case.
        if (segment == null || segment.status != (segment.mounted ? Status.IDLE : Status.TOOL)) return false;
        return !segment.changing && !segment.waitingTool
            && segment.pending == 0
            && segment.unresolved == 0
            && segment.port == null
            && segment.progress == 0
            && segment.heldFeed == 0
            && segment.heldSmall == 0
            && segment.feed == 0
            && segment.fines == 0
            && segment.main == 0
            && segment.side == 0
            && segment.overflow == 0
            && segment.reference >= 0
            && segment.reference <= 1;
    }
}
