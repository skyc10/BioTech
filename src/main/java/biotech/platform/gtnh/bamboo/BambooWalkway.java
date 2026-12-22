package biotech.platform.gtnh.bamboo;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

import biotech.content.gtnh.bamboo.BambooParts;
import biotech.core.industry.bamboo.BambooDispatch;
import biotech.core.industry.bamboo.BambooDispatch.Choice;
import biotech.core.industry.bamboo.BambooDispatch.Reading;
import biotech.core.industry.bamboo.BambooSpan;
import biotech.core.industry.bamboo.BambooSpan.Cell;
import biotech.core.industry.bamboo.BambooTillers;
import biotech.core.structure.BambooShape.Part;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;

/** One server-thread survey. Only a short-lived offer survives the first click, never a prepared inventory change. */
final class BambooWalkway {

    private final BambooTile center;
    private final EntityPlayerMP actor;
    private final WorldServer world;
    private final int books;
    private final long now;
    private final boolean confirm;
    private final List<Object> identity = new ArrayList<>();
    private final BambooLine[] pair = new BambooLine[2];
    private final BambooTile[] benches = new BambooTile[2];
    private int x, y, z;

    private BambooWalkway(BambooTile center, EntityPlayerMP actor, int books, long now, boolean confirm) {
        this.center = center;
        this.actor = actor;
        this.world = (WorldServer) center.getWorldObj();
        this.books = books;
        this.now = now;
        this.confirm = confirm;
    }

    static final class Offer {

        private final EntityPlayerMP actor;
        private final int books;
        private final long at;
        private final Object[] identity;
        private final Reading west, east;
        private final String left, right;

        private Offer(BambooWalkway survey) {
            actor = survey.actor;
            books = survey.books;
            at = survey.now;
            identity = survey.identity.toArray();
            west = survey.pair[0].reading();
            east = survey.pair[1].reading();
            left = survey.pair[0].condition();
            right = survey.pair[1].condition();
        }

        boolean valid(long tick) {
            return tick >= at && tick - at <= 200 && !actor.isDead;
        }

        private boolean same(BambooWalkway survey) {
            if (actor != survey.actor || books != survey.books
                || !valid(survey.now)
                || identity.length != survey.identity.size()) return false;
            for (int i = 0; i < identity.length; i++) if (identity[i] != survey.identity.get(i)) return false;
            return west.same(survey.pair[0].reading()) && east.same(survey.pair[1].reading())
                && left.equals(survey.pair[0].condition())
                && right.equals(survey.pair[1].condition());
        }
    }

    static Offer visit(BambooTile center, EntityPlayerMP actor, Offer previous, long now, boolean confirm) {
        int books = held(actor, confirm);
        if (books == 0) {
            actor.addChatMessage(text("bridge.books"));
            return null;
        }
        // A held right-click repeats. Require a deliberate change of tool before any material can move.
        if (confirm && (previous == null || previous.actor != actor
            || previous.books != books
            || previous.at >= now
            || !previous.valid(now))) {
            actor.addChatMessage(text("bridge.changed"));
            return null;
        }
        BambooWalkway survey = new BambooWalkway(center, actor, books, now, confirm);
        String error = survey.inspect(-1);
        if (error != null) {
            actor.addChatMessage(text("bridge.fault", survey.x, survey.y, survey.z, text(error)));
            return null;
        }
        if (confirm) {
            if (!previous.same(survey)) actor.addChatMessage(text("bridge.changed"));
            else survey.commit(previous);
            return null;
        }
        survey.report(0);
        survey.report(1);
        Choice choice = survey.choice();
        if (choice == Choice.MISMATCH) actor.addChatMessage(text("bridge.mismatch"));
        else if (choice == Choice.FULL) actor.addChatMessage(text("bridge.full"));
        else if (choice == Choice.BLOCKED) actor.addChatMessage(text("bridge.blocked"));
        else {
            actor.addChatMessage(text("warning"));
            actor.addChatMessage(text("bridge.confirm", side(choice == Choice.EAST ? 1 : 0), books));
            return new Offer(survey);
        }
        return null;
    }

    private static int held(EntityPlayerMP actor, boolean confirm) {
        ItemStack held = actor.getHeldItem();
        return held != null && held.getItem() == (confirm ? Items.feather : Items.book)
            && held.getItemDamage() == 0
            && !held.hasTagCompound()
            && held.stackSize >= 1
            && held.stackSize <= BambooTillers.PLACES ? held.stackSize : 0;
    }

    private static ChatComponentTranslation text(String key, Object... args) {
        return new ChatComponentTranslation("biotech.bamboo." + key, args);
    }

