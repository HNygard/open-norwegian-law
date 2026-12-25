package no.law.amendment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A word or a sign with a meaning in an instruction. Every part of a line must be one of these. */
final class Token {
    /** Both bokmål and nynorsk, and the spellings in use since the 1980s. */
    private static final String[] ORDINAL_WORDS = {
            "første fyrste fyrst", "annet andre annen anna annan", "tredje", "fjerde", "femte", "sjette",
            "sjuende syvende sjuande syvande", "åttende åttande", "niende niande", "tiende tiande",
            "ellevte ellefte", "tolvte", "trettende trettande", "fjortende fjortande", "femtende femtande",
            "sekstende sekstande", "syttende syttande", "attende attande", "nittende nittande", "tjuende tjuande"
    };
    private static final Map<String, String> ORDINALS = new HashMap<>();

    static {
        for (int i = 0; i < ORDINAL_WORDS.length; i++) {
            for (String word : ORDINAL_WORDS[i].split(" ")) {
                ORDINALS.put(word, String.valueOf(i + 1));
            }
        }
        ORDINALS.put("siste", "siste");
    }

    static final String QUOTED = "(?:«[^»]*»|\"[^\"]*\"|“[^”]*”|”[^”]*”)";
    /** The end of a word. */
    private static final String END = "(?!\\w)";
    /** "2" for "annen". */
    static String ordinal(String word) {
        return ORDINALS.get(word.toLowerCase());
    }

    static final String ANY_ORDINAL = "(?:" + String.join("|", ORDINALS.keySet()) + ")";
    /** A letter after a number is part of it: "§ 10 a", "§ 55 i". But not the i in "§ 42 i kapittel 6". */
    private static final String NUMBER_PART = "\\d+(?:\\s?(?!i\\s+(?:(?:ny|nytt|nye)\\s+)?(?:kap|lov|avsnitt))[a-zæøå]" + END + ")?";

    /** In the order they are tried. */
    enum Type {
        SPACE("\\s+"),
        QUOTED(Token.QUOTED),
        PARAGRAF("§{1,3}|paragraf(?:en|ene)?" + END),
        KAPITTEL("kap(?:ittel|itlet|ittelet|itler|itla|itlene|\\.)?" + END),
        HEADING("(?:(?:paragraf|kapittel|kapitel)?overskrift(?:en|a|ene)?|lovens\\s+(?:tittel|navn)"
                + "|lovas\\s+tittel|lova\\s+sin\\s+tittel|tittel(?:en)?\\s+(?:på|til)\\s+lov(?:a|en)|tittelen)" + END),
        INTRO("(?:innledning(?:en|a)?|innleiing(?:a|en)?)" + END),
        NUMBER(NUMBER_PART + "(?:[-–‑]" + NUMBER_PART + ")*"),
        LEDD("(?:ledd(?:et|a|ene)?|lede[nt]|stykke)" + END),
        AVSNITT("avsnitt(?:et)?" + END),
        PUNKTUM("(?:punktum(?:et|a|ene)?|pkt\\.?|setning(?:en|a)?)" + END),
        BOKSTAV("(?:bokstav(?:en|er|ene|ane|a)?|bokst\\.|litra)" + END),
        NR("(?:nr\\.?|nummer)" + END),
        STREKPUNKT("strekpunkt(?:et)?" + END),
        OPEN("(?:gjøres|gjerast|(?:blir|vert)\\s+(?:det\\s+)?gjort)"
                + "\\s+(?:følgende|følgjande|disse|desse|denne)\\s+endring\\w*"),
        RENUMBER("(?:blir|vert)(?=\\s+(?:henholdsvis|hhv|ny|nye|nytt|til|§+|kap\\w*|nr|bokstav\\w*|" + ANY_ORDINAL + ")" + END
                + "|\\s+[a-zæøå]\\)?\\s*(?:$|[,.]|(?:og|til)" + END + "))"),
        RESPECTIVELY("(?:hen?holdsvis|hhv\\.?)" + END),
        REPEAL("(?:(?:blir|vert|er)\\s+)?(?:oppheves|opph[ae]v(?:a|et|ast|es|de)|utgår|går\\s+ut|sløyfes|strykes|slettes)" + END),
        TEXT("(?:(?:skal|som|å)\\s+(?:(?:nå|no|heretter|herefter|for\\s+framtida)\\s+)?)?(?:lyde|lyda|lyder)"
                + "(?:\\s+(?:slik|som\\s+følger|som\\s+følgjer))?" + END + "|:"),
        NEW("(?:ny|nytt|nye)" + END),
        NEW_AFTER("\\((?:ny|nytt|nye)\\)"),
        NOW("(?:nåværende|noverande|nåverende|nåverande|noværande|tidligere|tidlegare|någjeldende|någjeldande|gjeldende|gjeldande)" + END),
        TIL("til(?:\\s+og\\s+med)?" + END + "|[–-]"),
        AND("(?:og|samt)" + END + "|,"),
        NOISE("(?:i|skal|som|følgende|følgjande)" + END),
        ORDINAL(ANY_ORDINAL + END),
        LETTER("[a-zæøå]\\)?" + END),
        STOP("[.;]"),
        /** Tried only after "kapittel" and "avsnitt": elsewhere an I is a word. */
        ROMAN(null);

