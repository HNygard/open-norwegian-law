package no.law.amendment;

import no.law.text.Provision;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The §§ a text names, also in a line that is not understood: "§§ 10-40 til 10-48 med deloverskrift skal lyde:". */
final class NamedProvisions {
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS;
    private static final String NUMBER = "\\d+(?:\\s?[a-zæøå](?=-\\d))?(?:-\\d+)*(?:\\s?(?!i\\s)[a-zæøå](?!\\w))?";
    private static final Pattern FIRST = Pattern.compile("§+\\s*(" + NUMBER + ")", FLAGS);
    private static final Pattern NEXT = Pattern.compile("\\G\\s*(til(?:\\s+og\\s+med)?|[–-]|og|,)\\s*(?:nye?\\s+)?§*\\s*("
            + NUMBER + "|(?<=\\s)[a-zæøå](?!\\w))", FLAGS);

    /** What may stand after a number in "§§ 7 femte ledd, 14 tredje ledd bokstav a og b og 48". */
    private static final Pattern INSIDE = Pattern.compile("\\G(?:\\s+[a-zæøå]+(?:(?:,\\s*|\\s+(?:og|til)\\s+)[a-zæøå]+)*\\s+(?:ledd|punktum)"
            + "|\\s+nr\\.?\\s*\\d+|\\s+bokstav(?:ene|er)?\\s+[a-zæøå](?:(?:,\\s*|\\s+(?:og|til)\\s+)[a-zæøå](?!\\w))*)*", FLAGS);

    /** "§§ 5-9" may be the §§ from 5 to 9 or the one called 5-9. */
    private static final Pattern OPEN_RANGE = Pattern.compile("§§\\s*(\\d+)-(\\d+)");

    private static final Pattern CHAPTERS = Pattern.compile("\\bkap(?:ittel|itla|\\.)?\\s+(\\d+(?:\\s?[a-z](?!\\w))?)(?:\\s*(til|og|–|-)\\s*(\\d+(?:\\s?[a-z](?!\\w))?))?", FLAGS);

    /** "§ 52 nr. 9 om endring av §§ 24 og 29 i lov 21. desember 1979 nr. 77" */
    private static final Pattern IN_ANOTHER_LAW = Pattern.compile("(§[^«»:]*?)\\sendring\\w*\\s+(?:av|i)\\s+§[^«»:]*?\\si\\s+(?=lov\\s+(?:av\\s+)?\\d)", FLAGS);

    private static final class Span {
        final String from;
        final String to;

        Span(String from, String to) {
            this.from = from;
            this.to = to;
        }

        boolean contains(String number) {
            return number.equals(from) || number.equals(to)
                    || hyphens(number) == hyphens(from) && hyphens(number) == hyphens(to)
                    && NumberOrder.PLAIN.compare(from, number) < 0 && NumberOrder.PLAIN.compare(number, to) < 0;
        }

        private static long hyphens(String number) {
            return number.chars().filter(c -> c == '-').count();
        }
    }

    private final List<Span> spans = new ArrayList<>();
    private final List<Span> chapters = new ArrayList<>();

    static NamedProvisions in(String line) {
        String text = IN_ANOTHER_LAW.matcher(line).replaceAll("$1 ");
        NamedProvisions out = new NamedProvisions();
        Matcher first = FIRST.matcher(text);
        int at = 0;
        while (first.find(at)) {
            String number = Provision.number(first.group(1));
            out.add(number);
            at = first.end();
            Matcher next = NEXT.matcher(text);
            Matcher openRange = OPEN_RANGE.matcher(first.group());
            if (openRange.matches() && !next.find(at)) {
                out.spans.add(new Span(openRange.group(1), openRange.group(2)));
            }
            boolean several = first.group().startsWith("§§");
            at = several ? afterPlaces(text, at) : at;
            while (next.find(at)) {
                String to = Provision.number(next.group(2));
                if (!Character.isDigit(to.charAt(0))) {
                    if (Character.isDigit(number.charAt(number.length() - 1))) {
                        break;
                    }
                    to = number.substring(0, number.length() - 1) + to;
                }
                out.spans.add(new Span(next.group(1).matches("(?iu)til.*|[–-]") ? number : to, to));
                number = to;
                at = several ? afterPlaces(text, next.end()) : next.end();
            }
        }
        return out;
    }

    private static int afterPlaces(String text, int at) {
        Matcher inside = INSIDE.matcher(text);
        return inside.find(at) ? inside.end() : at;
    }

    void add(String number) {
        spans.add(new Span(number, number));
    }

    /** All the §§ of the chapters: 15-1 for "kapittel 15 til 17 blir kapittel 19 til 21". */
    void addChapters(String text) {
        Matcher named = CHAPTERS.matcher(text);
        while (named.find()) {
            String from = Provision.number(named.group(1));
            String to = named.group(3) == null ? from : Provision.number(named.group(3));
            chapters.add(new Span("og".equals(named.group(2)) ? to : from, to));
            chapters.add(new Span(from, from));
        }
    }

    boolean hasChapterOf(String number) {
        int hyphen = number.indexOf('-');
        return hyphen > 0 && hasChapter(number.substring(0, hyphen));
    }

    boolean hasChapter(String number) {
        return chapters.stream().anyMatch(s -> s.contains(number));
    }

    boolean isEmpty() {
        return spans.isEmpty();
    }

    boolean contains(String number) {
        return spans.stream().anyMatch(s -> s.contains(number)) || hasChapterOf(number);
    }
}
