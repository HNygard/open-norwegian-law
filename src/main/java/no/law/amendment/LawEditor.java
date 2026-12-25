package no.law.amendment;

import no.law.amendment.Announcement.Unknown;
import no.law.amendment.Operation.Action;
import no.law.amendment.Place.Kind;
import no.law.text.Block;
import no.law.text.Chapter;
import no.law.text.ClosingParagraphs;
import no.law.text.Provision;
import no.law.text.StructuredLaw;
import no.law.text.Unit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Puts the changes of one announcement into a law.
 * <p>
 * They are read together, as they are meant: "nytt annet ledd" and "nåværende annet ledd blir tredje ledd" are one move,
 * whichever line comes first. Places are the places before the announcement; only new texts and the right side of
 * "blir" use the new numbers.
 */
final class LawEditor {
    private final StructuredLaw law;
    private final Map<Amendment, String> failed = new IdentityHashMap<>();
    private final Map<String, String> chapterMoves = new HashMap<>();
    /** Those that are not done yet. */
    private final Map<String, String> provisionMoves = new HashMap<>();
    private final Set<String> moved = new HashSet<>();
    /** Numbers that another § gets, or none has any more. */
    private final Set<String> newHolders = new HashSet<>();
    /** The §§ that the act repeals. */
    private final Set<String> repealed = new HashSet<>();
    /** The §§ that got a new text or number. */
    private final Set<String> written = new HashSet<>();

    private static final Pattern MOVE_TO = Pattern.compile("(?iu)\\b(?:blir|vert|flytt\\w+\\s+til)\\s+(?:nye?\\s+|nytt\\s+)?(?:kapittel\\s+\\w+\\s+med\\s+)?§.*");
    private static final Pattern NEW_PROVISION = Pattern.compile("(?iuU)\\bnye?\\s+§\\s*(\\d[\\d-]*(?:\\s?[a-zæøå](?!\\w))?)");
    private static final String NEW_PLACE = "nytt|nye?";
    private static final String OLD_PLACE = "nåværende|noverande|nåverende|noværande|någjeldende|någjeldande|gjeldende|gjeldande";
    private static final Pattern MOVE_INSIDE = Pattern.compile("(?iu)\\b(?:blir|vert|flytt\\w+)\\b.*\\b(?:ledd|punktum|bokstav\\w*|nr|strekpunkt)\\b");
    private static final Pattern CHANGES_OTHER_LAWS = Pattern.compile("(?iu)^lov(?:\\s+(?:av\\s+)?\\d[\\w. ]*)?\\s+om\\s+(?:mellombelse?\\s+|midlertidige?\\s+)?endring");
    private final List<Unknown> unreadMoves;
    private final List<Unknown> unread;
    private String partLeftOut;
    private List<Amendment> inOrder;

    private LawEditor(StructuredLaw law, List<Unknown> unread) {
        this.law = law;
        this.unread = unread;
        this.unreadMoves = unread.stream().filter(u -> MOVE_INSIDE.matcher(u.instruction).find()).collect(Collectors.toList());
    }

    /**
     * Gives those that could not be put in, with the reason.
     *
     * @param unread what the same announcement changes in this law, and is not understood
     */
    static Map<Amendment, String> apply(StructuredLaw law, List<Amendment> amendments, List<Unknown> unread) {
        LawEditor editor = new LawEditor(law, unread);
        editor.apply(amendments);
        return editor.failed;
    }

    static Place last(List<Place> place) {
        return place.get(place.size() - 1);
    }

    private static Kind kind(Amendment amendment) {
        return last(amendment.operation.place).kind;
    }

    private static String value(Amendment amendment) {
        return last(amendment.operation.place).value;
    }

    private static boolean is(Amendment amendment, Action action) {
        return amendment.operation.action == action;
    }

    private static List<Amendment> only(List<Amendment> amendments, Predicate<Amendment> which) {
        return amendments.stream().filter(which).collect(Collectors.toList());
    }

    private void apply(List<Amendment> all) {
        inOrder = all;
        List<Amendment> afterMoves = only(all, a -> isAfterMoves(a, all));
        List<Amendment> amendments = only(all, a -> !afterMoves.contains(a) && !failed.containsKey(a) && !dependsOnLeftOutChange(a));
        changeWords(amendments);
        List<Amendment> others = only(amendments, a -> !is(a, Action.REPLACE_WORDS));
        List<Amendment> repealsFirst = only(others, a -> is(a, Action.REPEAL) && kind(a) == Kind.KAPITTEL && !losesProvisionsBefore(a, others));
        each(repealsFirst, this::repealChapter);
        only(others, a -> is(a, Action.REPEAL) && kind(a) == Kind.PARAGRAF).forEach(a -> repealed.add(Provision.number(value(a))));
        others.removeAll(repealsFirst);
        each(only(others, a -> kind(a).isWithoutValue()), this::replaceHeading);
        only(others, a -> is(a, Action.RENUMBER) && kind(a) == Kind.KAPITTEL)
                .forEach(a -> chapterMoves.put(Provision.number(value(a)), newNumber(a)));
        only(others, a -> kind(a) == Kind.PARAGRAF && !a.hasNewText()).forEach(a -> {
            newHolders.add(Provision.number(value(a)));
            if (is(a, Action.RENUMBER)) {
                newHolders.add(newNumber(a));
            }
        });
        applyInside(only(others, a -> !kind(a).isWithoutValue() && !kind(a).isOuter() && kind(a) != Kind.AVSNITT));
        applyProvisions(only(others, a -> kind(a) == Kind.PARAGRAF));
        applyAfterMoves(afterMoves);
        applyChapters(only(others, a -> kind(a) == Kind.KAPITTEL || kind(a) == Kind.AVSNITT));
    }

    private void changeWords(List<Amendment> amendments) {
        only(amendments, a -> is(a, Action.REPLACE_WORDS)).stream()
                .collect(Collectors.groupingBy(a -> Arrays.asList(a.instruction, a.operation.place), LinkedHashMap::new, Collectors.toList()))
                .values().forEach(group -> attempt(group, () -> replaceWords(group)));
    }

