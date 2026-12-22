package biotech.content.plan.story;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import biotech.content.plan.Era;
import biotech.content.plan.story.ShiftBook.Choice;
import biotech.content.plan.story.ShiftBook.Page;
import biotech.core.story.ReadingLog;
import biotech.presentation.ArchivePage;

/** Personal, server-owned cursor. No page ID or client-supplied answer is ever trusted. */
public final class Reader implements ArchivePage.Session {

    public interface Access {

        boolean allowed();

        boolean earned(String id);

        boolean veteran();

        boolean stillWorking();

        UUID incoming();

        boolean open(UUID recipient);

        boolean sent(UUID recipient);

        boolean send(UUID recipient);

        void dirty();
    }

    private static final String MAIL = "biotech:letter/";

    private enum Mode {
        COVER,
        GUIDE,
        INDEX,
        ARTICLE,
        LETTER,
        AFTER
    }

    private final ShiftBook book;
    private final ReadingLog reader;
    private final Access access;
    private final UUID actor;
    private Mode mode = Mode.COVER;
    private boolean album;
    private ArchivePage.Session guide;
    private int index, leaf;
    private Page selected;
    private UUID recipient;
    private boolean confirm;

    public Reader(ShiftBook book, ReadingLog reader, UUID actor, Access access) {
        this.book = book;
        this.reader = reader;
        this.access = access;
        this.actor = actor;
    }

    @Override
    public boolean allowed() {
        return book != null && reader != null && reader.player.equals(actor) && access.allowed();
    }

    private boolean unlocked(Page page) {
        if (ShiftBook.POST.equals(page.id)) {
            Page last = book.pages.get(page.after);
            return reader.seen(last.id) && access.earned(last.after);
        }
        if (!access.earned(page.after)) return false;
        if ("aside".equals(page.kind)) return access.earned(page.id);
        if (ShiftBook.FRESH.equals(page.id)) return !access.veteran();
        return !Era.EV.goal.equals(page.id) || access.veteran();
    }

    private List<Page> entries(boolean photos) {
        List<Page> result = new ArrayList<>();
        for (Page page : book.pages.values()) if (page.album() == photos && unlocked(page)) result.add(page);
        return result;
    }

    public int unread(boolean photos) {
        if (!allowed()) return 0;
        int n = 0;
        for (Page page : entries(photos)) if (!reader.seen(page.id)) n++;
        return n;
    }

    private UUID incoming() {
        return access.earned(Era.MAX.goal) ? access.incoming() : null;
    }

    public int unread() {
        if (!allowed()) return 0;
        UUID mail = incoming();
        return unread(false) + unread(true) + (mail != null && !reader.seen(MAIL + mail) ? 1 : 0);
    }

    private String echo(String page, String fallback) {
        Page source = book.pages.get(page);
        Choice value = unlocked(source) ? source.chosen(reader) : null;
        return value == null ? book.fallback.get(fallback) : value.echo;
    }

    private List<String> paragraphs() {
        List<String> text = new ArrayList<>();
        for (String paragraph : selected.paragraphs) {
            String current = paragraph;
            if (paragraph.contains("{lens}")) current = current.replace("{lens}", echo(ShiftBook.LENS, "lens"));
            if (paragraph.contains("{stars}")) current = current.replace("{stars}", echo(ShiftBook.STARS, "stars"));
            if (paragraph.contains("{home}")) current = current.replace("{home}", echo(Era.UHV.goal, "home"));
            if (paragraph.contains("{machine}")) {
                String machine = book.fallback.get("machine");
                if (access.earned(Era.EV.goal) && !access.veteran()) machine = book.fallback.get("newMachine");
                else if (access.stillWorking()) machine = echo(Era.EV.goal, "machine");
                current = current.replace("{machine}", machine);
            }
            text.add(current);
        }
        return text;
    }

