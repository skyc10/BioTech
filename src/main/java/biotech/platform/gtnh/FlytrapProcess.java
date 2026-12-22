package biotech.platform.gtnh;

import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.gtnewhorizon.gtnhlib.teams.TeamManager;

import biotech.content.gtnh.FlytrapBalance;
import biotech.content.gtnh.PlatinumRecipe;
import biotech.content.gtnh.SifterOrgans;
import biotech.content.plan.SifterGrowth;
import biotech.core.batch.BatchCalculator;
import biotech.core.batch.BatchPlan;
import biotech.core.batch.Talent;
import biotech.core.batch.WorkOrder;
import biotech.core.batch.WorkOrder.Stage;
import biotech.core.progress.MachineRegistry.Plate;
import biotech.core.symbiosis.OrganRules.Frame;
import biotech.platform.gtnh.construction.SiteTile;
import biotech.platform.gtnh.lunar.LunarStation;
import biotech.platform.gtnh.machine.FlytrapStructure;
import biotech.platform.gtnh.order.CommittedBatch;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.resonance.ResonanceModule;
import biotech.presentation.FlytrapView;

/** Runs exclusively on the logical server. Only a paid tick may advance a charged batch. */
final class FlytrapProcess {

    private final FlytrapTile tile;
    private final FlytrapState data;
    private FlytrapStructure ports;
    private ItemStack validatedOrgan;
    private Frame validatedFrame;
    private int retry;
    private long deliveryUntil;
    private int lastDelivered = -1;
    private String status = "checking";
    private String detail = "";

    FlytrapProcess(FlytrapTile tile, FlytrapState data) {
        this.tile = tile;
        this.data = data;
    }

    void refresh() {
        ports = null;
        retry = 0;
        status = data.paused ? "paused" : "checking";
        detail = "";
    }

    private void waitFor(String reason) {
        status = reason;
        retry = 9;
    }

    private boolean inspect() {
        ports = FlytrapStructure.inspect(
            tile.getWorldObj(),
            tile.xCoord,
            tile.yCoord,
            tile.zCoord,
            data.front,
            BioTech.frame,
            BioTech.glass,
            BioTech.stem,
            BioTech.controller);
        if (ports.error != null) {
            detail = ports.error;
            waitFor(detail.startsWith("UNLOADED") ? "unloaded" : "structure");
            return false;
        }
        int repaired = ports.service(data.maintenance);
        if (repaired != data.maintenance) {
            data.maintenance = repaired;
            tile.markDirty();
        }
        if (repaired != 63) {
            detail = Integer.bitCount(repaired) + "/6";
            waitFor("maintenance");
            return false;
        }
        return true;
    }

    void tick() {
        if (data.frozen()) return;
        if (retry > 0) {
            retry--;
            return;
        }
        detail = "";
        World world = tile.getWorldObj();
        FlytrapLedger ledger = FlytrapLedger.get(world);
        if (!ledger.available()) {
            waitFor("disabled");
            return;
        }
        // Persist the successor on first use, including a controller unloaded throughout the merge.
        UUID successor = ledger.resolve(data.team);
        if (successor != null && !successor.equals(data.team)) {
            data.team = successor;
            tile.markDirty();
        }
        if (data.team == null || TeamManager.getTeamById(data.team) == null) {
            waitFor("team");
            return;
        }
        if (data.paused) {
            waitFor("paused");
            return;
        }

        PlatinumRecipe recipe = BioTech.recipe;
        if (recipe == null || recipe.error != null) {
            waitFor("recipe");
            if (recipe != null) detail = recipe.error;
            return;
        }
        if (!validHost(ledger)) {
            waitFor("organ");
            return;
        }

        // Always rescan before consuming, delivering or paying the last tick, including after reload.
        WorkOrder current = data.batch == null ? null : data.batch.order;
        boolean rescan = current == null || current.stage() != Stage.RUNNING
            || current.progress() + 1 == current.plan.ticks
            || current.progress() % 10 == 0
            || data.maintenance != 63
            || ports == null
            || !ports.live();
        if (rescan && !inspect()) return;
        if (ports.voltage() < recipe.power) {
            waitFor("voltage");
            return;
        }
        if (current == null) {
            if (!start(recipe, ledger)) return;
        } else if (rescan && !matchesCharge(ledger)) {
            throw new IllegalStateException("Saved batch no longer matches content or organ");
        }

        WorkOrder order = data.batch.order;
        if (order.stage() == Stage.RUNNING) {
            if (order.plan.power > ports.powerLimit()) {
                waitFor("voltage");
                return;
            }
            if (!ports.drain(order.plan.power)) {
                status = "power";
                return;
            }
            status = "running";
            boolean finished = order.tick(true);
            // The converter acts only on this already paid, ordinary order. Revalidate the last step and sink.
            if (!finished) {
                int extra = ResonanceModule.paidSteps(
                    tile,
                    data.team,
                    data.device,
                    order,
                    () -> (rescan || (inspect() && matchesCharge(ledger)))
                        && ports.fits(data.batch.output, order.plan.units * recipe.maximumPerUnit));
                for (int i = 0; i < extra && !finished; i++) finished = order.tick(true);
            }
            world.markTileEntityChunkModified(tile.xCoord, tile.yCoord, tile.zCoord, tile);
            if (!finished) return;
        }
        if (order.stage() == Stage.OUTPUT) {
            int accepted = ports.deliver(data.batch.output, order.remaining());
            order.accept(accepted);
            if (accepted > 0) tile.markDirty();
            if (order.stage() == Stage.OUTPUT) {
                if (ports.live() && !ports.fits(data.batch.output, 1)) ledger.stalled(data.team, order);
                waitFor("output");
                return;
            }
        }
        if (order.stage() != Stage.DELIVERED) throw new IllegalStateException("Unexpected order stage");
        finish(ledger);
    }

