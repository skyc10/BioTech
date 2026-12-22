package biotech.presentation.construction;

import biotech.core.construction.BuildReceipt;

/** The lifetime count can include older jobs with no itemized history. */
public final class CompletionView {

    public final long count;
    public final BuildReceipt latest;
    public final boolean current, unread;

    public CompletionView(long count, BuildReceipt latest, boolean current, boolean unread) {
        this.count = count;
        this.latest = latest;
        this.current = current;
        this.unread = unread;
    }
}
