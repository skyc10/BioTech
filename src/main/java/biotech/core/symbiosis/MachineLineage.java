package biotech.core.symbiosis;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import biotech.core.symbiosis.OrganGrowth.Progress;
import biotech.core.symbiosis.OrganGrowth.Slot;

/** One server-owned team catalogue. Machine identity and lifetime work remain exclusively in the plate registry. */
public final class MachineLineage {

    public static final int VERSION = 1;

    /** A stable, content-defined growth opportunity. Reopening its menu cannot reroll the three alternatives. */
    public static final class Choice {

        public final String id;
        public final String family;
        public final long experience;
        public final String material;
        public final int amount;
        public final List<String> options;

        public Choice(String id, String family, long experience, String material, int amount, String first,
            String second, String third) {
            List<String> alternatives = Arrays.asList(first, second, third);
            if (OrganRules.blank(id) || OrganRules.blank(family)
                || experience <= 0
                || OrganRules.blank(material)
                || amount <= 0
                || alternatives.stream()
                    .anyMatch(OrganRules::blank)
                || new LinkedHashSet<>(alternatives).size() != 3) {
                throw new IllegalArgumentException("Invalid lineage choice, cost or alternatives");
            }
            this.id = id;
            this.family = family;
            this.experience = experience;
            this.material = material;
            this.amount = amount;
            options = Collections.unmodifiableList(alternatives);
        }
    }

    /** Only the family and selected trait keys travel. A receiver must know the traits and pay its own costs. */
    public static final class Template {

        public final String family;
        public final Map<String, String> traits;

        public Template(String family, Map<String, String> traits) {
            if (OrganRules.blank(family) || traits == null || traits.isEmpty()) {
                throw new IllegalArgumentException("Empty machine template");
            }
            traits.forEach(
                (key, trait) -> {
                    if (OrganRules.blank(key) || OrganRules.blank(trait))
                        throw new IllegalArgumentException("Empty trait");
                });
            this.family = family;
            this.traits = Collections.unmodifiableMap(new LinkedHashMap<>(traits));
        }
    }

    @FunctionalInterface
    public interface Assembly {

        /** Atomically debit all quoted inputs. Use the freshly registered target plate as the receipt key. */
        boolean consume(UUID target, Map<String, Long> requirements);
    }

    public final UUID team;
    private final OrganGrowth growth;
    private final Map<String, Choice> choices = new LinkedHashMap<>();
    private final Map<String, String> rewards = new LinkedHashMap<>();
    private final Set<String> catalogue = new LinkedHashSet<>();
    private final Map<String, UUID> proofs = new LinkedHashMap<>();
    private final Map<UUID, Template> fitted = new LinkedHashMap<>();
    private boolean paying;

    public MachineLineage(UUID team, OrganGrowth growth, Collection<Choice> choices, Map<String, String> rewards) {
        if (team == null || growth == null || choices == null || rewards == null) {
            throw new IllegalArgumentException("Missing lineage rules or owner");
        }
        this.team = team;
        this.growth = growth;
        Set<String> known = new LinkedHashSet<>();
        for (Choice choice : choices) {
            if (choice == null || this.choices.putIfAbsent(choice.id, choice) != null) {
                throw new IllegalArgumentException("Missing or repeated growth opportunity");
            }
            known.addAll(choice.options);
        }
        rewards.forEach((challenge, trait) -> {
            if (OrganRules.blank(challenge) || !known.contains(trait)) {
                throw new IllegalArgumentException("Unknown challenge reward");
            }
            this.rewards.put(challenge, trait);
        });
    }

