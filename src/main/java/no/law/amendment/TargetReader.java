package no.law.amendment;

import no.law.amendment.Place.Kind;
import no.law.amendment.Token.Type;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Reads the places an instruction names: "§ 5 annet og nytt tredje ledd" is § 5/ledd 2 and, new, § 5/ledd 3. */
final class TargetReader {
    static final class Target {
        final List<Place> place;
        final boolean isNew;

        Target(List<Place> place, boolean isNew) {
            this.place = place;
            this.isNew = isNew;
        }
    }

    private static final class Value {
        final String value;
        final boolean isNew;

        Value(String value, boolean isNew) {
            this.value = value;
            this.isNew = isNew;
        }
    }

    private final List<Token> tokens;
    private int at = 0;

    /** Where a target without its own § is. */
    private List<Place> path;
    /** A § or chapter is named in this clause. */
    private boolean outerGiven = false;
    private final List<Target> done = new ArrayList<>();
    /** The kind last read, with all its values. */
    private Kind level;
    private List<Value> values = new ArrayList<>();
    /** "overskriften til": comes before its place. */
    private Kind leaf;
    /** The path is a chapter that is new: a heading in it is new too. */
    private boolean inNewChapter = false;
    /** An "og" or a comma since the last level. */
    private boolean joined = false;
    private boolean joinedByAnd;

    private TargetReader(List<Token> tokens, List<Place> context) {
        this.tokens = tokens;
        this.path = new ArrayList<>(context);
        path.removeIf(place -> place.kind.isWithoutValue()); // nothing is inside a heading
    }

    /**
     * @param context the place of the line before, for "Nytt annet ledd skal lyde:"
     */
    static List<Target> read(List<Token> tokens, List<Place> context) {
        TargetReader reader = new TargetReader(provisionFirst(tokens), context);
        reader.readAll();
        return reader.targets();
    }

    /** "første ledd i § 5" as "§ 5 første ledd". */
    private static List<Token> provisionFirst(List<Token> tokens) {
        int at = 0;
        while (at < tokens.size() && !valuedOuter(tokens.get(at).type)) {
            at++;
        }
        int from = at > 0 && at < tokens.size() && tokens.get(at - 1).type == Type.NEW ? at - 1 : at;
        boolean isLast = at + 2 == tokens.size() && tokens.get(at).text.equals("§") && Token.is(tokens, at + 1, Type.NUMBER)
                && from > 0 && tokens.get(from - 1).text.equals("i");
        if (!isLast || tokens.stream().noneMatch(t -> INSIDE.contains(t.type))) {
            return tokens;
        }
        List<Token> out = new ArrayList<>(tokens.subList(from, tokens.size()));
        out.addAll(tokens.subList(0, from - 1));
        return out;
    }

    private static final Set<Type> INSIDE = EnumSet.of(Type.LEDD, Type.PUNKTUM, Type.STREKPUNKT, Type.BOKSTAV, Type.NR);

    private static boolean valuedOuter(Type type) {
        return type == Type.PARAGRAF || type == Type.KAPITTEL || type == Type.AVSNITT;
    }

    private boolean next(int ahead, Type type) {
        return Token.is(tokens, at + ahead, type);
    }

