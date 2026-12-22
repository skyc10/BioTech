package biotech.platform.gtnh.construction;

import net.minecraft.entity.player.EntityPlayerMP;

import biotech.platform.gtnh.client.SiteClient;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;

/** One-way geometry only. There is deliberately no incoming construction command on this channel. */
public final class SiteProjectionPacket implements IMessage {

    private static SimpleNetworkWrapper channel;
    int dimension;
    int[] cells;

    public SiteProjectionPacket() {}

    public static void register(Side side) {
        channel = NetworkRegistry.INSTANCE.newSimpleChannel("BioTechStencil");
        channel.registerMessage(Receiver.class, SiteProjectionPacket.class, 0, Side.CLIENT);
        if (side.isClient()) client();
    }

    @SideOnly(Side.CLIENT)
    private static void client() {
        SiteClient.register();
    }

    static void send(EntityPlayerMP actor, int[] cells) {
        SiteProjectionPacket frame = new SiteProjectionPacket();
        frame.dimension = actor.dimension;
        frame.cells = cells;
        channel.sendTo(frame, actor);
    }

    @Override
    public void toBytes(ByteBuf out) {
        if (cells == null || cells.length > 500 || cells.length % 4 != 0)
            throw new IllegalArgumentException("Invalid projection");
        for (int i = 0; i < cells.length; i += 4) validate(i);
        out.writeInt(dimension);
        out.writeByte(cells.length / 4);
        for (int i = 0; i < cells.length; i += 4) {
            out.writeInt(cells[i])
                .writeByte(cells[i + 1])
                .writeInt(cells[i + 2])
                .writeByte(cells[i + 3]);
        }
    }

    @Override
    public void fromBytes(ByteBuf in) {
        if (in.readableBytes() < 5) throw new IllegalArgumentException("Truncated projection");
        dimension = in.readInt();
        int count = in.readUnsignedByte();
        if (count > 125 || in.readableBytes() != count * 10)
            throw new IllegalArgumentException("Invalid projection size");
        cells = new int[count * 4];
        for (int i = 0; i < cells.length; i += 4) {
            cells[i] = in.readInt();
            cells[i + 1] = in.readUnsignedByte();
            cells[i + 2] = in.readInt();
            cells[i + 3] = in.readUnsignedByte();
            validate(i);
        }
    }

    private void validate(int i) {
        if (cells[i] < -30000000 || cells[i] >= 30000000
            || cells[i + 1] < 0
            || cells[i + 1] >= 256
            || cells[i + 2] < -30000000
            || cells[i + 2] >= 30000000
            || cells[i + 3] < 0
            || cells[i + 3] > 11) throw new IllegalArgumentException("Invalid projection cell");
    }

    public static final class Receiver implements IMessageHandler<SiteProjectionPacket, IMessage> {

        @Override
        public IMessage onMessage(SiteProjectionPacket frame, MessageContext context) {
            if (context.side.isClient()) show(frame);
            return null;
        }

        @SideOnly(Side.CLIENT)
        private void show(SiteProjectionPacket frame) {
            SiteClient.receive(frame.dimension, frame.cells);
        }
    }
}
