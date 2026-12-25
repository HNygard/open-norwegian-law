package no.law.amendment;

import no.law.amendment.Operation.Action;
import no.law.amendment.Place.Kind;
import no.law.text.Provision;
import no.law.text.Sentences;
import no.law.text.Unit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** The ledd of a §, the items of a ledd or the sentences of a text: a list where each has a number. */
final class Siblings {
    private static final class Numbered {
        final String number;
        final Unit unit;

        Numbered(String number, Unit unit) {
            this.number = number;
            this.unit = unit;
        }
    }

    private final Kind kind;
    /** "§ 5 ledd 2", for the reasons */
    private final String where;
    private final List<Numbered> list;
    /** Puts the changed list back where it came from. */
    private final Consumer<List<Numbered>> store;

    private Siblings(Kind kind, String where, List<Numbered> list, Consumer<List<Numbered>> store) {
        this.kind = kind;
        this.where = where;
        this.list = list;
        this.store = store;
    }

    // ---- Where the lists are

    static Siblings ledd(Provision provision, String where) {
        if (provision.ledd.stream().anyMatch(l -> l.outsideLedd)) {
            throw new CannotApply(where + " has text between its ledd");
        }
        return new Siblings(Kind.LEDD, where, counted(provision.ledd), changed -> provision.ledd = units(changed));
    }

    /** Older laws: "nr. 2" is a ledd with its own number. */
    static Siblings numberedLedd(Provision provision, String where) {
        return new Siblings(Kind.NR, where, byMarker(provision.ledd), changed -> provision.ledd = withMarkers(changed));
    }

    static Siblings items(Unit unit, Kind kind, String where) {
        return kind == Kind.STREKPUNKT
                ? new Siblings(kind, where, counted(unit.items), changed -> unit.items = units(changed))
                : new Siblings(kind, where, byMarker(unit.items), changed -> unit.items = withMarkers(changed));
    }

    private static final Pattern LEDD_NUMBER = Pattern.compile("\\(\\d+\\)\\s+");

    static Siblings sentences(Unit unit, String where) {
        if (unit.after != null) {
            throw new CannotApply(where + " goes on after its list");
        }
        Matcher leddNumber = LEDD_NUMBER.matcher(unit.text);
        String prefix = leddNumber.lookingAt() ? leddNumber.group() : "";
        List<Numbered> sentences = counted(Sentences.split(unit.text.substring(prefix.length())).stream().map(Unit::new).collect(Collectors.toList()));
        Unit lastBefore = sentences.isEmpty() ? null : sentences.get(sentences.size() - 1).unit;
        if (lastBefore != null) { // the list is part of the sentence before it
            lastBefore.items = unit.items;
            lastBefore.table = unit.table;
        }
        return new Siblings(Kind.PUNKTUM, where, sentences, changed -> {
            if (changed.isEmpty()) {
                throw new CannotApply(where + " would be empty");
            }
            Unit last = changed.get(changed.size() - 1).unit;
            if (unit.hasMore() && last != lastBefore) {
                throw new CannotApply("the sentence has a list");
            }
            if (changed.stream().anyMatch(n -> n.unit != last && n.unit.hasMore())) {
                throw new CannotApply("a list in the middle of " + where);
            }
            String text = changed.stream().map(n -> n.unit.text).collect(Collectors.joining(" "));
            unit.text = text.startsWith(prefix) ? text : prefix + text;
            if (last.hasMore()) {
                unit.items = last.items;
                unit.table = last.table;
                unit.after = last.after;
            }
        });
    }

    private static List<Numbered> counted(List<Unit> units) {
        List<Numbered> out = new ArrayList<>();
        units.forEach(u -> out.add(new Numbered(String.valueOf(out.size() + 1), u)));
        return out;
    }

    private static List<Numbered> byMarker(List<Unit> units) {
        return units.stream().map(u -> new Numbered(Provision.number(u.marker), u)).collect(Collectors.toList());
    }

    private static List<Unit> units(List<Numbered> list) {
        return list.stream().map(n -> n.unit).collect(Collectors.toList());
    }

    private static List<Unit> withMarkers(List<Numbered> list) {
        for (Numbered n : list) {
            if (!Provision.number(n.unit.marker).equals(n.number)) {
                n.unit.marker = n.number;
            }
        }
        return units(list);
    }

