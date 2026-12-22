package biotech.platform.gtnh.construction;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraft.world.chunk.Chunk;

import biotech.content.plan.FlytrapDrawing;
import biotech.core.construction.BuildEstimate;
import biotech.core.construction.BuildReceipt;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.presentation.construction.CompletionView;
import biotech.presentation.construction.NestingView;
import biotech.presentation.construction.NestingView.Advice;

/** On-demand estimates and the most recent inspection. The desk cannot change construction or claim supplies. */
public final class NestingDesk {

    private NestingDesk() {}

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!"nesting_desk".equals(name)) return false;
        if (!InteractionAccess.online(world, player) || player.isSneaking()) return true;
        EntityPlayerMP actor = (EntityPlayerMP) player;
        InventoryPlayer inventory = actor.inventory;
        if (actor.theItemInWorldManager.getGameType() != GameType.SURVIVAL || actor.capabilities.isCreativeMode
            || actor.openContainer != actor.inventoryContainer
            || inventory.getItemStack() != null
            || inventory.currentItem < 0
            || inventory.currentItem >= 9
            || inventory.mainInventory.length < 36) {
            actor.addChatMessage(new ChatComponentTranslation("biotech.project.nesting_desk.hint"));
            return true;
        }
        ItemStack held = actor.getHeldItem();
        if (held != inventory.mainInventory[inventory.currentItem] || held != null && !paper(held)) {
            actor.addChatMessage(new ChatComponentTranslation("biotech.project.nesting_desk.hint"));
            return true;
        }
        SiteTile terminal = terminal(world, x, y, z, actor, team, ledger);
        if (held != null) {
            CompletionView history = terminal == null ? null : terminal.completion(actor);
            if (history == null || terminal(world, x, y, z, actor, team, ledger) != terminal
                || !terminal.authorized(actor, true)
                || held != actor.getHeldItem()
                || !paper(held)
                || history.unread && !terminal.acknowledge(actor, history.latest.job)) {
                actor.addChatMessage(line("unavailable"));
            } else displayReceipt(actor, history);
            return true;
        }
        NestingView view = terminal == null ? NestingView.notice(Advice.UNAVAILABLE) : terminal.estimate(actor);
        if (view.estimate != null
            && (terminal(world, x, y, z, actor, team, ledger) != terminal || !terminal.authorized(actor, true)))
            view = NestingView.notice(Advice.UNAVAILABLE);
        display(actor, view);
        if (terminal != null && view.advice != Advice.UNAVAILABLE) {
            CompletionView history = terminal.completion(actor);
            if (history != null && history.unread) actor.addChatMessage(line("unread"));
        }
        return true;
    }

    private static boolean paper(ItemStack held) {
        return held.getItem() == Items.paper && held.getItemDamage() == 0
            && !held.hasTagCompound()
            && held.stackSize > 0
            && held.stackSize <= held.getMaxStackSize();
    }

    private static void displayReceipt(EntityPlayerMP actor, CompletionView history) {
        BuildReceipt receipt = history.latest;
        if (receipt == null) {
            actor.addChatMessage(history.count == 0 ? line("none") : line("legacy", history.count));
            return;
        }
        actor.addChatMessage(
            line(
                history.current ? "current" : "previous",
                history.count,
                line(receipt.drawing.substring(receipt.drawing.indexOf(':') + 1))));
        actor.addChatMessage(line("work", receipt.added, receipt.reused, receipt.activeTicks, receipt.spentEU));
        actor.addChatMessage(line("materials", items(receipt.taken), items(receipt.returned)));
        actor.addChatMessage(line("total", receipt.tracked, receipt.totalTicks, receipt.totalEU));
        actor.addChatMessage(line(history.unread ? "signed" : "copy"));
    }

    private static SiteTile terminal(World world, int x, int y, int z, EntityPlayerMP actor, UUID team,
        FlytrapLedger ledger) {
        if (team == null || y <= 0
            || y >= Math.min(256, world.getActualHeight())
            || !InteractionAccess.online(world, actor)
            || ledger == null
            || !ledger.available()
            || ledger != FlytrapLedger.get(world)
            || !team.equals(ledger.resolve(team))
            || !team.equals(FlytrapTile.teamOf(actor))) return null;
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        if (!(reach > 0 && actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach
            && actor.getDistanceSq(x + 0.5, y - 0.5, z + 0.5) <= reach * reach)) return null;
        Chunk chunk = SiteClaims.loaded(world, x, z);
        if (chunk == null || !InteractionAccess.editable(world, actor, x, y, z)
            || !InteractionAccess.editable(world, actor, x, y - 1, z)) return null;
        ItemStack desk = Works.stack("biotech:nesting_desk");
        int cx = x & 15, cz = z & 15;
        if (desk == null || chunk.getBlock(cx, y, cz) != Block.getBlockFromItem(desk.getItem())
            || chunk.getBlockMetadata(cx, y, cz) != desk.getItemDamage()
            || chunk.chunkTileEntityMap.containsKey(new ChunkPosition(cx, y, cz))
            || !(chunk.getBlock(cx, y - 1, cz) instanceof SiteBlock)) return null;
        TileEntity tile = SiteClaims.tile(chunk, x, y - 1, z);
        return tile instanceof SiteTile ? (SiteTile) tile : null;
    }

    private static void display(EntityPlayerMP actor, NestingView view) {
        BuildEstimate bill = view.estimate;
        if (bill != null) {
            actor.addChatMessage(
                line(
                    "plan",
                    line(view.drawing.substring(view.drawing.indexOf(':') + 1)),
                    bill.reused,
                    bill.placed,
                    bill.remaining,
                    bill.remainingEU));
            actor.addChatMessage(line("stock", items(view.stock), view.floor, items(bill.held)));
            actor.addChatMessage(line("all", items(bill.outstanding), items(bill.topUp)));
            if (bill.nextPack > 0) actor.addChatMessage(line("next", bill.nextPack, items(bill.nextTopUp)));
        }
        actor.addChatMessage(
            line(
                view.advice.name()
                    .toLowerCase(Locale.ROOT)));
    }

    private static ChatComponentTranslation items(Map<String, Long> counts) {
        return line(
            "items",
            counts.getOrDefault(FlytrapDrawing.FRAME, 0L),
            counts.getOrDefault(FlytrapDrawing.GLASS, 0L),
            counts.getOrDefault(FlytrapDrawing.STEM, 0L));
    }

    private static ChatComponentTranslation line(String key, Object... args) {
        return new ChatComponentTranslation("biotech.nesting." + key, args);
    }
}
