package biotech.platform.gtnh.farm;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;

import biotech.integrations.cropsnh.CropEvidence;
import biotech.integrations.cropsnh.CropEvidence.Sample;
import biotech.integrations.cropsnh.FieldSpecimen;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.client.FieldPage;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;

/** Team-scoped field notes. Only the current analyzed specimen can supply stats. */
public final class FieldNotes implements IMessage {

    public static final int SEEN = 1, SAMPLE = 2, PICKED = 4, RACK = 8, CYCLE = 16, CARD = 32;
    private static SimpleNetworkWrapper channel;
    private static final FieldSpecimen[] COMMON = FieldSpecimen.values();
    public static final int WILD = 4;
    private final int[] notes = new int[WILD + COMMON.length];
    private int focus = -1;
    private int gr, ga, re;

    public FieldNotes() {}

    public static void register() {
        if (channel != null) return;
        channel = NetworkRegistry.INSTANCE.newSimpleChannel("BioTechField");
        channel.registerMessage(Receiver.class, FieldNotes.class, 0, Side.CLIENT);
    }

    public static void note(EntityPlayer actor, String species, int flags) {
        if (actor == null || !InteractionAccess.online(actor.worldObj, actor) || actor.capabilities.isCreativeMode)
            return;
        UUID team = FlytrapTile.teamOf(actor);
        if (team != null && WildPlants.bySpecies(species) != null) FlytrapLedger.get(actor.worldObj)
            .discover(team, species, flags);
    }

    public static boolean inspect(World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        if (!InteractionAccess.online(world, actor) || !InteractionAccess.editable(world, actor, x, y, z)
            || actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) > 64
            || actor.openContainer != actor.inventoryContainer
            || team == null
            || !ledger.available()) return true;
        ItemStack held = actor.getHeldItem();
        FieldNotes page = new FieldNotes();
        int flags = SAMPLE;
        if (held != null) {
            if (held.stackSize < 1 || held.stackSize > held.getMaxStackSize()) return false;
            WildPlant plant = WildPlants.byItem(held.getItem());
            String id = plant != null && !held.hasTagCompound() && held.getItemDamage() == 0 ? plant.species
                : FieldSpecimen.identify(held);
            if (id == null) {
                Sample card = CropEvidence.display(held);
                if (card == null) return false;
                if (!card.scanned) {
                    actor.addChatMessage(new ChatComponentTranslation("biotech.plant.analyze"));
                    return true;
                }
                id = card.species;
                flags = CARD;
                page.gr = card.gr;
                page.ga = card.ga;
                page.re = card.re;
            }
            for (int i = 0; i < page.notes.length; i++) if (species(i).equals(id)) page.focus = i;
            // Keep the original three-crop registration and Platina readers in control.
            if (page.focus < 0) return false;
        }
        if (page.focus >= 0 && !actor.capabilities.isCreativeMode) ledger.discover(team, species(page.focus), flags);
        for (int i = 0; i < page.notes.length; i++)
            page.notes[i] = ledger.discoveries(team, species(i)) & (i < WILD ? 63 : SAMPLE | CARD);
        channel.sendTo(page, (EntityPlayerMP) actor);
        return true;
    }

    private static String species(int i) {
        return i < WILD ? WildPlants.all()
            .get(i).species : COMMON[i - WILD].species;
    }

    @Override
    public void toBytes(ByteBuf out) {
        out.writeByte(focus + 1);
        for (int bits : notes) out.writeByte(bits);
        out.writeByte(gr)
            .writeByte(ga)
            .writeByte(re);
    }

    @Override
    public void fromBytes(ByteBuf in) {
        if (in.readableBytes() != notes.length + 4) throw new IllegalArgumentException("Invalid field page length");
        focus = in.readUnsignedByte() - 1;
        if (focus >= notes.length) throw new IllegalArgumentException("Unknown specimen");
        for (int i = 0; i < notes.length; i++) {
            notes[i] = in.readUnsignedByte();
            if ((notes[i] & ~(i < WILD ? 63 : SAMPLE | CARD)) != 0)
                throw new IllegalArgumentException("Invalid discovery flags");
        }
        gr = in.readUnsignedByte();
        ga = in.readUnsignedByte();
        re = in.readUnsignedByte();
        if ((gr | ga | re) != 0 && (focus < 0 || gr < 1 || gr > 31 || ga < 1 || ga > 31 || re < 1 || re > 31))
            throw new IllegalArgumentException("Invalid specimen stats");
    }

    public static final class Receiver implements IMessageHandler<FieldNotes, IMessage> {

        @Override
        public IMessage onMessage(FieldNotes message, MessageContext context) {
            if (context.side.isClient()) open(message);
            return null;
        }

        @SideOnly(Side.CLIENT)
        private void open(FieldNotes page) {
            FieldPage.show(page.focus, page.notes, page.gr, page.ga, page.re);
        }
    }
}