    // ---- Finding and changing

    private String resolve(String value) {
        if (!value.equals("siste")) {
            return Provision.number(value);
        }
        if (list.isEmpty()) {
            throw new CannotApply(where + " has no " + kind.text);
        }
        return list.get(list.size() - 1).number;
    }

    private CannotApply missing(String number) {
        return new CannotApply(where + " has no " + kind.text + " " + number);
    }

    Unit get(String value) {
        String number = resolve(value);
        List<Unit> found = list.stream().filter(n -> n.number.equals(number)).map(n -> n.unit).collect(Collectors.toList());
        if (found.isEmpty()) {
            throw missing(value);
        }
        if (found.size() > 1) {
            throw new CannotApply(where + " has several " + kind.text + " " + value);
        }
        return found.get(0);
    }

    boolean changeTexts(String value, UnaryOperator<String> change) {
        boolean changed = get(value).changeTexts(change);
        storeBack();
        return changed;
    }

    void storeBack() {
        store.accept(list);
    }

    /** A sentence is a copy of a part of its text: what changes in it is stored outwards too. */
    Siblings inside(Siblings outer) {
        return new Siblings(kind, where, list, changed -> {
            store.accept(changed);
            outer.storeBack();
        });
    }

    /**
     * All the changes of one announcement to this list, read together.
     *
     * @param canBeNext "annet ledd skal lyde" may be a new one, when there is one ledd
     */
    void change(List<Amendment> amendments, boolean canBeNext) {
        Map<String, Unit> old = new LinkedHashMap<>();
        list.forEach(n -> old.put(n.number, n.unit));
        if (old.size() != list.size()) {
            throw new CannotApply(where + " has the same " + kind.text + " twice");
        }
        Map<String, String> moved = new LinkedHashMap<>();
        Set<String> gone = new HashSet<>();
        for (Amendment amendment : amendments) {
            String at = resolve(LawEditor.last(amendment.operation.place).value);
            if (amendment.operation.action == Action.RENUMBER) {
                String destination = Provision.number(LawEditor.last(amendment.operation.to).value);
                if (kind == Kind.LEDD && !destination.equals(moved.get(at))
                        && (moved.containsKey(at) || moved.containsValue(destination))) {
                    throw new CannotApply("conflicting ledd moves");
                }
                moved.put(at, destination);
            } else if (amendment.operation.action == Action.REPEAL) {
                if (!old.containsKey(at)) {
                    throw missing(at);
                }
                gone.add(at);
            }
        }
        moved.keySet().stream().filter(at -> !old.containsKey(at)).findFirst().ifPresent(at -> {
            throw missing(at);
        });
        Set<String> repealed = new HashSet<>(gone);
        boolean isCounted = kind == Kind.LEDD || kind == Kind.PUNKTUM || kind == Kind.STREKPUNKT;
        boolean onlyTexts = canBeNext && (kind == Kind.LEDD || kind == Kind.BOKSTAV || kind == Kind.NR)
                && amendments.stream().allMatch(a -> a.operation.action == Action.REPLACE);
        Map<String, Unit> texts = new LinkedHashMap<>();
        Set<String> replaced = new HashSet<>();
        Set<String> added = new LinkedHashSet<>();
        for (Amendment amendment : amendments) {
            if (!amendment.hasNewText()) {
                continue;
            }
            String value = LawEditor.last(amendment.operation.place).value;
            boolean newLast = isCounted && value.equals("siste") && amendment.operation.action == Action.INSERT;
            String at = newLast ? String.valueOf(list.size() + 1) : resolve(value);
            if (texts.put(at, amendment.unit.copy()) != null) {
                throw new CannotApply("two texts for " + kind.text + " " + at);
            }
            if (amendment.operation.action == Action.REPLACE) {
                if (!old.containsKey(at) && !moved.containsValue(at)) {
                    if (!onlyTexts || old.isEmpty() || isLikeOneThatStays(amendment.unit, old, amendments) || rewritesAnother(old, amendments)) {
                        throw missing(at);
                    }
                    added.add(at); // "annet ledd skal lyde" in a § with one
                    continue;
                }
                replaced.add(at);
                if (old.containsKey(at) && !moved.containsKey(at)) {
                    gone.add(at); // the new text takes its place
                }
            }
        }
        checkNext(old.keySet(), added);
        if (kind == Kind.LEDD) {
            for (Amendment move : amendments) {
                if (move.operation.action != Action.RENUMBER) continue;
                String from = resolve(LawEditor.last(move.operation.place).value);
                String to = moved.get(from);
                boolean vacated = repealed.contains(to) || moved.containsKey(to) && !to.equals(from);
                if (!vacated || gone.contains(from) || !replaced.contains(to)) continue;
                boolean rewritten = amendments.stream().anyMatch(a -> a.operation.action == Action.REPLACE
                        && a.instruction.equals(move.instruction) && a.operation.place.equals(move.operation.to));
                if (rewritten && texts.containsKey(to)) {
                    old.put(from, texts.remove(to));
                }
            }
        }
        if (isCounted) {
            putTextsOnMoved(amendments, old, moved, texts);
        }
        if (kind == Kind.LEDD) {
            checkEnds(old, texts, gone, replaced);
            replaced.retainAll(texts.keySet());
            checkPlaces(old.keySet(), moved, repealed, texts.keySet(), replaced);
        }
        store.accept(isCounted ? byPosition(old, moved, gone, texts, replaced) : byNumber(old, moved, gone, texts));
    }

