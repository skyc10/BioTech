package biotech.platform.gtnh.bill;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.event.ClickEvent;
import net.minecraft.event.HoverEvent;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

import biotech.content.gtnh.bill.BillBook;
import biotech.content.gtnh.bill.BillBook.Product;
import biotech.content.gtnh.bill.BillStructures;
import biotech.content.gtnh.bill.PlanQuote;
import biotech.content.gtnh.bill.PlanQuote.Part;
import biotech.content.plan.KitExtension;
import biotech.content.plan.StructureKit;
import biotech.presentation.MakeHint;
import biotech.presentation.bill.BatchBill;
import biotech.presentation.bill.BillPlan;
import biotech.presentation.bill.PlanRequest;

/** Rebuild each page from the current caller's detached stock. No pending session or shared shopping list. */
final class PlanCommand {

    private static final String PREFIX = "biotech.bill.plan.";

    private PlanCommand() {}

    static List<String> complete(String[] args, BillBook book) {
        if (args.length == 2) {
            List<String> options = book.options(args[1].isEmpty());
            options.add("set");
            options.add("add");
            return CommandBase.getListOfStringsFromIterableMatchingLastWord(args, options);
        }
        if ("add".equalsIgnoreCase(args[1])) {
            if (args.length == 3) {
                List<String> options = new ArrayList<>();
                for (KitExtension extension : KitExtension.values()) options.add(extension.id);
                return CommandBase.getListOfStringsFromIterableMatchingLastWord(args, options);
            }
            if (KitExtension.named(args[2]) == null) return null;
            if (args.length == 4) return CommandBase.getListOfStringsMatchingLastWord(args, "1", "4", "16", "64");
            if (args.length == 5) {
                // Only the first page is guaranteed without inspecting stock and expanding recipes.
                try {
                    new PlanRequest(Arrays.copyOf(args, 4));
                } catch (IllegalArgumentException invalid) {
                    return null;
                }
                return CommandBase.getListOfStringsMatchingLastWord(args, "1");
            }
            return null;
        }
        if ("set".equalsIgnoreCase(args[1])) return BillStructures.complete(Arrays.copyOfRange(args, 1, args.length));
        if (args.length == 3 && book.named(args[1]) != null)
            return CommandBase.getListOfStringsMatchingLastWord(args, "1", "4", "16", "64");
        return null;
    }

    static void show(EntityPlayerMP player, String[] args, BillBook book, List<ItemStack> stock) {
        PlanRequest request;
        try {
            request = new PlanRequest(args);
        } catch (IllegalArgumentException invalid) {
            throw new WrongUsageException(PREFIX + "usage");
        }
        Product product = request.set ? null : book.named(request.name);
        KitExtension extension = extension(request);
        StructureKit kit = extension != null ? extension.kit : request.set ? StructureKit.named(request.name) : null;
        if (kit == null && product == null) throw new CommandException(PREFIX + "unknown");
        PlanQuote quote;
        try {
            quote = extension == null ? new PlanQuote(book, product, kit, request.quantity, stock)
                : new PlanQuote(book, extension, request.quantity, stock);
        } catch (ArithmeticException tooLarge) {
            throw new CommandException("biotech.bill.overflow");
        } catch (IllegalArgumentException unsafe) {
            throw new CommandException(PREFIX + "unsafe");
        }
        if (!request.set && quote.bill.steps.isEmpty()) throw new CommandException(PREFIX + "unknown");
        Object name = request.set ? kit.id : new ChatComponentTranslation(product.translation);
        for (IChatComponent line : page(request, name, quote.bill.energy, rows(quote))) player.addChatMessage(line);
    }

