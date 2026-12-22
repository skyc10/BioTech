package biotech.platform.gtnh.bamboo;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChatComponentTranslation;

import org.apache.logging.log4j.LogManager;

import biotech.core.industry.bamboo.BambooTillers;
import biotech.platform.gtnh.BioTech;

/** Read-only view from a bench. No remote controls, persistent links, shared hatches or shared production. */
final class BambooSurvey {

    private BambooSurvey() {}

    private static ChatComponentTranslation text(String key, Object... args) {
        return new ChatComponentTranslation("biotech.bamboo." + key, args);
    }

    static ChatComponentTranslation schedule(int turn) {
        return turn == 0 ? text("turn.immediate") : text("turn.number", turn);
    }

    static void inspect(BambooTile first, EntityPlayerMP actor) {
        BambooLine origin = new BambooLine(first, actor);
        // The entire furnace including its battery projects five blocks north of each bench.
        int local = first.zCoord & 15;
        if (local < 5) {
            actor.addChatMessage(text("survey.edge"));
            return;
        }
        int row = BambooTillers.row(local - 5, 15 - local);
        boolean below = first.yCoord > 242;
        int complete = 0;
        for (int i = 0; i < BambooTillers.PLACES; i++) {
            int y = first.yCoord + BambooTillers.rise(i, row, below);
            int z = first.zCoord + i % 2 * row;
            try {
                BambooTile plant = origin.bench(y, z);
                if (plant == null) {
                    actor.addChatMessage(text("survey.absent", i + 1, first.xCoord, y, z));
                    continue;
                }
                // Always inspect the continuous path, even if the owner has stopped this plant.
                BambooLine line = new BambooLine(plant, actor);
                String result = line.step(false, true);
                if (!line.formed()) {
                    actor.addChatMessage(text("survey.incomplete", i + 1, first.xCoord, y, z, text(result)));
                    continue;
                }
                complete++;
                actor.addChatMessage(
                    text(
                        "survey.plant",
                        i + 1,
                        first.xCoord,
                        y,
                        z,
                        text(plant.automatic() ? "survey.auto" : "survey.manual"),
                        text(line.slicing() ? "survey.sliced" : "survey.rod"),
                        schedule(plant.turn()),
                        text(result)));
            } catch (RuntimeException | LinkageError failure) {
                LogManager.getLogger(BioTech.ID)
                    .error("Bamboo survey unavailable at plot " + (i + 1), failure);
                actor.addChatMessage(text("survey.absent", i + 1, first.xCoord, y, z));
            }
        }
        actor.addChatMessage(text("survey.total", complete));
    }
}
