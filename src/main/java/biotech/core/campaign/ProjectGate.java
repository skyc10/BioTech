package biotech.core.campaign;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Small admission check for a new job. Existing paid work always keeps its own immutable commitment. */
public final class ProjectGate {

    private ProjectGate() {}

    public enum Reason {
        READY,
        WRONG_TEAM,
        UNAUTHORIZED,
        NO_MACHINE,
        NO_MAPPING,
        UNLOADED,
        STRUCTURE,
        VOLTAGE,
        FIRST_ITEM,
        RESEARCH,
        CLEANROOM,
        ENVIRONMENT,
        UNVERIFIED_PROCESS,
        NO_SPACE,
        NO_POWER
    }

    /** Facts are resolved by the server's structure, recipe and inventory adapters, never accepted from a GUI. */
    public static final class Site {

        public final UUID team;
        public final String machine;
        public final long voltage, power;
        public final boolean authorized, loaded, formed, clean, outputReady;
        public final Set<String> evidence;

        public Site(UUID team, String machine, long voltage, long power, boolean authorized, boolean loaded,
            boolean formed, boolean clean, boolean outputReady, Set<String> evidence) {
            if (team == null || voltage < 0 || power < 0) throw new IllegalArgumentException("Invalid site");
            this.team = team;
            this.machine = Progression.key(machine);
            this.voltage = voltage;
            this.power = power;
            this.authorized = authorized;
            this.loaded = loaded;
            this.formed = formed;
            this.clean = clean;
            this.outputReady = outputReady;
            this.evidence = keys(evidence);
        }
    }

    public static final class Requirement {

        public final String machine;
        public final long voltage, power;
        public final String first, research, environment;
        public final Set<String> priorProcesses;
        public final boolean clean;

        public Requirement(String machine, long voltage, long power, String first, String research, String environment,
            boolean clean, Set<String> priorProcesses) {
            if (voltage < 1 || power < 1) throw new IllegalArgumentException("Invalid recipe limits");
            this.machine = Progression.key(machine);
            this.voltage = voltage;
            this.power = power;
            this.first = first == null ? null : Progression.key(first);
            this.research = research == null ? null : Progression.key(research);
            this.environment = environment == null ? null : Progression.key(environment);
            this.clean = clean;
            this.priorProcesses = keys(priorProcesses);
        }
    }

    private static Set<String> keys(Set<String> values) {
        Set<String> copy = new LinkedHashSet<>();
        for (String id : values) copy.add(Progression.key(id));
        return Collections.unmodifiableSet(copy);
    }

    public static Reason check(UUID owner, Site site, Requirement requirement) {
        if (site == null) return Reason.NO_MACHINE;
        if (!site.team.equals(owner)) return Reason.WRONG_TEAM;
        if (!site.authorized) return Reason.UNAUTHORIZED;
        if (requirement == null) return Reason.NO_MAPPING;
        if (!site.machine.equals(requirement.machine)) return Reason.NO_MACHINE;
        if (!site.loaded) return Reason.UNLOADED;
        if (!site.formed) return Reason.STRUCTURE;
        if (site.voltage < requirement.voltage) return Reason.VOLTAGE;
        if (requirement.first != null && !site.evidence.contains(requirement.first)) return Reason.FIRST_ITEM;
        if (requirement.research != null && !site.evidence.contains(requirement.research)) return Reason.RESEARCH;
        if (requirement.clean && !site.clean) return Reason.CLEANROOM;
        if (requirement.environment != null && !site.evidence.contains(requirement.environment))
            return Reason.ENVIRONMENT;
        if (!site.evidence.containsAll(requirement.priorProcesses)) return Reason.UNVERIFIED_PROCESS;
        if (!site.outputReady) return Reason.NO_SPACE;
        return site.power < requirement.power ? Reason.NO_POWER : Reason.READY;
    }
}
