package no.law.amendment;

import no.law.amendment.Place.Kind;
import no.law.text.Block;
import no.law.text.ClosingParagraphs;
import no.law.text.Provision;
import no.law.text.Sentences;
import no.law.text.Unit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Gives each place in an instruction its part of the text that follows. One text for each place, or none at all. */
final class NewTexts {
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS;

    private NewTexts() {
    }

    /**
     * @param amendments those of one instruction that have a new text
     * @throws NotUnderstood when the text does not fit the places
     */
    static void assign(List<Amendment> amendments, List<Block> blocks) {
        if (blocks.isEmpty()) {
            throw new NotUnderstood(amendments.size() + " places, no text");
        }
        Kind first = last(amendments.get(0)).kind;
        if (first == Kind.KAPITTEL || first == Kind.AVSNITT) {
            assignChapters(amendments, blocks);
        } else if (amendments.stream().allMatch(a -> last(a).kind == Kind.PARAGRAF)) {
            assignProvisions(amendments, blocks);
        } else {
            assignUnits(amendments, blocks);
        }
    }

    private static Place last(Amendment amendment) {
        List<Place> place = amendment.operation.place;
        return place.get(place.size() - 1);
    }

    // ---- Chapters and §§

    private static void assignChapters(List<Amendment> amendments, List<Block> blocks) {
        if (amendments.size() == 1) {
            amendments.get(0).blocks = blocks;
            return;
        }
        List<Integer> starts = new ArrayList<>();
        for (Amendment amendment : amendments) {
            String number = Provision.number(last(amendment).value);
            int from = starts.isEmpty() ? 0 : starts.get(starts.size() - 1) + 1;
            int at = from;
            while (at < blocks.size() && !isHeadingOf(blocks.get(at), number)) {
                at++;
            }
            if (at > from && at < blocks.size() && isHeadingOfPart(blocks.get(at - 1))) {
                at--;
            }
            if (at == blocks.size() || starts.isEmpty() && at != 0) {
                throw new NotUnderstood("several chapters in one instruction");
            }
            starts.add(at);
        }
        for (int i = 0; i < amendments.size(); i++) {
            int end = i + 1 < starts.size() ? starts.get(i + 1) : blocks.size();
            amendments.get(i).blocks = new ArrayList<>(blocks.subList(starts.get(i), end));
        }
    }

    /** The numbers of the chapters in the text of "Annen del", when it is about that part and starts with them. */
    static List<String> chaptersOfPart(String line, List<Block> blocks) {
        if (blocks.size() < 2 || !isHeadingOfPart(blocks.get(0)) || !partNumber(line).equals(partNumber(blocks.get(0).text())) || blocks.get(1).type == Block.Type.PROVISION
                || chapterNumber(blocks.get(1).text()) == null) {
            return Collections.emptyList();
        }
        return blocks.stream().filter(b -> b.type != Block.Type.PROVISION && !b.lawText && CHAPTER.matcher(b.text()).find())
                .map(b -> chapterNumber(b.text())).collect(Collectors.toList());
    }

    /** "2" of "Annen del. De straffbare handlingene" and "Del II", or null. */
    static String partNumber(String name) {
        Matcher part = LAW_PART.matcher(name == null ? "" : name);
        return !part.find() ? null : part.group(1) != null ? Provision.number(part.group(1)) : Token.ordinal(part.group(2));
    }

    /** "Fjerde del: Byggsaksdel", which has chapters in it. */
    static boolean isHeadingOfPart(Block block) {
        return block.type != Block.Type.PROVISION && !block.lawText && LAW_PART.matcher(block.text()).find();
    }

    private static boolean isHeadingOf(Block block, String number) {
        return block.type != Block.Type.PROVISION && !block.lawText && number.equals(chapterNumber(block.text()));
    }

    private static final Pattern LAW_PART = Pattern.compile("^(?:del\\s+(\\d+|[ivx]+)|(" + Token.ANY_ORDINAL + ")\\s+del)(?!\\w)", FLAGS);
    private static final Pattern CHAPTER = Pattern.compile("^kap(?:ittel|itel|\\.)?\\s*(\\d+(?:[-–]\\d+)*\\s?(?:[a-zæøå](?!\\w))?|[ivxlc]+(?:\\s?[a-h])?(?!\\w))", FLAGS);
    private static final Pattern NUMBER_FIRST = Pattern.compile("^(\\d+(?:\\s?[a-z])?)\\.?\\s*kap", FLAGS);
    private static final Pattern ROMAN_ONLY = Pattern.compile("^([IVXLC]+)\\b");

