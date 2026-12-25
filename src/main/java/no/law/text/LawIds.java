package no.law.text;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds laws named by their date and number, and gives their id: "LOV-2001-01-05-1". */
public final class LawIds {
    private static final List<String> MONTHS = Arrays.asList("januar", "februar", "mars", "april", "mai", "juni", "juli",
            "august", "september", "oktober", "november", "desember");
    private static final String DATE = "(\\d{1,2})\\.?\\s*(" + String.join("|", MONTHS) + ")\\s+(\\d{4})";
    private static final String DATE_AND_NUMBER = DATE + "(?:,?\\s*nr\\.?\\s*(\\d+))?";
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS;

    /** "lov 5. januar 2001 nr. 1". Older laws may have no number. */
    public static final Pattern LAW = Pattern.compile("\\b(?:lov|lova|loven)\\s*(?:av\\s+)?" + DATE_AND_NUMBER, FLAGS);
    /** "straffeloven 22. mai 1902 nr. 10" */
    public static final Pattern LAW_WITH_NAME = Pattern.compile("\\b\\w+(?:loven|lova|lov)\\s+(?:av\\s+)?" + DATE_AND_NUMBER, FLAGS);
    /** "Lov om vern mot tobakkskader av 9. mars 1973 nr. 14" */
    public static final Pattern LAW_WITH_DATE_LAST = Pattern.compile("\\blov\\s+om\\s+(?:(?!\\blov\\s+av\\s)[^:§\\d]){3,200}?\\sav\\s+" + DATE + ",?\\s*nr\\.?\\s*(\\d+)", FLAGS);
    public static final Pattern DAY = Pattern.compile("\\b" + DATE, FLAGS);
    private static final Pattern PATH = Pattern.compile("^(lov|forskrift)/(\\d{4}-\\d{2}-\\d{2}(?:-\\w+)?)");

    private LawIds() {
    }

    /** @param matcher that has found {@link #LAW}, {@link #LAW_WITH_NAME} or {@link #LAW_WITH_DATE_LAST} */
    public static String id(Matcher matcher) {
        return "LOV-" + day(matcher) + (matcher.group(4) == null ? "" : "-" + matcher.group(4));
    }

    /** @param matcher that has found any of the patterns here. Gives "2001-01-05". */
    public static String day(Matcher matcher) {
        return String.format("%s-%02d-%02d", matcher.group(3), MONTHS.indexOf(matcher.group(2).toLowerCase()) + 1,
                Integer.parseInt(matcher.group(1)));
    }

    /** "lov/2001-01-05-1" gives "LOV-2001-01-05-1", "forskrift/..." gives "FOR-...". Null for others. */
    static String fromPath(String path) {
        Matcher matcher = PATH.matcher(path);
        return matcher.find() ? (matcher.group(1).equals("lov") ? "LOV-" : "FOR-") + matcher.group(2) : null;
    }
}
