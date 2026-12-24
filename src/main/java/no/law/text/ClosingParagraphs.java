package no.law.text;

import java.util.ArrayList;
import java.util.List;

/** Text that goes on after a list is set as a paragraph of its own, but is no ledd: it belongs to the ledd with the list. */
public final class ClosingParagraphs {
    private ClosingParagraphs() {
    }

    /** Joins them to the ledd they belong to, where the page says so. */
    public static void join(List<Unit> ledd) {
        joinInsideList(ledd);
        joinBetweenNumbers(ledd);
    }

    private static void joinInsideList(List<Unit> ledd) {
        List<Unit> joined = new ArrayList<>();
        for (Unit unit : ledd) {
            Unit last = joined.isEmpty() ? null : joined.get(joined.size() - 1);
            Unit item = last == null || last.items.isEmpty() || last.after != null ? null : last.items.get(last.items.size() - 1);
            if (item == null || unit.marker != null || unit.text.isEmpty()) {
                joined.add(unit);
            } else if (unit.asFarInAsList && !unit.hasMore() && item.after == null) { // more of the last item
                item.after = unit;
            } else if (Character.isLowerCase(unit.text.charAt(0))) { // the sentence goes on after its list
                last.after = unit;
            } else {
                joined.add(unit);
            }
        }
        ledd.retainAll(joined);
    }

    /** In "(1) ... a) ... b) ... Text. (2) ..." the text without a number is no ledd. */
    private static void joinBetweenNumbers(List<Unit> ledd) {
        List<Unit> joined = new ArrayList<>();
        List<Unit> closing = new ArrayList<>();
        for (Unit unit : ledd) {
            Unit last = joined.isEmpty() ? null : joined.get(joined.size() - 1);
            if (String.valueOf(joined.size() + 1).equals(unit.marker)) {
                joined.add(unit);
                closing.add(null);
            } else if (unit.marker == null && !unit.hasMore() && last != null && !last.items.isEmpty()
                    && last.after == null && closing.get(closing.size() - 1) == null) {
                closing.set(closing.size() - 1, unit);
            } else {
                return;
            }
        }
        for (int i = 0; i < joined.size(); i++) {
            if (closing.get(i) != null) {
                joined.get(i).after = closing.get(i);
            }
        }
        ledd.retainAll(joined);
    }
}
