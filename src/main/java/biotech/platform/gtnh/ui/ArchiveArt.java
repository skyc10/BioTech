package biotech.platform.gtnh.ui;

import java.util.ArrayList;
import java.util.List;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.utils.Alignment;

import biotech.core.structure.FlytrapShape;
import biotech.platform.gtnh.BioTech;

/** Original binding, landscapes and a strip of pre-drawn photographs. */
final class ArchiveArt {

    private static final int PHOTOGRAPHS = 11;
    private final List<IDrawable> layers = new ArrayList<>();

    private void at(int x, int y, int w, int h, IDrawable drawable) {
        layers.add(
            drawable.asIcon()
                .alignment(Alignment.TopLeft)
                .marginLeft(x)
                .marginTop(y)
                .size(w, h));
    }

    private void tile(int x, int y, int w, int h, int color) {
        at(x, y, w, h, new Rectangle().color(color));
    }

    private IDrawable finish() {
        return IDrawable.of(layers.toArray(new IDrawable[0]));
    }

    static IDrawable cover(boolean photo) {
        ArchiveArt art = new ArchiveArt();
        int leather = photo ? 0xFF163C40 : 0xFF593626;
        int accent = photo ? 0xFF367364 : 0xFF954C31;
        int rule = photo ? 0xFF9CAF99 : 0xFFC9A575;
        art.tile(0, 0, ArchivePaper.WIDTH, ArchivePaper.HEIGHT, leather);
        art.tile(3, 2, 8, 224, accent);
        art.tile(13, 3, 289, 222, rule);
        art.at(14, 3, 286, 220, new Rectangle().verticalGradient(0xFFFFF8E8, photo ? 0xFFF4EBD5 : 0xFFF3DFC0));
        art.at(14, 3, 7, 220, new Rectangle().horizontalGradient(0x44895831, 0x00895831));
        for (int y = 12; y <= 212; y += 40) {
            art.tile(3, y, 7, 4, leather);
            art.tile(4, y, 5, 2, 0xFFEAC47C);
        }
        art.tile(24, 11, 6, 5, accent);
        art.tile(26, 12, 2, 3, 0xFFFFE6A6);
        art.tile(24, 40, 266, 1, rule);
        art.tile(24, 40, 30, 1, accent);
        art.tile(24, 195, 266, 1, rule);
        art.tile(249, 7, 29, 29, leather);
        art.tile(250, 8, 27, 27, 0xFFFFF7E5);
        if (photo) {
            art.at(252, 10, 23, 21, new Rectangle().verticalGradient(0xFF214252, 0xFFCC9471));
            art.tile(267, 13, 4, 4, 0xFFFFD794);
            art.tile(252, 26, 23, 5, leather);
            art.tile(255, 23, 10, 4, leather);
            art.tile(258, 21, 4, 3, leather);
            art.star(258, 15, 0xFFFFF9D8);
        } else {
            art.tile(252, 10, 23, 23, 0xFFF0D8AD);
            art.tile(262, 17, 2, 9, 0xFF345441);
            art.tile(257, 16, 5, 4, 0xFF53724B);
            art.tile(255, 15, 5, 3, 0xFF53724B);
            art.tile(264, 15, 5, 4, 0xFF345441);
            art.tile(267, 13, 4, 4, 0xFF345441);
            art.tile(257, 23, 12, 2, leather);
            art.tile(258, 25, 10, 5, accent);
        }
        return art.finish();
    }

    /** Rows in tools/album.py follow the one-based order of the album. Unknown rows keep the default view. */
    static IDrawable photograph(int number, IDrawable fallback) {
        if (number < 1 || number > PHOTOGRAPHS) return fallback;
        float rows = PHOTOGRAPHS;
        return UITexture.fullImage(BioTech.ID, "gui/album")
            .getSubArea(0, (number - 1) / rows, 1, number / rows);
    }

