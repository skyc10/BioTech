package biotech.platform.gtnh.bill;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.event.ClickEvent;
import net.minecraft.event.HoverEvent;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import biotech.content.gtnh.bill.BillBook;
import biotech.content.gtnh.bill.BillBook.Product;
import biotech.content.gtnh.bill.BillStructures;
import biotech.content.gtnh.bill.RecipeBill;
import biotech.content.gtnh.bill.RecipeBill.Ingredient;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.InteractionAccess;
import biotech.presentation.bill.BatchBill;
import biotech.presentation.bill.BillRequest;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;

/** Voluntary, private quote for the requesting player. No world, route, container or inventory changes. */
public final class BillCommand extends CommandBase {

    private static final String PREFIX = "biotech.bill.";
    private BillBook book;

    /** Build once per server, after registration. Never retain a player or an inventory snapshot. */
    private BillBook book() {
        if (book == null) book = new BillBook();
        return book;
    }

    @Override
    public String getCommandName() {
        return "biobill";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return PREFIX + "usage";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public boolean canCommandSenderUseCommand(ICommandSender sender) {
        if (!(sender instanceof EntityPlayerMP)) return false;
        EntityPlayerMP player = (EntityPlayerMP) sender;
        return InteractionAccess.online(player.worldObj, player) && super.canCommandSenderUseCommand(sender);
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args) {
        if (!canCommandSenderUseCommand(sender)) return null;
        if (args.length >= 2 && "run".equalsIgnoreCase(args[0])) return RunCommand.complete(args);
        if (args.length >= 2 && "plan".equalsIgnoreCase(args[0])) return PlanCommand.complete(args, book());
        if (args.length >= 2 && "set".equalsIgnoreCase(args[0])) return BillStructures.complete(args);
        if (args.length == 1 && !args[0].matches("[0-9]+")) {
            List<String> options = book().options(args[0].isEmpty());
            options.add("set");
            options.add("plan");
            options.add("run");
            return getListOfStringsFromIterableMatchingLastWord(args, options);
        }
        if (args.length == 1 || args.length == 2 && book().named(args[0]) != null)
            return getListOfStringsMatchingLastWord(args, "1", "4", "16", "64");
        return null;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (!canCommandSenderUseCommand(sender)) throw new CommandException("commands.generic.permission");
        EntityPlayerMP player = (EntityPlayerMP) sender;
        if (args.length > 0 && "run".equalsIgnoreCase(args[0])) {
            RunCommand.show(player, args);
            return;
        }
        if (args.length > 0 && "plan".equalsIgnoreCase(args[0])) {
            PlanCommand.show(player, args, book(), snapshot(player.inventory));
            return;
        }
        if (args.length > 0 && "set".equalsIgnoreCase(args[0])) {
            BillStructures.show(player, args, this::linkMissing);
            return;
        }
        BillRequest request;
        try {
            request = new BillRequest(args);
        } catch (IllegalArgumentException invalid) {
            throw new WrongUsageException(getCommandUsage(sender));
        }
        Product product = request.name == null ? book().held(player.getHeldItem()) : book().named(request.name);
        if (product == null) throw new CommandException(PREFIX + (request.name == null ? "hold" : "unknown"));
        List<ItemStack> stock = snapshot(player.inventory);
        RecipeBill table, assembler;
        try {
            table = product.table(request.quantity, stock);
            assembler = product.assembler(request.quantity, stock);
        } catch (ArithmeticException tooLarge) {
            throw new CommandException(PREFIX + "overflow");
        }
        if (table == null && assembler == null) throw new CommandException(PREFIX + "unknown");
        sender.addChatMessage(
            message(
                table != null && assembler != null ? "choice" : "target",
                new ChatComponentTranslation(product.translation),
                product.name,
                request.quantity));
        if (table != null) sender.addChatMessage(
            message("table", table.totals.batches, product.hint.crafted, table.totals.output).appendText(" · ")
                .appendSibling(materials(table)));
        if (assembler != null) {
            BatchBill bill = assembler.totals;
            sender.addChatMessage(
                message(
                    "assembly",
                    product.hint.tier,
                    product.hint.selector,
                    bill.batches,
                    product.hint.assembled,
                    bill.output).appendText(" · ")
                        .appendSibling(materials(assembler)));
            sender.addChatMessage(
                message(
                    "cost",
                    product.hint.power,
                    product.hint.ticks,
                    bill.energy,
                    fluid(assembler.fluid, bill.fluid)));
        }
    }

    private static List<ItemStack> snapshot(InventoryPlayer inventory) {
        List<ItemStack> stock = new ArrayList<>();
        for (int i = 0; i < Math.min(36, inventory.mainInventory.length); ++i) {
            ItemStack item = inventory.mainInventory[i];
            if (item == null || item.hasTagCompound() || item.stackSize <= 0) continue;
            if (item.getItem() != null && item.stackSize <= inventory.getInventoryStackLimit()) stock.add(item.copy());
        }
        return stock;
    }

    private IChatComponent materials(RecipeBill recipe) {
        IChatComponent row = new ChatComponentText("");
        for (int i = 0; i < recipe.ingredients.size(); ++i) {
            if (i > 0) row.appendText(" · ");
            BatchBill.Line item = recipe.totals.lines.get(i);
            Ingredient ingredient = recipe.ingredients.get(i);
            Object name = label(ingredient);
            IChatComponent line = item.missing == 0 ? message("ready", name, item.required)
                : message("missing", name, item.required, item.missing);
            // Drill down only to an exact BioTech ingredient, never to an arbitrary ore dictionary example.
            if (item.missing > 0 && ingredient.ore() == null) linkMissing(line, ingredient.example(), item.missing);
            row.appendSibling(line);
        }
        return row;
    }

    private void linkMissing(IChatComponent line, ItemStack sample, long amount) {
        Product nested = book().held(sample);
        if (nested != null) link(line, nested.name, amount);
    }

    /** A link opens another private quote. Recheck the caller and take a new stock snapshot on every click. */
    static void link(IChatComponent line, String id, long amount) {
        if (amount < 1 || amount > Integer.MAX_VALUE || id == null || !id.matches("[a-z][a-z0-9_]{0,62}")) return;
        String command = "/biobill " + id + " " + amount;
        line.getChatStyle()
            .setColor(EnumChatFormatting.AQUA)
            .setUnderlined(true)
            .setChatClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
            .setChatHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, message("nested", command)));
    }

    static Object label(Ingredient ingredient) {
        String ore = ingredient.ore();
        if (ore != null) return ore.equals(
            OrePrefixes.circuit.get(Materials.EV)
                .toString()) ? message("ev") : ore;
        ItemStack sample = ingredient.example();
        boolean any = sample.getItemDamage() == OreDictionary.WILDCARD_VALUE;
        if (any) sample.setItemDamage(0);
        String id = Item.itemRegistry.getNameForObject(sample.getItem());
        // GT generates many component names dynamically. Resolve those on a detached recipe example only.
        Object name = id != null && (id.startsWith(BioTech.ID + ":") || id.startsWith("minecraft:"))
            ? new ChatComponentTranslation(sample.getUnlocalizedName() + ".name")
            : EnumChatFormatting.getTextWithoutFormattingCodes(sample.getDisplayName());
        return any ? message("any", name) : name;
    }

    static IChatComponent fluid(FluidStack fluid, long amount) {
        if (fluid == null) return message("dry");
        Object name = fluid.isFluidEqual(Materials.SolderingAlloy.getMolten(1)) ? message("solder")
            : fluid.isFluidEqual(Materials.Polyethylene.getMolten(1)) ? message("polyethylene")
                : fluid.getFluid()
                    .getName();
        return message("fluid", name, amount);
    }

    private static ChatComponentTranslation message(String key, Object... args) {
        return new ChatComponentTranslation(PREFIX + key, args);
    }
}
