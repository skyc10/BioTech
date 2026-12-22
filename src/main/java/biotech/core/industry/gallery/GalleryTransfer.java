package biotech.core.industry.gallery;

/** One charge moves between two dedicated tanks on the same thread. Nothing is left in the controller. */
public final class GalleryTransfer {

    public enum Phase {
        AT_SOURCE,
        IN_TRANSIT,
        DELIVERED
    }

    /** The adapter checks identities, permissions, exact contents and output space on each read-back. */
    public interface Ports {

        boolean matches(Phase phase);

        int drain(int volume);

        int fill(int volume);

        boolean undoFill();

        boolean undoDrain();
    }

    private GalleryTransfer() {}

    public static boolean move(Ports ports, int volume) {
        if (volume <= 0 || !ports.matches(Phase.AT_SOURCE)) return false;
        boolean touched = false;
        boolean committed = false;
        try {
            if (ports.drain(volume) != volume || !ports.matches(Phase.IN_TRANSIT)) return false;
            touched = true;
            committed = ports.fill(volume) == volume && ports.matches(Phase.DELIVERED);
            return committed;
        } finally {
            if (!committed) {
                // Refuse to reissue the charge if it may still be in the receiving machine.
                if (touched && !ports.undoFill()) throw new IllegalStateException("Gallery receiver reversal failed");
                if (!ports.undoDrain()) throw new IllegalStateException("Gallery source reversal failed");
            }
        }
    }
}
