package biotech.platform.gtnh.client;

import static net.minecraft.util.EnumChatFormatting.AQUA;
import static net.minecraft.util.EnumChatFormatting.GOLD;
import static net.minecraft.util.EnumChatFormatting.GRAY;
import static net.minecraft.util.EnumChatFormatting.GREEN;
import static net.minecraft.util.EnumChatFormatting.LIGHT_PURPLE;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

import org.lwjgl.input.Keyboard;

import biotech.content.plan.ProjectCatalog.Part;
import biotech.content.plan.ProjectCatalog.Style;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.MakeIndex;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.WorkshopShifts;
import biotech.presentation.EquipmentCard;
import biotech.presentation.MakeHint;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.enums.GTValues;

/** Exact item identities only. No inventory reads, recipe searches or world lookups on hover. */
@SideOnly(Side.CLIENT)
public final class MakeTooltips {

    private static final String PREFIX = BioTech.ID + ":";
    private final MakeIndex recipes;

    public MakeTooltips(MakeIndex recipes) {
        this.recipes = recipes;
    }

    @SubscribeEvent
    public void show(ItemTooltipEvent event) {
        ItemStack stack = event.itemStack;
        if (stack == null || stack.getItem() == null) return;
        String id = Item.itemRegistry.getNameForObject(stack.getItem());
        if (id == null) return;
        boolean shift = held(Keyboard.KEY_LSHIFT, Keyboard.KEY_RSHIFT);
        boolean alt = !shift && held(Keyboard.KEY_LMENU, Keyboard.KEY_RMENU);
        if (!id.startsWith(PREFIX)) {
            MaterialTooltip.append(stack, event.toolTip, shift, alt);
            return;
        }

        String name = id.substring(PREFIX.length());
        Part part = null;
        if (stack.getItem() instanceof Works.VariantItem) {
            part = Works.catalog()
                .variants(name)
                .get(stack.getItemDamage());
            if (part == null || part.marker()) return;
            name = part.name;
        } else if (stack.getItemDamage() != 0) return;

        List<String> lines = new ArrayList<>();
        boolean device = part != null ? part.style == Style.CONSOLE : SpecialTooltip.supports(name);
        boolean advanced = event.showAdvancedItemTooltips;
        if (device) {
            boolean kit = KitTooltip.supports(name);
            EquipmentCard card = EquipmentCard.select(shift, alt, kit);
            String key = "biotech.card." + name + ".";
            if (part != null) {
                String tier = part.era == null ? ""
                    : GTValues.TIER_COLORS[part.era.ordinal()] + part.era.label + GRAY + " · ";
                lines.add(tier + GOLD + tr(key + "type"));
            }
            switch (card) {
                case ASSEMBLY:
                    KitTooltip.append(name, lines);
                    details(lines, GREEN, key + "setup");
                    break;
                case SETUP:
                    details(lines, AQUA, key + "setup");
                    break;
                case OPERATION:
                    if (part == null) SpecialTooltip.append(name, lines, true);
                    else details(lines, GREEN, key + "rule");
                    if (WorkshopShifts.stations()
                        .contains(name)) lines.add(AQUA + tr("biotech.project.watch.hint"));
                    break;
                case SUMMARY:
                    if (part == null) SpecialTooltip.append(name, lines, false);
                    else {
                        lines.add(LIGHT_PURPLE + tr(key + "flavor"));
                        lines.add(GRAY + tr("biotech.project." + name));
                    }
                    lines.add(AQUA + tr(EquipmentCard.keys(kit)));
                    break;
            }
            if (card.showManufacture(advanced)) manufacture(stack, lines, advanced);
        } else {
            boolean material = MaterialTooltip.append(stack, lines, shift, alt);
            if (!material || shift || advanced) manufacture(stack, lines, advanced);
        }
        append(event.toolTip, lines);
    }

    private static boolean held(int left, int right) {
        return Keyboard.isCreated() && (Keyboard.isKeyDown(left) || Keyboard.isKeyDown(right));
    }

    private static String tr(String key) {
        return StatCollector.translateToLocal(key);
    }

    private static void details(List<String> lines, EnumChatFormatting color, String key) {
        for (String line : tr(key).split("\\|")) lines.add(color + line);
    }

    private void manufacture(ItemStack stack, List<String> lines, boolean advanced) {
        MakeHint hint = recipes.find(stack);
        if (hint == null) return;
        if (hint.crafted > 0) lines.add(line("table", hint.crafted));
        if (hint.assembled > 0) {
            lines.add(line("assembler", hint.tier, hint.selector, hint.assembled));
            if (advanced) lines.add(line("cost", hint.power, hint.ticks, hint.baseEnergy()));
        }
        lines.add(GRAY + tr("biotech.bill.hint"));
    }

    private static String line(String key, Object... args) {
        return AQUA + StatCollector.translateToLocalFormatted("biotech.make." + key, args);
    }

    /** Do not alter another mod's tooltip lines or use a renderer for background NEI searches. */
    private static void append(List<String> target, List<String> lines) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || !mc.func_152345_ab() || mc.currentScreen == null || mc.fontRenderer == null) {
            target.addAll(lines);
            return;
        }
        int width = Math.min(256, Math.max(100, mc.currentScreen.width - 36));
        for (String line : lines) {
            if (mc.fontRenderer.getStringWidth(line) <= width) target.add(line);
            else target.addAll(mc.fontRenderer.listFormattedStringToWidth(line, width));
        }
    }
}