    /** Wrap by code point, preferring intact paragraphs and no dangling closing punctuation. */
    static List<String> paginate(List<String> body) {
        List<String> leaves = new ArrayList<>(), rows = new ArrayList<>();
        for (String paragraph : body) {
            int length = paragraph.codePointCount(0, paragraph.length());
            if (!rows.isEmpty() && length <= 28 * 7 && length > 28 * (7 - rows.size())) flush(leaves, rows);
            for (int start = 0; start < paragraph.length();) {
                int remaining = paragraph.codePointCount(start, paragraph.length());
                int end = paragraph.offsetByCodePoints(start, Math.min(28, remaining));
                if (end < paragraph.length()) {
                    int moves = 0;
                    while (moves++ < 4 && ("，。？！；、：”』」）…".indexOf(paragraph.codePointAt(end)) >= 0
                        || "“‘「『（".indexOf(paragraph.codePointBefore(end)) >= 0))
                        end = paragraph.offsetByCodePoints(end, -1);
                }
                rows.add(paragraph.substring(start, end));
                if (rows.size() == 7) flush(leaves, rows);
                start = end;
            }
        }
        if (!rows.isEmpty()) flush(leaves, rows);
        return leaves;
    }

    private static void flush(List<String> leaves, List<String> rows) {
        leaves.add(String.join("\n", rows));
        rows.clear();
    }

    @Override
    public ArchivePage page() {
        if (!allowed()) return null;
        switch (mode) {
            case COVER:
                Era next = Operations.nextTask(access::earned);
                String prompt = next == null ? "所有主线工单均已签收。家园仍然开放。" : "下一份工单 · " + next.label + "\n" + book.goal(next);
                UUID mail = incoming();
                return new ArchivePage(
                    "BioTech · 无限演化",
                    "交班簿",
                    paginate(Arrays.asList(prompt.split("\n"))).get(0),
                    "个人档案 · " + unread() + " 篇未读",
                    false,
                    Arrays.asList(
                        "主线与夜班　" + entries(false).size() + " 篇",
                        "请勿移动三脚架　" + entries(true).size() + " 张",
                        mail == null ? "" : reader.seen(MAIL + mail) ? "查看来信" : "收到一封新信"),
                    "",
                    reader.muted() ? "开启提示" : "静音",
                    "设备手册");
            case GUIDE:
                return guide.page();
            case INDEX:
                List<Page> all = entries(album);
                List<String> items = new ArrayList<>();
                int offset = Math.min(index, Math.max(0, (all.size() - 1) / 3 * 3));
                for (int pos = offset; pos < Math.min(offset + 3, all.size()); pos++) {
                    Page p = all.get(pos);
                    String tier = p.section.split(" ", 2)[0];
                    items.add((reader.seen(p.id) ? "　" : "• ") + tier + "　" + p.title);
                }
                String help = all.isEmpty() ? "还没有收录。\n团队完成对应的工单后，页面会在这里出现。"
                    : (album ? "相片会保留你自己的回答。\n以后回来翻看，仍然是你的那一本。" : "自愿翻阅，随时可以合上。\n没有回答的问题，重读时仍可选择。");
                return new ArchivePage(
                    album ? "EVE · 个人相册" : "值班室 · 团队记录",
                    album ? "请勿移动三脚架" : "交班簿",
                    help,
                    (offset / 3 + 1) + " / " + Math.max(1, (all.size() + 2) / 3) + "　·　" + unread(album) + " 篇未读",
                    album,
                    items,
                    offset > 0 ? "上页" : "",
                    "封面",
                    offset + 3 < all.size() ? "下页" : "");
            case ARTICLE:
                if (!unlocked(selected)) return null;
                List<String> pages = paginate(paragraphs());
                if (leaf >= pages.size()) return null;
                boolean last = leaf + 1 == pages.size();
                List<String> answers = new ArrayList<>();
                Choice chosen = selected.chosen(reader);
                if (last && reader.answer(selected.id) == null)
                    for (Choice choice : selected.choices) answers.add(choice.label);
                String footer = last && chosen != null ? chosen.immediate : (leaf + 1) + " / " + pages.size();
                return new ArchivePage(
                    selected.section,
                    selected.title,
                    pages.get(leaf),
                    footer,
                    album,
                    answers,
                    leaf > 0 ? "上页" : "",
                    "目录",
                    last ? (successor() == null ? "收好" : "下一篇") : "下页",
                    selected.illustration());
            case LETTER:
                if (!recipient.equals(incoming())) return null;
                boolean end = leaf == book.letter.size() - 1;
                boolean sent = access.sent(recipient);
                List<String> actions = end && !sent
                    ? (confirm ? Arrays.asList("确认寄出一份图鉴副本", "暂时收好") : Collections.singletonList("查看回信附件"))
                    : Collections.emptyList();
                String note = end && confirm && !sent ? "\n\n附件为首种图鉴的副本，原种留在家园。" : "";
                return new ArchivePage(
                    "收件匣",
                    end ? book.reveal : "一封来信",
                    paginate(Collections.singletonList(book.letter.get(leaf))).get(0) + note,
                    end && sent ? "已寄出 · 只读" : (leaf + 1) + " / " + book.letter.size(),
                    false,
                    actions,
                    leaf > 0 ? "上一行" : "",
                    "收好",
                    !end ? "下一行" : sent ? "查看回执" : "");
            case AFTER:
                if (!recipient.equals(incoming()) || !access.sent(recipient) || !reader.seen(MAIL + recipient))
                    return null;
                List<String> post = paginate(book.sent);
                return new ArchivePage(
                    "收件匣 · 已寄出",
                    "回执",
                    post.get(leaf),
                    (leaf + 1) + " / " + post.size(),
                    false,
                    Collections.emptyList(),
                    leaf > 0 ? "上页" : "",
                    "收好",
                    leaf + 1 < post.size() ? "下页" : "");
            default:
                throw new AssertionError(mode);
        }
    }