    private void readAll() {
        boolean isNew = false;
        while (at < tokens.size()) {
            Token token = tokens.get(at);
            Kind valued = valuedKind(token.type);
            if (token.type == Type.NOW || token.type == Type.NOISE) {
                at++;
            } else if (token.type == Type.NEW) {
                isNew = true;
                at++;
            } else if (token.type == Type.NEW_AFTER) {
                values = values.stream().map(v -> new Value(v.value, true)).collect(Collectors.toList());
                at++;
            } else if (token.text.equals(".") && (next(-1, Type.NUMBER) || next(-1, Type.LETTER) || next(-1, Type.ROMAN))) {
                at++; // "§ 4. annet ledd"
            } else if (token.type == Type.LETTER && !joined && next(-1, Type.LEDD)
                    && next(1, Type.AND) && tokens.get(at + 1).text.equals("og")
                    && next(2, Type.LETTER) && at + 3 == tokens.size()
                    && !token.value().equals(tokens.get(at + 2).value())) {
                enter(Kind.BOKSTAV, readValues(Kind.BOKSTAV, isNew));
            } else if (token.type == Type.LETTER && !joined) { // "første ledd g nr. 7"
                enter(Kind.BOKSTAV, Collections.singletonList(new Value(token.value(), isNew)));
                isNew = false;
                at++;
            } else if (token.type == Type.AND) {
                joined = true;
                joinedByAnd = token.text.equals("og");
                at++;
            } else if (token.type == Type.TIL && leaf != null) {
                at++;
            } else if (token.type == Type.HEADING || token.type == Type.INTRO) {
                readLeaf(token);
                isNew = false;
            } else if (valued != null) {
                at++;
                List<Value> read = readValues(valued, isNew);
                enter(valued, (token.text.equals("§§") || valued == Kind.KAPITTEL) && read.size() == 1 ? openRange(read.get(0)) : read);
                isNew = false;
            } else if (token.type == Type.ORDINAL || token.type == Type.NUMBER) {
                readOrdinals(isNew);
                isNew = false;
            } else {
                throw new NotUnderstood(token.text);
            }
        }
    }

    private void readLeaf(Token token) {
        Kind kind = token.type == Type.INTRO ? Kind.INNLEDNING
                : token.text.matches("(?iu).*\\blov(?:a|en)s?\\b.*") ? Kind.TITTEL : Kind.OVERSKRIFT;
        if (leaf != null) {
            throw new NotUnderstood("two headings");
        }
        if (level != null && !next(1, Type.TIL)) {
            enter(kind, Collections.singletonList(new Value(null, false)));
        } else {
            leaf = kind;
        }
        at++;
    }

    private static Kind valuedKind(Type type) {
        switch (type) {
            case BOKSTAV:
                return Kind.BOKSTAV;
            case NR:
                return Kind.NR;
            case PARAGRAF:
                return Kind.PARAGRAF;
            case KAPITTEL:
                return Kind.KAPITTEL;
            case AVSNITT:
                return Kind.AVSNITT;
            default:
                return null;
        }
    }

    private boolean isValueOf(Kind kind, int ahead) {
        boolean letter = next(ahead, Type.LETTER);
        boolean number = next(ahead, Type.NUMBER);
        boolean roman = next(ahead, Type.ROMAN);
        switch (kind) {
            case BOKSTAV:
                return letter;
            case KAPITTEL:
                return number || roman;
            case AVSNITT:
                return number || roman || letter;
            default:
                return number;
        }
    }

    /** "2, 3 og nytt nr. 4" gives 2 and 3, and stops before the rest; "2, 3 og ny 4" gives all. */
    private List<Value> readValues(Kind kind, boolean isNew) {
        List<Value> out = new ArrayList<>();
        while (isValueOf(kind, 0)) {
            String value = tokens.get(at).value();
            if (!out.isEmpty() && next(-1, Type.TIL)) {
                for (String v : between(out, value)) {
                    out.add(new Value(v, isNew));
                }
            } else {
                out.add(new Value(value, isNew));
            }
            at++;
            if ((next(0, Type.AND) || next(0, Type.TIL)) && isValueOf(kind, 1) && !isOrdinal(1)) {
                at++;
            } else if (next(0, Type.TIL) && at + 1 < tokens.size() && valuedKind(tokens.get(at + 1).type) == kind && isValueOf(kind, 2)) { // "nr. 5 til nr. 7"
                at++;
                tokens.remove(at);
            } else if (next(0, Type.AND) && next(1, Type.NEW) && isValueOf(kind, 2)) {
                at += 2;
                isNew = true;
            } else {
                readNewEndOfRange(kind, out);
                break;
            }
        }
        if (out.isEmpty()) {
            throw new NotUnderstood(kind.text + " without a value");
        }
        return out;
    }

    private static final Pattern RANGE = Pattern.compile("(\\d{1,6})-(\\d{1,6})");

