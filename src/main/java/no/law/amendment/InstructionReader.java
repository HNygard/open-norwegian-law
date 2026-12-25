package no.law.amendment;

import no.law.amendment.Operation.Action;
import no.law.amendment.TargetReader.Target;
import no.law.amendment.Token.Type;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reads one instruction in an amending law.
 * <p>
 * "§ 5 annet og nytt tredje ledd skal lyde:" gives "replace § 5/ledd 2" and "insert § 5/ledd 3".
 * <p>
 * Rules only, and every word must be understood: a line with a word or a combination the rules do not
 * know gives nothing. Nothing is guessed.
 */
public class InstructionReader {
    private static final String QUOTED_LIST = Token.QUOTED + "(?:(?:\\s*,\\s*|\\s+og\\s+)" + Token.QUOTED + ")*";
    private static final String WORD = "(?:ordet|orda|ordene|uttrykket|uttrykkene|tallet|betegnelsen|betegnelsene|benevnelsen|benevnelsene|begrepet|begrepene";
    /** "§ 5 annet ledd, «A» erstattes med «B»" and its variants. */
    private static final Pattern WORDS = Pattern.compile("(?:I\\s+)?(?<where>[^«»\"“”]*?)[,\\s]+"
            + "(?:(?:skal|blir|vert|endres|endrast|erstattes|byttes|ut)\\s+)*"
            + "(?:" + WORD + "|(?:til)?visning(?:en|a|ene)?(?:\\s+til)?|henvisning(?:en|ene)?(?:\\s+til)?)\\s+)?"
            + "(?<old>" + QUOTED_LIST + ")\\s+"
            + "(?:(?:endres|endrast|erstattes|erstattast|byttes|bytast|blir|vert|endra|endret|erstatta|erstattet|ut)\\s+)*(?:til|med)\\s+"
            + "(?:henholdsvis\\s+)?(?:" + WORD + ")\\s+)?"
            + "(?<new>" + QUOTED_LIST + ")\\.?", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

    /** "Nytt kapittel V A med nye §§ 19 a til 19 h skal lyde:" The §§ are in the text that follows. */
    /** Words that say nothing about what is changed, as the acts about straffeloven have them: "§ 401 blir § 411 som innleder tredje del og som skal lyde:" */
    private static final Pattern ASIDE = Pattern.compile("^De\\s+delene\\s+av\\s+(?=§)|(?<=§\\s?\\d{1,4})\\s+i\\s+lov\\s+\\d+\\.\\s+\\w+\\s+\\d{4}\\s+nr\\.?\\s*\\d+"
            + "(?:\\s+som\\s+ikke\\s+allerede\\s+er\\s+satt\\s+i\\s+kraft,)?(?=\\s+blir\\s+§)|\\s+som\\s+innleder\\s+\\w+\\s+del\\s+og(?=\\s+som\\s+skal)"
            + "|\\s+plasseres\\s+i\\s+\\w+\\s+del,\\s+og(?=\\s+skal)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);
    private static String withoutParentheses(String line) {
        if (line.contains("«") || line.contains("\"")) {
            return line;
        }
        String out = NUMBER_IN_PARENTHESES.matcher(line).replaceAll("$1 $2. ledd");
        out = LETTER_IN_PARENTHESES.matcher(out).replaceAll("$1 bokstav $2");
        return LETTERS_IN_PARENTHESES.matcher(out).find() ? out.replaceAll("\\(([a-zæøå])\\)", "$1") : out;
    }

    /** "Nåværende bokstav (b), (c) og (d) blir ny (c), (d) og (e)." */
    private static final Pattern LETTERS_IN_PARENTHESES = Pattern.compile("bokstav\\w* \\([a-zæøå]\\)");
    private static final String PROVISION = "(§\\s?\\d+(?:-\\d+)*(?:\\s?[a-z](?!\\w))?)\\s*";
    /** "§ 2-9 (3) skal lyde:", but not "§ 3 (2) første ledd skal lyde:" */
    private static final Pattern NUMBER_IN_PARENTHESES = Pattern.compile(PROVISION + "\\((\\d{1,2})\\)(?!\\s*(?:nytt?\\s+)?" + Token.ANY_ORDINAL + "\\s+ledd)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);
    /** "§ 4-4 (b) skal lyde:" */
    private static final Pattern LETTER_IN_PARENTHESES = Pattern.compile(PROVISION + "\\(([a-zæøå])\\)", Pattern.UNICODE_CHARACTER_CLASS);
    /** The title of the §: "§ 2-1 (Rett til helsehjelp) annet ledd skal lyde:", "§ 2-10 Høyeste engasjement med en enkelt kunde skal lyde:" */
    private static final Pattern TITLE = Pattern.compile("^((?i:ny\\s+)?§\\s?\\d+(?:-\\d+)*(?:\\s?[a-zA-Z](?!\\w))?)\\.?\\s+(?![^()§:]*(?:regel|[Pp]aragraf|[Oo]verskrift|[Tt]ittel))"
            + "(?!(?i:nytt?|nye|nåværende|bokstav|" + Token.ANY_ORDINAL + ")(?!\\w))(\\(\\p{L}{3}[^()§:]*\\)|\\p{Lu}\\p{Ll}{2}[^()§:]*?)[,\\s–-]*(?=\\s(?:(?i:nytt?|nye|nåværende)\\s+)?(?:" + Token.ANY_ORDINAL
            + "\\s*(?:,|og|til|ledd|punktum)(?!\\w)|bokstav|nr\\.|skal\\s+lyde|oppheves|(?:blir|vert)\\s+oppheva))", Pattern.UNICODE_CHARACTER_CLASS);

    /** The title of the § in the line, or null. */
    static String title(String line) {
        Matcher title = TITLE.matcher(line);
        return title.find() ? title.group(2) : null;
    }

    private static final Pattern WITH_PARAGRAPHS = Pattern.compile(
            "^((?:I\\s+)?(?:nytt?\\s+|nåværende\\s+)?(?:kap|avsnitt)[^§]*?)\\s+med\\s+(?:nye?\\s+)?§§?\\s.*?"
                    + "(?=\\s+skal\\s+(?:lyde|lyda)\\s*:?$)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

    /**
     * @param context the place of the line before, for "Nytt annet ledd skal lyde:". Empty when there is none.
     */
    public static Optional<List<Operation>> read(String line, List<Place> context) {
        try {
            String trimmed = ASIDE.matcher(WITH_PARAGRAPHS.matcher(line.trim()).replaceFirst("$1")).replaceAll("");
            trimmed = TITLE.matcher(trimmed).replaceFirst("$1");
            trimmed = withoutParentheses(trimmed);
            Matcher words = WORDS.matcher(trimmed);
            List<Operation> operations = words.matches() ? readWords(words, context) : readClauses(trimmed, context);
            return operations.isEmpty() ? Optional.empty() : Optional.of(operations);
        } catch (NotUnderstood e) {
            return Optional.empty();
        }
    }

    private static List<Operation> readWords(Matcher matcher, List<Place> context) {
        List<String> oldWords = unquote(matcher.group("old"));
        List<String> newWords = unquote(matcher.group("new"));
        if (oldWords.size() != newWords.size()) {
            throw new NotUnderstood(oldWords.size() + " words become " + newWords.size());
        }
        List<Operation> operations = new ArrayList<>();
        for (Target target : TargetReader.read(Token.tokens(matcher.group("where")), context)) {
            for (int i = 0; i < oldWords.size(); i++) {
                operations.add(Operation.replaceWords(target.place, oldWords.get(i), newWords.get(i)));
            }
        }
        return operations;
    }

    private static List<String> unquote(String list) {
        List<String> words = new ArrayList<>();
        Matcher matcher = Pattern.compile(Token.QUOTED).matcher(list);
        while (matcher.find()) {
            words.add(matcher.group().substring(1, matcher.group().length() - 1));
        }
        return words;
    }

    private static List<Operation> readClauses(String line, List<Place> context) {
        List<Operation> operations = new ArrayList<>();
        List<List<Place>> moved = null;
        for (Clause clause : clauses(verbLast(Token.tokens(line)))) {
            if (moved != null && clause.verb == Type.TEXT
                    && clause.before.stream().allMatch(t -> t.type == Type.AND || t.type == Type.NOISE)) {
                moved.forEach(to -> operations.add(Operation.of(Action.REPLACE, to))); // "... blir § 8 og skal lyde:"
                continue;
            }
            List<Target> targets = TargetReader.read(clause.before, context);
            context = targets.get(targets.size() - 1).place;
            switch (clause.verb) {
                case TEXT:
                    targets.forEach(t -> operations.add(Operation.of(t.isNew ? Action.INSERT : Action.REPLACE, t.place)));
                    break;
                case REPEAL:
                    targets.forEach(t -> operations.add(Operation.of(Action.REPEAL, t.place)));
                    break;
                case OPEN:
                    if (targets.size() != 1) {
                        throw new NotUnderstood("changes in several places");
                    }
                    operations.add(Operation.of(Action.CONTEXT, targets.get(0).place));
                    break;
                default:
                    moved = readMoves(targets, clause.after, context);
                    for (int i = 0; i < targets.size(); i++) {
                        operations.add(Operation.renumber(targets.get(i).place, moved.get(i)));
                    }
            }
        }
        return operations;
    }

    /** The right side of "annet ledd blir tredje ledd". */
    private static List<List<Place>> readMoves(List<Target> from, List<Token> tokens, List<Place> context) {
        if (Token.is(tokens, 0, Type.RESPECTIVELY)
                || Token.is(tokens, 0, Type.TIL) && tokens.get(0).text.equalsIgnoreCase("til")) {
            if (from.stream().map(t -> t.place.subList(0, t.place.size() - 1)).distinct().count() > 1) {
                throw new NotUnderstood("different parents for a move");
            }
            tokens = tokens.subList(1, tokens.size());
        }
        int letter = Token.is(tokens, 0, Type.NEW) ? 1 : 0;
        if (Token.is(tokens, letter, Type.LETTER) && from.stream().allMatch(t -> last(t.place).kind == Place.Kind.BOKSTAV)) {
            tokens = new ArrayList<>(tokens);
            tokens.add(letter, Token.bokstav()); // "bokstav g og h blir f og g"
        }
        int end = Token.is(tokens, tokens.size() - 1, Type.AND) ? tokens.size() - 1 : tokens.size();
        List<List<Place>> to = TargetReader.read(tokens.subList(0, end), context).stream()
                .map(t -> t.place).collect(Collectors.toList());
        if (from.size() != to.size()) {
            throw new NotUnderstood(from.size() + " places become " + to.size());
        }
        for (int i = 0; i < to.size(); i++) {
            Place.Kind kind = last(from.get(i).place).kind;
            if (kind != last(to.get(i)).kind || kind.isWithoutValue()) {
                throw new NotUnderstood("moves to another kind of place");
            }
        }
        return to;
    }

    private static Place last(List<Place> place) {
        return place.get(place.size() - 1);
    }

    /** "oppheves § 30 nr. 8." says the same as "§ 30 nr. 8 oppheves". */
    private static List<Token> verbLast(List<Token> tokens) {
        if (!Token.is(tokens, 0, Type.REPEAL) || tokens.stream().skip(1).anyMatch(t -> t.type.isVerb())) {
            return tokens;
        }
        int end = Token.is(tokens, tokens.size() - 1, Type.STOP) ? tokens.size() - 1 : tokens.size();
        List<Token> out = new ArrayList<>(tokens.subList(1, end));
        out.add(tokens.get(0));
        return out;
    }

    private static final class Clause {
        final List<Token> before = new ArrayList<>();
        Type verb;
        final List<Token> after = new ArrayList<>();
    }

    /** One for each verb in the line. */
    private static List<Clause> clauses(List<Token> tokens) {
        List<Clause> clauses = new ArrayList<>();
        int at = 0;
        while (at < tokens.size()) {
            Clause clause = new Clause();
            while (at < tokens.size() && !tokens.get(at).type.isVerb()) {
                clause.before.add(tokens.get(at++));
            }
            if (at == tokens.size()) {
                if (clause.before.stream().anyMatch(t -> t.type != Type.STOP)) {
                    throw new NotUnderstood("no verb");
                }
                break;
            }
            clause.verb = tokens.get(at++).type;
            while (clause.verb == Type.RENUMBER && at < tokens.size()
                    && !tokens.get(at).type.isVerb() && !endsClause(tokens, at)) {
                clause.after.add(tokens.get(at++));
            }
            while (at < tokens.size() && (tokens.get(at).type == Type.STOP || tokens.get(at).text.equals(":"))) {
                at++;
            }
            clauses.add(clause);
        }
        return clauses;
    }

    /** A full stop that ends the clause, not the one in "2. ledd". */
    private static boolean endsClause(List<Token> tokens, int at) {
        return Token.is(tokens, at, Type.STOP)
                && !Token.is(tokens, at + 1, Type.LEDD) && !Token.is(tokens, at + 1, Type.PUNKTUM);
    }
}