    /** The caller restores the plate registry and growth records first. Unknown saved keys remain inert. */
    public static MachineLineage restore(int version, UUID team, OrganGrowth growth, Collection<Choice> choices,
        Map<String, String> rewards, Collection<String> catalogue, Map<String, UUID> proofs,
        Map<UUID, Template> fitted) {
        if (version != VERSION || catalogue == null || proofs == null || fitted == null) {
            throw new IllegalArgumentException("Unsupported or incomplete lineage record");
        }
        MachineLineage result = new MachineLineage(team, growth, choices, rewards);
        for (String id : catalogue) {
            if (OrganRules.blank(id) || !result.catalogue.add(id)) throw new IllegalArgumentException("Invalid trait");
        }
        Set<UUID> received = new LinkedHashSet<>();
        proofs.forEach((key, proof) -> {
            if (OrganRules.blank(key) || proof == null || !received.add(proof)) {
                throw new IllegalArgumentException("Invalid challenge receipt");
            }
            result.proofs.put(key, proof);
        });
        fitted.forEach((plate, template) -> {
            OrganGrowth.State known = growth.state(plate);
            if (known == null || !growth.owned(team, plate)
                || template == null
                || !known.family.equals(template.family)
                || !result.catalogue.containsAll(template.traits.values())) {
                throw new IllegalArgumentException("Trait history does not belong to this plate");
            }
            result.fitted.put(plate, template);
        });
        return result;
    }

    public Set<String> catalogue() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(catalogue));
    }

    public Map<String, UUID> proofs() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(proofs));
    }

    public Map<UUID, Template> fitted() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(fitted));
    }

    private Progress eligible(UUID owner, Slot slot, String family) {
        if (paying || !team.equals(owner)) return null;
        OrganGrowth.State machine = growth.live(team, slot);
        if (machine == null || !machine.family.equals(family)) return null;
        return growth.progress(team, machine.plate);
    }

    /** Already chosen steps stay closed even after a machine is moved, upgraded or copied from a template. */
    public List<String> options(UUID owner, Slot slot, String step) {
        Choice choice = choices.get(step);
        if (choice == null) return Collections.emptyList();
        Progress current = eligible(owner, slot, choice.family);
        if (current == null || current.work == 0 || current.experience < choice.experience) {
            return Collections.emptyList();
        }
        Template installed = fitted.get(slot.plate);
        if (installed != null && installed.traits.containsKey(step)) return Collections.emptyList();
        return choice.options;
    }

    public boolean choose(UUID owner, Slot slot, String step, String selected) {
        if (!options(owner, slot, step).contains(selected)) return false;
        Template old = fitted.get(slot.plate);
        Map<String, String> traits = old == null ? new LinkedHashMap<>() : new LinkedHashMap<>(old.traits);
        traits.put(step, selected);
        fitted.put(slot.plate, new Template(choices.get(step).family, traits));
        catalogue.add(selected);
        return true;
    }

    /** Called with an authenticated team-bound receipt from the challenge system. No player-selected reward. */
    public boolean challenge(UUID owner, String challenge, UUID receipt) {
        String trait = rewards.get(challenge);
        if (paying || !team.equals(owner)
            || receipt == null
            || trait == null
            || proofs.containsKey(challenge)
            || proofs.containsValue(receipt)) return false;
        proofs.put(challenge, receipt);
        catalogue.add(trait);
        return true;
    }

    /** Exporting a prototype never includes activation dates, titles, experience or the original plate ID. */
    public Template template(UUID owner, Slot slot) {
        Template value = slot == null ? null : fitted.get(slot.plate);
        return value != null && eligible(owner, slot, value.family) != null ? value : null;
    }

    /** Check every local recipe and learned trait before one atomic debit. The target must already own a new plate. */
    public boolean assemble(UUID owner, Slot target, Template pattern, Assembly payment) {
        if (pattern == null || payment == null) return false;
        Progress current = eligible(owner, target, pattern.family);
        if (current == null || current.work != 0 || fitted.containsKey(target.plate)) return false;
        Map<String, Long> costs = new LinkedHashMap<>();
        for (Map.Entry<String, String> trait : pattern.traits.entrySet()) {
            Choice choice = choices.get(trait.getKey());
            if (choice == null || !choice.family.equals(pattern.family)
                || !choice.options.contains(trait.getValue())
                || !catalogue.contains(trait.getValue())) return false;
            costs.merge(choice.material, (long) choice.amount, Math::addExact);
        }
        paying = true;
        try {
            if (!payment.consume(target.plate, Collections.unmodifiableMap(costs))) return false;
            fitted.put(target.plate, pattern);
            return true;
        } finally {
            paying = false;
        }
    }
}
