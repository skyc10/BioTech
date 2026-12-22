package biotech.platform.gtnh.client;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import biotech.content.plan.Era;
import biotech.content.plan.ProjectCatalog;
import biotech.content.plan.ProjectCatalog.Part;
import biotech.content.plan.ProjectCatalog.Style;
import biotech.content.plan.WorkshopPaths;
import biotech.content.plan.WorkshopPaths.Path;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.MakeIndex;
import biotech.platform.gtnh.Works;
import biotech.presentation.FieldLabel;
import biotech.presentation.MakeHint;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One registered block and its visible variant. Do not resolve a legacy marker to its working replacement. */
@SideOnly(Side.CLIENT)
final class FieldLabelText {

    private static final String PREFIX = BioTech.ID + ":";

    private FieldLabelText() {}

    static FieldLabel read(Block block, int meta, ProjectCatalog catalog, MakeIndex recipes) {
        String id = Block.blockRegistry.getNameForObject(block);
        if (id == null || !id.startsWith(PREFIX)) return null;
        String key = id.substring(PREFIX.length());
        boolean palette = block instanceof Works;
        Part part = palette ? catalog.variants(key)
            .get(meta) : null;
        if (palette && part == null) return null;
        if (part != null) key = part.name;
        Item item = Item.getItemFromBlock(block);
        if (item == null) return null;
        // A standalone controller can encode facing in the world. Its manufactured item always has damage zero.
        ItemStack sample = new ItemStack(item, 1, palette ? meta : 0);
        String title = tr(sample.getUnlocalizedName() + ".name");
        if (title.isEmpty()) return null;

        if (part != null && part.marker()) {
            return new FieldLabel(
                title,
                tr("biotech.label.marker"),
                "",
                tr("biotech.project." + key + ".hint"),
                tr("biotech.label.legacy"),
                "",
                "");
        }
        boolean material = part != null && part.style != Style.CONSOLE;
        String badge = material ? tr("biotech.label.material") : tier(part, id);
        String path = material ? "" : route(key);
        String detail = material ? tr("biotech.project.inert")
            : palette ? tr("biotech.project." + key + ".hint") : component(key);
        String summary = material ? tr("biotech.label.trim") : tr("biotech.atlas.step." + key);
        if (summary.isEmpty() && palette) summary = tr("biotech.project." + key);
        String recipe = "", compact = "";
        MakeHint make = recipes.find(sample);
        if (make != null) {
            if (make.assembled > 0) {
                recipe = tr("biotech.make.assembler", make.tier, make.selector, make.assembled);
                compact = tr("biotech.label.circuit", make.tier, make.selector);
            } else {
                recipe = tr("biotech.make.table", make.crafted);
                compact = tr("biotech.label.table", make.crafted);
            }
        }
        return new FieldLabel(title, badge, path, detail, summary, recipe, compact);
    }

    private static String tier(Part part, String id) {
        if (part != null) return part.era == null ? "" : part.era.label;
        for (Era era : Era.values()) if (era.machine.equals(id)) return era.label;
        return "";
    }

    /** Prefer the first directory entry, in the same order used by the workshop atlas. */
    private static String route(String key) {
        for (Path path : WorkshopPaths.ALL) {
            int position = path.devices.indexOf(key);
            if (position < 0) continue;
            String name = tr("biotech.atlas.line." + path.key);
            return name.isEmpty() ? "" : tr("biotech.label.path", name, position + 1, path.devices.size());
        }
        return "";
    }

    /** Independent structural parts have no palette tooltip. The three flytrap hints belong to its own manual. */
    private static String component(String key) {
        switch (key) {
            case "flytrap_frame":
                return tr("biotech.ui.role.F.tip");
            case "flytrap_glass":
                return tr("biotech.ui.role.G.tip");
            case "flytrap_stem":
                return tr("biotech.ui.role.S.tip");
            default:
                return tr("biotech.label.part." + key);
        }
    }

    private static String tr(String key, Object... args) {
        if (!StatCollector.canTranslate(key)) return "";
        String text = args.length == 0 ? StatCollector.translateToLocal(key)
            : StatCollector.translateToLocalFormatted(key, args);
        return EnumChatFormatting.getTextWithoutFormattingCodes(text)
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim();
    }
}
