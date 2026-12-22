package biotech.platform.gtnh.lotus;

import java.lang.ref.WeakReference;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.lotus.LotusRecipes;
import biotech.content.gtnh.lotus.LotusRecipes.Contract;
import biotech.core.industry.lotus.LotusResearch;
import biotech.core.industry.lotus.LotusResearch.Proof;
import biotech.core.industry.lotus.LotusResearch.Trial;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import gregtech.api.metatileentity.implementations.MTEExtendedPowerMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.recipe.check.SingleRecipeCheck;
import gregtech.api.util.GTRecipe;

/** Session-scoped, server-only observation. Original GT owns both recipe locks, timers, output buffers and EU. */
public final class LotusTile extends TileEntity {

    static final String KEY = "biotech:lotus_bench";
    LotusCargo cargo;
    private LotusRecord record;
    private NBTBase pending;
    private WeakReference<EntityPlayerMP> observer;
    private boolean linked, busy, frozen;
    private Observation attempt;
    private LotusSeat seat;

    private String location() {
        return worldObj.provider.dimensionId + "@" + xCoord + "," + yCoord + "," + zCoord;
    }

    void placed(EntityPlayerMP actor) {
        if (record != null || pending != null || frozen || !InteractionAccess.online(worldObj, actor)) return;
        UUID team = FlytrapTile.teamOf(actor);
        if (team == null) return;
        record = new LotusRecord(actor.getUniqueID(), team, location(), null);
        markDirty();
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        stop();
        cargo = null;
        frozen = false;
        record = null;
        pending = tag.hasKey(KEY) ? tag.getTag(KEY)
            .copy() : null;
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        if (pending != null) tag.setTag(KEY, pending.copy());
        else if (record != null) tag.setTag(KEY, record.write());
        else tag.removeTag(KEY);
    }

    @Override
    public void onChunkUnload() {
        stop();
        super.onChunkUnload();
    }

    @Override
    public void invalidate() {
        stop();
        super.invalidate();
    }

    private boolean ready() {
        if (!(worldObj instanceof WorldServer) || worldObj.isRemote || isInvalid() || frozen) return false;
        if (pending != null) {
            try {
                record = LotusRecord.read(location(), (NBTTagCompound) pending, id -> LotusRecipes.lookup(id).pair);
                pending = null;
            } catch (RuntimeException | LinkageError incompatible) {
                frozen = true;
                LogManager.getLogger(BioTech.ID)
                    .warn("Preserving unreadable lotus bench at " + location(), incompatible);
                return false;
            }
        }
        return record != null && record.site.equals(location());
    }

    UUID team() {
        return record.team;
    }

    boolean allowed(EntityPlayerMP actor) {
        if (!InteractionAccess.online(worldObj, actor) || !record.owner.equals(actor.getUniqueID())
            || actor.theItemInWorldManager.getGameType() != GameType.SURVIVAL
            || actor.capabilities.isCreativeMode
            || actor.getDistanceSq(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5) > 64
            || !record.team.equals(FlytrapTile.teamOf(actor))
            || !InteractionAccess.editable(worldObj, actor, xCoord, yCoord, zCoord)
            || isInvalid()
            || worldObj.getBlock(xCoord, yCoord, zCoord) != LotusStation.block
            || worldObj.getTileEntity(xCoord, yCoord, zCoord) != this) return false;
        FlytrapLedger journal = FlytrapLedger.get(worldObj);
        return journal.available() && record.team.equals(journal.resolve(record.team));
    }

