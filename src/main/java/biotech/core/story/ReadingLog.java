package biotech.core.story;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import biotech.core.campaign.Progression;

/** Per-person reading and answers. It carries no authority to unlock team progress. */
public final class ReadingLog {

    public static final int VERSION = 1;
    public final UUID player;
    private final Set<String> read = new LinkedHashSet<>();
    private final Map<String, String> choices = new LinkedHashMap<>();
    private boolean muted;

    public ReadingLog(UUID player) {
        if (player == null) throw new IllegalArgumentException("Expected persistent player identity");
        this.player = player;
    }

    public boolean seen(String page) {
        return read.contains(page);
    }

    public boolean finish(UUID actor, String page) {
        return player.equals(actor) && read.add(Progression.key(page));
    }

    public boolean choose(UUID actor, String page, String answer) {
        if (!player.equals(actor) || !seen(page)
            || !Progression.key(answer)
                .startsWith(answerPrefix(page)))
            return false;
        return choices.putIfAbsent(page, answer) == null;
    }

    public static String answerPrefix(String page) {
        return "biotech:answer/" + page.substring(page.indexOf(':') + 1) + "/";
    }

    public boolean mute(UUID actor, boolean value) {
        if (!player.equals(actor) || muted == value) return false;
        muted = value;
        return true;
    }

    public boolean muted() {
        return muted;
    }

    public String answer(String page) {
        return choices.get(page);
    }

    public Set<String> read() {
        return Collections.unmodifiableSet(read);
    }

    public Map<String, String> choices() {
        return Collections.unmodifiableMap(choices);
    }

    public static ReadingLog restore(int version, UUID player, Collection<String> read, Map<String, String> answers,
        boolean muted) {
        if (version != VERSION) throw new IllegalArgumentException("Unsupported archive version");
        ReadingLog log = new ReadingLog(player);
        for (String id : read) if (!log.finish(player, id)) throw new IllegalArgumentException("Duplicate read ID");
        answers.forEach(
            (id, answer) -> {
                if (!log.choose(player, id, answer)) throw new IllegalArgumentException("Dangling or foreign answer");
            });
        log.muted = muted;
        return log;
    }
}