    private Page successor() {
        List<Page> options = entries(album);
        int next = options.indexOf(selected) + 1;
        return next > 0 && next < options.size() ? options.get(next) : null;
    }

    private void enter(Page page) {
        selected = page;
        leaf = 0;
        mode = Mode.ARTICLE;
        index = entries(album).indexOf(selected) / 3 * 3;
        finishIfLast();
    }

    private void finishIfLast() {
        if (leaf + 1 == paginate(paragraphs()).size() && reader.finish(actor, selected.id)) access.dirty();
    }

    @Override
    public boolean press(int button) {
        if (mode == Mode.GUIDE) return guide.press(button);
        ArchivePage visible = page();
        if (visible == null || visible.label(button)
            .isEmpty()) return false;
        boolean prev = button == ArchivePage.PREVIOUS, menu = button == ArchivePage.INDEX,
            next = button == ArchivePage.NEXT;
        switch (mode) {
            case COVER:
                if (menu) {
                    reader.mute(actor, !reader.muted());
                    access.dirty();
                } else if (next) {
                    guide = book.instructions.open(this::allowed, access::earned, () -> mode = Mode.COVER);
                    if (guide == null) return false;
                    mode = Mode.GUIDE;
                } else if (button == 2) {
                    recipient = incoming();
                    if (recipient == null || !access.open(recipient)) return false;
                    leaf = 0;
                    confirm = false;
                    mode = Mode.LETTER;
                } else {
                    album = button == 1;
                    index = 0;
                    mode = Mode.INDEX;
                }
                break;
            case INDEX:
                if (menu) mode = Mode.COVER;
                else if (prev || next) index += prev ? -3 : 3;
                else {
                    List<Page> all = entries(album);
                    if (index + button >= all.size()) return false;
                    enter(all.get(index + button));
                }
                break;
            case ARTICLE:
                if (menu) mode = Mode.INDEX;
                else if (prev) leaf--;
                else if (next) {
                    if (leaf + 1 < paginate(paragraphs()).size()) {
                        leaf++;
                        finishIfLast();
                    } else {
                        Page following = successor();
                        if (following == null) mode = Mode.INDEX;
                        else enter(following);
                    }
                } else {
                    if (!reader.choose(actor, selected.id, selected.choices.get(button).id)) return false;
                    access.dirty();
                }
                break;
            case LETTER:
                if (menu || button == 1) mode = Mode.COVER;
                else if (prev) {
                    confirm = false;
                    leaf--;
                } else if (next) {
                    if (leaf + 1 < book.letter.size()) {
                        leaf++;
                        if (leaf + 1 == book.letter.size() && reader.finish(actor, MAIL + recipient)) access.dirty();
                    } else {
                        if (!access.sent(recipient)) return false;
                        mode = Mode.AFTER;
                        leaf = 0;
                    }
                } else if (!confirm) confirm = true;
                else {
                    if (!reader.seen(MAIL + recipient) || !access.send(recipient)) return false;
                    mode = Mode.AFTER;
                    leaf = 0;
                }
                break;
            case AFTER:
                if (menu) mode = Mode.COVER;
                else leaf += prev ? -1 : 1;
                break;
            default:
                return false;
        }
        return true;
    }
}
