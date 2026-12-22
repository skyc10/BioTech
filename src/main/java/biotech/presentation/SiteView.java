package biotech.presentation;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

import biotech.presentation.construction.SitePreview;

/** One server-approved plan as displayed to a particular player. No inventory or construction logic lives here. */
public final class SiteView {

    public static final int MAX_REVISION = 128;

    /** Opaque printable token. The server changes it whenever an action would refer to a different state. */
    public final String revision;
    public final String title, status, stage;
    public final int done, total;
    public final String location, ports, materials, balance, limits, notes;
    public final Set<SiteAction> enabled;
    public final SitePreview preview;

    public SiteView(String revision, String title, String status, String stage, int done, int total, String location,
        String ports, String materials, String balance, String limits, String notes, Set<SiteAction> enabled) {
        this(
            revision,
            title,
            status,
            stage,
            done,
            total,
            location,
            ports,
            materials,
            balance,
            limits,
            notes,
            enabled,
            null);
    }

    public SiteView(String revision, String title, String status, String stage, int done, int total, String location,
        String ports, String materials, String balance, String limits, String notes, Set<SiteAction> enabled,
        SitePreview preview) {
        if (!validRevision(revision)) throw new IllegalArgumentException("Invalid construction revision");
        if (done < 0 || total < done) throw new IllegalArgumentException("Invalid construction progress");
        this.revision = revision;
        this.title = Objects.requireNonNull(title);
        this.status = Objects.requireNonNull(status);
        this.stage = Objects.requireNonNull(stage);
        this.done = done;
        this.total = total;
        this.location = Objects.requireNonNull(location);
        this.ports = Objects.requireNonNull(ports);
        this.materials = Objects.requireNonNull(materials);
        this.balance = Objects.requireNonNull(balance);
        this.limits = Objects.requireNonNull(limits);
        this.notes = Objects.requireNonNull(notes);
        this.preview = preview;
        EnumSet<SiteAction> actions = EnumSet.noneOf(SiteAction.class);
        actions.addAll(enabled);
        this.enabled = Collections.unmodifiableSet(actions);
    }

    public SiteView withPreview(SitePreview details) {
        return new SiteView(
            revision,
            title,
            status,
            stage,
            done,
            total,
            location,
            ports,
            materials,
            balance,
            limits,
            notes,
            enabled,
            details);
    }

    public static boolean validRevision(String value) {
        if (value == null || value.isEmpty() || value.length() > MAX_REVISION) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '!' || c > '~') return false;
        }
        return true;
    }

    public double progressFraction() {
        return total == 0 ? 0 : (double) done / total;
    }
}