    /**
     * Is the change of something in the § that gets this number, and not in the one that has it? The act is read from the start: after the
     * moves the number is the new one's.
     */
    private boolean isAfterMoves(Amendment amendment, List<Amendment> all) {
        List<Place> steps = insideLaw(amendment.operation.place);
        if (steps.isEmpty() || steps.get(0).kind != Kind.PARAGRAF || steps.size() == 1 && !is(amendment, Action.REPLACE_WORDS)) {
            return false;
        }
        String number = Provision.number(steps.get(0).value);
        List<Amendment> whole = only(all, a -> kind(a) == Kind.PARAGRAF && insideLaw(a.operation.place).size() == 1 && !a.hasNewText());
        List<Amendment> comes = only(whole, a -> is(a, Action.RENUMBER) && newNumber(a).equals(number));
        if (comes.isEmpty()) {
            return false;
        }
        if (!numbers(law.chapters).contains(number) || saysNew(amendment.instruction, number)) {
            return true;
        }
        if (whole.stream().anyMatch(m -> is(m, Action.RENUMBER) && m.instruction.equals(amendment.instruction) && Provision.number(value(m)).equals(number))) {
            return false; // "Nåværende § 27 blir ny § 25. Første ledd skal lyde:"
        }
        List<Amendment> moves = new ArrayList<>(comes);
        moves.addAll(only(whole, a -> Provision.number(value(a)).equals(number)));
        long before = moves.stream().filter(m -> all.indexOf(m) < all.indexOf(amendment)).count();
        if (before > 0 && before < moves.size()) {
            failed.put(amendment, "the old or the new § " + steps.get(0).value + "?");
        }
        return before == moves.size();
    }

    private static boolean saysNew(String instruction, String number) {
        Matcher named = NEW_PROVISION.matcher(instruction);
        while (named.find()) {
            if (Provision.number(named.group(1)).equals(number)) {
                return true;
            }
        }
        return false;
    }

    private void applyAfterMoves(List<Amendment> amendments) {
        Set<String> there = numbers(law.chapters);
        List<Amendment> sure = only(amendments, a -> {
            String number = insideLaw(a.operation.place).get(0).value;
            if (!moved.contains(Provision.number(number)) || !there.contains(Provision.number(number))) {
                failed.put(a, "a move to § " + number + " was left out");
            }
            return !failed.containsKey(a) && !dependsOnLeftOutChange(a);
        });
        newHolders.clear();
        changeWords(sure);
        List<Amendment> others = only(sure, a -> !is(a, Action.REPLACE_WORDS));
        each(only(others, a -> kind(a).isWithoutValue()), this::replaceHeading);
        applyInside(only(others, a -> !kind(a).isWithoutValue()));
    }

    /** Its §§ are moved out of it, or repealed one by one. */
    private boolean losesProvisionsBefore(Amendment repeal, List<Amendment> all) {
        Set<String> inside = numbers(law.chapters.stream().filter(c -> value(repeal).equals(NewTexts.chapterNumber(c.name))).flatMap(c -> withParts(c).stream())
                .collect(Collectors.toList()));
        return all.stream().anyMatch(a -> kind(a) == Kind.PARAGRAF && !a.hasNewText() && inside.contains(Provision.number(value(a))));
    }

    /** "§ 5 annet ledd" is not the same place when an earlier change of § 5 is missing. */
    private boolean dependsOnLeftOutChange(Amendment amendment) {
        List<Place> steps = insideLaw(amendment.operation.place);
        if (!steps.isEmpty() && steps.get(0).kind == Kind.PARAGRAF && unread.stream().anyMatch(u -> u.provisions.hasChapterOf(Provision.number(steps.get(0).value)))) {
            failed.put(amendment, "a move of the chapter of § " + steps.get(0).value + " was not understood");
            return true;
        }
        if (steps.size() < 2 || steps.get(0).kind != Kind.PARAGRAF || kind(amendment) == Kind.OVERSKRIFT) {
            return false;
        }
        String number = steps.get(0).value;
        boolean follows = law.chapters.stream().flatMap(c -> c.provisions.stream())
                .anyMatch(p -> p.missesChange && p.number().equals(number));
        if (follows) {
            failed.put(amendment, "an earlier change of § " + number + " was left out");
            return true;
        }
        if (unreadMoves.stream().anyMatch(u -> u.provisions.contains(number))) {
            failed.put(amendment, "a move in § " + number + " was not understood");
            return true;
        }
        if (unread.stream().map(u -> MOVE_TO.matcher(u.instruction)).anyMatch(to -> to.find() && NamedProvisions.in(to.group()).contains(number))) {
            failed.put(amendment, "a move to § " + number + " was not understood");
            return true;
        }
        return false;
    }

    private void each(List<Amendment> amendments, Consumer<Amendment> change) {
        amendments.forEach(a -> attempt(Collections.singletonList(a), () -> change.accept(a)));
    }

    /** All or nothing: a change that fails half way leaves the law as it was. */
    private void attempt(List<Amendment> amendments, Runnable change) {
        StructuredLaw before = law.copy();
        try {
            change.run();
        } catch (CannotApply e) {
            law.name = before.name;
            law.chapters = before.chapters;
            amendments.forEach(a -> failed.put(a, e.getMessage()));
        }
    }

    // ---- Places

    private Provision provision(String number) {
        List<Provision> found = law.chapters.stream().flatMap(c -> c.provisions.stream())
                .filter(p -> p.number().equals(Provision.number(number))).collect(Collectors.toList());
        if (found.size() != 1) {
            throw new CannotApply((found.isEmpty() ? "no" : "several") + " § " + number);
        }
        return found.get(0);
    }

    private Chapter chapter(String number) {
        return only(number, Function.identity());
    }

    /** The chapter that has the number after the act: its §§ are moved before the chapters get their new names. */
    private Chapter chapterToBe(String number) {
        return only(number, now -> chapterMoves.getOrDefault(now, now));
    }

    private Chapter only(String number, Function<String, String> toBe) {
        List<Chapter> found = law.chapters.stream()
                .filter(c -> Provision.number(number).equals(toBe.apply(NewTexts.chapterNumber(c.name)))).collect(Collectors.toList());
        if (found.size() != 1) {
            throw new CannotApply((found.isEmpty() ? "no" : "several") + " chapter " + number);
        }
        return found.get(0);
    }

    /** The steps that say where a place is. The chapter around a § does not. */
    private static List<Place> insideLaw(List<Place> place) {
        return place.stream().filter(p -> p.kind != Kind.KAPITTEL && p.kind != Kind.AVSNITT)
                .map(p -> new Place(p.kind, p.value == null ? null : Provision.number(p.value))).collect(Collectors.toList());
    }

    private static List<Place> parent(List<Place> place) {
        return place.subList(0, place.size() - 1);
    }

    /** The list that the last step of a place is in. */
    /** "bokstav c skal lyde" may be a new one after b: not when the § is another after this act, or c starts a list further down. */
    private boolean canBeNext(List<Amendment> group) {
        Provision provision = provision(insideLaw(group.get(0).operation.place).get(0).value);
        Set<String> numbers = group.stream().map(a -> Provision.number(value(a))).collect(Collectors.toSet());
        return !newHolders.contains(provision.number()) && (kind(group.get(0)) == Kind.LEDD
                || provision.ledd.stream().noneMatch(l -> startsLaterInList(l, numbers)));
    }