    /** The 1.7.10 font advances a full-width period by only two pixels. Position each cell independently. */
    static IDrawable assembly() {
        ArchiveArt art = new ArchiveArt();
        int[] heights = { 0, 1, 4 };
        for (int layer = 0; layer < heights.length; layer++) {
            for (int z = 0; z < 5; z++) {
                String row = FlytrapShape.row(heights[layer], z);
                for (int column = 0; column < row.length(); column++) {
                    int x = 25 + layer * 72 + column * 11;
                    int y = 57 + z * 12;
                    char symbol = row.charAt(column);
                    if (symbol == '.') {
                        art.tile(x + 4, y + 4, 2, 2, 0xFF947D5C);
                    } else {
                        art.tile(x, y, 10, 11, symbol == 'K' ? 0xFFFFC67A : 0xFFD4E4D7);
                        art.at(
                            x,
                            y,
                            10,
                            11,
                            IKey.str(String.valueOf(symbol))
                                .color(0xFF163C40)
                                .shadow(false));
                    }
                }
            }
        }
        return art.finish();
    }

    static IDrawable landscape(boolean photo) {
        ArchiveArt art = new ArchiveArt();
        int ground = photo ? 0xFF14303A : 0xFF3B5146;
        int far = photo ? 0xFF405361 : 0xFFAE8862;
        int light = 0xFFFFE2A3;
        art.at(
            0,
            0,
            266,
            46,
            new Rectangle().verticalGradient(photo ? 0xFF193750 : 0xFFDA9267, photo ? 0xFF76AAA3 : 0xFFFFDF9D));
        art.tile(47, 10, 11, 15, light);
        art.tile(45, 12, 15, 11, light);
        if (photo) {
            art.tile(51, 10, 8, 11, 0xFF34566A);
            for (int x : new int[] { 17, 85, 154, 209, 250 }) art.star(x, 6 + x % 13, light);
        } else {
            art.tile(27, 19, 40, 2, 0xFFFFCE92);
            art.tile(77, 12, 30, 2, 0xFFFFCE92);
            art.tile(88, 10, 13, 2, 0xFFFFCE92);
        }
        int[] skyline = { 24, 20, 22, 27, 30, 27, 25, 28, 29, 23, 20, 17, 24, 28, 26, 23, 18, 19, 16 };
        for (int i = 0; i < skyline.length; i++) art.tile(i * 14, skyline[i], 14, 42 - skyline[i], far);
        art.tile(0, 38, 266, 8, ground);
        art.tile(0, 34, 36, 5, ground);
        art.tile(36, 36, 28, 3, ground);
        art.tile(201, 34, 65, 5, ground);
        art.tile(224, 31, 42, 4, ground);
        if (photo) {
            // The telescope is mounted just above the ridge.
            for (int i = 0; i < 6; i++) {
                art.tile(208 - i, 18 + i * 3, 2, 3, ground);
                art.tile(210 + i, 18 + i * 3, 2, 3, ground);
                art.tile(198 + i * 4, 19 - i * 2, 5, 5, ground);
            }
            art.tile(219, 8, 4, 7, ground);
            art.tile(223, 8, 1, 6, light);
        } else {
            // A lit greenhouse with a stepped glass roof.
            art.tile(160, 24, 50, 14, ground);
            for (int i = 0; i < 6; i++) {
                art.tile(164 + i * 7, 26, 5, 7, light);
                art.tile(162 + i * 4, 22 - i * 2, 46 - i * 8, 2, ground);
            }
            art.tile(216, 15, 4, 20, ground);
            art.tile(213, 14, 10, 2, ground);
        }
        art.at(
            0,
            0,
            266,
            46,
            new Rectangle().color(ground)
                .hollow());
        return art.finish();
    }

    private void star(int x, int y, int color) {
        tile(x, y - 1, 1, 3, color);
        tile(x - 1, y, 3, 1, color);
    }
}