    /** A new text for number 4, when what is there moves away and something else moves in: it is one of those two, and not a third. */
    private void putTextsOnMoved(List<Amendment> amendments, Map<String, Unit> old, Map<String, String> moved, Map<String, Unit> texts) {
        Map<String, Unit> before = new LinkedHashMap<>(old);
        Set<String> rewritten = new HashSet<>();
        for (Amendment amendment : amendments) {
            String to = amendment.hasNewText() ? resolve(LawEditor.last(amendment.operation.place).value) : null;
            List<String> comes = moved.keySet().stream().filter(at -> moved.get(at).equals(to) && !at.equals(to)).collect(Collectors.toList());
            if (comes.size() != 1 || !texts.containsKey(to)) {
                continue;
            }
            String from = comes.get(0);
            Unit text = texts.get(to);
            boolean isLikeNew = isLike(words(text), words(before.get(from)));
            if (amendment.operation.action == Action.INSERT) {
                if (isLikeNew) {
                    rewrite(from, texts.remove(to), old, rewritten);
                }
                continue;
            }
            if (!old.containsKey(to) || !moved.containsKey(to)) {
                continue;
            }
            if (amendments.stream().anyMatch(m -> m.operation.action == Action.RENUMBER && m.instruction.equals(amendment.instruction)
                    && resolve(LawEditor.last(m.operation.place).value).equals(from))) { // "blir tredje punktum, og skal lyde:"
                rewrite(from, texts.remove(to), old, rewritten);
                continue;
            }
            if (LawEditor.last(amendment.operation.place).value.equals("siste")) {
                throw new CannotApply("which is the last " + kind.text + "?");
            }
            boolean isLikeOld = isLike(words(text), words(before.get(to)));
            List<Boolean> movedBefore = amendments.stream().filter(m -> m.operation.action == Action.RENUMBER)
                    .filter(m -> Arrays.asList(from, to).contains(resolve(LawEditor.last(m.operation.place).value)))
                    .map(m -> amendments.indexOf(m) < amendments.indexOf(amendment)).distinct().collect(Collectors.toList());
            boolean isNew = movedBefore.get(0);
            if (movedBefore.size() > 1 || isLikeNew != isLikeOld && isLikeNew != isNew) {
                throw new CannotApply("the old or the new " + kind.text + " " + to + "?");
            }
            if (!isLikeNew && !isLikeOld) {
                before.keySet().stream().filter(at -> isLike(words(text), words(before.get(at)))).findFirst().ifPresent(at -> {
                    throw new CannotApply("the text is like " + kind.text + " " + at + ", not " + kind.text + " " + from + " or " + to);
                });
            }
            rewrite(isNew ? from : to, texts.remove(to), old, rewritten);
        }
    }