    void use(EntityPlayerMP actor) {
        if (busy || !InteractionAccess.online(worldObj, actor)) return;
        if (!ready()) {
            say(actor, "frozen");
            return;
        }
        if (!allowed(actor) || actor.openContainer != actor.inventoryContainer
            || actor.inventory.getItemStack() != null) {
            say(actor, "denied");
            return;
        }
        if (observer != null && observer.get() != actor) stop();
        if (actor.isSneaking() && actor.getHeldItem() == null) {
            stop();
            say(actor, "stopped");
            return;
        }
        ItemStack held = actor.getHeldItem();
        boolean buffer = held != null && held.getItem() == Items.redstone;
        if (held != null && (held.getItem() != Items.paper && !buffer || held.stackSize < 1
            || held.getItemDamage() != 0
            || held.hasTagCompound())) {
            say(actor, "manual");
            return;
        }
        busy = true;
        try {
            LotusPorts ports = LotusPorts.find(this, actor, buffer || held == null && seat != null);
            LotusResearch history = record.history;
            if (ports == null) {
                stop();
                say(actor, "layout");
                say(actor, "settings");
            } else if (history != null && !ports.current(history, LotusRecipes.lookup(history.pair.id))) {
                stop();
                say(actor, "changed");
            } else if (buffer && (history == null || history.cold == null)) {
                say(actor, "buffer.study");
            } else if (history == null || history.cold == null) {
                observer = new WeakReference<>(actor);
                say(actor, history == null ? "watch.hot" : "watch.cold");
            } else if (held == null) {
                say(actor, seat != null ? "buffer.linked" : linked ? "linked" : "qualified");
            } else if (buffer) {
                LotusSeat next = LotusSeat.open(this, ports, record, LotusRecipes.lookup(history.pair.id));
                if (next == null) {
                    stop();
                    say(actor, "buffer.check");
                } else {
                    if (seat == null) attempt = null;
                    seat = next;
                    observer = new WeakReference<>(actor);
                    linked = true;
                    say(actor, "buffer.linked");
                }
            } else {
                if (!linked || seat != null) attempt = null;
                seat = null;
                observer = new WeakReference<>(actor);
                linked = true;
                say(actor, "linked");
            }
        } catch (RuntimeException | LinkageError incompatible) {
            fail(actor, incompatible);
        } finally {
            busy = false;
        }
    }

    private void stop() {
        observer = null;
        linked = false;
        seat = null;
        attempt = null;
    }

    private void fail(EntityPlayerMP actor, Throwable error) {
        stop();
        say(actor, "error");
        LogManager.getLogger(BioTech.ID)
            .warn("Stopped lotus bench at " + location(), error);
    }

    @Override
    public void updateEntity() {
        if (observer == null || busy) return;
        EntityPlayerMP actor = observer.get();
        if (actor == null || !ready() || !InteractionAccess.online(worldObj, actor)) {
            stop();
            return;
        }
        busy = true;
        try {
            observe(actor);
        } catch (RuntimeException | LinkageError incompatible) {
            fail(actor, incompatible);
        } finally {
            busy = false;
        }
    }

    private void begin(EntityPlayerMP actor, LotusPorts ports, boolean fire) {
        MTEExtendedPowerMultiBlockBase<?> machine = fire ? ports.furnace : ports.freezer;
        if (machine.mMaxProgresstime < 1 || machine.mProgresstime != 0) return;
        LotusResearch history = record.history;
        Contract process = history == null ? LotusRecipes.locked(LotusPorts.locked(ports.furnace))
            : LotusRecipes.lookup(history.pair.id);
        if (process == null || !ports.eligible(process)
            || history != null && !ports.current(history, process)
            || LotusPorts.locked(machine) != (fire ? process.blast : process.cool)
            || machine.lEUt >= 0
            || machine.lEUt < -machine.getMaxInputVoltage()) {
            stop();
            say(actor, "route");
            return;
        }
        UUID id = ports.identity(fire, true);
        if (id == null) {
            stop();
            say(actor, "changed");
            return;
        }
        attempt = new Observation(ports, fire, process, id);
        if (!attempt.running()) {
            stop();
            say(actor, "interrupted");
        }
    }