    /** "Kapittel 4. Straff", "Kap. 4", "4. kapittel" and "IV. Straff" give "4", "4", "4" and "iv". Else null. */
    static String chapterNumber(String name) {
        for (Pattern pattern : new Pattern[]{CHAPTER, NUMBER_FIRST, ROMAN_ONLY}) {
            Matcher matcher = pattern.matcher(name == null ? "" : name);
            if (matcher.find()) {
                return Provision.number(matcher.group(1));
            }
        }
        return null;
    }

    private static void assignProvisions(List<Amendment> amendments, List<Block> blocks) {
        readProvisions(amendments, blocks);
        Provision only = amendments.get(0).provision;
        if (amendments.size() == 1 && only.title == null) {
            only.title = InstructionReader.title(amendments.get(0).instruction);
        }
    }

    private static void readProvisions(List<Amendment> amendments, List<Block> blocks) {
        List<Provision> provisions = new ArrayList<>();
        List<Block> before = new ArrayList<>();
        for (Block block : blocks) {
            if (block.type == Block.Type.PROVISION) {
                Provision provision = new Provision(block.provision.name, block.provision.title);
                provision.ledd = units(Collections.singletonList(block));
                provisions.add(provision);
            } else if (provisions.isEmpty()) {
                before.add(block);
            } else { // the ledd may follow the header
                addUnit(provisions.get(provisions.size() - 1).ledd, block.unit);
            }
        }
        if (provisions.isEmpty() && amendments.size() == 1) {
            Amendment only = amendments.get(0);
            String number = last(only).value;
            String title = titleOf(number, blocks);
            only.provision = new Provision("§ " + number, title);
            only.provision.ledd = units(title == null ? blocks : blocks.subList(1, blocks.size()));
            ClosingParagraphs.join(only.provision.ledd);
            return;
        }
        provisions.forEach(p -> ClosingParagraphs.join(p.ledd));
        if (!before.isEmpty()) {
            throw new NotUnderstood("text before the first §");
        }
        List<String> wanted = amendments.stream().map(a -> Provision.number(last(a).value)).collect(Collectors.toList());
        List<String> given = provisions.stream().map(Provision::number).collect(Collectors.toList());
        if (!wanted.equals(given)) {
            throw new NotUnderstood("§ " + String.join(", ", wanted) + " wanted, § " + String.join(", ", given) + " given");
        }
        for (int i = 0; i < amendments.size(); i++) {
            amendments.get(i).provision = provisions.get(i);
        }
    }

    private static final Pattern SENTENCE_END = Pattern.compile("(?<!\\bm\\.?v|\\bm\\.m|\\bm\\.fl)\\.$|[:;,]$", FLAGS);

    /** A title on a line of its own before the ledd: "Særregler om ..." or "§ 5. Særregler om ...". Else null. */
    private static String titleOf(String number, List<Block> blocks) {
        Block first = blocks.get(0);
        if (blocks.size() < 2 || first.lawText || !blocks.get(1).lawText || first.unit.hasMore() || first.text().length() >= 200) {
            return null;
        }
        Matcher own = PROVISION_NUMBER.matcher(first.text());
        if (own.find()) {
            return Provision.number(own.group()).equals(Provision.number(number)) ? first.text().substring(own.end()) : null;
        }
        return SENTENCE_END.matcher(first.text()).find() ? null : first.text();
    }

    // ---- Ledd and smaller

    private static final Pattern PROVISION_NUMBER = Pattern.compile("^§\\s*[\\d-]+(?:\\s?[a-zæøå](?!\\w))?(?:\\.\\s*|\\s+)", Pattern.UNICODE_CHARACTER_CLASS);

    private static void assignUnits(List<Amendment> all, List<Block> blocks) {
        List<Amendment> amendments = all;
        List<Block> rest = new ArrayList<>(blocks);
        if (isHeading(all.get(0))) {
            Block heading = rest.remove(0);
            if (heading.type != Block.Type.PROVISION) {
                all.get(0).unit = new Unit(PROVISION_NUMBER.matcher(heading.text()).replaceFirst(""));
            } else if (heading.provision.title == null) {
                throw new NotUnderstood("no heading in the text");
            } else {
                all.get(0).unit = new Unit(heading.provision.title);
                if (!heading.provision.ledd.isEmpty()) {
                    rest.add(0, heading);
                }
            }
            amendments = all.subList(1, all.size());
        }
        List<Unit> units = units(rest);
        if (amendments.isEmpty()) {
            if (!units.isEmpty()) {
                throw new NotUnderstood("more text than the heading");
            }
            return;
        }
        if (units.isEmpty()) {
            throw new NotUnderstood(amendments.size() + " places, no text");
        }
        Kind kind = last(amendments.get(0)).kind;
        if (amendments.stream().allMatch(a -> last(a).kind == kind)) {
            assignSame(kind, amendments, units);
        } else {
            assignEachLedd(amendments, units);
        }
    }

