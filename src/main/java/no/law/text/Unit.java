package no.law.text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * A ledd, or an item in a list: text, then its list, then its table. What follows those is in {@link #after},
 * a unit again, so that the order of the page is kept.
 */
public class Unit {
    /** "a", "1", or "-" for a strekpunkt. Null for a ledd without a number of its own. */
    public String marker;
    /** A heading or a note between the ledd, not a ledd. */
    public boolean outsideLedd;
    /** A paragraph set as far in as the items of a list. */
    boolean asFarInAsList;
    public String text = "";
    public List<Unit> items = new ArrayList<>();
    /** Rows of cells. */
    public List<List<String>> table = new ArrayList<>();
    public Unit after;

    public Unit() {
    }

    public Unit(String text) {
        this.text = text;
    }

    public Unit(String marker, String text) {
        this.marker = marker;
        this.text = text;
    }

    public Unit copy() {
        Unit copy = new Unit(marker, text);
        copy.outsideLedd = outsideLedd;
        copy.asFarInAsList = asFarInAsList;
        items.forEach(i -> copy.items.add(i.copy()));
        table.forEach(row -> copy.table.add(new ArrayList<>(row)));
        copy.after = after == null ? null : after.copy();
        return copy;
    }

    /** More than its own text: a list, a table or text after them. */
    public boolean hasMore() {
        return !items.isEmpty() || !table.isEmpty() || after != null;
    }

    boolean isEmpty() {
        return text.isEmpty() && !hasMore();
    }

    /** Changes every text in the unit. Gives true when one of them became another. */
    public boolean changeTexts(UnaryOperator<String> change) {
        String before = text;
        text = change.apply(text);
        boolean changed = !before.equals(text);
        for (Unit item : items) {
            changed |= item.changeTexts(change);
        }
        return after != null && after.changeTexts(change) || changed;
    }

    /** All the text, one line for each item and row. */
    public String allText() {
        StringBuilder out = new StringBuilder(text);
        items.forEach(i -> out.append('\n').append(i.marker).append(") ").append(i.allText()));
        table.forEach(row -> out.append('\n').append(String.join(" | ", row)));
        if (after != null) {
            out.append('\n').append(after.allText());
        }
        return out.toString();
    }

    @Override
    public String toString() {
        return allText();
    }
}
