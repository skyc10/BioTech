package biotech.platform.gtnh.farm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Inventory observations only. Neither a growing substrate nor an environment can be read from a seed. */
public final class NurseryView {

    public final List<Group> groups;
    public final long unscanned;

    NurseryView(List<Group> groups, long unscanned) {
        this.groups = Collections.unmodifiableList(new ArrayList<>(groups));
        this.unscanned = unscanned;
    }

    public static final class Group {

        public final String species;
        /** Ordinary seeds have no scan, so their three trait fields must not be displayed. */
        public final boolean scanned;
        public final int gr, ga, re;
        public final long count;

        Group(String species, boolean scanned, int gr, int ga, int re, long count) {
            this.species = species;
            this.scanned = scanned;
            this.gr = gr;
            this.ga = ga;
            this.re = re;
            this.count = count;
        }
    }
}
