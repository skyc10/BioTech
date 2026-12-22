package biotech.platform.gtnh.ui;

import static biotech.platform.gtnh.ui.FlytrapPanel.GOLD;
import static biotech.platform.gtnh.ui.FlytrapPanel.MINT;
import static biotech.platform.gtnh.ui.FlytrapPanel.MUTED;
import static biotech.platform.gtnh.ui.FlytrapPanel.TEXT;
import static biotech.platform.gtnh.ui.FlytrapPanel.button;
import static biotech.platform.gtnh.ui.FlytrapPanel.color;
import static biotech.platform.gtnh.ui.FlytrapPanel.key;
import static biotech.platform.gtnh.ui.FlytrapPanel.line;
import static biotech.platform.gtnh.ui.FlytrapPanel.text;

import java.util.List;
import java.util.function.Supplier;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;

import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Cell;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.FlytrapShape.Role;
import biotech.presentation.FlytrapView;

/** North is always at the top. Only the layer selector is local to this screen. */
final class FlytrapGuide {

    private final Supplier<FlytrapView> view;
    private final Role[][][] map = new Role[5][5][5];
    private String facing;
    private int layer;

    FlytrapGuide(Supplier<FlytrapView> view) {
        this.view = view;
    }

    ParentWidget<?> page() {
        ParentWidget<?> page = new ParentWidget<>().size(260, 121);
        page.child(button(6, 4, 18, IKey.str("<"), () -> layer = (layer + 4) % 5));
        page.child(button(79, 4, 18, IKey.str(">"), () -> layer = (layer + 1) % 5));
        page.child(line(24, 7, 55, IKey.dynamic(() -> text("layer", layer)), MINT).textAlign(Alignment.Center));
        for (int z = 0; z < 5; z++) {
            for (int x = 0; x < 5; x++) {
                page.child(cell(x, z));
            }
        }
        page.child(line(7, 105, 90, key("north"), MUTED).textAlign(Alignment.Center));
        int y = 4;
        for (Role role : Role.values()) {
            int count = FlytrapShape.count(role);
            page.child(
                line(106, y, 150, IKey.dynamic(() -> label(role, count)), tint(role))
                    .addTooltipLine(key("role." + code(role) + ".tip")));
            y += 11;
        }
        return page;
    }

    private ParentWidget<?> cell(int x, int z) {
        return new ParentWidget<>().pos(12 + x * 16, 26 + z * 15)
            .size(15, 14)
            .background(color(0xFF1E383D))
            .hoverBackground(color(0xFF34585D))
            .overlay(
                IKey.dynamic(() -> String.valueOf(at(x, z).symbol))
                    .color(() -> tint(at(x, z)))
                    .shadow(false))
            .addTooltipLine(IKey.dynamic(() -> label(at(x, z), FlytrapShape.count(at(x, z)))))
            .addTooltipLine(IKey.dynamic(() -> text("role." + code(at(x, z)) + ".tip")))
            .tooltipAutoUpdate(true);
    }

    Role at(int x, int z) {
        String direction = view.get().facing;
        if (!direction.equals(facing)) {
            facing = direction;
            Facing front = Facing.SOUTH;
            for (Facing candidate : Facing.values()) {
                if (candidate.name()
                    .equalsIgnoreCase(direction)) front = candidate;
            }
            // Normalise the core's rotated controller-relative offsets to the northwest corner.
            List<Cell> cells = FlytrapShape.cells(front);
            int minX = 0;
            int minZ = 0;
            for (Cell cell : cells) {
                minX = Math.min(minX, cell.dx);
                minZ = Math.min(minZ, cell.dz);
            }
            for (Cell cell : cells) {
                map[cell.dy][cell.dz - minZ][cell.dx - minX] = cell.role;
            }
        }
        return map[layer][z][x];
    }

    private String label(Role role, int count) {
        String name = text("role." + code(role));
        if (role == Role.CONTROLLER) {
            String direction = text("facing." + view.get().facing);
            return text("controller", role.symbol, name, direction);
        }
        return text("material", role.symbol, name, count);
    }

    /** Translate the known structure checker messages and preserve any unfamiliar diagnostic verbatim. */
    static String position(String detail) {
        String[] parts = detail.split(" ", 5);
        if (parts.length != 5 || !"@".equals(parts[3])) return detail;
        if ("HORIZONTAL".equals(parts[0])) return text("horizontal", parts[4]);
        if (!"EXPECTED".equals(parts[0]) && !"UNLOADED".equals(parts[0])) return detail;
        for (Role role : Role.values()) {
            if (String.valueOf(role.symbol)
                .equals(parts[1])
                && role.name()
                    .equals(parts[2])) {
                return text("position", parts[1], text("role." + code(role)), parts[4]);
            }
        }
        return detail;
    }

    private static String code(Role role) {
        return role == Role.AIR ? "air" : String.valueOf(role.symbol);
    }

    private static int tint(Role role) {
        switch (role) {
            case AIR:
                return MUTED;
            case GLASS:
            case INPUT:
            case OUTPUT:
                return 0xFF9CD9FF;
            case STEM:
            case LEAF:
                return MINT;
            case ENERGY:
            case MAINTENANCE:
            case CONTROLLER:
                return GOLD;
            default:
                return TEXT;
        }
    }
}