    private static void assignSame(Kind kind, List<Amendment> amendments, List<Unit> units) {
        List<Unit> texts = units;
        if (kind == Kind.BOKSTAV || kind == Kind.NR) {
            texts = items(amendments.stream().map(a -> last(a).value).collect(Collectors.toList()), units);
        } else if (kind == Kind.PUNKTUM && units.size() == 1) {
            texts = sentences(units.get(0), amendments.size());
        } else if (kind == Kind.STREKPUNKT && units.size() == 1 && units.get(0).text.isEmpty()) {
            texts = units.get(0).items;
        } else if (kind == Kind.LEDD && units.size() > amendments.size()) {
            texts = withTextAfterLists(units, amendments.size());
        }
        if (texts.size() != amendments.size()) {
            throw misfit(amendments.size(), texts.size());
        }
        for (int i = 0; i < amendments.size(); i++) {
            amendments.get(i).unit = texts.get(i);
        }
    }

    private static boolean isHeading(Amendment amendment) {
        return last(amendment).kind == Kind.OVERSKRIFT || last(amendment).kind == Kind.TITTEL;
    }

    /** "første ledd første punktum og andre ledd": one paragraph for each ledd. "første ledd innledningen og bokstav a": one with a list. */
    private static void assignEachLedd(List<Amendment> amendments, List<Unit> units) {
        Map<List<Place>, List<Amendment>> byLedd = amendments.stream()
                .collect(Collectors.groupingBy(NewTexts::toLedd, LinkedHashMap::new, Collectors.toList()));
        List<Unit> texts = units.size() > byLedd.size() ? withTextAfterLists(units, byLedd.size()) : units;
        if (amendments.stream().anyMatch(NewTexts::isHeading) || byLedd.values().stream().anyMatch(NewTexts::isMixed)) {
            throw new NotUnderstood("several kinds of places");
        }
        if (texts.size() != byLedd.size()) {
            throw misfit(byLedd.size(), texts.size());
        }
        int at = 0;
        for (List<Amendment> ofLedd : byLedd.values()) {
            Unit text = texts.get(at++);
            List<Amendment> rest = ofLedd;
            if (last(ofLedd.get(0)).kind == Kind.INNLEDNING && ofLedd.size() > 1) {
                if (text.text.isEmpty() || text.items.isEmpty()) {
                    throw new NotUnderstood("no introduction with a list");
                }
                ofLedd.get(0).unit = new Unit(text.text);
                rest = ofLedd.subList(1, ofLedd.size());
                text = text.copy();
                text.text = "";
            }
            Kind kind = last(rest.get(0)).kind;
            int sentences = kind == Kind.PUNKTUM && rest.size() == 1 ? Sentences.split(text.text).size() : 1;
            if (sentences > 1) { // may repeat the old ones
                throw new NotUnderstood("1 places, " + sentences + " sentences");
            }
            assignSame(kind, rest, Collections.singletonList(text));
        }
    }

    private static List<Place> toLedd(Amendment amendment) {
        List<Place> place = amendment.operation.place;
        int end = 0;
        while (end < place.size() && (place.get(end).kind.isOuter() || place.get(end).kind == Kind.LEDD)) {
            end++;
        }
        return place.subList(0, end);
    }

    /** All are of one kind, or it is the introduction of a list and then its items. */
    private static boolean isMixed(List<Amendment> ofLedd) {
        boolean hasIntroduction = last(ofLedd.get(0)).kind == Kind.INNLEDNING && ofLedd.size() > 1;
        List<Amendment> rest = hasIntroduction ? ofLedd.subList(1, ofLedd.size()) : ofLedd;
        Kind kind = last(rest.get(0)).kind;
        List<Place> list = parent(ofLedd.get(0));
        return rest.stream().anyMatch(a -> last(a).kind != kind)
                || hasIntroduction && (kind != Kind.BOKSTAV && kind != Kind.NR || rest.stream().anyMatch(a -> !parent(a).equals(list)));
    }

    private static List<Place> parent(Amendment amendment) {
        List<Place> place = amendment.operation.place;
        return place.subList(0, place.size() - 1);
    }

    private static final Pattern NOT_AFTER_LIST = Pattern.compile("^(?:[IVX]+|\\d+)[.)]|\\b(?:held\\s+opp|opphe[vb]\\w*|(?:vert|blir?)\\b.*\\b(?:nytt?|nye|endr[ae]t?))\\b", FLAGS);

