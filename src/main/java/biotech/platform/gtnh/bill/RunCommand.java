package biotech.platform.gtnh.bill;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.event.ClickEvent;
import net.minecraft.event.HoverEvent;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;

import biotech.content.gtnh.EdenCrop;
import biotech.content.plan.Era;
import biotech.content.plan.FirstRun;
import biotech.content.plan.FirstRun.Mode;
import biotech.content.plan.StructureKit;
import biotech.content.plan.story.EvePath.Project;
import biotech.content.plan.story.EvePath.State;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.story.PathProgress;
import biotech.presentation.SeedAdvice;

/** A private chat snapshot. Never retain a player, inspect a placed machine or submit a transaction. */
final class RunCommand {

    private static final String PREFIX = "biotech.run.";

    private RunCommand() {}

    static List<String> complete(String[] args) {
        if (args.length != 2) return null;
        List<String> options = new ArrayList<>();
        String prefix = args[1].toLowerCase(Locale.ROOT);
        for (Era era : Era.values()) if (era.label.toLowerCase(Locale.ROOT)
            .startsWith(prefix)) options.add(era.label);
        return options;
    }

    static void show(EntityPlayerMP actor, String[] args) {
        Era requested;
        try {
            requested = FirstRun.parse(args);
        } catch (IllegalArgumentException invalid) {
            throw new WrongUsageException(PREFIX + "usage");
        }
        // BillCommand has already checked that this is a real, connected player.
        World world = actor.worldObj;
        UUID team = FlytrapTile.teamOf(actor);
        FlytrapLedger ledger = FlytrapLedger.get(world);
        State state = PathProgress.read(world, team, ledger);
        List<IChatComponent> lines = page(
            new FirstRun(state, requested),
            actor.inventory.mainInventory,
            actor.inventory.getInventoryStackLimit(),
            species -> ledger.harvested(team, species));
        if (!InteractionAccess.online(world, actor)) return;
        if (team == null || !team.equals(FlytrapTile.teamOf(actor))
            || !ledger.available()
            || ledger != FlytrapLedger.get(world)
            || !team.equals(ledger.resolve(team))) {
            actor.addChatMessage(tr("unknown"));
            return;
        }
        lines.forEach(actor::addChatMessage);
    }

    static List<IChatComponent> page(FirstRun order, ItemStack[] slots, int limit, Predicate<String> harvested) {
        List<IChatComponent> lines = new ArrayList<>();
        Era tier = order.tier;
        if (order.mode == Mode.UNKNOWN) lines.add(tr("unknown"));
        else if (order.mode == Mode.COMPLETE) lines.add(tr("complete"));
        else {
            String status = order.recorded ? "recorded" : tier == order.target ? "next" : "preview";
            if (tier == Era.UMV && order.project == Project.REBOOK) status = "released";
            String machine = tier.machine.substring(tier.machine.indexOf(':') + 1);
            IChatComponent name = new ChatComponentTranslation("tile.biotech." + machine + ".name");
            lines.add(tr("header", tier.label, name, tr(status)));
            if (order.mode == Mode.GUIDE) {
                if (RunSteps.describe(order, lines)) {
                    IChatComponent supply = stock(order, slots, limit, harvested);
                    if (supply != null) lines.add(supply);
                } else lines.add(tr("mapping"));
            } else if (order.mode == Mode.FINISHED) lines.add(tr("finished"));
            else lines.add(
                new ChatComponentTranslation(
                    "biotech.path." + order.mode.name()
                        .toLowerCase(Locale.ROOT)));
            lines.add(tr("scope"));
        }
        lines.add(links(order));
        return lines;
    }

    private static IChatComponent stock(FirstRun order, ItemStack[] slots, int limit, Predicate<String> harvested) {
        switch (order.tier) {
            case ULV:
                return supply("wheat", Items.wheat_seeds, 1, slots, limit);
            case MV:
            case HV:
                // A carrot harvest does not unlock wheat. Quote one eligible species, never pool multiple groups.
                EdenCrop chosen = null;
                int best = -1;
                for (EdenCrop crop : EdenCrop.values()) {
                    if (!harvested.test(crop.species)) continue;
                    int amount = count(crop.seed, slots, limit);
                    if (amount < 0) return tr("invalid");
                    if (amount > best) {
                        chosen = crop;
                        best = amount;
                    }
                }
                if (chosen == null) return tr("harvest");
                int need = order.tier == Era.MV ? SeedAdvice.GROUP : EdenCrop.PLANTS;
                return quote(
                    chosen.name()
                        .toLowerCase(Locale.ROOT),
                    best,
                    need);
            case UHV:
                if (!order.recorded && order.project != Project.STUDIED) return null;
                return supply("water", Items.water_bucket, 1, slots, limit);
            case UEV:
                return supply("water", Items.water_bucket, 1, slots, limit);
            case UMV:
                if (order.recorded && order.project != Project.REBOOK) return null;
                return supply("paper", Items.paper, 1, slots, limit);
            case UXV:
                return order.recorded ? null : supply("flint", Items.flint, 1, slots, limit);
            default:
                return null;
        }
    }

    private static IChatComponent supply(String id, Item item, int need, ItemStack[] slots, int limit) {
        return quote(id, count(item, slots, limit), need);
    }

    private static IChatComponent quote(String id, int amount, int need) {
        return amount < 0 ? tr("invalid") : tr("supply", tr(id), amount, need, Math.max(0, need - amount));
    }

    /** Count one vanilla example only, excluding tags, names, extensions and all foreign items. */
    static int count(Item item, ItemStack[] slots, int limit) {
        if (item == null || slots == null || slots.length < 36 || limit < 1) return -1;
        IdentityHashMap<ItemStack, Boolean> seen = new IdentityHashMap<>();
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = slots[i];
            if (stack == null || stack.getItem() != item || stack.hasTagCompound() || stack.getItemDamage() != 0)
                continue;
            if (stack.stackSize < 1 || stack.stackSize > Math.min(64, Math.min(limit, stack.getMaxStackSize()))
                || seen.put(stack, Boolean.TRUE) != null) return -1;
            count += stack.stackSize;
        }
        return count;
    }

    private static IChatComponent links(FirstRun order) {
        IChatComponent links = new ChatComponentText("");
        if (order.mode == Mode.COMPLETE) button(links, "final", "/biobill run MAX");
        if (order.mode == Mode.REBOOK) button(links, "renew", "/biobill run UMV");
        if (order.tier != null) {
            String label = order.tier.label;
            button(links, "manual", "/biobook " + label);
            button(links, "english", "/biobook " + label + " en");
            button(links, "parts", "/biobill " + label);
            StructureKit kit = order.kit();
            if (kit != null) button(links, "kit", "/biobill set " + kit.id);
        } else {
            button(links, "route", "/biobook path");
            button(links, "english", "/biobook path en");
        }
        return links;
    }

    /** Fixed read-only destinations. A chat click must pass the destination command's normal checks again. */
    private static void button(IChatComponent row, String key, String command) {
        IChatComponent button = tr(key);
        button.getChatStyle()
            .setColor(EnumChatFormatting.AQUA)
            .setUnderlined(true)
            .setChatClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
            .setChatHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ChatComponentText(command)));
        if (!row.getSiblings()
            .isEmpty()) row.appendText(" · ");
        row.appendSibling(button);
    }

    static ChatComponentTranslation tr(String key, Object... args) {
        return new ChatComponentTranslation(PREFIX + key, args);
    }
}