    private boolean start(PlatinumRecipe recipe, FlytrapLedger ledger) {
        int inputs = ports.countInput(recipe.input);
        if (inputs != 0 && !data.commissioned && SiteTile.reserved(tile)) {
            waitFor("paused");
            return false;
        }
        if (inputs == 0) {
            waitFor("idle");
            return false;
        }
        int limit = (int) Math.min(BioTech.balance.rules.expandedParallel, ports.powerLimit() / recipe.power);
        if (limit == 0) {
            waitFor("voltage");
            return false;
        }
        int leaves = data.useLeaves && BioTech.leaf != null ? ports.countLeaves(BioTech.leaf) : 0;
        BatchPlan plan = BatchCalculator.plan(
            BioTech.balance.rules,
            recipe.ticks,
            recipe.power,
            inputs,
            leaves,
            limit,
            selected(ledger),
            data.plate != null,
            data.spareTail);
        if (!ports.fits(recipe.output, plan.units * recipe.maximumPerUnit)) {
            waitFor("output");
            return false;
        }
        if (!ports.hasPower(plan.power)) {
            waitFor("power");
            return false;
        }
        Plate sifter = activeSifter(ledger);
        if (data.plate != null && (sifter == null || !sifter.canCredit(plan.units))) {
            waitFor("organ");
            return false;
        }
        int originalTicks = plan.ticks;
        int speed = sifter == null ? 0 : SifterGrowth.bonusPercent(sifter.units());
        plan = SifterGrowth.apply(plan, speed);
        long sequence = sifter == null ? 0 : Math.addExact(sifter.lastSequence(), 1);
        // Prepare the complete record before the atomic two-bus edit. Discard it if the inventories changed.
        WorkOrder order = WorkOrder.start(UUID.randomUUID(), plan, recipe.roll(tile.getWorldObj().rand, plan.units));
        CommittedBatch prepared = new CommittedBatch(
            order,
            recipe.input,
            BioTech.leaf,
            recipe.output,
            data.plate,
            sequence,
            originalTicks,
            speed);
        if (!ports.consume(recipe.input, plan.units, BioTech.leaf, plan.additives)) {
            waitFor("checking");
            return false;
        }
        data.batch = prepared;
        data.commissioned = true;
        tile.markDirty();
        return true;
    }

    /** Cache only the GT item-to-frame mapping. Recheck the live binding, location and counters on every use. */
    private Frame fittedFrame() {
        if (data.plate == null || data.organ == null
            || !data.organ.hasTagCompound()
            || !data.plate.toString()
                .equalsIgnoreCase(
                    data.organ.getTagCompound()
                        .getString(SifterOrgans.PLATE_KEY)))
            return null;
        if (ItemStack.areItemStacksEqual(validatedOrgan, data.organ)) return validatedFrame;
        return SifterOrgans.frame(data.organ);
    }