    private static boolean startsLaterInList(Unit unit, Set<String> numbers) {
        String first = unit.items.isEmpty() || unit.items.get(0).marker == null ? "1" : Provision.number(unit.items.get(0).marker);
        return !first.equals("1") && !first.equals("a") && numbers.contains(first)
                || unit.items.stream().anyMatch(i -> startsLaterInList(i, numbers));
    }

    private Siblings siblings(List<Place> place) {
        List<Place> steps = insideLaw(place);
        if (steps.size() < 2 || steps.get(0).kind != Kind.PARAGRAF) {
            throw new CannotApply("not a place in a §");
        }
        StringBuilder where = new StringBuilder("§ " + steps.get(0).value);
        Siblings siblings = inProvision(provision(steps.get(0).value), steps.get(1).kind, where.toString());
        for (int i = 2; i < steps.size(); i++) {
            Unit unit = siblings.get(steps.get(i - 1).value);
            where.append(' ').append(steps.get(i - 1));
            siblings = inUnit(unit, steps.get(i).kind, where.toString()).inside(siblings);
        }
        return siblings;
    }

    private static Siblings inProvision(Provision provision, Kind kind, String where) {
        if (kind == Kind.LEDD) {
            return Siblings.ledd(provision, where);
        }
        if (kind == Kind.NR && !provision.ledd.isEmpty()
                && provision.ledd.stream().allMatch(l -> l.marker != null && l.marker.matches("\\d.*"))) {
            return Siblings.numberedLedd(provision, where);
        }
        if (kind == Kind.PUNKTUM) {
            if (provision.ledd.size() != 1) {
                throw new CannotApply(where + " has " + provision.ledd.size() + " ledd");
            }
            return Siblings.sentences(provision.ledd.get(0), where);
        }
        return Siblings.items(onlyList(provision, where), kind, where);
    }

    private static Unit onlyList(Provision provision, String where) {
        List<Unit> lists = provision.ledd.stream().filter(l -> !l.items.isEmpty()).collect(Collectors.toList());
        if (lists.size() != 1) {
            throw new CannotApply(where + " has " + lists.size() + " lists");
        }
        return lists.get(0);
    }

    private static Siblings inUnit(Unit unit, Kind kind, String where) {
        if (kind == Kind.PUNKTUM) {
            return Siblings.sentences(unit, where);
        }
        if (kind == Kind.LEDD) {
            throw new CannotApply("ledd in " + where);
        }
        return Siblings.items(unit, kind, where);
    }

    // ---- Words, headings, and what is inside a §

    /** The words of one line in one place. One of them is enough. */
    private void replaceWords(List<Amendment> amendments) {
        long found = amendments.stream().filter(this::replaceWords).count();
        if (found == 0) {
            throw new CannotApply(amendments.stream().map(a -> "«" + a.operation.oldWords + "»").collect(Collectors.joining(", ")) + " is not there");
        }
    }

    private static String replaced(String text, String oldWords, String newWords) {
        return Pattern.compile("(?<!\\w)" + Pattern.quote(oldWords) + "(?!\\w)", Pattern.UNICODE_CHARACTER_CLASS)
                .matcher(text).replaceAll(Matcher.quoteReplacement(newWords));
    }

    private static String capital(String words) {
        return words.substring(0, 1).toUpperCase() + words.substring(1);
    }

    private boolean replaceWords(Amendment amendment) {
        Operation operation = amendment.operation;
        String first = capital(operation.oldWords);
        UnaryOperator<String> asWritten = text -> replaced(text, operation.oldWords, operation.newWords);
        UnaryOperator<String> replace = first.equals(operation.oldWords) ? asWritten
                : text -> replaced(asWritten.apply(text), first, capital(operation.newWords));
        boolean changed = false;
        if (kind(amendment) == Kind.PARAGRAF) {
            Provision provision = provision(value(amendment));
            if (provision.title != null) {
                String title = replace.apply(provision.title);
                changed = !title.equals(provision.title);
                provision.title = title;
            }
            for (Unit ledd : provision.ledd) {
                changed |= ledd.changeTexts(replace);
            }
        } else if (kind(amendment).isWithoutValue()) {
            changed = replaceWordsInHeading(operation.place, replace);
        } else {
            changed = siblings(operation.place).changeTexts(value(amendment), replace);
        }
        return changed;
    }

    private boolean replaceWordsInHeading(List<Place> place, UnaryOperator<String> replace) {
        if (last(place).kind != Kind.OVERSKRIFT || place.size() < 2 || last(parent(place)).kind != Kind.PARAGRAF) {
            throw new CannotApply("words in " + last(place).kind.text);
        }
        Provision provision = provision(last(parent(place)).value);
        String before = provision.title;
        if (before != null) {
            provision.title = replace.apply(before);
        }
        return before != null && !before.equals(provision.title);
    }

    private void replaceHeading(Amendment amendment) {
        if (!amendment.hasNewText()) {
            throw new CannotApply(amendment.operation.action.name().toLowerCase() + " of a heading");
        }
        String text = amendment.unit.text;
        if (kind(amendment) == Kind.TITTEL) {
            law.name = text;
            return;
        }
        List<Place> of = parent(amendment.operation.place);
        Place outer = last(of);
        if (kind(amendment) == Kind.INNLEDNING) {
            Siblings around = outer.kind == Kind.PARAGRAF ? null : siblings(of);
            Unit unit = around == null ? onlyList(provision(outer.value), outer.toString()) : around.get(outer.value);
            if (unit.items.isEmpty()) {
                throw new CannotApply("no list to introduce");
            }
            unit.text = text;
            if (around != null) {
                around.storeBack();
            }
        } else if (outer.kind == Kind.PARAGRAF) {
            if (repealed.contains(Provision.number(outer.value))) {
                throw new CannotApply("§ " + outer.value + " is repealed by the same act");
            }
            provision(outer.value).title = text;
        } else if (outer.kind == Kind.KAPITTEL) {
            if (is(amendment, Action.INSERT)) {
                throw new CannotApply("the heading is for a new chapter " + outer.value);
            }
            Chapter chapter = chapter(outer.value);
            chapter.repealed = false;
            if (text.matches("«Kapittel [^«»]+»")) {
                text = text.substring(1, text.length() - 1);
                if (!outer.value.equals(NewTexts.chapterNumber(text))) {
                    throw new CannotApply("ambiguous chapter number");
                }
            }
            Matcher prefix = Pattern.compile("(?iu)^kap(?:ittel|\\.)?\\s+(?:\\d+|[ivxlc]+)(?:\\s?[a-h])?(?:\\.\\s*|\\s+)").matcher(chapter.name);
            if (prefix.find() && NewTexts.chapterNumber(text) == null
                    && Provision.number(outer.value).equals(NewTexts.chapterNumber(prefix.group()))) {
                text = prefix.group() + text;
                if (!Provision.number(outer.value).equals(NewTexts.chapterNumber(text))) {
                    throw new CannotApply("ambiguous chapter number");
                }
            }
            chapter.name = text;
        } else {
            throw new CannotApply("a heading of " + outer.kind.text);
        }
    }