    /** What comes after a list is the end of that ledd, when the number of ledd then is the one the act says. Else they are given back as they were. */
    private static List<Unit> withTextAfterLists(List<Unit> units, int places) {
        List<Unit> out = new ArrayList<>();
        for (Unit unit : units) {
            Unit last = out.isEmpty() ? null : out.get(out.size() - 1);
            boolean isAfter = last != null && !last.items.isEmpty() && last.after == null && !unit.hasMore() && unit.marker == null
                    && !unit.text.isEmpty() && !NOT_AFTER_LIST.matcher(unit.text).find();
            if (isAfter) {
                out.set(out.size() - 1, chain(last, Collections.singletonList(unit)));
            } else {
                out.add(unit);
            }
        }
        return out.size() == places ? out : units;
    }

    private static NotUnderstood misfit(int places, int texts) {
        return new NotUnderstood(places + " places, " + texts + " texts");
    }

    /** The ledd in the blocks. */
    static List<Unit> units(List<Block> blocks) {
        List<Unit> out = new ArrayList<>();
        for (Block block : blocks) {
            if (block.type == Block.Type.PROVISION) {
                block.provision.ledd.forEach(l -> out.add(asLedd(l)));
            } else {
                addUnit(out, block.unit);
            }
        }
        return out;
    }

    /** A list without a text of its own goes to the ledd before. */
    static void addUnit(List<Unit> ledd, Unit unit) {
        Unit last = ledd.isEmpty() ? null : ledd.get(ledd.size() - 1);
        if (last != null && unit.text.isEmpty() && !unit.items.isEmpty() && last.after == null) {
            unit.items.forEach(i -> last.items.add(i.copy()));
        } else {
            ledd.add(asLedd(unit));
        }
    }

    private static Unit asLedd(Unit unit) {
        Unit copy = unit.copy();
        copy.outsideLedd = false;
        return copy;
    }

    /** The text of each bokstav or nr, by its marker. */
    private static List<Unit> items(List<String> values, List<Unit> units) {
        Unit first = units.get(0);
        if (units.size() == 1 && first.after == null && !first.text.isEmpty()
                && first.items.stream().map(i -> Provision.number(i.marker)).collect(Collectors.toList()).equals(values)) {
            return first.items; // "Med bøter straffes den som 1. ..." shows where nr. 1 stands
        }
        if (units.size() == 1 && !first.items.isEmpty() && first.text.isEmpty() && first.after == null) {
            List<Unit> found = values.stream()
                    .map(v -> first.items.stream().filter(i -> Provision.number(i.marker).equals(v)).findFirst().orElse(null))
                    .filter(Objects::nonNull).collect(Collectors.toList());
            if (found.size() == values.size() && first.items.size() == values.size()) {
                return found;
            }
            if (values.size() == 1 && first.items.size() == 1 && first.items.get(0).marker.equals("-")) {
                return first.items;
            }
            throw new NotUnderstood(String.join(", ", values) + " wanted, "
                    + first.items.stream().map(i -> i.marker).collect(Collectors.joining(", ")) + " given");
        }
        if (values.size() == 1) {
            // "a) ..." and then more paragraphs, or the text without its marker
            if (first.text.isEmpty() && first.items.size() == 1 && first.items.get(0).marker.equalsIgnoreCase(values.get(0))) {
                return Collections.singletonList(chain(first.items.get(0), units.subList(1, units.size())));
            }
            if (!first.text.isEmpty()) {
                return Collections.singletonList(chain(withoutMarker(first, values.get(0)), units.subList(1, units.size())));
            }
        } else if (units.size() == values.size() && units.stream().noneMatch(u -> u.text.isEmpty())) {
            List<Unit> out = new ArrayList<>();
            for (int i = 0; i < units.size(); i++) {
                out.add(withoutMarker(units.get(i), values.get(i)));
            }
            return out;
        }
        throw misfit(values.size(), units.size());
    }

    private static Unit withoutMarker(Unit unit, String value) {
        Unit out = unit.copy();
        out.marker = value;
        out.text = Pattern.compile("^\\(?" + Pattern.quote(value) + "\\s?[.)]+\\s*", FLAGS).matcher(out.text).replaceFirst("");
        return out;
    }

    /** Several paragraphs in one nr or bokstav: the first, then the others after it. */
    private static Unit chain(Unit first, List<Unit> rest) {
        Unit out = first.copy();
        if (!rest.isEmpty()) {
            if (out.after != null) {
                throw misfit(1, rest.size() + 1);
            }
            out.after = chain(rest.get(0), rest.subList(1, rest.size()));
        }
        return out;
    }

    private static List<Unit> sentences(Unit unit, int count) {
        if (count == 1) {
            return Collections.singletonList(unit);
        }
        List<Unit> out = Sentences.split(unit.text).stream().map(Unit::new).collect(Collectors.toList());
        if (out.size() != count) {
            throw new NotUnderstood(count + " places, " + out.size() + " sentences");
        }
        Unit last = out.get(count - 1); // a list belongs to the sentence before it
        last.items = unit.items;
        last.table = unit.table;
        last.after = unit.after;
        return out;
    }
}