    /** "§§ 10-13" with nothing more is several §§, not the one called 10-13. */
    private static List<Value> openRange(Value value) {
        Matcher range = RANGE.matcher(value.value);
        if (!range.matches()) {
            return Collections.singletonList(value);
        }
        List<Value> out = new ArrayList<>();
        out.add(new Value(range.group(1), value.isNew));
        for (String v : between(out, range.group(2))) {
            out.add(new Value(v, value.isNew));
        }
        return out;
    }

    /** "t til ny bokstav w": only the last is new. */
    private void readNewEndOfRange(Kind kind, List<Value> out) {
        if (!next(0, Type.TIL) || !next(1, Type.NEW)) {
            return;
        }
        int last = at + 2 < tokens.size() && valuedKind(tokens.get(at + 2).type) == kind ? 3 : 2;
        if (!isValueOf(kind, last)) {
            return;
        }
        addUpToNew(out, tokens.get(at + last).value());
        at += last + 1;
    }

    /** "fjerde til nytt sjette": the last is new, the others are as the first. */
    private static void addUpToNew(List<Value> out, String last) {
        boolean firstIsNew = out.get(out.size() - 1).isNew;
        List<String> rest = between(out, last);
        for (int i = 0; i < rest.size(); i++) {
            out.add(new Value(rest.get(i), firstIsNew || i == rest.size() - 1));
        }
    }

    /** The number in "2. ledd". */
    private boolean isOrdinal(int ahead) {
        int after = next(ahead + 1, Type.STOP) ? ahead + 2 : ahead + 1;
        return next(ahead, Type.NUMBER) && (next(after, Type.LEDD) || next(after, Type.PUNKTUM));
    }

