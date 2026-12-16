package no.law.text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/** Reads the content of a node into a unit. */
final class UnitReader {
    private final Unit unit = new Unit();
    private final StringBuilder text = new StringBuilder();
    private UnitReader after;

    static Unit read(Node node) {
        UnitReader reader = new UnitReader();
        // A list or a table means something itself
        reader.fill(node.is(Node.LIST, "table", "a", "sup", "sub") ? Collections.singletonList(node) : node.children);
        return reader.unit();
    }

    private static Unit readItem(Node item) {
        Unit unit = read(new Node("div", null, item.children));
        unit.marker = marker(item.value);
        return unit;
    }

    /** "a)", "1." and "(1)" give "a" and "1"; a dash or a bullet gives "-". */
    private static String marker(String value) {
        String bare = value == null ? "" : value.trim().replaceAll("^[(\\[]?(.*?)[.)\\]]*$", "$1").trim();
        return bare.chars().anyMatch(Character::isLetterOrDigit) ? bare : "-";
    }

    private Unit unit() {
        unit.text = Texts.clean(text.toString());
        Unit next = after == null ? null : after.unit();
        unit.after = next == null || next.isEmpty() ? null : next;
        return unit;
    }

    private UnitReader last() {
        return after == null ? this : after.last();
    }

    /** The unit that new text goes into: text after a list or a table starts a new one. */
    private UnitReader open() {
        UnitReader last = last();
        if (last.unit.items.isEmpty() && last.unit.table.isEmpty()) {
            return last;
        }
        last.after = new UnitReader();
        return last.after;
    }

    private void addText(String s) {
        if (!s.trim().isEmpty() || !s.isEmpty() && open().text.length() > 0) {
            open().text.append(s.replaceAll("[ \\t\\r\\n]+", " "));
        }
    }

    private void addLineBreak() {
        if (open().text.length() > 0) {
            open().text.append('\n');
        }
    }

    private void fill(List<Object> children) {
        for (Object child : children) {
            if (child instanceof String) {
                addText((String) child);
                continue;
            }
            Node node = (Node) child;
            if (node.is("br")) {
                addLineBreak();
            } else if (node.is("sup", "sub")) {
                addText(node.allText());
            } else if (node.is(Node.LIST)) {
                // Lists that follow each other directly are one list
                UnitReader into = last().unit.table.isEmpty() ? last() : open();
                node.nodes().stream().filter(n -> n.is(Node.ITEM)).forEach(n -> into.unit.items.add(readItem(n)));
            } else if (node.is("table")) {
                List<List<String>> rows = rows(node);
                if (!rows.isEmpty()) {
                    open().unit.table = rows;
                }
            } else if (node.isBlock()) {
                addLineBreak();
                fill(node.children);
                addLineBreak();
            } else if (!node.is(Node.FOOTNOTE_MARK)) {
                fill(node.children);
            }
        }
    }

    private static List<List<String>> rows(Node table) {
        List<List<String>> rows = new ArrayList<>();
        for (Node row : table.walk()) {
            if (row.is("tr")) {
                List<String> cells = row.nodes().stream().filter(n -> n.is("td", "th")).map(Node::line).collect(Collectors.toList());
                if (cells.stream().anyMatch(c -> !c.isEmpty())) {
                    rows.add(cells);
                }
            }
        }
        return rows;
    }
}