    private Plate activeSifter(FlytrapLedger ledger) {
        return data.plate == null ? null
            : ledger.activeSifter(data.team, data.plate, data.device, tile.location(), fittedFrame());
    }

    boolean validHost(FlytrapLedger ledger) {
        if (data.plate == null) return data.organ == null;
        if (data.organ == null) return false;
        if (ItemStack.areItemStacksEqual(validatedOrgan, data.organ))
            return ledger.bound(data.plate, data.team, data.device, tile.location());
        Frame frame = fittedFrame();
        if (!ledger.trackSifter(data.team, data.plate, data.device, tile.location(), frame, false)) return false;
        validatedOrgan = data.organ.copy();
        validatedFrame = frame;
        return true;
    }

    boolean validBatch(FlytrapLedger ledger) {
        return validHost(ledger) && matchesCharge(ledger);
    }

    /** Read-only checks for recovery, service and inspection. Never create a legacy frame from a preview. */
    boolean matchesCharge(FlytrapLedger ledger) {
        Plate sifter = activeSifter(ledger);
        if (data.plate == null ? data.organ != null : sifter == null) return false;
        if (data.batch == null) return true;
        return !ledger.hasDelivery(data.team, data.batch.order.id) && data.batch.matchesSifter(sifter)
            && data.batch.matches(BioTech.recipe, BioTech.leaf);
    }

    void finish(FlytrapLedger ledger) {
        WorkOrder order = data.batch.order;
        if (order.stage() != Stage.DELIVERED || !matchesCharge(ledger))
            throw new IllegalStateException("Unsettled order or invalid plate before completion");
        if (data.plate != null
            && !ledger.work(data.plate, data.team, data.device, data.batch.sequence, order.plan.units)) {
            throw new IllegalStateException("Unexpected plate sequence");
        }
        ledger.delivered(
            data.team,
            data.plate,
            order,
            tile.getWorldObj()
                .getTotalWorldTime(),
            BioTech.balance.epReward);
        // A zero roll completes an order but cannot prove material has ever left this machine.
        if (order.rolled() > 0) data.lastDelivery = order.id;
        data.batch = null;
        lastDelivered = order.rolled();
        // An optional observation cannot undo a completed delivery or reopen the order.
        if (order.plan.hasOrgan) LunarStation
            .moonWork(tile.getWorldObj(), ledger, data.team, data.plate, data.device, tile.location(), order);
        deliveryUntil = tile.getWorldObj()
            .getTotalWorldTime() + 60;
        status = "complete";
        tile.markDirty();
    }

    private Talent selected(FlytrapLedger ledger) {
        Talent talent = Talent.fromId(data.selection);
        return ledger.learned(data.team, talent) && BioTech.balance.talentCost <= BioTech.balance.capacity ? talent
            : Talent.NONE;
    }

    FlytrapView view() {
        FlytrapLedger ledger = FlytrapLedger.get(tile.getWorldObj());
        FlytrapBalance balance = BioTech.balance;
        WorkOrder order = data.batch == null ? null : data.batch.order;
        PlatinumRecipe recipe = BioTech.recipe;
        boolean live = ports != null && ports.live() && recipe != null && recipe.error == null;
        Plate sifter = activeSifter(ledger);
        // Never expose the hidden roll during production. In particular cancellation cannot preview the result.
        int pending = order != null && order.stage() == Stage.OUTPUT ? order.remaining() : 0;
        return FlytrapView.builder()
            .state(data.frozen() ? "frozen" : status, data.frozen() ? data.fault : detail, data.front.name())
            .batch(data.batchId(), order == null ? null : order.plan, order == null ? 0 : order.progress(), pending)
            .stock(
                live ? ports.countInput(recipe.input) : 0,
                live ? ports.countLeaves(BioTech.leaf) : 0,
                BioTech.leaf != null,
                live)
            .delivered(
                tile.getWorldObj()
                    .getTotalWorldTime() < deliveryUntil ? lastDelivered : -1)
            .options(data.paused, data.useLeaves, data.spareTail)
            .talents(
                ledger.ep(data.team),
                ledger.learned(data.team, Talent.GROWTH),
                ledger.learned(data.team, Talent.EFFICIENCY),
                selected(ledger))
            .organ(sifter == null ? "" : sifter.name, sifter == null ? 0 : sifter.units())
            .rules(balance.rules, balance.capacity, balance.talentCost, balance.epCost)
            .build();
    }
}
