package biotech.platform.gtnh.client;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

import biotech.content.gtnh.bamboo.BambooParts;
import biotech.content.gtnh.lotus.LotusRecipes;
import biotech.content.plan.StructureKit;
import biotech.platform.gtnh.MakeIndex;
import biotech.platform.gtnh.Works;
import biotech.presentation.MakeHint;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Read the language at hover time so a resource pack or language change never rebuilds the recipe map. */
@SideOnly(Side.CLIENT)
public final class MakeTooltips {

    private final MakeIndex recipes;
    private final ItemStack flytrap = Works.device("platinum_flytrap");
    private final ItemStack bench = Works.device(BambooParts.KEY);
    private final ItemStack lotus = Works.device(LotusRecipes.KEY);
    private final ItemStack rack = Works.device(StructureKit.FLOWER_RACK.id);
    private final ItemStack returnGallery = Works.device(StructureKit.RETURN_GALLERY.id);

    public MakeTooltips(MakeIndex recipes) {
        this.recipes = recipes;
    }

    @SubscribeEvent
    public void show(ItemTooltipEvent event) {
        MakeHint hint = recipes.find(event.itemStack);
        if (hint == null) return;
        if (hint.crafted > 0) event.toolTip.add(line("table", hint.crafted));
        if (hint.assembled > 0) {
            event.toolTip.add(line("assembler", hint.tier, hint.selector, hint.assembled));
            if (event.showAdvancedItemTooltips)
                event.toolTip.add(line("cost", hint.power, hint.ticks, hint.baseEnergy()));
        }
        event.toolTip.add(EnumChatFormatting.GRAY + StatCollector.translateToLocal("biotech.bill.hint"));
        if (event.itemStack.isItemEqual(flytrap)) kit(event, StructureKit.T02);
        if (event.itemStack.isItemEqual(bench)) {
            kit(event, StructureKit.BAMBOO);
            kit(event, StructureKit.WALKWAY);
        }
        if (event.itemStack.isItemEqual(lotus)) kit(event, StructureKit.LOTUS_SEAT);
        if (event.itemStack.isItemEqual(rack)) kit(event, StructureKit.FLOWER_RACK);
        if (event.itemStack.isItemEqual(returnGallery)) kit(event, StructureKit.RETURN_GALLERY);
    }

    private static void kit(ItemTooltipEvent event, StructureKit kit) {
        event.toolTip
            .add(EnumChatFormatting.GRAY + StatCollector.translateToLocalFormatted("biotech.bill.structure", kit.id));
    }

    private static String line(String key, Object... args) {
        return EnumChatFormatting.AQUA + StatCollector.translateToLocalFormatted("biotech.make." + key, args);
    }
}