    private void observe(EntityPlayerMP actor) {
        LotusResearch history = record.history;
        boolean fire = history == null || linked;
        LotusPorts ports = LotusPorts.find(this, actor, seat != null);
        if (ports == null) {
            stop();
            say(actor, "interrupted");
            return;
        }
        if (seat != null) {
            LotusSeat.Result update = seat.advance(ports);
            if (update == LotusSeat.Result.INVALID) {
                stop();
                say(actor, "buffer.check");
                return;
            }
            if (update == LotusSeat.Result.SENT) say(actor, "sent");
        }
        MTEExtendedPowerMultiBlockBase<?> machine = fire ? ports.furnace : ports.freezer;
        if (attempt == null) {
            begin(actor, ports, fire);
            return;
        }
        Observation sample = attempt;
        if (!sample.matches(ports)) {
            stop();
            say(actor, "interrupted");
        } else if (machine.recipesDone != sample.before || !sample.running()) {
            attempt = null;
            Proof proof = sample.finish();
            if (proof == null) {
                stop();
                say(actor, "interrupted");
            } else if (linked) {
                if (seat == null ? ports.forward(history, sample.process, proof) : seat.store(proof)) {
                    say(actor, seat == null ? "sent" : "buffer.stored");
                    // GT can finish A and start B in one call. Observe B at zero only after A left the bus.
                    if (machine.mMaxProgresstime > 0) {
                        LotusPorts next = LotusPorts.find(this, actor, seat != null);
                        if (ports.same(next) && machine.mProgresstime == 0) begin(actor, next, true);
                        else {
                            stop();
                            say(actor, "interrupted");
                        }
                    }
                } else {
                    say(actor, seat == null ? "retained" : "buffer.full");
                    stop();
                }
            } else {
                if (history != null && !ports.current(history, sample.process)) {
                    stop();
                    say(actor, "changed");
                    return;
                }
                LotusResearch research = new LotusResearch(
                    sample.process.pair,
                    record.team,
                    fire ? proof : history.hot,
                    fire ? null : proof);
                record = new LotusRecord(record.owner, record.team, record.site, research);
                markDirty();
                say(
                    actor,
                    fire ? "earned.hot" : "earned.cold",
                    proof.duration,
                    proof.power,
                    proof.duration * proof.power);
                if (!fire) stop();
                say(actor, fire ? "watch.cold" : "qualified");
            }
        }
    }

    private static void say(EntityPlayerMP player, String key, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("biotech.lotus." + key, args));
    }

    /** The output bus must stay empty until the exact tick the original machine completes the locked operation. */
    private static final class Observation {

        final LotusPorts ports;
        final boolean fire;
        final MTEExtendedPowerMultiBlockBase<?> machine;
        final SingleRecipeCheck lock;
        final Contract process;
        final MTEHatchOutputBus output;
        final ItemStack unit;
        final long before, voltage;
        final int duration, heat;
        final Trial trial;

        Observation(LotusPorts ports, boolean fire, Contract process, UUID identity) {
            this.ports = ports;
            this.fire = fire;
            this.process = process;
            machine = fire ? ports.furnace : ports.freezer;
            output = fire ? ports.hot : ports.cold;
            lock = machine.getSingleRecipeCheck();
            GTRecipe recipe = fire ? process.blast : process.cool;
            unit = recipe.getOutput(0)
                .copy();
            before = machine.recipesDone;
            voltage = machine.getMaxInputVoltage();
            duration = machine.mMaxProgresstime;
            heat = fire ? ports.heat() : 0;
            trial = new Trial(identity, before, machine.getTotalRunTime(), voltage, -machine.lEUt, duration, heat);
        }

        boolean matches(LotusPorts now) {
            return ports.same(now) && machine.getSingleRecipeCheck() == lock
                && machine.getMaxInputVoltage() == voltage
                && (!fire || now.heat() == heat)
                && now.eligible(process);
        }

        boolean running() {
            return machine.mMaxProgresstime == duration && machine.mEfficiency == 10000
                && machine.mOutputItems != null
                && machine.mOutputItems.length == 1
                && ItemStack.areItemStacksEqual(machine.mOutputItems[0], unit)
                && (machine.mOutputFluids == null || machine.mOutputFluids.length == 0)
                && trial.running(
                    machine.getTotalRunTime(),
                    machine.mProgresstime,
                    machine.recipesDone,
                    -machine.lEUt,
                    LotusPorts.units(output, null));
        }

        Proof finish() {
            return trial.finish(
                machine.getTotalRunTime(),
                machine.getLastWorkingTick(),
                machine.recipesDone,
                LotusPorts.units(output, unit));
        }
    }
}