    private void applyInside(List<Amendment> amendments) {
        amendments.stream().collect(Collectors.groupingBy(a -> insideLaw(a.operation.place).get(0), LinkedHashMap::new, Collectors.toList()))
                .values().forEach(group -> {
                    if (!changesOldText(group)) {
                        applyInsideProvision(group);
                    }
                });
    }

    /** Some older pages have the ledd "(1) ..." and "(2) ..." of a § as one list without a text before it. */
    private void makeLeddOfList(List<Amendment> amendments) {
        Provision provision = amendments.isEmpty() ? null : law.provision(insideLaw(amendments.get(0).operation.place).get(0).value);
        if (provision == null || provision.ledd.size() != 1 || !isListOfNumbers(provision.ledd.get(0)) || amendments.stream().noneMatch(a -> isAboutItem(a, provision.ledd.get(0).items))) {
            return;
        }
        List<Unit> items = provision.ledd.get(0).items;
        provision.ledd.clear();
        for (Unit item : items) {
            item.marker = null;
            provision.ledd.add(item);
        }
    }

    /** Whether the ledd it changes is one of the items: "første ledd nr. 2" may also be the second item. */
    private static boolean isAboutItem(Amendment amendment, List<Unit> items) {
        List<Place> place = insideLaw(amendment.operation.place);
        if (place.size() < 2 || place.get(1).kind != Kind.LEDD) {
            return false;
        }
        boolean isFirst = place.get(1).value.equals("1");
        boolean isNumber = place.size() > 2 && place.get(2).kind == Kind.NR;
        boolean isList = amendment.unit != null && amendment.unit.text.isEmpty();
        return !isFirst || (isNumber ? items.get(0).items.stream().anyMatch(i -> "1".equals(i.marker)) : !isList);
    }

    private static boolean isListOfNumbers(Unit ledd) {
        return ledd.text.isEmpty() && ledd.after == null && !ledd.items.isEmpty() && "1".equals(ledd.items.get(0).marker);
    }

    /** An act may change a § whose new text is passed, but not in force. Then its text is like the old one, and not like the new one. */
    private boolean changesOldText(List<Amendment> amendments) {
        Place place = insideLaw(amendments.get(0).operation.place).get(0);
        Provision provision = law.provision(place.value);
        if (place.kind != Kind.PARAGRAF || provision == null || provision.before.isEmpty()) {
            return false;
        }
        Set<List<Place>> movesAway = amendments.stream().filter(a -> is(a, Action.RENUMBER)).map(a -> insideLaw(a.operation.place)).collect(Collectors.toSet());
        List<Amendment> ofOldText = only(amendments, a -> is(a, Action.REPLACE) && a.unit != null && !movesAway.contains(insideLaw(a.operation.place))
                && isOfOldText(Siblings.words(a.unit), words(provision.before), words(provision.ledd)));
        if (ofOldText.isEmpty()) {
            return false;
        }
        amendments.forEach(a -> failed.put(a, ofOldText.contains(a) ? "it changes the text " + place + " had before it was written anew"
                : "another change of " + place + " was left out"));
        return true;
    }

    private static boolean isOfOldText(Set<String> words, Set<String> before, Set<String> now) {
        long inBefore = words.stream().filter(before::contains).count();
        long inNow = words.stream().filter(now::contains).count();
        return words.size() >= 8 && inBefore * 100 >= words.size() * 85 && (inBefore - inNow) * 100 >= words.size() * 30;
    }

    private static Set<String> words(List<Unit> ledd) {
        return ledd.stream().flatMap(l -> Siblings.words(l).stream()).collect(Collectors.toSet());
    }

    /** When a move of ledd is left out, "tredje ledd første punktum" next to it may be in another ledd, and is left out too. */
    private void applyInsideProvision(List<Amendment> amendments) {
        StructuredLaw before = law.copy();
        makeLeddOfList(amendments);
        applyLists(amendments);
        List<Amendment> unsure = only(amendments, a -> !failed.containsKey(a) && amendments.stream()
                .anyMatch(b -> failed.containsKey(b) && !is(b, Action.REPLACE) && isInside(a, listOf(b))));
        if (unsure.isEmpty()) {
            return;
        }
        law.name = before.name;
        law.chapters = before.chapters;
        unsure.forEach(a -> failed.put(a, "another change of " + insideLaw(a.operation.place).get(0) + " was left out"));
        applyInsideProvision(only(amendments, a -> !failed.containsKey(a)));
    }

    private static List<Place> listOf(Amendment amendment) {
        return parent(insideLaw(amendment.operation.place));
    }

    private static boolean isInside(Amendment amendment, List<Place> list) {
        List<Place> in = listOf(amendment);
        return in.size() >= list.size() && in.subList(0, list.size()).equals(list);
    }

    /** Changes of the same list are one change. */
    private void applyLists(List<Amendment> amendments) {
        List<Amendment> afterMoves = only(amendments, a -> isInsideMoved(a, amendments));
        // the innermost first: their places are told in the numbers before the change
        innermostFirst(only(amendments, a -> !afterMoves.contains(a) && !failed.containsKey(a)));
        if (!afterMoves.isEmpty()) { // there may be moves in the ledd that moved
            applyLists(only(afterMoves, a -> !failed.containsKey(a)));
        }
    }

    private void innermostFirst(List<Amendment> amendments) {
        Map<List<Object>, List<Amendment>> lists = new LinkedHashMap<>();
        for (Amendment amendment : amendments) {
            List<Place> in = listOf(amendment);
            if (is(amendment, Action.RENUMBER) && !in.equals(parent(insideLaw(amendment.operation.to)))) {
                failed.put(amendment, "moves to another place");
                continue;
            }
            List<Object> key = new ArrayList<>(in);
            key.add(kind(amendment));
            lists.computeIfAbsent(key, k -> new ArrayList<>()).add(amendment);
        }
        lists.values().stream()
                .sorted(Comparator.comparing(group -> -group.get(0).operation.place.size()))
                .forEach(group -> attempt(group, () -> siblings(group.get(0).operation.place).change(group, canBeNext(group))));
    }