        private final Pattern pattern;

        Type(String regex) {
            pattern = regex == null
                    ? Pattern.compile("[IVXLC]+(?:\\s?[A-Za-h])?" + END, Pattern.UNICODE_CHARACTER_CLASS)
                    : Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);
        }

        boolean isVerb() {
            return this == TEXT || this == REPEAL || this == RENUMBER || this == OPEN;
        }
    }

    final Type type;
    final String text;

    private Token(Type type, String text) {
        this.type = type;
        this.text = text;
    }

    /** The word "bokstav", for letters that stand without it. */
    static Token bokstav() {
        return new Token(Type.BOKSTAV, "bokstav");
    }

    static List<Token> tokens(String line) {
        List<Token> tokens = new ArrayList<>();
        int at = 0;
        while (at < line.length()) {
            Matcher matcher = null;
            Type found = null;
            if (romanMayFollow(tokens)) {
                matcher = Type.ROMAN.pattern.matcher(line).region(at, line.length());
                found = matcher.lookingAt() ? Type.ROMAN : null;
            }
            for (Type type : Type.values()) {
                if (found != null) {
                    break;
                }
                if (type != Type.ROMAN) {
                    matcher = type.pattern.matcher(line).region(at, line.length());
                    found = matcher.lookingAt() ? type : null;
                }
            }
            if (found == null) {
                throw new NotUnderstood(line.substring(at));
            }
            if (found != Type.SPACE) {
                if (found == Type.NOISE && matcher.group().equals("i") && isLetterI(tokens, line.substring(matcher.end()))) {
                    found = Type.LETTER;
                }
                tokens.add(new Token(found, matcher.group()));
            }
            at = matcher.end();
        }
        return tokens;
    }

    private static final Pattern LETTER_BEFORE = Pattern.compile("bokstav(?:er)?|bokst\\.|litra", Pattern.CASE_INSENSITIVE);
    private static final Pattern GOES_ON_AFTER_LETTER = Pattern.compile(
            "\\s*(?:$|[,.:]|(?:og|til|samt|skal|lyde|blir|vert|oppheves|opphevast|utgår|sløyfes)\\b)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

    /** The i in "bokstav i nr. 2" and "bokstav h, i og j", not the one in "bokstav a i § 5" or "bokstav a og i § 6". */
    private static boolean isLetterI(List<Token> before, String rest) {
        int last = before.size() - 1;
        if (is(before, last, Type.BOKSTAV)) {
            return LETTER_BEFORE.matcher(before.get(last).text).matches();
        }
        if (is(before, last, Type.RENUMBER) || is(before, last, Type.NEW) && is(before, last - 1, Type.RENUMBER)) {
            return GOES_ON_AFTER_LETTER.matcher(rest).lookingAt(); // "bokstav h blir ny i"
        }
        return (is(before, last, Type.AND) || is(before, last, Type.TIL)) && is(before, last - 1, Type.LETTER)
                && GOES_ON_AFTER_LETTER.matcher(rest).lookingAt();
    }

    /** "kapittel II", "kapittel II og III" */
    private static boolean romanMayFollow(List<Token> tokens) {
        int size = tokens.size();
        return is(tokens, size - 1, Type.KAPITTEL) || is(tokens, size - 1, Type.AVSNITT)
                || is(tokens, size - 2, Type.ROMAN) && (is(tokens, size - 1, Type.AND) || is(tokens, size - 1, Type.TIL));
    }

    /** Is there a token of this type at i? */
    static boolean is(List<Token> tokens, int i, Type type) {
        return i >= 0 && i < tokens.size() && tokens.get(i).type == type;
    }

    /** "10 a" gives "10a", "tredje" gives "3", "C)" gives "c". */
    String value() {
        String bare = text.endsWith(")") ? text.substring(0, text.length() - 1) : text;
        if (type == Type.LETTER) {
            return bare.toLowerCase();
        }
        String ordinal = ORDINALS.get(bare.toLowerCase());
        return ordinal != null ? ordinal : bare.replaceAll("\\s+", "").replace('–', '-').replace('‑', '-');
    }
}
