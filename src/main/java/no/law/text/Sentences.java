package no.law.text;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Splits a text into sentences (punktum), as the law counts them. */
public class Sentences {
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS;
    private static final Pattern STOP = Pattern.compile("[.!?:]?[.!?][»\")]*(?=\\s+[A-ZÆØÅ«\"(§–\\d])", Pattern.UNICODE_CHARACTER_CLASS);
    /** Full stops that do not end a sentence: "nr. 5", "jf. § 3", "13. mai", "mv. (loven)" */
    private static final Pattern ABBREVIATION = Pattern.compile("\\b(?:(?:nr|jf|jfr|bl|f|eks|dvs|evt|ev|hhv|kap|pkt|art|st|prp|ot|innst|dok"
            + "|mill|mrd|kr|ca|pr|inkl|ekskl|etc|osv|o|a|d|m|t|s|b|c|kgl|res|avd|bokst|litra|par|tlf|red|jan|feb|mar|apr|jun|jul"
            + "|aug|sep|sept|okt|nov|des|no|vol|ibid|maks|min|alm|ass|adm)|\\d+|[A-ZÆØÅ])\\.$", FLAGS);
    private static final Pattern AND_SO_ON = Pattern.compile("(?:mv|m\\.v|osv|mm|m\\.m|etc|o\\.l)\\.?", FLAGS);
    /** "5", "5 a", "5-1", "2a-3", "44 A-7" */
    private static final String NUMBER = "\\d+(?: ?[A-Za-zæøå](?=-\\d))?(?:-\\d+)*(?: ?[a-zæøå](?!\\w))?";
    private static final String AND = "(?:, | og | til | eller | – |–|-)";
    /** "§ 5. Departementet ...", "§§ 9 og 18. Hvis ..." and "i 2020. Kongen ...": a year or a § number does end it. */
    private static final Pattern ENDS_ANYWAY = Pattern.compile("(?:\\b(?:19|20)\\d\\d|\\bledd"
            + "|(?:§|\\b(?:nr\\.?|[Kk]apittel|[Kk]apitlet|[Kk]ap\\.)) ?" + NUMBER + "(?:" + AND + NUMBER + ")*"
            + "|\\b(?:bokstav(?:ene|er|ane|ar)?|litra) [a-zæøå](?:" + AND + "[a-zæøå])*)\\.$", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern MONTH = Pattern.compile("(?:januar|februar|mars|april|mai|juni|juli|august|september|oktober|november|desember)\\b", FLAGS);
    private static final Pattern LAST_WORD = Pattern.compile("[\\w.]+$", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern LAST_NUMBER = Pattern.compile("\\b\\d+\\.$");

    public static List<String> split(String text) {
        List<String> out = new ArrayList<>();
        int start = 0;
        Matcher stop = STOP.matcher(text);
        while (stop.find()) {
            if (endsSentence(text, stop.start(), stop.end())) {
                out.add(text.substring(start, stop.end()).trim());
                start = stop.end();
            }
        }
        if (!text.isEmpty()) {
            out.add(text.substring(start).trim());
        }
        return out;
    }

    private static boolean endsSentence(String text, int at, int end) {
        if (text.charAt(at) != '.') {
            return true;
        }
        // The last words are enough, and keep long texts fast
        String before = text.substring(Math.max(0, at - 60), at + 1);
        String rest = text.substring(end).trim();
        char follows = rest.charAt(0);
        Matcher word = LAST_WORD.matcher(before);
        if (word.find() && AND_SO_ON.matcher(word.group()).matches()) {
            if (follows == '(' || follows == '§') {
                return false;
            }
        } else if (ABBREVIATION.matcher(before).find()) {
            if (!ENDS_ANYWAY.matcher(before).find() || !Character.isUpperCase(follows) || MONTH.matcher(rest).lookingAt()) {
                return false;
            }
        }
        return !(Character.isDigit(follows) && LAST_NUMBER.matcher(before).find());
    }
}
