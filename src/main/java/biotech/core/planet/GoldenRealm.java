package biotech.core.planet;

import java.util.Collections;
import java.util.Objects;
import java.util.UUID;

import biotech.core.campaign.ProjectGate;
import biotech.core.campaign.ProjectGate.Reason;
import biotech.core.campaign.ProjectGate.Site;
import biotech.core.industry.IndustryLedger;
import biotech.core.industry.IndustryLedger.Job;
import biotech.core.industry.IndustryLedger.Node;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Operation;
import biotech.core.industry.ProcessRoute.Resource;

/**
 * One verified precious-metal reconstruction. The caller supplies the UEV voltage, actual rates and material
 * keys. Its team ledger owns all fluids, paid progress, blocked deliveries and duplicate-order protection.
 */
public final class GoldenRealm {

    public static final String MACHINE = "biotech:golden_realm";
    private static final String REBUILT = "biotech:reconstructed/";

    public final UUID team;
    public final String product;
    public final String origin;
    public final Resource reconstructed;
    public final ProcessRoute route;
    private final ProjectGate.Requirement gate;

    /** The first real specimen is identified by the original product key. The origin is a separate research key. */
    public GoldenRealm(UUID team, String recipe, String product, String origin, String water, long volume,
        String essence, long consumed, long voltage, long power, int ticks, long amount) {
        this.team = Objects.requireNonNull(team);
        this.product = product;
        this.origin = origin;
        if (product.equals(origin) || water.equals(essence)
            || isReconstructed(product)
            || isReconstructed(origin)
            || isReconstructed(water)
            || isReconstructed(essence)) {
            throw new IllegalArgumentException("Invalid reconstruction mapping");
        }
        gate = new ProjectGate.Requirement(
            MACHINE,
            voltage,
            power,
            product,
            origin,
            null,
            false,
            Collections.emptySet());
        reconstructed = marked(ProcessRoute.item(product));
        route = new ProcessRoute(
            recipe,
            new ProcessRoute.Step(recipe, MACHINE, voltage, power, ticks).first(product)
                .research(origin)
                .fluidIn(water, volume)
                .fluidIn(essence, consumed)
                .itemOut(reconstructed.id, amount));
    }

    /** Evidence must come from the server's real acquisition and research records. Never infer it from inventory. */
    public Reason check(Site site) {
        return ProjectGate.check(team, site, gate);
    }

    public Result reserve(IndustryLedger ledger, Site site, UUID order) {
        if (check(site) != Reason.READY) return Result.NOT_ALLOWED;
        return ledger.reserve(order, route, node(site));
    }

    /** Recheck the same recipe and the team's current evidence immediately before paying both fluid costs. */
    public Result start(IndustryLedger ledger, Site site, UUID order) {
        if (check(site) != Reason.READY || !matches(ledger.active(order))) return Result.NOT_ALLOWED;
        return ledger.start(order, node(site));
    }

    private Node node(Site site) {
        return new Node(MACHINE, site.voltage, site.clean, site.authorized, site.loaded, route.id).first(product)
            .research(origin);
    }

    private boolean matches(Job job) {
        if (job == null || !MACHINE.equals(job.node)
            || !route.id.equals(job.route.id)
            || job.route.operations.size() != 1) return false;
        Operation op = job.route.operations.get(0);
        return route.id.equals(op.recipe) && MACHINE.equals(op.circuit)
            && product.equals(op.first)
            && origin.equals(op.research)
            && gate.voltage == op.voltage
            && gate.power == op.power
            && route.ticks == op.ticks
            && route.startup.equals(op.inputs)
            && route.outputs.equals(op.outputs)
            && !op.clean
            && op.mold == null;
    }

    /** A paid tick receipt identifies its absolute position. Replaying a receipt cannot advance another tick. */
    public Result paidTick(IndustryLedger ledger, UUID order, int through, long paid) {
        return paidTick(ledger, order, through, paid, this);
    }

    /** A trusted historical rule can finish paid work at its old rates, without silently remapping materials. */
    public Result paidTick(IndustryLedger ledger, UUID order, int through, long paid, GoldenRealm revision) {
        Job job = ledger.active(order);
        if (revision == null || !team.equals(revision.team)
            || !route.id.equals(revision.route.id)
            || !product.equals(revision.product)
            || !origin.equals(revision.origin)
            || !route.startup.keySet()
                .equals(revision.route.startup.keySet())
            || !revision.matches(job)
            || !IndustryLedger.RUNNING.equals(job.stage)) return Result.WRONG_STAGE;
        if (through <= job.paidTicks) return Result.DUPLICATE;
        if (through != job.paidTicks + 1 || paid != revision.gate.power) return Result.POWER;
        return ledger.advance(order, through);
    }

    static boolean isReconstructed(String id) {
        return id != null && id.startsWith(REBUILT);
    }

    /** A separate logical lot prevents stacking with the first specimen or an ordinary recyclable product. */
    private static Resource marked(Resource output) {
        if (isReconstructed(output.id)) return output;
        String id = REBUILT + output.id.replace(':', '/');
        return output.fluid ? ProcessRoute.fluid(id) : ProcessRoute.item(id);
    }

    /** Carry the restriction through processing, byproducts and mixtures. An untraced output is restricted too. */
    public static Resource derived(Resource output, Resource... inputs) {
        if (inputs.length == 0) return marked(output);
        for (Resource input : inputs) {
            if (input == null || isReconstructed(input.id)) return marked(output);
        }
        return output;
    }

    /** The allowlist must also verify the exact ordinary item and its provenance. This is a quote, not a credit. */
    public static long recoverable(Resource actual, Resource permitted, long quantity, long essencePerUnit) {
        if (actual == null || !actual.equals(permitted) || isReconstructed(actual.id)) return 0;
        if (quantity <= 0 || essencePerUnit <= 0) throw new IllegalArgumentException("Invalid recovery quantities");
        return Math.multiplyExact(quantity, essencePerUnit);
    }

    /** Only a fully traced, ordinary input may enter a paid essence-recovery operation. */
    public static ProcessRoute recovery(String recipe, String selector, Resource actual, Resource permitted,
        long quantity, String essence, long essencePerUnit, long voltage, long power, int ticks) {
        long output = recoverable(actual, permitted, quantity, essencePerUnit);
        if (output == 0 || actual.id.equals(essence) || isReconstructed(essence)) return null;
        ProcessRoute.Step step = new ProcessRoute.Step(recipe, selector, voltage, power, ticks);
        if (actual.fluid) step.fluidIn(actual.id, quantity);
        else step.itemIn(actual.id, quantity);
        return new ProcessRoute(recipe, step.fluidOut(essence, output));
    }
}
