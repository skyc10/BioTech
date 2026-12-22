package biotech.integrations.nei.client;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import biotech.content.plan.Era;
import biotech.content.plan.StructureKit;
import biotech.content.plan.WorkshopPaths;
import biotech.content.plan.WorkshopPaths.Path;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Fixed query choices from local game content only. Names, stacks and server messages are never command text. */
@SideOnly(Side.CLIENT)
final class PathQuote {

    final String device;
    final int width, height;
    final List<Action> actions;

    private PathQuote(String id) {
        device = id;
        List<Action> choices = new ArrayList<>();
        row(choices, id, null, 0);
        for (Era era : Era.values()) {
            if (era.machine.equals("biotech:" + id)) {
                choices.add(new Action(Kind.RUN, era.label, null, 0));
                break;
            }
        }
        int rows = 1;
        for (StructureKit kit : StructureKit.values()) {
            if (id.equals(kit.device) && kit.id.matches("[a-zA-Z][a-zA-Z0-9_]{0,62}"))
                row(choices, kit.id, kit, rows++);
        }
        actions = Collections.unmodifiableList(choices);
        width = choices.size() > 2 ? 280 : 224;
        height = 70 + 24 * rows;
    }

    /** Return the directory's own string. Even a syntactically valid but unrelated product ID cannot be queried. */
    static PathQuote forDevice(String requested) {
        for (Path path : WorkshopPaths.ALL) {
            for (String id : path.devices) {
                if (id.equals(requested) && id.matches("[a-z][a-z0-9_]{0,62}")
                    && !"plan".equals(id)
                    && !"run".equals(id)
                    && !"set".equals(id)) return new PathQuote(id);
            }
        }
        return null;
    }

    private static void row(List<Action> choices, String id, StructureKit kit, int row) {
        choices.add(new Action(Kind.DIRECT, id, kit, row));
        choices.add(new Action(Kind.PLAN, id, kit, row));
        if (kit != null) choices.add(new Action(Kind.LAYOUT, id, kit, row));
    }

    enum Kind {

        DIRECT("direct", 113, 49),
        PLAN("plan", 166, 52),
        RUN("run", 222, 52),
        LAYOUT("layout", 222, 52);

        final String key;
        final int left, width;

        Kind(String key, int left, int width) {
            this.key = key;
            this.left = left;
            this.width = width;
        }
    }

    static final class Action {

        final Kind kind;
        final StructureKit kit;
        final String id, command;
        final Rectangle bounds;

        private Action(Kind kind, String id, StructureKit kit, int row) {
            this.kind = kind;
            this.id = id;
            this.kit = kit;
            bounds = new Rectangle(kind.left, 32 + 24 * row, kind.width, 18);
            if (kind == Kind.LAYOUT) command = null;
            else if (kind == Kind.RUN) command = "/biobill run " + id;
            else command = "/biobill " + (kind == Kind.PLAN ? "plan " : "") + (kit != null ? "set " : "") + id;
        }

        /** The local fallback is for display only. Never send /biolayout to a server. */
        String preview() {
            return kind == Kind.LAYOUT ? "/biolayout " + kit.id : command;
        }
    }

    Action at(Point mouse) {
        for (Action action : actions) if (action.bounds.contains(mouse)) return action;
        return null;
    }

    Rectangle back() {
        return new Rectangle(width - 55, 5, 49, 16);
    }

    /** Use the exact same transform for drawing and hit testing, including tiny windows and GUI scale changes. */
    final class Frame {

        final float scale;
        final int left, top;

        Frame(int screenWidth, int screenHeight) {
            scale = Math.min(
                1F,
                Math.min(Math.max(1, screenWidth - 8) / (float) width, Math.max(1, screenHeight - 8) / (float) height));
            left = (int) ((screenWidth - width * scale) / 2);
            top = (int) ((screenHeight - height * scale) / 2);
        }

        Point local(int x, int y) {
            return new Point((int) Math.floor((x - left) / scale), (int) Math.floor((y - top) / scale));
        }
    }
}
