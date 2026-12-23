package biotech.platform.gtnh.client;

import static net.minecraft.util.EnumChatFormatting.AQUA;
import static net.minecraft.util.EnumChatFormatting.DARK_GRAY;
import static net.minecraft.util.EnumChatFormatting.GOLD;
import static net.minecraft.util.EnumChatFormatting.GRAY;
import static net.minecraft.util.EnumChatFormatting.LIGHT_PURPLE;
import static net.minecraft.util.EnumChatFormatting.WHITE;
import static net.minecraft.util.EnumChatFormatting.YELLOW;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import biotech.content.plan.Era;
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
            EquipmentCard card = describe(name, part, shift, alt, lines);
            if (card.showManufacture(advanced)) manufacture(stack, lines, advanced);
        } else {
            boolean material = MaterialTooltip.append(stack, lines, shift, alt);
            if (!material || shift || advanced) manufacture(stack, lines, advanced);
        }
        append(event.toolTip, lines);
    }

    static EquipmentCard describe(String name, Part part, boolean shift, boolean alt, List<String> lines) {
        boolean kit = KitTooltip.supports(name);
        EquipmentCard card = EquipmentCard.select(shift, alt, kit);
        String key = "biotech.card." + name + ".";
        lines.add(type(part == null ? SpecialTooltip.tier(name) : part.era, tr(key + "type")));
        switch (card) {
            case ASSEMBLY:
            case SETUP:
                if (kit) KitTooltip.append(name, lines);
                lines.add(AQUA + tr("biotech.hover18.start"));
                details(lines, key + "setup");
                break;
            case OPERATION:
                lines.add(AQUA + tr("biotech.hover18.rules"));
                if (part == null) SpecialTooltip.append(name, lines, true);
                else details(lines, key + "rule");
                if (WorkshopShifts.stations()
                    .contains(name)) lines.add(GRAY + tr("biotech.project.watch.hint"));
                break;
            case SUMMARY:
                if (part == null) SpecialTooltip.append(name, lines, false);
                else {
                    lines.add(LIGHT_PURPLE + tr(key + "flavor"));
                    lines.add(GRAY + tr("biotech.atlas.step." + name));
                }
                String setup = AQUA + "Shift " + GRAY + tr(EquipmentCard.keys(kit));
                String rules = GOLD + "Alt " + GRAY + tr("biotech.hover18.operation");
                lines.add(setup + DARK_GRAY + "  ·  " + rules);
                break;
        }
        return card;
    }

    private static boolean held(int left, int right) {
        return Keyboard.isCreated() && (Keyboard.isKeyDown(left) || Keyboard.isKeyDown(right));
    }

    private static String tr(String key) {
        return StatCollector.translateToLocal(key);
    }

    private static String type(Era tier, String name) {
        String title = GRAY + tr("biotech.hover18.type") + "  " + YELLOW + name;
        if (tier == null) return title;
        return title + GRAY + "  ·  " + voltage(tier) + tier.label;
    }

    /** Keep GT's hue family while avoiding low-contrast, bold and underlined letters on the dark tooltip. */
    private static EnumChatFormatting voltage(Era tier) {
        switch (tier) {
            case ULV:
            case UHV:
            case UMV:
            case UXV:
                return EnumChatFormatting.RED;
            case LV:
            case UV:
                return EnumChatFormatting.GREEN;
            case MV:
                return GOLD;
            case HV:
                return YELLOW;
            case IV:
            case ZPM:
            case UIV:
                return AQUA;
            case LUV:
            case UEV:
                return LIGHT_PURPLE;
            default:
                return WHITE;
        }
    }

    private static void details(List<String> lines, String key) {
        for (String line : tr(key).split("\\|")) lines.add(GRAY + line);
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
    public static void append(List<String> target, List<String> lines) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || !mc.func_152345_ab() || mc.currentScreen == null || mc.fontRenderer == null) {
            target.addAll(lines);
            return;
        }
        int screen = mc.currentScreen.width;
        int mouse = mc.displayWidth > 0 && Mouse.isCreated() ? Mouse.getX() * screen / mc.displayWidth : screen / 2;
        int width = EquipmentCard.textWidth(screen, mouse);
        for (String line : lines) {
            if (mc.fontRenderer.getStringWidth(line) <= width) target.add(line);
            else target.addAll(mc.fontRenderer.listFormattedStringToWidth(line, width));
        }
    }
}
