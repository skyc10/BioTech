package biotech.platform.gtnh;

import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.world.BlockEvent;

import com.gtnewhorizon.gtnhlib.teams.TeamEvents;

import biotech.content.gtnh.SifterOrgans;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.api.GregTechAPI;

/** Only act on authoritative world events. Never infer team succession from a missing owner or a player's name. */
public final class FlytrapEvents {

    @SubscribeEvent
    public void merged(TeamEvents.TeamMergeEvent event) {
        if (FMLCommonHandler.instance()
            .getEffectiveSide()
            .isClient()) return;
        WorldServer overworld = DimensionManager.getWorld(0);
        if (overworld == null || !FlytrapLedger.get(overworld)
            .merge(
                event.consumed.getTeamId(),
                event.surviving.getTeamId(),
                BioTech.balance.epReward,
                BioTech.balance.epCost)) {
            BioTech.LOG.error(
                "Could not migrate BioTech team {} into {}. Check the world ledger.",
                event.consumed.getTeamId(),
                event.surviving.getTeamId());
        }
    }

    /** GT's ordinary placed sifter cannot persist an external nameplate. Leave unregistered machines alone. */
    @SubscribeEvent
    public void placing(BlockEvent.PlaceEvent event) {
        if (event.world.isRemote || event.placedBlock != GregTechAPI.sBlockMachines) return;
        ItemStack held = event.itemInHand;
        if (held == null || !held.hasTagCompound()
            || !held.getTagCompound()
                .hasKey(SifterOrgans.PLATE_KEY)
            || !SifterOrgans.accepts(held)) return;
        event.setCanceled(true);
        if (!(event.player instanceof FakePlayer)) {
            event.player.addChatMessage(new ChatComponentTranslation("biotech.message.plated"));
        }
    }
}