    private void rewrite(String at, Unit text, Map<String, Unit> old, Set<String> rewritten) {
        if (!rewritten.add(at)) {
            throw new CannotApply("two texts for " + kind.text + " " + at);
        }
        old.put(at, text);
    }

    /** What comes after a list may stand in the law as a ledd of its own, or the other way round. With a new text for one of them it would be there twice. */
    private void checkEnds(Map<String, Unit> old, Map<String, Unit> texts, Set<String> gone, Set<String> replaced) {
        for (String at : replaced) {
            Unit text = texts.get(at);
            if (text == null || !old.containsKey(at)) {
                continue;
            }
            Unit before = old.get(String.valueOf(Integer.parseInt(at) - 1));
            if (before != null && before.after != null && isNearlySame(words(text), words(before.after))) {
                throw new CannotApply("ledd " + at + " may be the end of ledd " + (Integer.parseInt(at) - 1));
            }
            if (text.after != null && old.get(at).after == null) {
                String next = String.valueOf(Integer.parseInt(at) + 1);
                old.keySet().stream().filter(o -> o.equals(next) ? isLike(words(text.after), words(old.get(o)))
                        : !gone.contains(o) && isNearlySame(words(text.after), words(old.get(o)))).findFirst().ifPresent(o -> {
                    throw new CannotApply("ledd " + o + " may be the end of ledd " + at);
                });
            }
        }
    }

    /** What is added without the word "ny" must come right after what is there: 1, 2 and then 3, or a, b and then c. */
    private void checkNext(Set<String> old, Set<String> added) {
        List<String> all = new ArrayList<>(old);
        added.stream().sorted(NumberOrder.PLAIN).forEach(all::add);
        String numbers = "abcdefghijklmnopqrstuvwxyzæøå";
        for (int i = 0; !added.isEmpty() && i < all.size(); i++) {
            String expected = kind != Kind.BOKSTAV ? String.valueOf(i + 1) : i < numbers.length() ? numbers.substring(i, i + 1) : null;
            if (!all.get(i).equals(expected)) {
                throw missing(added.iterator().next());
            }
        }
    }

    /** Then the act may count otherwise than we do, and mean that one. */
    private boolean isLikeOneThatStays(Unit unit, Map<String, Unit> old, List<Amendment> amendments) {
        Set<String> rewritten = amendments.stream().map(a -> resolve(LawEditor.last(a.operation.place).value)).collect(Collectors.toSet());
        Set<String> words = words(unit);
        return old.entrySet().stream().filter(e -> !rewritten.contains(e.getKey())).anyMatch(e -> isLike(words, words(e.getValue())));
    }

    private static boolean isLike(Set<String> words, Set<String> other) {
        return other.stream().filter(words::contains).count() * 2 > Math.min(words.size(), other.size());
    }

    private static boolean isNearlySame(Set<String> words, Set<String> other) {
        return other.stream().filter(words::contains).count() * 4 >= Math.max(words.size(), other.size()) * 3;
    }

    /** The new texts have nothing of the old ones: we may be in another § than the act means. */
    private boolean rewritesAnother(Map<String, Unit> old, List<Amendment> amendments) {
        Set<String> before = amendments.stream().map(a -> old.get(resolve(LawEditor.last(a.operation.place).value))).filter(Objects::nonNull)
                .flatMap(u -> words(u).stream()).collect(Collectors.toSet());
        Set<String> words = amendments.stream().flatMap(a -> words(a.unit).stream()).collect(Collectors.toSet());
        return before.stream().filter(words::contains).count() * 2 < Math.min(words.size(), before.size());
    }

    private static Set<String> words(Unit unit) {
        return Pattern.compile("\\W+", Pattern.UNICODE_CHARACTER_CLASS).splitAsStream(unit.allText().toLowerCase())
                .filter(word -> word.length() > 3).collect(Collectors.toSet());
    }

    /** A ledd with a new text, and no word about a move, must keep its number: else it may be the old or the new one. */
    private void checkPlaces(Set<String> old, Map<String, String> moved, Set<String> repealed, Set<String> texts, Set<String> replaced) {
        Set<String> inserted = new HashSet<>(texts);
        inserted.removeAll(replaced);
        int position = 1;
        for (String at : old) {
            if (repealed.contains(at)) {
                continue;
            }
            while (inserted.contains(String.valueOf(position))) {
                position++;
            }
            if (replaced.contains(at) && !moved.containsKey(at) && !moved.containsValue(at) && !at.equals(String.valueOf(position))) {
                throw new CannotApply(kind.text + " " + at + " became " + position + ": old or new number?");
            }
            position++;
        }
    }

