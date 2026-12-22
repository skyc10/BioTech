package biotech.presentation.genesis;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import biotech.core.genesis.Genesis;
import biotech.core.genesis.Universe;

/** Summary safe for mission previews, achievements and notifications. It contains no correspondence. */
public final class GenesisView {

    public final long treeSections;
    public final long arkSections;
    public final List<Genesis.Module> constructionOrder;
    public final List<UUID> loadout;
    public final Set<String> earned;
    public final boolean launched;
    public final String era;
    public final long remainingWork;
    /** Team notification only. A teammate can read independently even after this flag clears. */
    public final boolean unread;
    public final boolean retainsWorld;

    public GenesisView(Genesis genesis) {
        treeSections = genesis.treeSections();
        arkSections = genesis.arkSections();
        constructionOrder = genesis.byCompletion();
        loadout = genesis.loadout();
        Set<String> publicAwards = new LinkedHashSet<>(genesis.achievements());
        publicAwards.remove(Genesis.ORIGIN);
        publicAwards.remove(Genesis.LOOP);
        earned = Collections.unmodifiableSet(publicAwards);
        launched = genesis.civilization() != null;
        Universe universe = genesis.universe();
        // The private reply does not change the technological stage shown in the shared summary.
        era = universe == null ? "" : universe.replied ? Universe.DESIGN : universe.stage();
        remainingWork = universe == null ? 0 : universe.cost.total - universe.work;
        unread = universe != null && universe.unread();
        retainsWorld = genesis.retainsWorld();
    }

    /** Team capabilities for the server story reader, never the text or the player's reading position. */
    public static Letter letter(Genesis genesis, UUID actorTeam) {
        if (genesis == null || !genesis.team.equals(actorTeam)) return null;
        return new Letter(genesis.universe());
    }

    public static final class Letter {

        public final boolean readable;
        public final boolean canReply;
        public final boolean sent;

        private Letter(Universe universe) {
            readable = universe != null && universe.work == universe.cost.total;
            canReply = readable && universe.opened && !universe.replied;
            sent = readable && universe.replied;
        }
    }
}
