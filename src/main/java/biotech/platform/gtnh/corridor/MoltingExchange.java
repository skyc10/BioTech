package biotech.platform.gtnh.corridor;

import biotech.platform.gtnh.platinum.BusPlan;

/** One server-thread edit. A second proof of the installed shell and both buses precedes the success message. */
final class MoltingExchange {

    interface Segment {

        /** Include the owner, the idle sorter, both supply ports and the two spare-part buses. */
        boolean valid(boolean installed);

        /** Read the original block and metadata without a permission callback, even when reversing. */
        boolean original();

        /** Compare before setting the metadata. Never overwrite an unrelated block. */
        boolean write(boolean install);
    }

    private final Segment segment;
    private final BusPlan spare, refund;
    private Throwable failure;

    private MoltingExchange(Segment segment, BusPlan spare, BusPlan refund) {
        this.segment = segment;
        this.spare = spare;
        this.refund = refund;
    }

    static boolean replace(Segment segment, BusPlan spare, BusPlan refund) {
        MoltingExchange change = new MoltingExchange(segment, spare, refund);
        boolean accepted;
        try {
            accepted = CorridorExchange.commit(() -> segment.valid(false), change::install, spare, refund);
        } catch (RuntimeException | Error busFailure) {
            if (change.failure != null && change.failure != busFailure) busFailure.addSuppressed(change.failure);
            throw busFailure;
        }
        if (change.failure instanceof Error) throw (Error) change.failure;
        if (change.failure != null) throw (RuntimeException) change.failure;
        return accepted;
    }

    private boolean install() {
        try {
            if (segment.write(true) && segment.valid(true) && spare.matches(true) && refund.matches(true)) return true;
        } catch (RuntimeException | Error error) {
            failure = error;
        }
        try {
            if (!segment.original()) segment.write(false);
            if (!segment.original()) throw new IllegalStateException("Cannot restore original corridor wall");
            return false; // The original shell is back. BusPlan will now reverse the two inventories.
        } catch (RuntimeException | Error reversal) {
            if (failure != null && failure != reversal) reversal.addSuppressed(failure);
            failure = reversal;
            // A setter may have thrown after changing the world. Never mint a spare while it is still installed.
            try {
                return !segment.original();
            } catch (RuntimeException | Error unreadable) {
                if (unreadable != reversal) reversal.addSuppressed(unreadable);
                return true; // Keep physical custody on both buses, then propagate the failure and stop the sorter.
            }
        }
    }
}