    private static ChatComponentTranslation side(int index) {
        return text(index == 0 ? "bridge.west" : "bridge.east");
    }

    private void report(int index) {
        BambooLine line = pair[index];
        Reading stock = line.reading();
        actor.addChatMessage(
            text(
                "bridge.reading",
                side(index),
                books,
                text(line.slicing() ? "survey.sliced" : "survey.rod"),
                stock.stock,
                stock.goal,
                stock.gap,
                text(line.condition())));
    }

    private Choice choice() {
        return BambooDispatch.choose(pair[0].reading(), pair[1].reading());
    }

    private void commit(Offer offer) {
        Choice choice = choice();
        if (choice != Choice.EAST && choice != Choice.WEST) {
            actor.addChatMessage(text("bridge.changed"));
            return;
        }
        int index = choice == Choice.WEST ? 0 : 1;
        boolean accepted;
        try {
            accepted = pair[index].bridgeCommit(() -> verify(offer, -1), () -> verify(offer, index));
        } finally {
            // No second candidate after any attempted write, even if GT rejects a slot setter.
            benches[index].used(now);
        }
        actor.addChatMessage(accepted ? text("bridge.sent", side(index), books) : text("bridge.changed"));
    }

    private boolean verify(Offer offer, int inserted) {
        if (center.getWorldObj() != world || world.getTotalWorldTime() != now) return false;
        BambooWalkway fresh = new BambooWalkway(center, actor, books, now, true);
        return fresh.inspect(inserted) == null && offer.same(fresh);
    }

    /** The two chunks must already be resident. Check editing rights before reading any block or tile. */
    private Chunk at(Cell cell) {
        x = center.xCoord + cell.x;
        y = center.yCoord + cell.y;
        z = center.zCoord + cell.z;
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        Chunk chunk = (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
        return chunk != null && chunk.isChunkLoaded
            && chunk.worldObj == world
            && y >= 0
            && y < world.getHeight()
            && chunk.xPosition == (x >> 4)
            && chunk.zPosition == (z >> 4)
            && InteractionAccess.editable(world, actor, x, y, z) ? chunk : null;
    }

    private BambooTile bench(Cell cell) {
        Chunk chunk = at(cell);
        if (chunk == null || chunk.getBlock(x & 15, y, z & 15) != BambooStation.block
            || chunk.getBlockMetadata(x & 15, y, z & 15) != 0) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(x & 15, y, z & 15));
        if (!(tile instanceof BambooTile) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != x
            || tile.yCoord != y
            || tile.zCoord != z) return null;
        BambooTile desk = (BambooTile) tile;
        return desk.authorized(actor) ? desk : null;
    }

    private boolean material(Cell cell) {
        Chunk chunk = at(cell);
        if (chunk == null || chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15))) return false;
        Block block = chunk.getBlock(x & 15, y, z & 15);
        if (cell.part == null) return block == Blocks.air;
        ItemStack sample = Works.stack(BambooParts.material(cell.part));
        return sample != null && block == Block.getBlockFromItem(sample.getItem())
            && chunk.getBlockMetadata(x & 15, y, z & 15) == sample.getItemDamage();
    }

    private String inspect(int inserted) {
        x = center.xCoord;
        y = center.yCoord;
        z = center.zCoord;
        if (!BambooSpan.fits(x, y, z, world.getHeight())) return "bridge.edge";
        if (center.automatic()) return "bridge.manual";
        if (held(actor, confirm) != books || world.getTotalWorldTime() != now) return "bridge.changed";
        for (Cell cell : BambooSpan.BLOCKS) {
            if (cell.part == Part.DESK) {
                if (bench(cell) != center || !center.reachable(actor)) return "denied";
                identity.add(center);
            } else if (!material(cell)) return "bridge.block";
        }
        for (Cell cell : BambooSpan.WALK) if (!material(cell)) return "bridge.air";
        for (int side = 0; side < pair.length; ++side) {
            for (int bay = 0; bay < BambooTillers.PLACES; ++bay) {
                BambooTile desk = bench(BambooSpan.bench(side == 1, bay));
                if (desk == null) return "bridge.site";
                boolean selected = bay == books - 1;
                if (selected && !desk.available(now)) return "wait";
                BambooLine line = new BambooLine(desk, actor);
                String error = line.bridge(selected, selected && side == inserted, identity);
                if (error != null) return error;
                if (selected) {
                    pair[side] = line;
                    benches[side] = desk;
                }
            }
        }
        return null;
    }
}