    /** "første, annet og nytt tredje ledd", "3. kapittel" */
    private void readOrdinals(boolean isNew) {
        int after = next(1, Type.STOP) ? 2 : 1;
        if (next(after, Type.KAPITTEL)) {
            String value = tokens.get(at).value();
            at += after + 1;
            enter(Kind.KAPITTEL, Collections.singletonList(new Value(value, isNew)));
            return;
        }
        List<Value> out = new ArrayList<>();
        for (; at < tokens.size(); at++) {
            Token token = tokens.get(at);
            if (token.type == Type.NEW) {
                isNew = true;
            } else if (token.type == Type.ORDINAL || token.type == Type.NUMBER) {
                if (!out.isEmpty() && next(-1, Type.TIL)) {
                    for (String v : between(out, token.value())) {
                        out.add(new Value(v, isNew));
                    }
                } else if (!out.isEmpty() && next(-1, Type.NEW) && next(-2, Type.TIL)) {
                    addUpToNew(out, token.value());
                } else {
                    out.add(new Value(token.value(), isNew));
                }
            } else if (token.type == Type.LEDD || token.type == Type.PUNKTUM || token.type == Type.STREKPUNKT) {
                at++;
                enter(token.type == Type.LEDD ? Kind.LEDD : token.type == Type.PUNKTUM ? Kind.PUNKTUM : Kind.STREKPUNKT, out);
                return;
            } else if (token.type != Type.AND && token.type != Type.TIL && !token.text.equals(".")) {
                break;
            }
        }
        throw new NotUnderstood("an ordinal of nothing");
    }

    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyzæøå";
    private static final Pattern NUMBER_LAST = Pattern.compile("(.*?)(\\d{1,6})");
    private static final Pattern LETTER_LAST = Pattern.compile("(.*?)([a-zæøå])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** The values after the last one read, up to this: 1..3, a..c, 9a..9c. Only where nothing can lie hidden between them. */
    private static List<String> between(List<Value> read, String last) {
        String first = read.get(read.size() - 1).value;
        for (Pattern pattern : new Pattern[]{NUMBER_LAST, LETTER_LAST}) {
            Matcher a = pattern.matcher(first);
            Matcher b = pattern.matcher(last);
            if (a.matches() && b.matches() && a.group(1).equals(b.group(1))) {
                boolean number = pattern == NUMBER_LAST;
                String letters = !number && Character.isUpperCase(a.group(2).charAt(0)) ? ALPHABET.toUpperCase() : ALPHABET;
                int from = number ? Integer.parseInt(a.group(2)) : letters.indexOf(a.group(2));
                int to = number ? Integer.parseInt(b.group(2)) : letters.indexOf(b.group(2));
                if (from >= 0 && from < to && to <= from + 60) {
                    List<String> out = new ArrayList<>();
                    for (int n = from + 1; n <= to; n++) {
                        out.add(a.group(1) + (number ? String.valueOf(n) : letters.substring(n, n + 1)));
                    }
                    return out;
                }
            }
        }
        throw new NotUnderstood(first + " til " + last);
    }

    /** The level read last is finished: each value is a target. */
    private void flush() {
        if (level != null) {
            for (Value v : values) {
                done.add(new Target(with(path, new Place(level, v.value)), v.isNew || inNewChapter && level == Kind.OVERSKRIFT));
            }
        }
        level = null;
        values = new ArrayList<>();
    }

    /** A new level: inside the one before, or beside it. */
    private void enter(Kind kind, List<Value> newValues) {
        boolean inPath = path.stream().anyMatch(p -> p.kind == kind);
        boolean here = inPath || level == kind;
        if (kind == Kind.KAPITTEL && level == Kind.PARAGRAF && !joined && !here && newValues.size() == 1) {
            path.add(0, new Place(Kind.KAPITTEL, newValues.get(0).value)); // "ny § 217 a i kapittel 10"
            return;
        }
        if (kind == Kind.AVSNITT && level != Kind.KAPITTEL) {
            throw new NotUnderstood("a part of something else than a chapter");
        }
        if (kind.isOuter()) {
            if (level != null && !(kind == Kind.PARAGRAF && level == Kind.KAPITTEL && !joined)) {
                flush();
                path = kind == Kind.PARAGRAF && outerGiven
                        ? path.stream().filter(p -> p.kind == Kind.KAPITTEL).collect(Collectors.toList())
                        : new ArrayList<>();
                inNewChapter = false;
            } else if (level != null) {
                goInside();
            } else if (!outerGiven) {
                path = new ArrayList<>();
            }
            outerGiven = true;
        } else if (level != null && level.isWithoutValue()) {
            flush();
        } else if (here && (joined || level == null)) {
            flush();
            for (int i = 0; i < path.size(); i++) {
                if (path.get(i).kind == kind) {
                    path = new ArrayList<>(path.subList(0, i));
                }
            }
        } else if (level != null) {
            if (joinedByAnd && !level.isOuter()) { // "bokstav a og annet punktum": no place inside bokstav a
                throw new NotUnderstood("several kinds of places");
            }
            goInside();
        }
        level = kind;
        values = newValues;
        joined = false;
        joinedByAnd = false;
    }

    private void goInside() {
        if (values.size() != 1) {
            throw new NotUnderstood("several places with one place inside");
        }
        path = with(path, new Place(level, values.get(0).value));
        inNewChapter = level == Kind.KAPITTEL && values.get(0).isNew;
    }

    private List<Target> targets() {
        if (leaf != null) {
            if (level != null) {
                enter(leaf, Collections.singletonList(new Value(null, false)));
            } else if (leaf == Kind.TITTEL) {
                done.add(new Target(Collections.singletonList(new Place(Kind.TITTEL, null)), false));
            } else { // the § of the line before
                List<Place> outer = path.stream().filter(p -> p.kind.isOuter()).collect(Collectors.toList());
                if (outer.isEmpty()) {
                    throw new NotUnderstood("a heading of nothing");
                }
                done.add(new Target(with(outer, new Place(leaf, null)), false));
            }
        }
        flush();
        if (done.isEmpty() || done.stream().map(t -> t.place.get(0).kind).anyMatch(k -> !k.isOuter() && k != Kind.TITTEL)) {
            throw new NotUnderstood("no place");
        }
        return done;
    }

    private static List<Place> with(List<Place> path, Place place) {
        List<Place> out = new ArrayList<>(path);
        out.add(place);
        return out;
    }
}
