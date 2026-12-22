package biotech.presentation;

/** A read-only count for one species. A personal stock count never promotes a team milestone. */
public final class SeedAdvice {

    public static final int GROUP = 2;

    public enum Stage {
        MISSING,
        REGISTERED,
        HARVESTED,
        GROUPED
    }

    public enum Next {
        FIND,
        REGISTER,
        PICK,
        PAIR,
        SORT,
        NAME,
        REPLANT,
        EDEN,
        FOLLOW
    }

    public final String species;
    public final Stage stage;
    public final int seeds, forGroup, forBed;

    public SeedAdvice(String species, boolean registered, boolean harvested, boolean grouped, int seeds, int plants) {
        if (species == null || species.isEmpty()
            || seeds < 0
            || plants <= 0
            || harvested && !registered
            || grouped && !harvested) throw new IllegalArgumentException("Unverified crop history");
        this.species = species;
        stage = grouped ? Stage.GROUPED : harvested ? Stage.HARVESTED : registered ? Stage.REGISTERED : Stage.MISSING;
        this.seeds = seeds;
        forGroup = Math.max(0, GROUP - seeds);
        forBed = Math.max(0, plants - seeds);
    }

    /** Prefer a verified harvest, then a registration. More stock wins ties, including after naming. */
    public boolean preferredTo(SeedAdvice other) {
        if (other == null) return true;
        int mine = priority(), theirs = other.priority();
        return mine > theirs || mine == theirs && seeds > other.seeds;
    }

    private int priority() {
        return stage == Stage.MISSING ? 0 : stage == Stage.REGISTERED ? 1 : 2;
    }

    public Next next(boolean firstGroup, boolean delivery, boolean otherSeeds) {
        if (firstGroup && delivery) return Next.FOLLOW;
        if (stage == Stage.MISSING) return seeds == 0 ? Next.FIND : Next.REGISTER;
        if (stage == Stage.REGISTERED) return Next.PICK;
        if (!firstGroup) {
            if (forGroup > 0) return Next.PAIR;
            return otherSeeds ? Next.SORT : Next.NAME;
        }
        return forBed > 0 ? Next.REPLANT : Next.EDEN;
    }
}
