package no.law.text;

import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** An element of a page, or one that {@link LawPage} has made of it. */
final class Node {
    // What the page's own elements become
    static final String SECTION = "section";
    static final String PROVISION = "provision";
    static final String PROVISION_HEADER = "provision-header";
    static final String PROVISION_NAME = "provision-name";
    static final String PROVISION_TITLE = "provision-title";
    static final String LEDD = "ledd";
    static final String NUMBERED_LEDD = "numbered-ledd";
    static final String PARAGRAPH = "paragraph";
    static final String LIST = "list";
    static final String ITEM = "item";
    static final String FOOTNOTE_MARK = "footnote-mark";

    private static final Set<String> HEADINGS = new HashSet<>(Arrays.asList("h1", "h2", "h3", "h4", "h5", "h6"));
    private static final Set<String> BLOCKS = new HashSet<>(Arrays.asList("p", "article", "div", "blockquote", "footer",
            "figure", "figcaption", SECTION, PROVISION, PROVISION_HEADER, LEDD, NUMBERED_LEDD, PARAGRAPH));
    private static final Set<String> WITH_SPACE_AFTER = new HashSet<>(Arrays.asList("td", "th", "p", "div", ITEM, "li",
            "article", PROVISION, LEDD, NUMBERED_LEDD, PARAGRAPH));

    final String tag;
    final Set<String> classes;
    /** An item's marker, a ledd's number, a list's level or a paragraph's data-name. */
    final String value;
    /** Nodes and strings. */
    final List<Object> children;

    Node(String tag, String value, Collection<?> children) {
        this(tag, Collections.emptySet(), value, children);
    }

    Node(String tag, Set<String> classes, String value, Collection<?> children) {
        this.tag = tag;
        this.classes = classes;
        this.value = value;
        this.children = new ArrayList<>(children);
    }

    static Node of(Element element) {
        List<Object> children = new ArrayList<>();
        for (org.jsoup.nodes.Node child : element.childNodes()) {
            if (child instanceof TextNode) {
                children.add(((TextNode) child).getWholeText());
            } else if (child instanceof Element && !isCode((Element) child)) {
                children.add(of((Element) child));
            }
        }
        String tag = element.normalName();
        return new Node(tag.equals("ul") || tag.equals("ol") ? LIST : tag.equals("li") ? ITEM : tag,
                element.classNames(), element.hasAttr("data-level") ? element.attr("data-level") : element.attr("data-name"), children);
    }

    private static boolean isCode(Element element) {
        return element.normalName().equals("script") || element.normalName().equals("style");
    }

    boolean is(String... tags) {
        return Arrays.asList(tags).contains(tag);
    }

    boolean has(String... names) {
        return Arrays.stream(names).anyMatch(classes::contains);
    }

    boolean isHeading() {
        return HEADINGS.contains(tag);
    }

    boolean isBlock() {
        return isHeading() || BLOCKS.contains(tag);
    }

    List<Node> nodes() {
        return children.stream().filter(c -> c instanceof Node).map(c -> (Node) c).collect(Collectors.toList());
    }

    /** Every node inside this one, in the order of the page. */
    List<Node> walk() {
        List<Node> out = new ArrayList<>();
        for (Node node : nodes()) {
            out.add(node);
            out.addAll(node.walk());
        }
        return out;
    }

    /** The plain text, as the page has it. */
    String allText() {
        if (tag.equals("br")) {
            return "\n";
        }
        if (tag.equals(FOOTNOTE_MARK)) {
            return "";
        }
        String text = children.stream()
                .map(c -> c instanceof Node ? ((Node) c).allText() : (String) c)
                .collect(Collectors.joining());
        if (tag.equals("sup")) {
            return Texts.superscript(text);
        }
        if (tag.equals("sub")) {
            return Texts.subscript(text);
        }
        return WITH_SPACE_AFTER.contains(tag) ? text + " " : text;
    }

    /** The plain text on one line. */
    String line() {
        return Texts.oneLine(allText());
    }
}
