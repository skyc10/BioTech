package biotech.platform.gtnh.client;

import static net.minecraft.util.EnumChatFormatting.AQUA;
import static net.minecraft.util.EnumChatFormatting.GOLD;
import static net.minecraft.util.EnumChatFormatting.GRAY;
import static net.minecraft.util.EnumChatFormatting.GREEN;
import static net.minecraft.util.EnumChatFormatting.RED;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import biotech.content.gtnh.SifterOrgans;
import biotech.content.gtnh.bill.BillStructures;
import biotech.content.plan.FlytrapDrawing;
import biotech.content.plan.MaterialPalette;
import biotech.content.plan.ProjectCatalog.Part;
import biotech.content.plan.ProjectCatalog.Style;
import biotech.content.plan.SifterGrowth;
import biotech.content.plan.StructureKit;
import biotech.content.plan.StructureKit.Piece;
import biotech.content.plan.StructureKit.Section;
import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Role;
import biotech.platform.gtnh.Works;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.MetaTileEntityIDs;

/** Hover hints from registered items and public drawings. Only the server can verify a carried nameplate. */
@SideOnly(Side.CLIENT)
public final class MaterialTooltip {

    private static final String PREFIX = "biotech.material.";

    private MaterialTooltip() {}

    public static boolean append(ItemStack stack, List<String> lines, boolean shift, boolean alt) {
        if (stack == null || stack.getItem() == null || stack.stackSize < 1) return false;
        if (stack.getItem() == Item.getItemFromBlock(GregTechAPI.sBlockMachines)) {
            return sifter(stack, lines, shift, alt);
        }
        String id = Item.itemRegistry.getNameForObject(stack.getItem());
        if (id == null || !id.startsWith("biotech:")) return false;
        if (stack.getItem() instanceof Works.VariantItem) {
            Part part = material(id, stack.getItemDamage());
            if (part == null) return false;
            architecture(part, lines, shift, alt);
        } else {
            if (stack.getItemDamage() != 0) return false;
            Role role;
            switch (id) {
                case FlytrapDrawing.FRAME:
                    role = Role.FRAME;
                    break;
                case FlytrapDrawing.GLASS:
                    role = Role.GLASS;
                    break;
                case FlytrapDrawing.STEM:
                    role = Role.STEM;
                    break;
                default:
                    return false;
            }
            lines.add(GOLD + text("flytrap", role.symbol, FlytrapShape.count(role)));
            if (shift) {
                lines.add(GRAY + StatCollector.translateToLocal("biotech.ui.role." + role.symbol + ".tip"));
                if (role == Role.FRAME) {
                    int frames = StructureKit.LOTUS_SEAT.sections()
                        .get(0)
                        .parts()
                        .get(Piece.FRAME);
                    lines.add(AQUA + text("seat", frames));
                }
            }
            if (alt) {
                lines.add(GREEN + text("layout", StructureKit.T02.id));
                lines.add(RED + text("exact"));
            }
        }
        if (!shift && !alt) lines.add(GRAY + text("keys"));
        return true;
    }

    private static Part material(String id, int meta) {
        if (id == null || !id.startsWith("biotech:")) return null;
        Part part = Works.catalog()
            .variants(id.substring("biotech:".length()))
            .get(meta);
        return part == null || part.style == Style.CONSOLE ? null : part;
    }

    private static void architecture(Part part, List<String> lines, boolean shift, boolean alt) {
        lines.add(
            GOLD + text(
                part.style.name()
                    .toLowerCase(Locale.ROOT)));
        lines.add(GRAY + StatCollector.translateToLocal("biotech.palette." + part.bank));
        if (shift) {
            MaterialPalette page = MaterialPalette.lookup(Works.catalog(), part.id);
            lines.add(AQUA + text("palette", page.family.size(), page.variants.size()));
            if (!"-".equals(part.color)) lines.add(AQUA + text("study", part.symbol, part.color));
            List<Use> uses = Use.BY_ID.get(part.id);
            if (uses != null) {
                for (Use use : uses) {
                    lines.add(GREEN + text("use", StatCollector.translateToLocal(use.label), use.count));
                }
            }
        }
        if (alt) {
            lines.add(GREEN + text("compare"));
            lines.add(RED + text("inert"));
        }
    }

    /** Resolve once after registration. Keep exact variants and section counts, never stacks or translated names. */
    private static final class Use {

        static final Map<String, List<Use>> BY_ID = index();
        final String label;
        final int count;

        Use(StructureKit kit, Section section, int count) {
            label = section.optional ? PREFIX + section.key : "biotech.quote.set." + kit.id;
            this.count = count;
        }

        private static Map<String, List<Use>> index() {
            Map<String, List<Use>> uses = new HashMap<>();
            for (StructureKit kit : new StructureKit[] { StructureKit.FLOWER_RACK, StructureKit.RETURN_GALLERY,
                StructureKit.WALKWAY, StructureKit.BAMBOO }) {
                for (Section section : kit.sections()) {
                    for (Map.Entry<Piece, Integer> entry : section.parts()
                        .entrySet()) {
                        ItemStack sample;
                        try {
                            sample = BillStructures.sample(kit, entry.getKey());
                        } catch (RuntimeException | LinkageError unavailable) {
                            continue;
                        }
                        if (sample == null || !(sample.getItem() instanceof Works.VariantItem)) continue;
                        String id = Item.itemRegistry.getNameForObject(sample.getItem());
                        Part part = material(id, sample.getItemDamage());
                        if (part != null) uses.computeIfAbsent(part.id, key -> new ArrayList<>())
                            .add(new Use(kit, section, entry.getValue()));
                    }
                }
            }
            return uses;
        }
    }

    private static boolean sifter(ItemStack stack, List<String> lines, boolean shift, boolean alt) {
        int meta = stack.getItemDamage();
        if (meta != MetaTileEntityIDs.SIFTER_LV.ID && meta != MetaTileEntityIDs.SIFTER_MV.ID
            && meta != MetaTileEntityIDs.SIFTER_HV.ID
            && meta != MetaTileEntityIDs.SIFTER_EV.ID) return false;
        if (!SifterOrgans.accepts(stack)) {
            lines.add(RED + text("rejected"));
            if (shift || alt) lines.add(GRAY + text("prepare"));
            return true;
        }
        boolean plated = stack.hasTagCompound() && stack.getTagCompound()
            .hasKey(SifterOrgans.PLATE_KEY);
        lines.add(plated ? RED + text("plated") : GOLD + text("sifter"));
        if (shift) {
            lines.add(GRAY + text("install"));
            lines.add(AQUA + text("growth", SifterGrowth.UNITS_PER_PERCENT, SifterGrowth.CAP_PERCENT));
            lines.add(GREEN + text("saving"));
        }
        if (alt) {
            lines.add(GRAY + text(plated ? "history" : "estimate"));
            if (plated) lines.add(RED + text("owner"));
            lines.add(GREEN + text("transfer"));
            lines.add(GREEN + text("button", StatCollector.translateToLocal("biotech.ui.transfer")));
            lines.add(GREEN + text("return"));
        }
        return true;
    }

    private static String text(String key, Object... args) {
        return StatCollector.translateToLocalFormatted(PREFIX + key, args);
    }
}
