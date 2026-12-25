package no.law.amendment;

import no.law.amendment.Announcement.InForce;
import no.law.amendment.Announcement.Unknown;
import no.law.amendment.Operation.Action;
import no.law.amendment.Place.Kind;
import no.law.text.Block;
import no.law.text.LawIds;
import no.law.text.LawPage;
import no.law.text.Provision;
import no.law.text.Sentences;
import no.law.text.Unit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reads an announced law and gives what it changes in other laws: which law, which place, which text, and when.
 * <p>
 * Rules only. A line that looks like an instruction and is not fully understood, or whose text does not fit its
 * places, goes to {@link Announcement#unknown} with the reason.
 * <p>
 * Newer pages also have Lovdata's machine-readable targets. They are not used: older pages lack them, and they are
 * what the rules can be compared with.
 */
public class AnnouncementReader {
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS;

    private static Pattern pattern(String regex) {
        return Pattern.compile(regex, FLAGS);
    }

    private static final String INSTRUCTION = "\\b(?:skal lyde|skal lyda|skal heite|skal ha følgende|oppheves|vert oppheva|blir oppheva"
            + "|(?:blir|vert) .{0,60}sletta|slettast|opphevast|utgår|går ut|endres|endrast|vert endra|blir endra|tilføyes|tilføyast|blir ny|vert ny|erstattes|føyes|samles i nytt)\\b";
    private static final Pattern LIKE_INSTRUCTION = pattern(INSTRUCTION + "|\\blyd[ea]\\b.{0,20}:$");
    private static final Pattern STARTS_LIKE_INSTRUCTION = Pattern.compile("^(?:I\\s|§|Ny|Nå|Gjeld|No|Tidl|Kap|Overskr|Endring)");
    private static final Pattern MOVE = pattern("^(?:§[^.]{1,60})?(?:nåværende|noverande|nåverende|noværande|någjeldende|någjeldande|gjeldende"
            + "|(?:tidligere|tidlegare)(?=\\s+(?:§|nr|bokstav|kap|" + Token.ANY_ORDINAL + ")))"
            + "\\s.{2,200}\\s(?:blir|vert|flytt\\w+)\\s"
            + "|^I\\s+(?:ny\\w*\\s+)?(?:del|avsnitt)\\s+\\w+\\s+(?:blir|vert)\\s");
    /** "I ny del 8 blir nåværende kapittel 15 til 17 nytt kapittel 19 til 21." */
    private static final Pattern CHAPTER_MOVE = pattern("^(?!.*(?:«|§|\\bledd\\b|innh[oa]ld|strekpunkt|overskrift|avsnitt|\\bnr\\b))(?=.*\\b(?:blir|vert|flytt\\w+)\\b)"
            + ".*\\bkap(?:ittel|itla)?\\b.*\\bkap(?:ittel|itla)?\\b");
    /** "1. ", "a) " in front of a line. */
    private static final Pattern NUMBERED = pattern("^\\s*(?:(?:\\(?\\d{1,3}[.)]|[a-zæøå]\\))\\s+|(?:\\d{1,3}|[IVXL]+\\.?)\\s+(?-i:(?=Lov))(?=Lov\\s+(?:av\\s+)?\\d))");
    private static final String FOLLOWING = "(?:følgende|følge(?:ne)?|følgjande|føljande|fylgjande|følgande|disse|desse|denne|slike?)";
    private static final String CHANGES = "(?:endr?ing\\w*|forandring\\w*|føresegn\\w*|bestemmelse\\w*|paragraf\\w*|regl\\w*)";
    private static final String PART_OF_ACT = "(?:lovens?\\s+)?(?:(?:del|avsnitt|kapittel)\\s+(?:[IVXL]+|\\d+)(?!\\w)|endring(?:en|a|ene|ane)(?!\\w)|overgangsregl\\w+)";
    /** "... gjøres følgende endringer:" */
    private static final Pattern OPENING = pattern(
            "(?:(?:gjøres|gjerast|gjer\\s+ein|(?:blir|vert)\\s+(?:det\\s+)?(?:elles\\s+)?gjort|foretas|skal)\\s+(?:det\\s+)?(?:\\w+\\s+|i\\s+" + PART_OF_ACT + "\\s+(?:om\\s[^:]{1,150}?\\s)?)?"
                    + FOLLOWING + "(?:\\s+" + CHANGES + ")?(?:\\s+(?:lyde|lyda|gjøres|gjerast))?(?:\\s+slik)?"
                    + "|(?:blir|vert)\\s+det\\s+" + FOLLOWING + "\\s+" + CHANGES + "|skal(?=$)"
                    + "|(?:blir|vert)\\s+" + FOLLOWING + "\\s+" + CHANGES + "\\s+gjor(?:t|d|de)"
                    + "|(?:endres|endrast|(?:blir|vert)\\s+endr(?:a|e|et))\\s+(?:slik(?:\\s+at)?|som\\s+følg\\w+)"
                    + "|endrast(?=:))(?:\\s+(?:i|under)\\s+" + PART_OF_ACT + "[^§:]{0,150}(?=:))?(?:\\s+som\\s+trer\\s+i\\s+kraft\\s[^.:§]+)?\\s*[:.]?\\s*$");
    /** "... gjøres følgende endringer i" and then the law */
    private static final Pattern OPENING_BEFORE_LAW = pattern("(?:følgende|følgjande|følgande|disse|desse|denne|slike?)\\s+endring\\w*\\s+"
            + "(?:(?:blir\\s+|vert\\s+)?gjort\\s+)?i\\s+(?=lov\\s)");
    /** "I nr. 34 gjøres følgende endringer i endringene i lov ...:" */
    private static final Pattern CHANGES_OF_CHANGES = pattern("^I\\s+nr\\.?\\s+\\d+\\s+gjøres\\s+(?:det\\s+)?følgende\\s+endringer\\s+i\\s+endringene\\s+i\\s+(?=lov\\s)");
    private static final Pattern LISTS_PROVISIONS = pattern("lyd[ea]|føresegn|bestemmelse|paragraf");
    private static final Pattern REPEALED = pattern("(?<!\\w)(?:oppheves|opphevast|opph[ae]ves|(?:blir|vert|er)\\s+(?:\\w+\\s+)?opphev[ae]t?)(?!\\w)");
    private static final Pattern OTHER_LAWS_CHANGE = pattern("\\b(?:endring\\w*|endres|endrast)\\b.*:\\s*$");
    private static final Pattern NAMES_A_PLACE = pattern("§|^(?:Nytt?|Nye|Kap|Overskrift)");
    /** "§ 2-1 nytt fjerde ledd:" */
    private static final Pattern ONLY_A_PLACE = pattern("^§[^:.]{1,80}:$");
    /** "I lov ... oppheves følgende bestemmelser:" and then a list */
    private static final Pattern REPEALED_PROVISIONS = pattern("^I\\s+(lov\\s.*)\\soppheves\\s+følgende\\s+(?:bestemmelser|paragrafer)\\s*:$");
    private static final Pattern LIST_ITEM_END = pattern("(?:\\s|,|\\.|;|\\sog)+$");
    private static final Pattern ITEM_NUMBER = pattern("^\\s*\\(?(\\d{1,3})[.)]");
    /** "I lov 15. juni 2001 nr. 62 om endringer i domstolloven" */
    private static final Pattern ABOUT_CHANGES = pattern("^\\s+om\\s+endring");
    private static final Pattern NOT_THE_LAW_ITSELF = pattern("(?:endring\\w*|tillegg|opphevelse\\w*|oppheving\\w*|gjennomføring\\w*)\\s+(?:i|av|til)\\s+$"
            + "|vedtatt\\s+(?:ved|i)\\s+$");
    private static final Pattern OTHER_THAN_LAWS = pattern("(?:forskrift|vedtak|tillatelse)\\w*\\s+(?:gitt|fastsatt|som)");
    /** "oppheves kapittel 5 i lov ...", "I lov ... oppheves del II" */
    private static final Pattern PART_REPEALED = pattern("\\boppheves\\s+(?:i\\s+)?(?:\\w+\\s+)?(?:kapittel|kap|avsnitt|del|nr|ledd|punktum)(?!\\w)"
            + "|\\boppheves\\s+i\\s+avsnitt\\b");
    /** "Fjerde ledd vedtatt ved lov 6. juni 2003 nr. 39 oppheves." */
    private static final Pattern ADDED_BY_LAW = pattern("\\bvedtatt\\s+(?:ved|i)\\s+lov\\b");
    private static final Pattern REPEALED_LIST = pattern("^(?:Følgende|Følgjande|Disse|Desse)\\s+lov(?:er|ar|bestemmelser)\\b");
    private static final Pattern THIS_LAW_REPEALED = Pattern.compile("^(?:Loven|Lova)\\s+(?:oppheves|(?:blir|vert)\\s+opph[ae]v[ae]t?)\\.?$");
    private static final Pattern LAW_BY_NAME = pattern("^(?:I\\s+)?((?:[\\w-]+\\s+){0,4}?[\\w-]*(?:loven|lova))"
            + "(?=\\s+(?:§|skal|gjøres|gjerast|blir|vert|kap))");
    /** "Overgangsregler til skatteloven § 10-21" stand outside the § they are about. */
    private static final Pattern TRANSITIONAL_RULE = pattern("^(?:[IVXL]+\\.?\\s+)?overgangsreg(?:el|l)");
    /** "Endringen" and on the next line "«Nåværende § 12-14 blir § 12-18 og skal lyde:" */
    private static final Pattern ONLY_THE_CHANGE = Pattern.compile("Endring(?:en|a|ene|ane)");
    /** " om ligningsforvaltning (ligningsloven)" after the date and number of the law */
    private static final Pattern NAME_AFTER_LAW = pattern("^\\s+(?:(?!\\bendring|\\blov\\s)[^()§:]){3,250}\\(([\\w-]*(?:loven|lova))\\)");
    private static final Pattern INSTRUCTION_START = pattern("(?<!\\w)(?:skal|oppheves|kapittel|nytt?|nye)(?!\\w)|§+");
    private static final Pattern SENTENCE = Pattern.compile("[a-zæøå]\\.\\s+[A-ZÆØÅ]");
    private static final Pattern TEXT_ON_SAME_LINE = Pattern.compile("^(.{3,200}?(?<!\\w)(?:lyde|lyda)(?:\\s+slik)?\\s*:)\\s+(\\S.*)$",
            Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern PROVISION_HEADER = Pattern.compile("^§\\s*(\\d[\\d-]*(?:\\s?[a-zæøå](?!\\w))?)\\.?\\s+([A-ZÆØÅ(].*)$",
            Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern CHAPTER_HEADING = Pattern.compile(
            "(?iu)kap(?:ittel|itel|[.]?)\\s+(?:[0-9]+[a-zæøå]?|[ivxlc]+)[.]?\\s+.+");
    private static final Pattern SAYS_SOMETHING = pattern("(?<!\\w)(?:gjelder|gjeld|får|kommer|kjem|skal|kan|er)(?!\\w)");
    /** "Overskriften til kapittel IV skal lyde:" */
    private static final Pattern HEADING_FOLLOWS = pattern("(?:overskrift|tittel).*\\blyd[ea](?:\\s+slik)?\\s*:?$");
    /** "Etter kapittel 10 skal del 4 til 6 lyde:" */
    private static final Pattern CHAPTERS_FOLLOW = pattern("\\b(?:kap\\w*|del|avsnitt)(?!\\w).*\\blyd[ea]\\s*:?$");
    private static final Pattern HEADING_NUMBER = pattern("^kap\\S*\\s+(\\S+?)\\.?(?:\\s|$)");
    private static final Pattern PART_NUMBER = Pattern.compile("^[IVXL]+\\b");
    private static final Pattern NAMED_PART = Pattern.compile("^[IVXL]+\\b\\W*\\w");
    private static final Pattern ENDS_OWN_PROVISION = Pattern.compile("[IVXL]*\\.?|(?i:rettelser?)\\b.*");

    private static final Pattern IN_FORCE = pattern("\\b(?:tre[r]?|sett?es|tek|tar|ta)\\b.{0,60}?\\b(?:i\\s+kraft|til\\s+å\\s+gjelde?)"
            + "|\\b(?:gjelder|gjeld)\\s+(?:fra|frå|straks)");
    private static final Pattern IN_FORCE_START = pattern("^(?:Loven|Lova|Denne\\s+lov(?:en|a)?|Endrings?lov(?:en|a)"
            + "|Endring(?:en|a|ene|ane)|Del|Resten|For\\s+øvrig)\\b");
    private static final Pattern IN_FORCE_PARTS = Pattern.compile(
            "\\b(?:under|i\\s+del|del|avsnitt|romertall)\\s+([IVXL]+(?:(?:\\s*,\\s*|\\s+og\\s+)[IVXL]+)*)(?!\\w)", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern IN_FORCE_PARTLY = pattern("§|kapit|med\\s+unntak|med\\s+mindre|for\\s+øvrig|resten|med\\s+virkning\\s+(?!fra)");
    private static final Pattern DECIDED_BY = Pattern.compile("\\b(Kongen|departementet)\\s+(?:bestemme|fastset|fastsett|avgjer)");
    private static final Pattern AT_ONCE = Pattern.compile("\\b(?:straks|med\\s+en\\s+gang|med\\s+ein\\s+gong)\\b");

    private static final Pattern INSIDE_PROVISION = pattern("\\b(?:ledd|punktum|bokstav|nr|strekpunkt|overskrift)");
    private static final Pattern OUTSIDE_PROVISION = pattern("\\b(?:kap|avsnitt|del|vedlegg|tillegg)");

    private enum Listing {
        NONE,
        /** Whole §§ follow. */
        PROVISIONS,
        /** Laws that are repealed follow. */
        REPEALED_LAWS
    }

    /** An instruction, and the text that follows it. */
    private static final class Open {
        final String part;
        final String lawId;
        final String line;
        final List<Operation> operations;
        final boolean listed;
        final List<Block> blocks = new ArrayList<>();
        NamedProvisions provisions;
        List<Place> madeIn;
        String why;

        Open(String part, String lawId, String line, List<Operation> operations, boolean listed, String why) {
            this.part = part;
            this.lawId = lawId;
            this.line = line;
            this.operations = operations;
            this.listed = listed;
            this.why = why;
        }

        boolean wantsText() {
            return why != null || operations.stream().anyMatch(o -> o.action == Action.REPLACE || o.action == Action.INSERT);
        }

        boolean isAbout(Kind... kinds) {
            return operations.stream().anyMatch(o -> Arrays.asList(kinds).contains(last(o.place).kind));
        }
    }

    /** "Nye kapitler 21 til 31 plasseres i annen del, og skal lyde:" */
    private static final Pattern PLACED_IN_PART = Pattern.compile("(?iu)\\bplasseres i (\\w+ del)\\b");
    /** "§ 101 i lov 20. mai 2005 nr. 28 blir § 401, og skal lyde slik:" */
    private static final Pattern MOVES_FROM_LAW = Pattern.compile("(?iu)^(?:de delene av )?§ ?\\d+ i lov [^§]* blir § ?\\d+");
    private static final Pattern MOVE_OF_PROVISION = Pattern.compile("^Nåværende § ?(\\d{1,4}) blir § ?(\\d{1,4}) ");
    /** "I straffeloven 2005 tredje del gjøres følgende endringer:" */
    private static final Pattern OPENS_UNKNOWN_LAW = Pattern.compile("(?iu)I [^.:]*lov(?:en|a)?\\b[^.:]* gjøres følgende endring(?:er)?:");
    /** "Annen del skal lyde:", with its chapters after it. */
    private static final Pattern WHOLE_PART = Pattern.compile("(?iu)\\p{L}+ del skal lyde:");

    private final Announcement out;
    private final Map<String, String> lawNames;
    /** "ligningsloven" to the laws this act calls that */
    private final Map<String, Set<String>> namedHere = new HashMap<>();
    /** The law every part is about, unless the part names another. */
    private String onlyLaw;
    private String lawId;
    /** In a § of the announced law that changes another law: a heading there is a heading in that law. */
    private boolean inOwnProvision;
    /** The instruction whose text is a § with changes of other laws in it. */
    private Open movedToOwnProvision;
    /** The § of the act itself that we are in, and the number in it: "§ 44/nr 1" */
    private List<Place> madeIn = Collections.emptyList();
    /** In a part about an act that changes laws. The names of those laws are headings in it. */
    private boolean inAmendingAct;
    private String part;
    private List<Place> context = Collections.emptyList();
    /** The §§ of the line before, also when it was not understood. */
    private NamedProvisions lastNamed = new NamedProvisions();
    private Listing listing = Listing.NONE;
    private Open open;

    private AnnouncementReader(Announcement out, Map<String, String> lawNames) {
        this.out = out;
        this.lawNames = lawNames;
        this.onlyLaw = onlyLaw(out);
        this.lawId = onlyLaw;
    }

    /**
     * @param lawId    the announced law, "LOV-1999-12-10-83"
     * @param lawNames "straffeloven" to "LOV-2005-05-20-28", for the laws an announcement calls by name only
     */
    public static Announcement read(LawPage page, String lawId, Map<String, String> lawNames) {
        AnnouncementReader reader = new AnnouncementReader(new Announcement(lawId, page.getTitle(), page.getChangedLaws()), lawNames);
        List<Block> blocks = withLawNamesApart(page.blocks(AnnouncementReader::changesLaw));
        reader.readNamesOfLaws(blocks);
        for (int i = 0; i < blocks.size(); i++) {
            int end = reader.inlineChapter(blocks, i);
            end = end == i ? reader.wordsInFollowingPlaces(blocks, i) : end;
            if (end == i) reader.readBlock(blocks.get(i), nextIsQuotedProvision(blocks, i));
            i = end;
        }
        reader.close();
        return reader.out;
    }

    /** "lov 13. juni 1980 nr. 24 om ligningsforvaltning (ligningsloven)" anywhere in the act */
    private void readNamesOfLaws(List<Block> blocks) {
        for (Block block : blocks) {
            String text = block.type == Block.Type.PART ? block.name : block.type == Block.Type.TEXT ? oneLine(block.unit.allText()) : "";
            Matcher law = LawIds.LAW.matcher(text);
            while (law.find()) {
                Matcher name = NAME_AFTER_LAW.matcher(text.substring(law.end()));
                if (name.find()) {
                    namedHere.computeIfAbsent(sameSpelling(name.group(1)), n -> new HashSet<>()).add(LawIds.id(law));
                }
            }
        }
    }

    private static String sameSpelling(String name) {
        return name.toLowerCase().replaceFirst("lova$", "loven").replace("likning", "ligning").replace("meirverdi", "merverdi");
    }

    /** Null when the act has not said which law that is, or has two of them. */
    private String lawNamed(String name) {
        Set<String> ids = namedHere.getOrDefault(sameSpelling(name), Collections.emptySet());
        if (inAmendingAct || ids.contains(lawId)) {
            return lawId;
        }
        return ids.size() == 1 ? ids.iterator().next() : lawNames.get(name);
    }

    /**
     * The pages have the numbered names of the laws in lists of one: "2. Lov av 4. februar 1960 nr. 2 om borettslag". In front of a change such a
     * name is a line of its own, and not the end of the text before it.
     */
    private static List<Block> withLawNamesApart(List<Block> blocks) {
        List<Block> out = new ArrayList<>();
        for (int i = 0; i < blocks.size(); i++) {
            Block block = blocks.get(i);
            Unit last = lastUnit(block);
            Unit name = last != null && i + 1 < blocks.size() && isChangeWithoutLaw(blocks.get(i + 1)) ? lawNameAtTheEnd(last) : null;
            if (name == null) {
                out.add(block);
                continue;
            }
            Block rest = block.type == Block.Type.PROVISION ? Block.provision(block.provision.copy()) : Block.text(block.unit.copy(), block.lawText);
            removeLastItem(lastUnit(rest));
            if (block.type == Block.Type.PROVISION || !rest.text().isEmpty() || !rest.items().isEmpty()) {
                out.add(rest);
            }
            out.add(Block.text(new Unit(name.text), true));
        }
        return out;
    }

    private static Unit lastUnit(Block block) {
        if (block.type == Block.Type.PROVISION) {
            List<Unit> ledd = block.provision.ledd;
            return ledd.isEmpty() ? null : ledd.get(ledd.size() - 1);
        }
        return block.type == Block.Type.TEXT ? block.unit : null;
    }

    private static boolean isChangeWithoutLaw(Block block) {
        String text = block.type == Block.Type.TEXT && !block.lawText ? oneLine(block.text()) : "";
        return NAMES_A_PLACE.matcher(text).find() && (LIKE_INSTRUCTION.matcher(text).find() || ONLY_A_PLACE.matcher(text).find()) && findLaw(text) == null;
    }

    /** Null when there is none, or when it is one of the laws in a list of laws, or of what the text before the list is about. */
    private static Unit lawNameAtTheEnd(Unit unit) {
        if (unit.items.isEmpty() || unit.after != null) {
            return null;
        }
        Unit last = unit.items.get(unit.items.size() - 1);
        if (last.hasMore()) {
            return lawNameAtTheEnd(last);
        }
        boolean isInList = unit.items.size() > 1 && startsWithLaw(unit.items.get(unit.items.size() - 2).text) != null
                || unit.items.size() == 1 && unit.text.trim().endsWith(":") && !OTHER_LAWS_CHANGE.matcher(unit.text).find();
        return !isInList && startsWithLaw(last.text) != null && !SAYS_SOMETHING.matcher(last.text).find() ? last : null;
    }

    private static void removeLastItem(Unit unit) {
        Unit last = unit.items.get(unit.items.size() - 1);
        if (last.hasMore()) {
            removeLastItem(last);
        } else {
            unit.items.remove(last);
        }
    }

    /** The one law an amending law is about, for lines that do not say which. */
    private static String onlyLaw(Announcement announcement) {
        Set<String> named = new HashSet<>();
        Matcher law = LawIds.LAW.matcher(announcement.title);
        while (law.find()) {
            named.add(LawIds.id(law));
        }
        if (named.size() == 1 && announcement.title.toLowerCase().contains("endring")) {
            return named.iterator().next();
        }
        List<String> listed = announcement.changedLaws.stream().filter(id -> id.startsWith("LOV-")).collect(Collectors.toList());
        return listed.size() == 1 ? listed.get(0) : null;
    }

    /** "I lov 5. mai 1999 nr. 1 ... :" and the like: a law named, and something done to it. */
    private static boolean changesLaw(String text) {
        String line = oneLine(text);
        line = line.length() > 500 ? line.substring(0, 500) : line;
        if (OPENING_BEFORE_LAW.matcher(line).find()) {
            return true;
        }
        Matcher law = findLaw(line);
        return law != null && law.start() < 60
                && (OPENING.matcher(line).find() || text.length() < 500 && LIKE_INSTRUCTION.matcher(line).find());
    }

    private static Matcher findLaw(String text) {
        Matcher law = LawIds.LAW.matcher(text);
        if (law.find()) {
            return law;
        }
        law = LawIds.LAW_WITH_NAME.matcher(text);
        return law.find() ? law : null;
    }

    /** A law named first in the text. */
    private static Matcher startsWithLaw(String text) {
        for (Pattern pattern : new Pattern[]{LawIds.LAW, LawIds.LAW_WITH_NAME, LawIds.LAW_WITH_DATE_LAST}) {
            Matcher law = pattern.matcher(text);
            if (law.lookingAt()) {
                return law;
            }
        }
        return null;
    }

    private static String oneLine(String text) {
        return text.replaceAll("\\s+", " ").trim();
    }

    private static String withoutNumber(String text) {
        return NUMBERED.matcher(text).replaceFirst("");
    }

    private static Place last(List<Place> place) {
        return place.get(place.size() - 1);
    }

    private static List<Operation> operations(String line, List<Place> context) {
        return InstructionReader.read(line, context).orElse(Collections.emptyList());
    }

    // ---- The open instruction

    private void start(String line, List<Operation> operations, boolean listed, String why) {
        close();
        open = new Open(part, lawId, line, operations, listed, why);
        open.provisions = provisionsOf(line, operations);
        open.madeIn = madeIn;
        lastNamed = open.provisions;
        Operation last = operations.isEmpty() ? null : operations.get(operations.size() - 1);
        context = last == null ? Collections.emptyList() : last.to != null ? last.to : last.place;
    }

    private NamedProvisions provisionsOf(String line, List<Operation> operations) {
        if (TRANSITIONAL_RULE.matcher(line).find()) {
            return new NamedProvisions();
        }
        NamedProvisions named = NamedProvisions.in(line);
        for (Operation operation : operations) {
            operation.provisions().forEach(named::add);
        }
        boolean goesOn = named.isEmpty() && INSIDE_PROVISION.matcher(line).find() && !OUTSIDE_PROVISION.matcher(line).find();
        return goesOn ? lastNamed : named;
    }

    private void startUnknown(String line, String why) {
        start(line, Collections.emptyList(), false, why);
    }

    private void close() {
        Open done = open;
        open = null;
        if (done == null) {
            return;
        }
        Matcher inPart = PLACED_IN_PART.matcher(done.line);
        if (inPart.find()) {
            done.blocks.add(0, Block.heading(new Unit(inPart.group(1))));
        }
        List<Operation> operations = done.operations;
        if (done.why != null && WHOLE_PART.matcher(done.line).matches() && !NewTexts.chaptersOfPart(done.line, done.blocks).isEmpty()) {
            operations = NewTexts.chaptersOfPart(done.line, done.blocks).stream()
                    .map(c -> Operation.of(Action.INSERT, Collections.singletonList(new Place(Kind.KAPITTEL, c)))).collect(Collectors.toList());
            done.why = null;
        }
        List<Amendment> amendments = operations.stream().filter(o -> o.action != Action.CONTEXT)
                .map(o -> new Amendment(done.part, done.lawId, o, done.line, done.listed, done.madeIn)).collect(Collectors.toList());
        List<Amendment> wanting = amendments.stream().filter(Amendment::hasNewText).collect(Collectors.toList());
        if (done.why == null && done.lawId == null) {
            done.why = "which law?";
        }
        if (done.why == null && !wanting.isEmpty()) {
            try {
                NewTexts.assign(wanting, done.blocks);
            } catch (NotUnderstood e) {
                done.why = e.getMessage();
            }
        }
        if (done.why == null) {
            out.amendments.addAll(amendments);
        } else {
            if (CHAPTER_MOVE.matcher(done.line).find()) {
                done.provisions.addChapters(done.line);
            }
            done.blocks.stream().filter(b -> b.type == Block.Type.PROVISION).forEach(b -> done.provisions.add(b.provision.number()));
            out.unknown.add(new Unknown(done.part, done.lawId, done.line, done.why, done.blocks.stream()
                    .map(b -> b.type == Block.Type.PROVISION ? b.provision.toString() : b.unit.allText()).collect(Collectors.joining("\n")), done.provisions));
        }
    }

    /** An instruction waits for its first text. */
    private boolean awaitsText() {
        return open != null && open.blocks.isEmpty() && open.wantsText();
    }

    private boolean takesText() {
        return open != null && (!open.blocks.isEmpty() || awaitsText());
    }

    // ---- The blocks of the page

    private static final Pattern NEW_CHAPTER = Pattern.compile("^Nytt kapittel (\\d+[a-z])\\. [^:]+$");

    /** An inline heading followed by a complete sequence of quoted sections up to the next part. */
    private int inlineChapter(List<Block> blocks, int at) {
        Block first = blocks.get(at);
        if (lawId == null || first.lawText || first.type != Block.Type.TEXT) return at;
        Matcher heading = NEW_CHAPTER.matcher(first.text());
        if (!heading.matches()) return at;
        String number = heading.group(1);
        List<Block> chapter = new ArrayList<>();
        chapter.add(Block.heading(new Unit(first.text().substring("Nytt ".length()))));
        int next = 1;
        for (int i = at + 1; i < blocks.size(); i++) {
            Block block = blocks.get(i);
            if (block.type == Block.Type.PROVISION && !block.provision.ledd.isEmpty()
                    && block.provision.number().equals(number + "-" + next)) {
                chapter.add(block);
                next++;
            } else if (block.type == Block.Type.PART && next > 1
                    && chapter.get(chapter.size() - 1).type == Block.Type.PROVISION) {
                if (block.name.matches("[IVXL]+\\.?")) {
                    Operation insert = Operation.of(Action.INSERT, Collections.singletonList(new Place(Kind.KAPITTEL, number)));
                    start(first.text(), Collections.singletonList(insert), false, null);
                    open.blocks.addAll(chapter);
                    close();
                    return i - 1;
                }
                if (!block.name.matches("[IVXL]+\\. .+")) return at;
                chapter.add(Block.heading(new Unit(block.name)));
            } else {
                return at;
            }
        }
        return at;
    }

    private static final Pattern FOLLOWING_PLACES = pattern("^(?:(?:I|På)\\s+)?(?:følgende|følgjande)\\s+(?:bestemmelser?|paragraf[ae]r|føresegne?r|steder|stader)"
            + "\\s+(?<words>[^§:]*[«\"][^§:]*)(?::\\s*(?<places>§.*)?)?$");
    private static final Pattern MORE_THAN_A_PLACE = pattern("[«\":]|\\b(?:skal|blir|vert|oppheves|lyde|lyda)\\b");
    private static final Pattern PLACE_COUNT = pattern("\\s*\\(\\w+\\s+(?:steder|stader)\\)");

    /** "I følgende bestemmelser endres «x» til «y»:" and the places, each with its own §. Gives the last block it read. */
    private int wordsInFollowingPlaces(List<Block> blocks, int at) {
        Matcher line = blocks.get(at).type == Block.Type.TEXT ? FOLLOWING_PLACES.matcher(oneLine(blocks.get(at).text())) : null;
        if (line == null || !line.matches()) {
            return at;
        }
        List<String> places = new ArrayList<>();
        int last = at;
        if (line.group("places") != null) {
            places.add(line.group("places"));
        } else {
            while (last + 1 < blocks.size() && isListOfPlaces(blocks.get(last + 1))) {
                linesOf(blocks.get(++last)).forEach(places::add);
            }
        }
        if (places.isEmpty()) {
            return at;
        }
        String head = line.group().substring(0, line.end("words"));
        for (String place : String.join(" ", places).split("(?=(?<!§)§)")) {
            String bare = PLACE_COUNT.matcher(place).replaceAll("").replaceAll("(?:[\\s,.;]|(?<=\\s)(?:og|samt)(?=\\s*$))+$", "");
            List<Operation> operations = bare.isEmpty() ? Collections.emptyList() : operations("I " + bare + " " + line.group("words"), Collections.emptyList());
            start(head + ": " + bare, operations, false, operations.isEmpty() ? "not understood" : null);
        }
        close();
        return last;
    }

    private static List<String> linesOf(Block block) {
        return block.text().isEmpty() ? block.items().stream().map(i -> oneLine(i.text)).collect(Collectors.toList())
                : Collections.singletonList(oneLine(block.text()));
    }

    private static boolean isListOfPlaces(Block block) {
        return block.type == Block.Type.TEXT && !linesOf(block).isEmpty()
                && linesOf(block).stream().allMatch(l -> l.startsWith("§") && !MORE_THAN_A_PLACE.matcher(l).find());
    }

    /** After "II. Fond" in a quoted chapter. After "II" in the act comes a line that says what is changed. */
    private static boolean nextIsQuotedProvision(List<Block> blocks, int at) {
        int next = at + 1;
        while (next < blocks.size() && (blocks.get(next).type == Block.Type.PART || blocks.get(next).type == Block.Type.HEADING)) {
            next++;
        }
        return next < blocks.size() && blocks.get(next).type == Block.Type.PROVISION;
    }

    private void readBlock(Block block, boolean beforeProvision) {
        switch (block.type) {
            case PART:
                readPart(block.name, beforeProvision);
                break;
            case OWN_PROVISION:
                Place place = new Place(Kind.PARAGRAF, Provision.number(block.name));
                if (awaitsText() && open.operations.stream().anyMatch(o -> o.place.equals(Collections.singletonList(place)))) { // "§ 401 blir § 411 og skal lyde:"
                    open.blocks.add(Block.provision(block.provision));
                    movedToOwnProvision = open;
                } else {
                    close();
                    movedToOwnProvision = null;
                }
                out.newLaw = true;
                inOwnProvision = true;
                madeIn = Collections.singletonList(new Place(Kind.PARAGRAF, Provision.number(block.name)));
                break;
            case PROVISION:
                readProvision(block);
                break;
            default:
                readLine(block);
        }
    }

    /** A part ends the one before, unless it is a heading inside a chapter that is quoted. */
    private void readPart(String name, boolean beforeProvision) {
        if (awaitsText() && open.operations.size() == 1 && CHAPTER_HEADING.matcher(name).matches()) {
            Operation operation = open.operations.get(0);
            List<Place> place = operation.place;
            if (open.wantsText() && place.size() == 2
                    && place.get(0).kind == Kind.KAPITTEL && last(place).kind == Kind.OVERSKRIFT
                    && Provision.number(place.get(0).value).equals(NewTexts.chapterNumber(name))) {
                open.blocks.add(Block.heading(new Unit(name)));
                close();
                return;
            }
        }
        boolean insideChapter = !PART_NUMBER.matcher(name).find() || beforeProvision && NAMED_PART.matcher(name).find();
        if (takesText() && insideChapter
                && (open.isAbout(Kind.KAPITTEL, Kind.AVSNITT) || open.why != null && CHAPTERS_FOLLOW.matcher(open.line).find())) {
            open.blocks.add(Block.heading(new Unit(name)));
            return;
        }
        if (awaitsText() && isHeadingAskedFor(open.line, name)) {
            open.blocks.add(Block.heading(new Unit(name)));
            if (open.operations.stream().anyMatch(o -> hasAnotherNumber(o, name))) {
                open.why = "the heading has another number";
            }
            return;
        }
        close();
        part = name.isEmpty() ? part : name;
        lastNamed = new NamedProvisions();
        context = Collections.emptyList();
        listing = Listing.NONE;
        inOwnProvision &= !ENDS_OWN_PROVISION.matcher(name).matches();
        inAmendingAct = false;
        if (!inOwnProvision) {
            madeIn = Collections.emptyList();
            lawId = onlyLaw;
        }
        if (!name.isEmpty()) {
            readLawLine(name.replaceFirst("^[IVXL]+\\.?\\s+", ""));
        }
    }

    /** "II. Ikrafttredelse" after "Kapittel II overskriften skal lyde:" may also be the next part of the act. */
    private static boolean isHeadingAskedFor(String line, String name) {
        Matcher part = PART_NUMBER.matcher(name);
        return HEADING_FOLLOWS.matcher(line).find() && !name.matches("[IVXL]*\\.?")
                && !(part.find() && pattern("kap\\S*\\s+" + part.group() + "(?!\\w)").matcher(line).find());
    }

    private static boolean hasAnotherNumber(Operation operation, String name) {
        List<Place> place = operation.place;
        Matcher number = HEADING_NUMBER.matcher(name);
        return place.size() == 2 && place.get(0).kind == Kind.KAPITTEL && number.find()
                && (!number.group(1).matches("(?i)\\d+[a-zæøå]?|[ivxlc]+[a-h]?")
                || NumberOrder.CHAPTERS.compare(Provision.number(place.get(0).value), NewTexts.chapterNumber(name)) != 0);
    }

    private void readProvision(Block block) {
        if (takesText() && (listing != Listing.PROVISIONS || awaitsText())) {
            open.blocks.add(block);
        } else if (listing == Listing.PROVISIONS && lawId != null) {
            Place place = new Place(Kind.PARAGRAF, block.provision.number());
            start(block.provision.name, Collections.singletonList(Operation.of(Action.REPLACE, Collections.singletonList(place))), true, null);
            open.blocks.add(block);
        } else {
            close();
            inOwnProvision = false;
            out.newLaw = true;
            madeIn = Collections.singletonList(new Place(Kind.PARAGRAF, block.provision.number()));
        }
    }

    private void readLine(Block block) {
        String text = oneLine(block.text());
        boolean isShort = text.length() < 600;
        boolean hasList = !block.items().isEmpty();
        if (awaitsText() && open.line.equals("Følgende lov oppheves:")) {
            String target = text;
            if (hasList) {
                target = text.isEmpty() && block.items().size() == 1 && !block.items().get(0).hasMore()
                        ? oneLine(block.items().get(0).text) : "";
            }
            Matcher law = LawIds.LAW.matcher(target);
            if (law.lookingAt() && law.group(4) != null
                    && target.substring(law.end()).matches("(?iu) om [^§:]+")
                    && !LawIds.DAY.matcher(target.substring(law.end())).find()
                    && !PART_REPEALED.matcher(target).find() && !REPEALED.matcher(target).find()
                    && !OPENING.matcher(target).find()
                    && (open.lawId == null || open.lawId.equals(LawIds.id(law)))) {
                String id = LawIds.id(law);
                open = null;
                repealLaws(target, Collections.singletonList(id));
                return;
            }
            if (law.lookingAt() || hasList) {
                open.blocks.add(block);
                close();
                return;
            }
            close();
        }
        if (block.lawText && awaitsText()) {
            open.blocks.add(block);
            return;
        }
        if (ONLY_THE_CHANGE.matcher(text).matches()) {
            close();
            return;
        }
        Matcher repealed = REPEALED_PROVISIONS.matcher(text);
        if (isShort && hasList && repealed.find()) {
            Matcher law = startsWithLaw(repealed.group(1));
            if (law != null) {
                changeLaw(LawIds.id(law));
                block.items().forEach(item -> readChangeInList(item, LIST_ITEM_END.matcher(oneLine(item.text)).replaceFirst("") + " oppheves."));
                return;
            }
        }
        if (isShort && hasList && !takesText() && OPENING.matcher(text).find() && readLawLine(text)) {
            block.items().forEach(item -> readChangeInList(item, item.text));
            return;
        }
        if (isShort && (!block.lawText || !takesText()) && hasList && text.endsWith(":")) { // the list is the instruction's text
            readLine(Block.text(new Unit(text), false));
            Unit list = block.unit.copy();
            list.text = "";
            readLine(Block.text(list, true));
            return;
        }
        if (isShort && !hasList && readInstruction(block, text)) {
            return;
        }
        if (!awaitsText() && IN_FORCE_START.matcher(text).find() && IN_FORCE.matcher(text).find()) {
            close();
            readInForce(text);
        } else if (isShort && !block.lawText && !hasList
                && (LIKE_INSTRUCTION.matcher(text).find() || MOVE.matcher(text).find())
                && (text.endsWith(":") || STARTS_LIKE_INSTRUCTION.matcher(text).find())) {
            Matcher law = LawIds.LAW.matcher(withoutNumber(text).replaceFirst("^I\\s+", ""));
            if (law.lookingAt()) {
                changeLaw(LawIds.id(law));
            }
            startUnknown(text, "not understood");
        } else if (!block.lawText && takesText() && OPENS_UNKNOWN_LAW.matcher(text).matches()) {
            close();
            lawId = null;
        } else if (takesText()) {
            open.blocks.add(block);
        }
    }

    /** One of the changes in a list after "I lov ... gjøres følgende endringer:" */
    private void readChangeInList(Unit item, String instruction) {
        if (item.hasMore() || !readInstruction(Block.text(new Unit(instruction), false), instruction)) {
            startUnknown(item.text, "not understood");
        }
    }

    /** Gives true when the line was an instruction, or said which law the next ones are about. */
    private boolean readInstruction(Block block, String text) {
        if (!block.lawText && ADDED_BY_LAW.matcher(text).find() && REPEALED.matcher(text).find()) {
            startUnknown(text, "which of them?");
            return true;
        }
        if (readRepealedPart(text)) {
            return true;
        }
        List<String> repealed = repealedLaws(text);
        if (!repealed.isEmpty()) {
            repealLaws(text, repealed);
            return true;
        }
        if (REPEALED_LIST.matcher(text).find() && REPEALED.matcher(text).find()) {
            close();
            listing = Listing.REPEALED_LAWS;
            return true;
        }
        if (listing == Listing.REPEALED_LAWS && readRepealedListItem(block, text)) {
            return true;
        }
        if (lawId != null && THIS_LAW_REPEALED.matcher(text).find()) {
            repealLaws(text, Collections.singletonList(lawId));
            return true;
        }
        if (isNextMove(text)) {
            changeLaw(movedToOwnProvision.lawId);
            madeIn = Collections.emptyList();
            inOwnProvision = false;
            movedToOwnProvision = null;
        }
        boolean awaitsLawTitle = awaitsText() && open.isAbout(Kind.TITTEL);
        if (!block.lawText && NUMBERED.matcher(text).find() && withoutNumber(text).startsWith("I lov ")
                && text.contains(" oppheves endringen i lov ")) {
            Matcher target = startsWithLaw(withoutNumber(text).substring(2));
            if (target != null) {
                close();
                lawId = LawIds.id(target);
                listing = Listing.NONE;
                startUnknown(text, "not understood");
                return true;
            }
        }
        if (!awaitsLawTitle && (readLawLine(text) || !isLeddAboutALaw(block, text) && readLawHeading(text))) {
            return true;
        }
        if (!block.lawText && readWithTextOnSameLine(text)) {
            return true;
        }
        List<Operation> operations = operations(withoutNumber(text), context);
        if (!operations.isEmpty()) {
            start(text, operations, false, null);
        }
        return !operations.isEmpty();
    }

    /** "Nåværende § 402 blir § 412" after "Nåværende § 401 blir § 411" and the changes of other laws in that §: it is about the first law again. */
    private boolean isNextMove(String text) {
        Matcher move = MOVE_OF_PROVISION.matcher(text);
        Matcher before = MOVE_OF_PROVISION.matcher(movedToOwnProvision == null ? "" : movedToOwnProvision.line);
        return move.find() && before.find() && Integer.parseInt(move.group(1)) == Integer.parseInt(before.group(1)) + 1
                && Integer.parseInt(move.group(2)) == Integer.parseInt(before.group(2)) + 1;
    }

    // ---- Which law

    /** A line that says which law, maybe with the instruction in it. */
    private boolean readLawLine(String text) {
        String bare = withoutNumber(text);
        if (readOpeningBeforeLaw(bare)) {
            return true;
        }
        Matcher changes = CHANGES_OF_CHANGES.matcher(bare);
        Matcher changed = changes.find() ? startsWithLaw(bare.substring(changes.end())) : null;
        if (changed != null) {
            changeLaw(LawIds.id(changed));
            return true;
        }
        Matcher law = findLaw(bare);
        String name = null;
        if (law == null || law.start() > 60) {
            law = LAW_BY_NAME.matcher(bare);
            if (!law.find()) {
                return false;
            }
            name = law.group(1).toLowerCase().replaceFirst("^i\\s+|^\\w*(?:overskrift|tittel)\\w*\\s+(?:til|i|på)\\s+", "");
            if (name.matches("(?:.*\\s)?(?:loven|lova)") || TRANSITIONAL_RULE.matcher(name).find()) {
                return false;
            }
        }
        boolean moves = name == null && MOVES_FROM_LAW.matcher(bare).find();
        String rest = moves ? bare : bare.substring(law.end());
        Matcher opening = OPENING.matcher(rest);
        boolean opens = !moves && opening.find();
        List<Operation> operations = Collections.emptyList();
        Matcher start = INSTRUCTION_START.matcher(rest);
        while (!opens && operations.isEmpty() && start.find()) {
            operations = operations(rest.substring(start.start()), Collections.emptyList());
        }
        if (!opens && operations.isEmpty()) {
            return false;
        }
        close();
        lawId = name != null ? lawNamed(name) : LawIds.id(law);
        madeInNumberOf(text);
        inAmendingAct = name != null && inAmendingAct || opens && !NUMBERED.matcher(text).find() && ABOUT_CHANGES.matcher(rest).find();
        if (part == null) { // before part I: for every part that names no other
            onlyLaw = lawId;
        }
        lastNamed = new NamedProvisions();
        listing = opens && LISTS_PROVISIONS.matcher(opening.group()).find() ? Listing.PROVISIONS : Listing.NONE;
        context = Collections.emptyList();
        if (!operations.isEmpty()) {
            start(text, operations, false, null);
        }
        return true;
    }

    /** "Fra samme tid gjøres følgende endringer i lov 22. mai 1902 nr. 13 militær straffelov:", maybe with the place in it. */
    private boolean readOpeningBeforeLaw(String text) {
        Matcher opening = OPENING_BEFORE_LAW.matcher(text);
        Matcher law = opening.find() ? startsWithLaw(text.substring(opening.end())) : null;
        if (law == null) {
            return false;
        }
        String rest = text.substring(opening.end() + law.end());
        int place = rest.indexOf('§');
        if (place < 0 && !rest.matches(".*[.:]")) {
            return false;
        }
        changeLaw(LawIds.id(law));
        if (place >= 0) {
            List<Operation> operations = operations(rest.substring(place), context);
            start(text, operations, false, operations.isEmpty() ? "not understood" : null);
        }
        return true;
    }

    /** "Lov 24. mars 2000 nr. 16 om foretakspensjon § 9-3 gjelder tilsvarende." in the text of a §. */
    private boolean isLeddAboutALaw(Block block, String text) {
        return block.lawText && takesText() && SAYS_SOMETHING.matcher(text).find();
    }

    /** "1. Lov 26 mai 1866 om Politivæsenet" alone on its line: the changes after it are in that law. */
    private boolean readLawHeading(String text) {
        String bare = withoutNumber(text);
        Matcher law = startsWithLaw(bare);
        if (law == null || bare.length() > 300 || LIKE_INSTRUCTION.matcher(bare).find()
                || SENTENCE.matcher(bare.substring(law.end())).find()
                || bare.endsWith(":") && SAYS_SOMETHING.matcher(bare).find()) {
            return false;
        }
        if (inAmendingAct) {
            close();
            return true;
        }
        changeLaw(LawIds.id(law));
        madeInNumberOf(text);
        return true;
    }

    private void madeInNumberOf(String text) {
        if (madeIn.isEmpty()) {
            return;
        }
        Matcher number = ITEM_NUMBER.matcher(text);
        madeIn = number.find() ? Arrays.asList(madeIn.get(0), new Place(Kind.NR, number.group(1))) : madeIn.subList(0, 1);
    }

    /** The lines after this are about another law. */
    private void changeLaw(String id) {
        close();
        lawId = id;
        lastNamed = new NamedProvisions();
        listing = Listing.NONE;
        context = Collections.emptyList();
    }

    // ---- Repealed laws

    /** "Fra samme tid oppheves lov ... nr. 9 om ..." */
    private static List<String> repealedLaws(String text) {
        List<String> found = new ArrayList<>();
        for (String sentence : Sentences.split(text)) {
            if (!REPEALED.matcher(sentence).find() || sentence.contains("§") || OTHER_THAN_LAWS.matcher(sentence).find()) {
                continue;
            }
            Matcher law = LawIds.LAW.matcher(sentence);
            while (law.find()) {
                if (!NOT_THE_LAW_ITSELF.matcher(sentence.substring(0, law.start())).find()) {
                    found.add(LawIds.id(law));
                }
            }
        }
        return found;
    }

    /** Not the whole law, and the rules do not read which part when the law's name is in between. */
    private boolean readRepealedPart(String text) {
        for (String sentence : Sentences.split(text)) {
            Matcher law = LawIds.LAW.matcher(sentence);
            if (!sentence.contains("§") && PART_REPEALED.matcher(sentence).find() && law.find()) {
                close();
                String before = lawId;
                lawId = LawIds.id(law);
                startUnknown(text, "which part is repealed?");
                close();
                lawId = before;
                return true;
            }
        }
        return false;
    }

    private void repealLaws(String text, List<String> lawIds) {
        close();
        lawIds.forEach(id -> out.amendments.add(
                new Amendment(part, id, Operation.of(Action.REPEAL_LAW, Collections.emptyList()), text, false, madeIn)));
    }

    private boolean readRepealedListItem(Block block, String text) {
        Matcher law = startsWithLaw(withoutNumber(text));
        boolean opens = OPENING.matcher(text).find();
        int provision = text.indexOf('§');
        if (law != null && !opens && (provision < 0 || operations(text.substring(provision), Collections.emptyList()).isEmpty())) {
            if (provision < 0) {
                repealLaws(text, Collections.singletonList(LawIds.id(law)));
            } else {
                startUnknown(text, "which part is repealed?");
            }
            return true;
        }
        if (law != null || text.endsWith(":") || opens && LawIds.LAW.matcher(text).find()) {
            listing = Listing.NONE;
        } else if (block.lawText && !IN_FORCE.matcher(text).find()) {
            startUnknown(text, "repealed, but not a law with a date");
            return true;
        }
        return false;
    }

    // ---- Other lines

    /** "§ 5 overskriften skal lyde: § 5. Ny tittel" */
    private boolean readWithTextOnSameLine(String text) {
        Matcher matcher = TEXT_ON_SAME_LINE.matcher(text);
        if (!matcher.find()) {
            return false;
        }
        List<Operation> operations = operations(withoutNumber(matcher.group(1)), context);
        if (operations.isEmpty()) {
            return false;
        }
        start(matcher.group(1), operations, false, null);
        Matcher header = PROVISION_HEADER.matcher(matcher.group(2));
        Kind kind = last(operations.get(operations.size() - 1).place).kind;
        if ((kind == Kind.PARAGRAF || kind == Kind.OVERSKRIFT) && header.find()) {
            open.blocks.add(Block.provision(new Provision("§ " + header.group(1), header.group(2))));
        } else {
            open.blocks.add(Block.text(new Unit(matcher.group(2)), true));
        }
        return true;
    }

    private void readInForce(String text) {
        Matcher parts = IN_FORCE_PARTS.matcher(text);
        List<String> named = parts.find() ? Arrays.asList(parts.group(1).split("\\s*,\\s*|\\s+og\\s+")) : Collections.emptyList();
        boolean partly = IN_FORCE_PARTLY.matcher(text).find() || !named.isEmpty() && parts.find();
        InForce inForce = new InForce(part, text, named);
        out.inForce.add(inForce);

        Set<String> days = new HashSet<>();
        Matcher day = LawIds.DAY.matcher(LawIds.LAW.matcher(text).replaceAll(""));
        while (day.find()) {
            days.add(LawIds.day(day));
        }
        Matcher decidedBy = DECIDED_BY.matcher(text);
        boolean decided = decidedBy.find();
        boolean atOnce = AT_ONCE.matcher(text).find();
        if (partly || days.size() + (decided ? 1 : 0) + (atOnce ? 1 : 0) != 1) {
            return; // more than one thing: for a reader
        }
        if (decided) {
            inForce.decidedBy = decidedBy.group(1);
        } else { // at once: the day of the law
            inForce.date = atOnce ? out.lawId.replaceAll("^\\D*(\\d{4}-\\d{2}-\\d{2}).*$", "$1") : days.iterator().next();
        }
    }
}