    /** Is the change of something in the ledd that gets this number, and not in the one that has it? As for whole §§: the act is read from the start. */
    private boolean isInsideMoved(Amendment amendment, List<Amendment> all) {
        List<Place> place = insideLaw(amendment.operation.place);
        for (int steps = 2; steps < place.size(); steps++) {
            List<Place> outer = place.subList(0, steps);
            List<Amendment> comes = only(all, a -> is(a, Action.RENUMBER) && insideLaw(a.operation.to).equals(outer) && listOf(a).equals(parent(outer)));
            if (comes.isEmpty()) {
                continue;
            }
            List<Amendment> moves = new ArrayList<>(comes);
            moves.addAll(only(all, a -> !a.hasNewText() && insideLaw(a.operation.place).equals(outer)));
            long before = moves.stream().filter(m -> all.indexOf(m) < all.indexOf(amendment)).count();
            boolean saysOld = says(OLD_PLACE, amendment, last(outer).kind);
            if (says(NEW_PLACE, amendment, last(outer).kind) || !saysOld && (before == moves.size() || !isThere(outer))) {
                return true;
            }
            if (before > 0) {
                failed.put(amendment, "the old or the new " + last(outer) + " in " + place.get(0) + "?");
            }
        }
        return false;
    }

    /** "Nytt tredje ledd første punktum" and "ny bokstav c nr. 1" say which one it is, and not only the order. */
    private static boolean says(String oldOrNew, Amendment amendment, Kind kind) {
        String word = kind == Kind.LEDD ? "\\s+\\w+\\s+ledd" : "\\s+" + kind.text;
        return Pattern.compile("(?iuU)\\b(?:" + oldOrNew + ")" + word + "\\b").matcher(amendment.instruction).find();
    }

    private boolean isThere(List<Place> place) {
        try {
            siblings(place).get(last(place).value);
            return true;
        } catch (CannotApply e) {
            return false;
        }
    }

    // ---- Whole §§

    /** One by one, after all moves are known: a § that fails does not stop the others. */
    private void applyProvisions(List<Amendment> amendments) {
        Set<String> before = numbers(law.chapters);
        each(only(amendments, a -> is(a, Action.REPEAL)), a -> remove(provision(value(a))));

        List<Amendment> moves = only(amendments, a -> is(a, Action.RENUMBER));
        Set<String> arrived = moves.stream().map(LawEditor::newNumber).collect(Collectors.toSet());
        moveProvisions(moves);
        each(only(amendments, Amendment::hasNewText), a -> putProvision(a, before, arrived));
    }

    /** The moves of one line go together: when one is left out, so are the others, and the rest is done without them. */
    private void moveProvisions(List<Amendment> moves) {
        StructuredLaw before = law.copy();
        Set<String> writtenBefore = new HashSet<>(written);
        Set<String> movedBefore = new HashSet<>(moved);
        // free the new number first: "§ 5 blir § 6, § 6 blir § 7" is done from the end
        Map<String, Amendment> waiting = new LinkedHashMap<>();
        moves.forEach(a -> waiting.put(Provision.number(value(a)), a));
        provisionMoves.clear();
        waiting.forEach((from, move) -> provisionMoves.put(from, newNumber(move)));
        while (!waiting.isEmpty()) {
            List<String> ready = waiting.keySet().stream()
                    .filter(n -> !waiting.containsKey(newNumber(waiting.get(n))) || newNumber(waiting.get(n)).equals(n)).collect(Collectors.toList());
            if (ready.isEmpty()) {
                waiting.values().forEach(a -> failed.put(a, "the §§ change places"));
                break;
            }
            ready.forEach(n -> each(Collections.singletonList(waiting.remove(n)), this::renumberProvision));
        }
        Set<String> brokenLines = moves.stream().filter(failed::containsKey).map(a -> a.instruction).collect(Collectors.toSet());
        List<Amendment> along = only(moves, a -> !failed.containsKey(a) && brokenLines.contains(a.instruction));
        if (!along.isEmpty()) {
            law.name = before.name;
            law.chapters = before.chapters;
            written.retainAll(writtenBefore);
            moved.retainAll(movedBefore);
            along.forEach(a -> failed.put(a, "another move in the same line was left out"));
            moveProvisions(only(moves, a -> !brokenLines.contains(a.instruction)));
        }
    }

    private static String newNumber(Amendment amendment) {
        return Provision.number(last(amendment.operation.to).value);
    }

    private static Set<String> numbers(List<Chapter> chapters) {
        return chapters.stream().flatMap(c -> c.provisions.stream()).map(Provision::number).collect(Collectors.toCollection(HashSet::new));
    }

    private void remove(Provision provision) {
        law.chapters.forEach(c -> c.provisions.removeIf(p -> p == provision));
    }

    private void renumberProvision(Amendment amendment) {
        provisionMoves.remove(Provision.number(value(amendment)));
        if (law.name != null && CHANGES_OTHER_LAWS.matcher(law.name).find()) {
            throw new CannotApply("the law quotes a new § " + value(amendment) + ", and the move may be about the old one");
        }
        Provision provision = provision(value(amendment));
        if (provision.missesMove) {
            throw new CannotApply("an earlier move of § " + value(amendment) + " was left out");
        }
        String to = last(amendment.operation.to).value;
        boolean stays = staysInPlace(provision, amendment.operation.to);
        provision.movedFrom = provision.number();
        provision.name = "";
        if (numbers(law.chapters).contains(Provision.number(to))) {
            throw new CannotApply("there is a § " + to + " already");
        }
        written.add(Provision.number(to));
        moved.add(Provision.number(to));
        if (stays) {
            provision.name = name(to);
            return;
        }
        remove(provision);
        provision.name = name(to);
        place(provision, amendment.operation.to);
    }

    /** With its new number it still fits between its neighbours, and in its chapter. */
    private boolean staysInPlace(Provision provision, List<Place> place) {
        String to = Provision.number(last(place).value);
        Chapter chapter = law.chapters.stream().filter(c -> c.provisions.contains(provision)).findFirst().get();
        if (place.size() > 1 && place.get(0).kind == Kind.KAPITTEL && !withParts(chapterToBe(place.get(0).value)).contains(chapter)) {
            return false;
        }
        String before = chapterPrefix(provision.number());
        String after = chapterPrefix(to);
        if (!before.equals(after) && !becomesChapter(chapter, after)) {
            return false;
        }
        List<Provision> all = law.chapters.stream().flatMap(c -> c.provisions.stream()).collect(Collectors.toList());
        int at = all.indexOf(provision);
        Function<Provision, String> number = before.equals(after) ? Provision::number : this::numberToBe;
        return (at == 0 || NumberOrder.PLAIN.compare(number.apply(all.get(at - 1)), to) < 0)
                && (at == all.size() - 1 || NumberOrder.PLAIN.compare(to, number.apply(all.get(at + 1))) < 0);
    }

    /** The §§ of a chapter that moves go with it. */
    private String numberToBe(Provision provision) {
        return provisionMoves.getOrDefault(provision.number(), provision.number());
    }

    private boolean becomesChapter(Chapter chapter, String number) {
        String now = chapter == null ? null : NewTexts.chapterNumber(chapter.name);
        return chapter != null && (number.equals(chapterMoves.getOrDefault(now, now)) || becomesChapter(chapter.parent, number));
    }

    /** "11" of "11-1", and "" of "5". */
    private static String chapterPrefix(String number) {
        return number.substring(0, Math.max(0, number.indexOf('-')));
    }