    private static List<IChatComponent> rows(PlanQuote quote) {
        List<IChatComponent> rows = new ArrayList<>();
        BillPlan<Part> bill = quote.bill;
        bill.fluids.forEach((key, amount) -> rows.add(BillCommand.fluid(quote.fluid(key), amount)));
        for (Map.Entry<Part, BillPlan.Step> entry : bill.steps.entrySet()) {
            Part part = entry.getKey();
            BillPlan.Step step = entry.getValue();
            IChatComponent name = new ChatComponentTranslation(part.product.translation);
            if (step.batches == 0) {
                rows.add(text("covered", name, step.covered));
                continue;
            }
            MakeHint hint = part.product.hint;
            IChatComponent machine = part.workbench() ? text("table") : text("machine", hint.tier, hint.selector);
            IChatComponent line = text(
                "make",
                name,
                step.covered,
                machine,
                step.batches,
                step.output,
                step.spare,
                step.ready);
            BillCommand.link(line, part.product.name, step.required - step.covered);
            rows.add(line);
        }
        for (Map.Entry<Part, BatchBill.Line> entry : bill.supplies.entrySet()) {
            Part part = entry.getKey();
            BatchBill.Line line = entry.getValue();
            if (line.missing == 0) continue;
            Object name = BillCommand.label(part.ingredient);
            rows.add(text(part.gregTech ? "gt" : "buy", name, line.missing, line.required));
        }
        if (rows.isEmpty()) rows.add(text("ready"));
        return rows;
    }

    static List<IChatComponent> page(PlanRequest request, Object name, long energy, List<IChatComponent> rows) {
        if (rows.size() > PlanRequest.MAX_PAGES * PlanRequest.PAGE_SIZE) throw new CommandException(PREFIX + "unsafe");
        int pages = (rows.size() + PlanRequest.PAGE_SIZE - 1) / PlanRequest.PAGE_SIZE;
        if (request.page > pages) throw new CommandException(PREFIX + "page", pages);
        int start = (request.page - 1) * PlanRequest.PAGE_SIZE;
        List<IChatComponent> result = new ArrayList<>();
        KitExtension extension = extension(request);
        if (extension != null) {
            long pieces = extension.parts()
                .values()
                .stream()
                .mapToLong(Integer::longValue)
                .sum() * request.quantity;
            result.add(text("add", text("target." + extension.id), request.quantity, pieces, request.page, pages));
            result.add(assumption(extension));
        } else {
            result.add(text(request.set ? "set" : "product", name, request.quantity, request.page, pages));
        }
        result.add(text("cost", energy));
        result.addAll(rows.subList(start, Math.min(start + PlanRequest.PAGE_SIZE, rows.size())));
        if (request.set && extension == null) {
            IChatComponent shortcuts = shortcuts(StructureKit.named(request.name), request.quantity);
            if (shortcuts != null) result.add(shortcuts);
        }
        IChatComponent footer = new ChatComponentText("");
        if (request.page > 1) footer.appendSibling(link("previous", request.command(request.page - 1)))
            .appendText(" ");
        footer.appendSibling(link("refresh", request.command(request.page)));
        if (request.page < pages) footer.appendText(" ")
            .appendSibling(link("next", request.command(request.page + 1)));
        if (extension != null) {
            String label = extension.kit == StructureKit.BAMBOO ? "desk" : "whole";
            footer.appendText(" ")
                .appendSibling(link(label, first("set", extension.kit.id, request.quantity)));
        }
        result.add(footer);
        return result;
    }

    private static KitExtension extension(PlanRequest request) {
        if (!request.add) return null;
        KitExtension extension = KitExtension.named(request.name);
        if (extension == null) throw new CommandException(PREFIX + "unknown");
        return extension;
    }

    private static IChatComponent assumption(KitExtension extension) {
        return text("assume", text("keep." + extension.id));
    }

    /** A different target has its own page count. Always re-enter on page one with the same number of sites. */
    private static String first(String kind, String id, int quantity) {
        return new PlanRequest("plan", kind, id, Integer.toString(quantity)).command(1);
    }

    private static IChatComponent shortcuts(StructureKit kit, int quantity) {
        IChatComponent line = null;
        for (KitExtension extension : KitExtension.values()) {
            if (extension.kit != kit) continue;
            if (line == null) line = text("choices");
            IChatComponent action = link("target." + extension.id, first("add", extension.id, quantity));
            action.getChatStyle()
                .setChatHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, assumption(extension)));
            line.appendText(" ")
                .appendSibling(action);
        }
        return line;
    }

    private static IChatComponent link(String key, String command) {
        IChatComponent line = text(key);
        line.getChatStyle()
            .setColor(EnumChatFormatting.GREEN)
            .setUnderlined(true)
            .setChatClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
        return line;
    }

    private static ChatComponentTranslation text(String key, Object... args) {
        return new ChatComponentTranslation(PREFIX + key, args);
    }
}