    /** Bokstav and nr carry their own number. */
    private List<Numbered> byNumber(Map<String, Unit> old, Map<String, String> moved, Set<String> gone, Map<String, Unit> texts) {
        Map<String, Unit> out = new LinkedHashMap<>();
        moved.forEach((at, to) -> {
            if (!texts.containsKey(to)) { // "blir nr. 7 og skal lyde": the new text is all of it
                out.put(to, old.get(at));
            }
        });
        old.forEach((at, unit) -> {
            if (!moved.containsKey(at) && !gone.contains(at)) {
                if (out.containsKey(at) || texts.containsKey(at)) {
                    throw new CannotApply("there is a " + kind.text + " " + at + " already");
                }
                out.put(at, unit);
            }
        });
        out.putAll(texts);
        return order(old.keySet(), out.keySet(), !moved.isEmpty()).stream().map(n -> new Numbered(n, out.get(n))).collect(Collectors.toList());
    }

    /** The old order is kept, and each new number comes after the last lower one. */
    private static List<String> order(Collection<String> old, Set<String> all, boolean hasMoves) {
        List<String> order = old.stream().filter(all::contains).collect(Collectors.toCollection(ArrayList::new));
        Set<String> added = new LinkedHashSet<>(all);
        added.removeAll(order);
        added.stream().sorted(NumberOrder.PLAIN).forEach(number -> {
            int at = order.size();
            while (at > 0 && NumberOrder.PLAIN.compare(order.get(at - 1), number) >= 0) {
                at--;
            }
            order.add(at, number);
        });
        if (hasMoves) { // the moved ones are out of their old order
            order.sort(NumberOrder.PLAIN);
        }
        return order;
    }

    /**
     * Ledd, punktum and strekpunkt are counted: what stays keeps its order around the new texts, and "nåværende annet
     * ledd blir tredje ledd" is checked against that.
     */
    private List<Numbered> byPosition(Map<String, Unit> old, Map<String, String> moved, Set<String> gone, Map<String, Unit> texts, Set<String> replaced) {
        List<String> stays = old.keySet().stream().filter(at -> !gone.contains(at)).collect(Collectors.toList());
        if (kind == Kind.LEDD && moved.size() == 2 && gone.isEmpty() && texts.isEmpty()
                && moved.keySet().containsAll(moved.values())) {
            stays.replaceAll(at -> moved.getOrDefault(at, at));
            moved.forEach((from, to) -> {
                Unit source = old.get(from);
                if (!replaced.contains(to) && source.text.startsWith("(" + from + ") ")) {
                    Unit renamed = source.copy();
                    renamed.text = "(" + to + ")" + source.text.substring(from.length() + 2);
                    old.put(from, renamed);
                }
            });
        }
        moved.forEach((at, to) -> {
            if (texts.containsKey(to) && !to.equals(at) && replaced.contains(to) && !old.containsKey(to)) {
                stays.remove(at); // "blir tredje ledd og skal lyde:"
            }
        });
        int size = stays.size() + texts.size();
        TreeMap<Integer, Unit> out = new TreeMap<>(Comparator.naturalOrder());
        texts.forEach((at, unit) -> {
            if (!Pattern.matches("\\d{1,4}", at) || Integer.parseInt(at) < 1 || Integer.parseInt(at) > size) {
                throw missing(at);
            }
            out.put(Integer.parseInt(at), unit);
        });
        int position = 1;
        for (String at : stays) {
            while (out.containsKey(position)) {
                position++;
            }
            if (moved.containsKey(at) && !moved.get(at).equals(String.valueOf(position))) {
                throw new CannotApply(kind.text + " " + at + " became " + position + ", not " + moved.get(at));
            }
            out.put(position, old.get(at));
        }
        return out.entrySet().stream().map(e -> new Numbered(String.valueOf(e.getKey()), e.getValue())).collect(Collectors.toList());
    }
}