    /** "5a" gives "§ 5 a", as the laws write it. */
    private static String name(String number) {
        return "§ " + number.replaceAll("(?<=\\d)([a-zæøåA-ZÆØÅ]+)$", " $1");
    }

    private void putProvision(Amendment amendment, Set<String> before, Set<String> arrived) {
        String number = Provision.number(value(amendment));
        written.add(number);
        Provision text = amendment.provision.copy();
        text.name = name(value(amendment));
        for (Chapter chapter : law.chapters) {
            for (int i = 0; i < chapter.provisions.size(); i++) {
                Provision old = chapter.provisions.get(i);
                if (old.number().equals(number)) {
                    if (is(amendment, Action.INSERT) && !arrived.contains(number)) {
                        throw new CannotApply("there is a § " + value(amendment) + " already");
                    }
                    mustNotBeOfAnother(text, old);
                    text.headingBefore = old.headingBefore;
                    text.before = old.ledd;
                    text.changedBy.addAll(old.changedBy);
                    text.uncertain.addAll(old.uncertain);
                    chapter.provisions.set(i, text);
                    return;
                }
            }
        }
        if (is(amendment, Action.REPLACE) && !before.contains(number) && !amendment.listed) {
            throw new CannotApply("no § " + value(amendment));
        }
        place(text, amendment.operation.place);
    }

    /** An act may be written for the numbers from before an earlier act's move: then its text is of the § that moved from there. */
    private void mustNotBeOfAnother(Provision text, Provision old) {
        Set<String> words = words(text.ledd);
        String title = plainTitle(text);
        boolean isRenamed = title != null && plainTitle(old) != null && !title.equals(plainTitle(old));
        law.chapters.stream().flatMap(c -> c.provisions.stream()).filter(p -> p != old && old.number().equals(p.movedFrom) && !moved.contains(p.number()))
                .filter(p -> isRenamed && title.equals(plainTitle(p)) || isOfOldText(words, words(p.ledd), words(old.ledd))).findFirst().ifPresent(p -> {
                    throw new CannotApply("the text is of " + p.name);
                });
    }

    /** "(Klage)" and "Klage" are the same title. */
    private static String plainTitle(Provision provision) {
        return provision.title == null ? null : provision.title.replaceAll("[().]", "").trim().toLowerCase();
    }

    /** "11-1" goes with the other §§ 11-, or into an empty chapter 11. */
    private boolean placeInItsChapter(Provision provision) {
        String number = provision.number();
        if (number.indexOf('-') < 0) {
            return false;
        }
        String prefix = number.substring(0, number.indexOf('-') + 1);
        List<Provision> first = null;
        for (int c = law.chapters.size() - 1; c >= 0; c--) {
            List<Provision> provisions = law.chapters.get(c).provisions;
            for (int i = provisions.size() - 1; i >= 0; i--) {
                String other = provisions.get(i).number();
                if (other.startsWith(prefix)) {
                    if (NumberOrder.PLAIN.compare(other, number) < 0) {
                        provisions.add(i + 1, provision);
                        return true;
                    }
                    first = provisions;
                }
            }
        }
        if (first != null) {
            int at = 0;
            while (!first.get(at).number().startsWith(prefix)) {
                at++;
            }
            first.add(at, provision);
            return true;
        }
        String chapterNumber = prefix.substring(0, prefix.length() - 1);
        Optional<Chapter> empty = law.chapters.stream()
                .filter(c -> c.provisions.isEmpty() && !c.repealed && chapterNumber.equals(NewTexts.chapterNumber(c.name))).findFirst();
        empty.ifPresent(c -> c.provisions.add(provision));
        return empty.isPresent();
    }

    /** A new § goes after the last one with a lower number. */
    private void place(Provision provision, List<Place> place) {
        if (place.size() > 1 && place.get(0).kind == Kind.KAPITTEL) {
            placeIn(withParts(chapterToBe(place.get(0).value)), provision);
            return;
        }
        if (placeInItsChapter(provision)) {
            return;
        }
        if (law.chapters.isEmpty()) {
            law.chapters.add(new Chapter(null, 0));
        }
        placeIn(law.chapters, provision);
    }

    private static void placeIn(List<Chapter> chapters, Provision provision) {
        for (int c = chapters.size() - 1; c >= 0; c--) {
            List<Provision> provisions = chapters.get(c).provisions;
            for (int i = provisions.size() - 1; i >= 0; i--) {
                if (NumberOrder.PLAIN.compare(provisions.get(i).number(), provision.number()) < 0) {
                    provisions.add(i + 1, provision);
                    return;
                }
            }
        }
        chapters.stream().filter(c -> !c.provisions.isEmpty()).findFirst().orElse(chapters.get(0)).provisions.add(0, provision);
    }

    // ---- Whole chapters

    private void applyChapters(List<Amendment> amendments) {
        each(only(amendments, a -> is(a, Action.REPEAL)), this::repealChapter);
        List<Amendment> moves = only(amendments, a -> is(a, Action.RENUMBER));
        renumberChapters(moves);
        Set<String> notMoved = moves.stream().filter(failed::containsKey)
                .flatMap(a -> Stream.of(Provision.number(value(a)), newNumber(a))).collect(Collectors.toSet());
        each(only(amendments, Amendment::hasNewText), a -> {
            if (kind(a) == Kind.KAPITTEL && notMoved.contains(Provision.number(value(a)))) {
                throw new CannotApply("a move of chapter " + value(a) + " was left out");
            }
            putChapterOfPart(a);
        });
    }

    private static void mustBeChapter(Amendment amendment) {
        if (kind(amendment) != Kind.KAPITTEL) {
            throw new CannotApply("a change of a whole " + kind(amendment).text);
        }
    }

    private void repealChapter(Amendment amendment) {
        mustBeChapter(amendment);
        List<Chapter> chapters = withParts(chapter(value(amendment)));
        if (numbers(chapters).stream().anyMatch(written::contains)) {
            throw new CannotApply("chapter " + value(amendment) + " is repealed, and gets new §§");
        }
        for (Chapter chapter : chapters) {
            chapter.provisions.clear();
            chapter.repealed = true;
        }
    }

    /** Each instruction whole or not at all, and all at once: the places are those before the change. */
    private void renumberChapters(List<Amendment> moves) {
        Map<Chapter, String> names = new IdentityHashMap<>();
        moves.stream().collect(Collectors.groupingBy(a -> a.instruction, LinkedHashMap::new, Collectors.toList())).values().forEach(group -> {
            Map<Chapter, String> renamed = new IdentityHashMap<>();
            try {
                group.forEach(a -> renamed.put(chapterToMove(a), nameAfterMove(a)));
                names.putAll(renamed);
            } catch (CannotApply e) {
                group.forEach(a -> failed.put(a, e.getMessage()));
            }
        });
        names.forEach((chapter, name) -> chapter.name = name);
    }

