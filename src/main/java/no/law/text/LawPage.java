package no.law.text;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * An announcement in Norsk Lovtidend as the page has it (see https://github.com/HNygard/norsk-lovtidend):
 * what it says about itself, and its text as sections, §§, ledd and lists.
 */
public class LawPage {
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS;
    private static final String PLACE = "(?:§§? ?\\d|[Kk]ap(?:ittel|\\.) ?(?:\\d|[IVXL]+\\b))";
    private static final Pattern NEXT_INSTRUCTION = Pattern.compile("(?:Nye? |Nytt |I |Nåværende |Noverande |Gjeldende |Någjeldende |Overskrift(?:en|a) til )?"
            + PLACE + ".{0,200}(?:\\bskal (?:lyde|lyda):?|\\b(?:oppheves|(?:blir|vert) oppheva)\\.?|\\b(?:blir|vert) (?:ny[et]* )?" + PLACE + "[^.]{0,40}\\.?)");
    /** In a line that the page marks as an instruction. */
    private static final Pattern CHANGES_SOMETHING = Pattern.compile("\\b(?:lyde|lyda|blir|vert|bli|endres|endrast|erstattes|fjernes|innsettes|tilføyes|innholdsfortegnelsens?)\\b"
            + "|\\bopph[eæ]v|\\bfell bort\\b|\\b(?:gjøres|gjerast) (?:følgende|følgjande)\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);
    private static final String[] BUTTONS_AND_ANCHORS = {"share-paragraf", "break", "namedAnchor", "documentPart_scrollMargin"};

    private final String title;
    private final List<String> changedLaws;
    private final Node body;

    private LawPage(String title, List<String> changedLaws, Node body) {
        this.title = title;
        this.changedLaws = changedLaws;
        this.body = body;
    }

    /**
     * @throws IllegalArgumentException when the page has no announcement in it
     */
    public static LawPage read(String html) {
        Document document = Jsoup.parse(html);
        Element body = document.getElementById("documentBody");
        Element meta = document.getElementById("documentMeta");
        if (body == null || meta == null) {
            throw new IllegalArgumentException("No announcement in the page");
        }
        Element title = meta.selectFirst("h1");
        List<String> changedLaws = meta.select("#metaField_endrer [data-id]").eachAttr("data-id").stream()
                .map(LawIds::fromPath)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        return new LawPage(title == null ? "" : Texts.oneLine(title.text()), changedLaws,
                new Node("body", null, structure(Node.of(body).children)));
    }

    public String getTitle() {
        return title;
    }

    /** The laws the page itself lists as changed, as "LOV-1997-06-13-55". */
    public List<String> getChangedLaws() {
        return changedLaws;
    }

    Node getBody() {
        return body;
    }

    /**
     * The announcement as a row of blocks.
     *
     * @param changesLaw is this line about a change of another law? Such lines may stand in a list or in a § of the
     *                   announced law ("§ 34. Endringer i andre lover"), and are then blocks of their own.
     */
    public List<Block> blocks(Predicate<String> changesLaw) {
        List<Block> out = new ArrayList<>();
        addBlocks(out, body.nodes(), changesLaw);
        return out;
    }

    private static void addBlocks(List<Block> out, List<Node> nodes, Predicate<String> changesLaw) {
        for (Node node : nodes) {
            if (node.is(Node.SECTION)) {
                List<Node> inside = node.nodes();
                boolean named = !inside.isEmpty() && inside.get(0).isHeading();
                out.add(Block.part(named ? inside.get(0).line() : ""));
                addBlocks(out, named ? inside.subList(1, inside.size()) : inside, changesLaw);
            } else if (node.is(Node.PROVISION)) {
                int change = node.has("display-only") ? changeAfterLedd(node, changesLaw) : -1;
                if (change > 0) {
                    addBlocks(out, Collections.singletonList(new Node(node.tag, node.value, node.children.subList(0, change))), changesLaw);
                    addBlocks(out, new Node(node.tag, node.value, node.children.subList(change, node.children.size())).nodes(), changesLaw);
                } else if (hasChange(node, changesLaw)) {
                    Provision own = readProvision(node);
                    out.add(Block.ownProvision(new Provision(own.name, own.title)));
                    addBlocks(out, node.nodes().stream().filter(n -> !n.is(Node.PROVISION_HEADER)).collect(Collectors.toList()), changesLaw);
                } else {
                    int end = endOfQuotedProvision(node.children);
                    out.add(Block.provision(readProvision(new Node(node.tag, node.value, node.children.subList(0, end)))));
                    addBlocks(out, new Node(node.tag, node.value, node.children.subList(end, node.children.size())).nodes(), changesLaw);
                }
            } else if (!node.is("h1")) {
                Unit unit = readUnit(node);
                if (!unit.isEmpty()) {
                    addText(out, node.isHeading() ? Block.heading(unit) : Block.text(unit, false),
                            node.is(Node.LEDD, Node.NUMBERED_LEDD), changesLaw);
                }
            }
        }
    }

    /**
     * The announced law itself.
     */
    public StructuredLaw law(String lawId) {
        StructuredLaw law = new StructuredLaw(lawId, title);
        Chapter outside = new Chapter(null, 0);
        law.chapters.add(outside);
        addChapter(law, outside, body.nodes());
        law.chapters.removeIf(c -> c.name == null && c.provisions.isEmpty() && c.texts.isEmpty());
        law.chapters.stream().flatMap(c -> c.provisions.stream()).forEach(LawPage::findTitle);
        return law;
    }

    private static void addChapter(StructuredLaw law, Chapter chapter, List<Node> nodes) {
        Chapter current = chapter;
        for (Node node : nodes) {
            if (node.is(Node.SECTION)) {
                List<Node> inside = node.nodes();
                boolean named = !inside.isEmpty() && inside.get(0).isHeading();
                Chapter part = new Chapter(named && !inside.get(0).line().isEmpty() ? inside.get(0).line() : null, chapter.level + 1);
                part.parent = chapter.level == 0 ? null : chapter;
                law.chapters.add(part);
                addChapter(law, part, named ? inside.subList(1, inside.size()) : inside);
                // what follows belongs to the outer chapter again: it goes on in a nameless part
                current = new Chapter(null, chapter.level);
                current.parent = chapter.parent;
                law.chapters.add(current);
            } else if (node.is(Node.PROVISION)) {
                current.provisions.add(readProvision(node));
            } else if (!node.is("h1")) {
                Unit unit = readUnit(node);
                if (!unit.isEmpty()) {
                    current.texts.add(unit);
                }
            }
        }
    }

    /** Laws of the 1990s: the title of a § is a paragraph of its own, before the first ledd. */
    private static void findTitle(Provision provision) {
        if (provision.title != null || provision.ledd.size() < 2) {
            return;
        }
        Unit first = provision.ledd.get(0);
        if (first.outsideLedd && !provision.ledd.get(1).outsideLedd && !first.hasMore()
                && first.text.length() < 200 && !first.text.matches("(?s).*[.:;,]")) {
            provision.title = first.text;
            provision.ledd.remove(0);
        }
    }

    private static boolean hasChange(Node node, Predicate<String> changesLaw) {
        return node.walk().stream().filter(n -> n.is(Node.LEDD, Node.NUMBERED_LEDD, Node.PARAGRAPH, Node.ITEM, "p"))
                .map(Node::line).anyMatch(changesLaw);
    }

    /** Where a change of another law starts after the ledd of a quoted §. -1 when it does not. */
    private static int changeAfterLedd(Node provision, Predicate<String> changesLaw) {
        boolean afterLedd = false;
        for (int i = 0; i < provision.children.size(); i++) {
            Node child = provision.children.get(i) instanceof Node ? (Node) provision.children.get(i) : null;
            if (child != null && child.is(Node.LEDD, Node.PARAGRAPH) && changesLaw.test(child.line())) {
                return afterLedd ? i : -1;
            }
            afterLedd |= child != null && child.is(Node.LEDD, Node.NUMBERED_LEDD);
        }
        return -1;
    }

    /** A § inside a quoted § is the next one, and the paragraph before it is its instruction. So is "§ 7 skal lyde:". */
    private static int endOfQuotedProvision(List<Object> children) {
        boolean afterLedd = false;
        for (int i = 0; i < children.size(); i++) {
            if (is(children, i, Node.PROVISION)) {
                while (i > 0 && is(children, i - 1, Node.PARAGRAPH)) {
                    i--;
                }
                return i;
            }
            if (is(children, i, Node.PARAGRAPH) && (NEXT_INSTRUCTION.matcher(((Node) children.get(i)).line()).matches()
                    || afterLedd && isMarkedAsInstruction((Node) children.get(i)))) {
                return i;
            }
            afterLedd |= is(children, i, Node.LEDD) || is(children, i, Node.NUMBERED_LEDD);
        }
        return children.size();
    }

    /** Now and then a ledd has the class too. */
    private static boolean isMarkedAsInstruction(Node paragraph) {
        return paragraph.has("morTag_am") && paragraph.line().length() < 400 && CHANGES_SOMETHING.matcher(paragraph.line()).find();
    }

    private static boolean is(List<Object> children, int i, String kind) {
        return children.get(i) instanceof Node && ((Node) children.get(i)).is(kind);
    }

    /** A numbered list of changes ("1. I lov ... skal § 10 lyde:") is lines, not law text. */
    private static void addText(List<Block> out, Block block, boolean lawText, Predicate<String> changesLaw) {
        Unit unit = block.unit;
        if (unit.items.stream().noneMatch(i -> changesLaw.test(i.text))) {
            out.add(lawText ? block.asLawText() : block);
            return;
        }
        out.add(Block.text(new Unit(unit.text), false));
        for (Unit item : unit.items) {
            out.add(Block.text(new Unit(item.text), false));
            if (!item.items.isEmpty()) {
                Unit list = new Unit();
                list.items = item.items;
                out.add(Block.text(list, false));
            }
            if (item.after != null) {
                addText(out, Block.text(item.after, false), true, changesLaw);
            }
        }
        if (unit.after != null) {
            addText(out, Block.text(unit.after, false), lawText, changesLaw);
        }
    }

    // ---- The page's elements made into sections, provisions, ledd and lists

    private static List<Object> structure(List<Object> children) {
        List<Object> out = new ArrayList<>();
        Deque<Node> lists = new ArrayDeque<>(); // the open lists, the innermost first
        for (Object child : children) {
            if (child instanceof String) {
                if (!((String) child).trim().isEmpty()) {
                    lists.clear();
                    out.add(new Node(Node.PARAGRAPH, null, Collections.singletonList(child)));
                }
                continue;
            }
            Node node = (Node) child;
            if (node.has(BUTTONS_AND_ANCHORS) || node.is("a") && node.allText().trim().isEmpty()) {
                continue;
            }
            if (node.is("table") && node.has("listeItem")) {
                addItem(out, lists, node);
                continue;
            }
            if (node.has("listeItem") && !lists.isEmpty()) { // text that goes on inside the last item
                lastChild(lists.peek()).children.add(new Node("p", null, inline(node.children)));
                continue;
            }
            lists.clear();
            if (node.is("table") && node.has("numeral")) { // "1." in front of a ledd
                out.add(numberedLedd(node));
            } else if (node.has("kapittel") || node.is("div") && node.has("vedlegg", "del", "avsnittDel")) {
                out.add(new Node(Node.SECTION, null, structure(node.children)));
            } else if (node.has("paragraf")) {
                Node provision = node.has("display-only") ? quotedProvision(node) : provision(node);
                out.add(new Node(provision.tag, node.classes, provision.value, provision.children));
            } else if (node.isHeading()) {
                out.add(new Node(node.tag, null, inline(node.children)));
            } else if (node.is("table")) {
                out.add(new Node(Node.PARAGRAPH, null, Collections.singletonList(node)));
            } else if (node.is("div") && node.has("tabell")) {
                out.add(new Node(Node.PARAGRAPH, null, node.children));
            } else if (node.is("p")) {
                out.add(new Node(node.has("morTag_a") ? Node.LEDD : Node.PARAGRAPH, node.classes, null, inline(node.children)));
            } else if (node.is("div") && !node.has("fotnote", "fotnoter")
                    && node.nodes().stream().anyMatch(n -> n.is("p", "table", "div") || n.isHeading())) {
                out.addAll(structure(node.children));
            } else if (!node.is("hr")) {
                out.add(new Node(Node.PARAGRAPH, null, inline(node.children)));
            }
        }
        return out;
    }

    /** Each item is a table of its own, with a level that says which list it is in. */
    private static void addItem(List<Object> out, Deque<Node> lists, Node table) {
        String digits = table.value.replaceAll("\\D", "");
        String level = digits.isEmpty() ? "1" : digits;
        while (!lists.isEmpty() && Integer.parseInt(lists.peek().value) > Integer.parseInt(level)) {
            lists.pop();
        }
        Node item = item(table);
        if (!lists.isEmpty() && lists.peek().value.equals(level)) {
            lists.peek().children.add(item);
            return;
        }
        Node list = new Node(Node.LIST, level, Collections.singletonList(item));
        Node before = out.isEmpty() || !(out.get(out.size() - 1) instanceof Node) ? null : (Node) out.get(out.size() - 1);
        if (!lists.isEmpty()) {
            lastChild(lists.peek()).children.add(list);
        } else if (before != null && before.is(Node.LEDD, Node.NUMBERED_LEDD)
                && !(!before.children.isEmpty() && before.nodes().size() > 0 && lastNode(before).is(Node.LIST))) {
            before.children.add(list);
        } else {
            out.add(list);
        }
        lists.push(list);
    }

    private static Node lastChild(Node list) {
        return (Node) list.children.get(list.children.size() - 1);
    }

    private static Node lastNode(Node node) {
        List<Node> nodes = node.nodes();
        return nodes.get(nodes.size() - 1);
    }

    private static Node item(Node table) {
        List<Node> cells = table.walk().stream().filter(n -> n.is("td")).collect(Collectors.toList());
        List<Object> content = new ArrayList<>();
        cells.stream().skip(1).forEach(cell -> content.addAll(cellContent(cell)));
        return new Node(Node.ITEM, cells.isEmpty() ? "" : cells.get(0).line(), content);
    }

    private static Node numberedLedd(Node table) {
        Node number = table.walk().stream().filter(n -> n.has("avsnittNummer")).findFirst().orElse(null);
        String value = number == null ? "" : number.line().replaceAll("^[(). ]+|[(). ]+$", "");
        if (number != null) {
            number.children.clear();
        }
        List<Object> content = new ArrayList<>();
        table.walk().stream().filter(n -> n.is("td") && n != number).forEach(cell -> content.addAll(cellContent(cell)));
        return new Node(Node.NUMBERED_LEDD, value, content);
    }

    private static List<Object> cellContent(Node cell) {
        return cell.nodes().stream().anyMatch(n -> n.is("table", "p", "div")) ? structure(cell.children) : inline(cell.children);
    }

    /** Text inside a paragraph, without the buttons. */
    private static List<Object> inline(List<Object> children) {
        List<Object> out = new ArrayList<>();
        for (Object child : children) {
            if (child instanceof String) {
                out.add(child);
                continue;
            }
            Node node = (Node) child;
            if (node.has("fotnoteref")) {
                out.add(new Node(Node.FOOTNOTE_MARK, null, Collections.emptyList()));
            } else if (!node.has(BUTTONS_AND_ANCHORS)) {
                out.add(new Node(node.tag, node.classes, node.value, inline(node.children)));
            }
        }
        return out;
    }

    /** A quoted §: "§ 5. Title", with its ledd inside it or after it. */
    private static Node quotedProvision(Node div) {
        if (!div.children.isEmpty() && div.children.get(0) instanceof Node) {
            Node header = (Node) div.children.get(0);
            if (header.has("paragrafHeader") && header.walk().stream().anyMatch(n -> n.has("paragrafValue")
                    && n.line().matches("§ *[0-9]+ *[a-zA-Z]-[0-9]+[.]?"))) {
                return provision(div);
            }
        }
        int at = 0;
        while (at < div.children.size() && !(div.children.get(at) instanceof Node
                && ((Node) div.children.get(at)).is("p", "table", "div", Node.LIST))) {
            at++;
        }
        List<Object> children = new ArrayList<>();
        children.add(new Node(Node.PROVISION_HEADER, null, inline(div.children.subList(0, at))));
        children.addAll(structure(div.children.subList(at, div.children.size())));
        return new Node(Node.PROVISION, "", children);
    }

    private static Node provision(Node div) {
        List<Object> children = new ArrayList<>();
        Node header = div.nodes().stream().filter(n -> n.has("paragrafHeader") || n.isHeading()).findFirst().orElse(null);
        if (header != null) {
            List<Object> parts = new ArrayList<>();
            for (Node node : header.walk()) {
                if (node.has("paragrafValue")) {
                    parts.add(new Node(Node.PROVISION_NAME, null, inline(node.children)));
                } else if (node.has("paragrafTittel")) {
                    parts.add(new Node(Node.PROVISION_TITLE, null, inline(node.children)));
                }
            }
            children.add(new Node(Node.PROVISION_HEADER, null, parts.isEmpty() ? inline(header.children) : parts));
        } else { // "§ 1. Med skytevåpen forstås ...": the number is in the text itself
            Node name = div.walk().stream().filter(n -> n.has("paragrafValue")).findFirst().orElse(null);
            if (name != null) {
                List<Object> parts = new ArrayList<>();
                parts.add(new Node(Node.PROVISION_NAME, null, name.children));
                int next = div.children.indexOf(name) + 1;
                if (next > 0 && next < div.children.size() && div.children.get(next) instanceof Node) {
                    Node title = (Node) div.children.get(next);
                    if (title.has("paragrafTittel")) {
                        parts.add(new Node(Node.PROVISION_TITLE, null, inline(title.children)));
                        div.children.remove(next);
                    }
                }
                children.add(new Node(Node.PROVISION_HEADER, null, parts));
                name.children.clear();
            }
        }
        children.addAll(structure(div.children.stream().filter(c -> c != header).collect(Collectors.toList())));
        return new Node(Node.PROVISION, div.value, children);
    }

    // ---- What each of them says

    private static final Pattern NAME_AND_TITLE = Pattern.compile(
            "^(§+\\s*(?:\\d+\\s?[a-zæøå]-\\d+|[\\d-]+)(?:\\s?[a-zæøå]\\b)?(?:\\s*\\([^)]*\\))?|art(?:ikkel|\\.)?\\s*[\\divxlc]+)\\.?\\s*(.*)$", FLAGS);

    static Provision readProvision(Node node) {
        Node header = node.nodes().stream().filter(n -> n.is(Node.PROVISION_HEADER)).findFirst().orElse(null);
        String name = null;
        String title = "";
        if (header != null) {
            Node value = header.walk().stream().filter(n -> n.is(Node.PROVISION_NAME)).findFirst().orElse(null);
            Node titleNode = header.walk().stream().filter(n -> n.is(Node.PROVISION_TITLE)).findFirst().orElse(null);
            title = titleNode == null ? "" : titleNode.line();
            if (value != null) {
                name = value.line();
            } else {
                String rest = Texts.oneLine(header.children.stream().filter(c -> c != titleNode)
                        .map(c -> c instanceof Node ? ((Node) c).allText() : (String) c).collect(Collectors.joining()));
                Matcher matcher = NAME_AND_TITLE.matcher(rest);
                if (matcher.matches()) {
                    name = matcher.group(1);
                    title = (title + " " + matcher.group(2)).trim();
                } else if (node.value.isEmpty()) {
                    name = rest;
                } else {
                    title = (title + " " + rest).trim();
                }
            }
        }
        if (name == null || name.isEmpty()) {
            name = node.value.isEmpty() ? "§" : node.value;
        }
        name = Texts.oneLine(name).replaceAll("^(§+)\\s*", "$1 ").replaceAll("[. ]+$", "");
        Provision provision = new Provision(name, title.isEmpty() ? null : title);
        List<Unit> headings = new ArrayList<>();
        for (Node child : node.nodes()) {
            if (child != header) {
                Unit added = addLedd(provision, child);
                if (added != null && child.isHeading()) {
                    headings.add(added);
                }
            }
        }
        ClosingParagraphs.join(provision.ledd);
        if (provision.ledd.stream().allMatch(l -> l.outsideLedd)) { // no ledd marked as such: then the texts are the ledd
            provision.ledd.stream().filter(l -> !headings.contains(l)).forEach(l -> l.outsideLedd = false);
        }
        return provision;
    }

    private static Unit addLedd(Provision provision, Node node) {
        Unit unit = node.is(Node.PROVISION) || node.is(Node.SECTION) ? new Unit(node.line()) : readUnit(node);
        if (unit.isEmpty()) {
            return null;
        }
        Unit last = provision.ledd.isEmpty() ? null : provision.ledd.get(provision.ledd.size() - 1);
        if (node.is(Node.LIST) && last != null && !last.hasMore()) { // a list right under the § is its ledd's
            last.items = unit.items;
            return null;
        }
        unit.outsideLedd = !node.is(Node.LEDD, Node.NUMBERED_LEDD, Node.LIST);
        provision.ledd.add(unit);
        return unit;
    }

    static Unit readUnit(Node node) {
        Unit unit = UnitReader.read(node);
        if (node.is(Node.NUMBERED_LEDD)) {
            readNumber(unit, node.value);
        }
        unit.asFarInAsList = node.has("leftMargin_1");
        return unit;
    }

    private static final Pattern OWN_NUMBER = Pattern.compile("^\\((\\w{1,4})\\)\\s*", Pattern.UNICODE_CHARACTER_CLASS);

    /** The text of a numbered ledd may start with its own number: "(2) Når ..." */
    private static void readNumber(Unit unit, String number) {
        unit.marker = number.isEmpty() ? null : number;
        Matcher matcher = Pattern.compile("^\\(?" + Pattern.quote(number) + "[.)]+\\s*").matcher(unit.text);
        if (!number.isEmpty() && matcher.find()) {
            unit.text = unit.text.substring(matcher.end());
            return;
        }
        matcher = OWN_NUMBER.matcher(unit.text);
        if (matcher.find()) {
            unit.marker = matcher.group(1);
            unit.text = unit.text.substring(matcher.end());
        }
    }
}