    private Chapter chapterToMove(Amendment amendment) {
        mustBeChapter(amendment);
        Chapter chapter = chapter(value(amendment));
        String old = Provision.number(value(amendment)) + "-";
        if (numbers(withParts(chapter)).stream().anyMatch(n -> n.startsWith(old))) {
            throw new CannotApply("the §§ of chapter " + value(amendment) + " keep their numbers");
        }
        return chapter;
    }

    private String nameAfterMove(Amendment amendment) {
        String to = last(amendment.operation.to).value;
        String number = String.join("\\s?", Provision.number(value(amendment)).split(""));
        String name = Pattern.compile("(?<!\\w)" + number + "(?!\\w)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS)
                .matcher(chapterToMove(amendment).name).replaceFirst(Matcher.quoteReplacement(to));
        if (!Provision.number(to).equals(NewTexts.chapterNumber(name))) {
            throw new CannotApply("the number is not in the chapter's name");
        }
        return name;
    }

    /** The chapter and everything in it. */
    private List<Chapter> withParts(Chapter chapter) {
        List<Chapter> out = new ArrayList<>();
        out.add(chapter);
        law.chapters.stream().filter(c -> out.contains(c.parent) && !out.contains(c)).forEach(out::add);
        return out;
    }

    /** When "Fjerde del: Byggsaksdel" is left out with the chapter after it, the next ones of the same line would stand in the part before. */
    private void putChapterOfPart(Amendment amendment) {
        boolean startsPart = startsPart(amendment);
        if (!startsPart && amendment.instruction.equals(partLeftOut)) {
            throw new CannotApply("the first chapter of its part was left out");
        }
        partLeftOut = startsPart ? amendment.instruction : null;
        putChapter(amendment);
        partLeftOut = null;
    }

    private static boolean startsPart(Amendment amendment) {
        return !amendment.blocks.isEmpty() && NewTexts.isHeadingOfPart(amendment.blocks.get(0));
    }

    private void putChapter(Amendment amendment) {
        if (kind(amendment) == Kind.AVSNITT && is(amendment, Action.INSERT)) {
            putPart(amendment);
            return;
        }
        mustBeChapter(amendment);
        boolean inPart = startsPart(amendment);
        List<Chapter> text = readChapter(amendment.blocks.subList(inPart ? 1 : 0, amendment.blocks.size()), value(amendment));
        List<Chapter> old = !is(amendment, Action.REPLACE) ? rewritten(value(amendment), numbers(text))
                : isLeftOpen(amendment) ? Collections.emptyList() : withParts(chapter(value(amendment)));
        if (numbers(text).isEmpty() && !numbers(old).isEmpty()) {
            throw new CannotApply("the text of chapter " + value(amendment) + " has no §§");
        }
        mustBeFree(text, law.chapters.stream().filter(c -> !old.contains(c)).collect(Collectors.toList()));
        if (old.isEmpty() && numbers(text).isEmpty()) {
            takeProvisions(text.get(0), Provision.number(value(amendment)) + "-");
        }
        Chapter lower = old.isEmpty() ? lowerChapter(Provision.number(value(amendment))) : null;
        if (lower != null && numbers(text).isEmpty()) {
            takeLast(withParts(lower), text.get(0), newProvisionsAfter(amendment));
        }
        int at = old.isEmpty() ? positionAfter(lower) : law.chapters.indexOf(old.get(0));
        Chapter beside = old.isEmpty() ? lower : old.get(0);
        if (beside != null) {
            text.get(0).parent = beside.parent;
            text.forEach(c -> c.level += beside.level - 1);
        }
        if (inPart) {
            putInPart(amendment.blocks.get(0).text(), text, at);
        }
        text.stream().flatMap(c -> c.provisions.stream()).forEach(p -> old.stream().flatMap(c -> c.provisions.stream())
                .filter(o -> o.number().equals(p.number())).forEach(o -> p.before = o.ledd));
        law.chapters.addAll(at, text);
        law.chapters.removeAll(old);
        Set<String> inText = numbers(text);
        old.stream().flatMap(c -> c.provisions.stream()).filter(p -> moved.contains(p.number()) && !inText.contains(p.number()))
                .forEach(p -> placeIn(text, p));
    }

    /** The chapter that "nytt kapittel 9" takes the place of: one with that number is still there, and all its §§ are in the new one. */
    private List<Chapter> rewritten(String value, Set<String> inText) {
        String number = Provision.number(value);
        List<Chapter> same = law.chapters.stream().filter(c -> !c.repealed && number.equals(NewTexts.chapterNumber(c.name))).collect(Collectors.toList());
        if (same.size() != 1 || numbers(withParts(same.get(0))).isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> old = numbers(withParts(same.get(0)));
        if (!inText.containsAll(old)) {
            return Collections.emptyList();
        }
        if (unread.stream().anyMatch(u -> u.provisions.hasChapter(number))) {
            throw new CannotApply("a move of chapter " + value + " was not understood");
        }
        if (old.stream().anyMatch(moved::contains)) {
            throw new CannotApply("a § moves into chapter " + value + ", and has a new text there");
        }
        return withParts(same.get(0));
    }

    /** The §§ of a new chapter may be instructions of their own, and are put in before it. */
    private void takeProvisions(Chapter chapter, String prefix) {
        for (Chapter other : law.chapters) {
            List<Provision> own = other.provisions.stream().filter(p -> p.number().startsWith(prefix)).collect(Collectors.toList());
            chapter.provisions.addAll(own);
            other.provisions.removeAll(own);
        }
    }

    /** "Nytt kapittel VIII a skal lyde: ..." and then "Ny § 25a skal lyde:": the new §§ of the lines right after. */
    private Set<String> newProvisionsAfter(Amendment chapter) {
        Set<String> out = new HashSet<>();
        for (Amendment next : inOrder.subList(inOrder.indexOf(chapter) + 1, inOrder.size())) {
            if (kind(next) != Kind.PARAGRAF || !is(next, Action.INSERT) || !next.hasNewText() || failed.containsKey(next)) {
                break;
            }
            out.add(Provision.number(value(next)));
        }
        return out;
    }

    /** Moves the §§ with these numbers that stand last in the chapters before. */
    private static void takeLast(List<Chapter> from, Chapter to, Set<String> numbers) {
        List<Provision> last = from.stream().map(c -> c.provisions).filter(p -> !p.isEmpty()).reduce((a, b) -> b).orElse(new ArrayList<>());
        while (!last.isEmpty() && numbers.contains(last.get(last.size() - 1).number())) {
            to.provisions.add(0, last.remove(last.size() - 1));
        }
    }

    private static void mustBeFree(List<Chapter> text, List<Chapter> others) {
        Set<String> taken = numbers(others);
        for (Chapter chapter : text) {
            for (Provision provision : chapter.provisions) {
                if (!taken.add(provision.number())) {
                    throw new CannotApply("there is a " + provision.name + " already");
                }
            }
        }
    }

    /** Plan- og bygningsloven had chapters 1-15, 19, 34 and 35 at first: a later act gave the others. */
    private boolean isLeftOpen(Amendment amendment) {
        String number = Provision.number(value(amendment));
        List<String> numbers = law.chapters.stream().filter(LawEditor::isCalledChapter).map(c -> NewTexts.chapterNumber(c.name)).filter(Objects::nonNull).collect(Collectors.toList());
        return !numbers.contains(number) && !amendment.instruction.toLowerCase().contains("midlertidig") && numbers.stream().anyMatch(n -> NumberOrder.CHAPTERS.compare(n, number) > 0)
                && numbers.stream().anyMatch(n -> NumberOrder.CHAPTERS.compare(n, number) < 0);
    }

    /** The part of the law ("Fjerde del: Byggsaksdel") the text has before the chapter: the one it already stands in, or a new one that starts here. */
    private void putInPart(String name, List<Chapter> text, int at) {
        Chapter part = text.get(0).parent;
        String number = NewTexts.partNumber(name);
        if (part != null && number.equals(NewTexts.partNumber(part.name))) {
            return;
        }
        Chapter next = at < law.chapters.size() ? law.chapters.get(at) : null;
        if (next != null && number.equals(NewTexts.partNumber(next.name)) && next.provisions.isEmpty() && law.chapters.stream().noneMatch(c -> c.parent == next)) {
            law.chapters.remove(at);
            putInNewPart(name.length() > next.name.length() ? name : next.name, text, next);
            return;
        }
        boolean isThere = law.chapters.stream().anyMatch(c -> number.equals(NewTexts.partNumber(c.name)));
        if (part == null || isThere || at < law.chapters.size() && law.chapters.get(at).level > part.level) {
            throw new CannotApply("chapter " + NewTexts.chapterNumber(text.get(0).name) + " is not beside the others of " + name);
        }
        putInNewPart(name, text, part);
    }

    private static void putInNewPart(String name, List<Chapter> text, Chapter like) {
        Chapter created = new Chapter(name, like.level);
        created.parent = like.parent;
        text.get(0).parent = created;
        text.add(0, created);
    }

    /** The chapter with the highest lower number, or null. Chapters may stand inside "Del I", and have parts "I. ..." of their own. */
    private Chapter lowerChapter(String number) {
        boolean named = law.chapters.stream().anyMatch(LawEditor::isCalledChapter);
        Chapter lower = null;
        for (Chapter chapter : law.chapters) {
            String other = NewTexts.chapterNumber(chapter.name);
            if (other != null && (named ? isCalledChapter(chapter) : chapter.level <= 1) && NumberOrder.CHAPTERS.compare(other, number) < 0
                    && (lower == null || NumberOrder.CHAPTERS.compare(other, NewTexts.chapterNumber(lower.name)) > 0)) {
                lower = chapter;
            }
        }
        return lower;
    }

    private static boolean isCalledChapter(Chapter chapter) {
        return chapter.name != null && chapter.name.toLowerCase().startsWith("kap");
    }

    /** After the chapter and its parts, and after what has no number and stands beside it. */
    private int positionAfter(Chapter chapter) {
        int at = chapter == null ? law.chapters.size() : law.chapters.indexOf(chapter) + 1;
        while (at < law.chapters.size() && (law.chapters.get(at).level > chapter.level
                || chapter.parent == null && NewTexts.chapterNumber(law.chapters.get(at).name) == null)) {
            at++;
        }
        return at;
    }

    /** A new part ("II. ...") of a chapter: its §§ where their numbers say, its heading on the first. */
    private void putPart(Amendment amendment) {
        if (amendment.blocks.get(0).type == Block.Type.PROVISION) {
            throw new CannotApply("the part has no heading");
        }
        List<Block> blocks = new ArrayList<>(amendment.blocks);
        blocks.add(0, Block.heading(new Unit("Kapittel 1")));
        List<Chapter> text = readChapter(blocks, "1");
        mustBeFree(text, law.chapters);
        for (Chapter part : text) {
            for (Provision provision : part.provisions) {
                if (part != text.get(0) && provision == part.provisions.get(0)) {
                    provision.headingBefore = part.name;
                }
                List<Place> place = new ArrayList<>(parent(amendment.operation.place));
                place.add(new Place(Kind.PARAGRAF, provision.number()));
                place(provision, place);
            }
        }
    }

    private static final Pattern PROVISION_HEADER = Pattern.compile("(§ ?\\d+(?:[A-Z](?=-))?(?:-\\d+)?(?: ?[a-z])?)\\.\\s+(.*[^.;:,])");

    /** The text of a whole chapter: its heading, its §§, and its parts ("I. ...") with theirs. */
    private static List<Chapter> readChapter(List<Block> blocks, String number) {
        if (blocks.isEmpty() || !Provision.number(number).equals(NewTexts.chapterNumber(blocks.get(0).text()))) {
            throw new CannotApply("the chapter's text does not start with its heading");
        }
        List<Chapter> out = new ArrayList<>();
        out.add(new Chapter(blocks.get(0).text().replaceAll("\\s+", " "), 1));
        for (Block block : blocks.subList(1, blocks.size())) {
            List<Provision> provisions = out.get(out.size() - 1).provisions;
            Provision last = provisions.isEmpty() ? null : provisions.get(provisions.size() - 1);
            Matcher header = PROVISION_HEADER.matcher(block.text());
            if (block.type == Block.Type.PROVISION) {
                provisions.add(block.provision.copy());
            } else if (block.items().isEmpty() && block.text().length() < 200 && header.matches()) { // older pages have it as a line
                provisions.add(new Provision(header.group(1), header.group(2)));
            } else if (block.lawText || !block.items().isEmpty() && block.text().isEmpty()) {
                NewTexts.addUnit(last == null ? out.get(out.size() - 1).texts : last.ledd, block.unit);
            } else if (block.text().length() < 200 && block.items().isEmpty() && (last == null || !last.ledd.isEmpty())) {
                Chapter part = new Chapter(block.text().replaceAll("\\s+", " "), 2);
                part.parent = out.get(0);
                out.add(part);
            } else {
                throw new CannotApply("a text in the chapter that is neither a heading nor a ledd");
            }
        }
        for (Chapter chapter : out) {
            for (Provision provision : chapter.provisions) {
                if (provision.ledd.isEmpty()) {
                    throw new CannotApply(provision.name + " has no text");
                }
                ClosingParagraphs.join(provision.ledd);
                provision.ledd.forEach(l -> l.outsideLedd = false);
            }
        }
        return out;
    }
}
