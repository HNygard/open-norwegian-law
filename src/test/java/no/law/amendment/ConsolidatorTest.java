package no.law.amendment;

import no.law.text.Chapter;
import no.law.text.Provision;
import no.law.text.StructuredLaw;
import no.law.text.Unit;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static no.law.amendment.Pages.read;
import static no.law.amendment.Pages.real;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The changes put into the law. What does not fit is said, not guessed. */
public class ConsolidatorTest {
    private static final String LAW = "LOV-1990-02-01-7";

    /** § 5 with three ledd, § 6 with one. */
    private static StructuredLaw threeLedd() {
        return law(new Chapter(null, 0),
                provision("§ 5", "Formål", new Unit("En. To. Tre."), new Unit("Andre."), new Unit("Tredje.")),
                provision("§ 6", null, new Unit("Seks.")));
    }

    /** § 5 with a list in its first ledd. */
    private static StructuredLaw withList() {
        Unit list = new Unit("Dette er:");
        list.items.addAll(Arrays.asList(new Unit("a", "ah"), new Unit("b", "be"), new Unit("c", "se")));
        return law(new Chapter(null, 0), provision("§ 5", null, list, new Unit("Andre.")));
    }

    private static StructuredLaw twoChapters() {
        StructuredLaw law = law(new Chapter("Kapittel 1. Formål", 1), provision("§ 1", null, new Unit("En.")));
        Chapter second = new Chapter("Kapittel 2. Slutt", 1);
        second.provisions.add(provision("§ 8", null, new Unit("Åtte.")));
        second.provisions.add(provision("§ 9", null, new Unit("Ni.")));
        law.chapters.add(second);
        return law;
    }

    private static StructuredLaw law(Chapter chapter, Provision... provisions) {
        StructuredLaw law = new StructuredLaw(LAW, "Lov om testing");
        chapter.provisions.addAll(Arrays.asList(provisions));
        law.chapters.add(chapter);
        return law;
    }

    private static StructuredLaw chapters(StructuredLaw first, StructuredLaw next) {
        first.chapters.addAll(next.chapters);
        return first;
    }

    private static Provision provision(String name, String title, Unit... ledd) {
        Provision provision = new Provision(name, title);
        provision.ledd.addAll(Arrays.asList(ledd));
        return provision;
    }

    private static Consolidated change(StructuredLaw law, String... lines) {
        Announcement announcement = Pages.changes(lines);
        assertEquals(Collections.emptyList(), announcement.unknown);
        return Consolidator.consolidate(law, Collections.singletonList(announcement), null);
    }

    // ---- Ledd

    @Test
    void replaceLedd() {
        StructuredLaw before = threeLedd();
        Consolidated result = change(before, "! § 5 annet ledd skal lyde:", "Ny andre.");
        assertLedd(result, "§ 5", "En. To. Tre.", "Ny andre.", "Tredje.");
        assertNotApplied(result);
        assertEquals(1, result.applied.size());
        assertEquals(Collections.singletonList("LOV-2000-01-01-1"), result.law.provision("5").changedBy);
        assertEquals("Andre.", before.provision("5").ledd.get(1).text, "the law given is not changed");
    }

    /** With and without the line that says so, and whichever comes first. */
    @Test
    void insertLeddMovesTheRest() {
        String[][] variants = {
                {"! § 5 nytt annet ledd skal lyde:", "Ny.", "! § 5 nåværende annet og tredje ledd blir tredje og fjerde ledd."},
                {"! § 5 nåværende annet og tredje ledd blir tredje og fjerde ledd.", "! § 5 nytt annet ledd skal lyde:", "Ny."},
                {"! § 5 nytt annet ledd skal lyde:", "Ny."},
                {"! § 5 annet ledd skal lyde:", "Ny.", "! Nåværende annet og tredje ledd blir tredje og nytt fjerde ledd."}
        };
        for (String[] lines : variants) {
            Consolidated result = change(threeLedd(), lines);
            assertLedd(result, "§ 5", "En. To. Tre.", "Ny.", "Andre.", "Tredje.");
            assertNotApplied(result);
        }
    }

    @Test
    void repealLeddClosesTheGap() {
        for (String[] lines : new String[][]{
                {"! § 5 annet ledd oppheves."},
                {"! § 5 annet ledd oppheves.", "! Nåværende tredje ledd blir nytt annet ledd."}}) {
            Consolidated result = change(threeLedd(), lines);
            assertLedd(result, "§ 5", "En. To. Tre.", "Tredje.");
            assertNotApplied(result);
        }
        assertLedd(change(threeLedd(), "! § 5 siste ledd oppheves."), "§ 5", "En. To. Tre.", "Andre.");
    }

    /** Seen in LOV-2022-01-28-3: a new last one comes after the old last one. */
    @Test
    void newLast() {
        assertLedd(change(threeLedd(), "! § 5 nytt siste ledd skal lyde:", "Ny."), "§ 5", "En. To. Tre.", "Andre.", "Tredje.", "Ny.");
        assertFirstLedd("En. To. Tre. Ny.", "! § 5 første ledd nytt siste punktum skal lyde:", "Ny.");
        assertLedd(change(threeLedd(), "! § 5 siste ledd skal lyde:", "Ny."), "§ 5", "En. To. Tre.", "Andre.", "Ny.");
    }

    @Test
    void missingLedd() {
        Consolidated result = change(threeLedd(), "! § 5 sjette ledd skal lyde:", "Ny.");
        assertNotApplied(result, "§ 5 has no ledd 6");
        assertTrue(result.applied.isEmpty());
        assertFalse(result.isComplete());
        assertLedd(result, "§ 5", "En. To. Tre.", "Andre.", "Tredje.");
        assertEquals(Collections.singletonList("LOV-2000-01-01-1"), result.law.provision("5").uncertain);
    }

    @Test
    void moveToAnotherProvision() {
        Consolidated result = change(threeLedd(), "! § 5 tredje ledd blir § 6 første ledd.");
        assertNotApplied(result, "moves to another place");
        assertLedd(result, "§ 5", "En. To. Tre.", "Andre.", "Tredje.");
    }

    // ---- Punktum

    @Test
    void sentences() {
        assertFirstLedd("En. Ny to. Tre.", "! § 5 første ledd annet punktum skal lyde:", "Ny to.");
        assertFirstLedd("En. Ny. To. Tre.", "! § 5 første ledd nytt annet punktum skal lyde:", "Ny.");
        assertFirstLedd("En. To. Tre. Fire.", "! § 5 første ledd nytt fjerde punktum skal lyde:", "Fire.");
        assertFirstLedd("En. To.", "! § 5 første ledd siste punktum oppheves.");
        assertLedd(change(threeLedd(), "! § 6 nytt annet punktum skal lyde:", "Ny."), "§ 6", "Seks. Ny.");
    }

    private static void assertFirstLedd(String expected, String... lines) {
        Consolidated result = change(threeLedd(), lines);
        assertNotApplied(result);
        assertEquals(expected, result.law.provision("5").ledd.get(0).text);
    }

    @Test
    void sentenceWithList() {
        assertNotApplied(change(withList(), "! § 5 første ledd første punktum skal lyde:", "Ny."), "the sentence has a list");
    }

    // ---- Bokstav

    @Test
    void items() {
        assertLedd(change(withList(), "! § 5 første ledd bokstav b skal lyde:", "b) ny"), "§ 5", "Dette er:\na) ah\nb) ny\nc) se", "Andre.");
        assertLedd(change(withList(), "! § 5 første ledd ny bokstav d skal lyde:", "d) de"), "§ 5", "Dette er:\na) ah\nb) be\nc) se\nd) de", "Andre.");
        assertLedd(change(withList(), "! § 5 bokstav b oppheves."), "§ 5", "Dette er:\na) ah\nc) se", "Andre.");
        assertLedd(change(withList(), "! § 5 første ledd innledningen skal lyde:", "Nytt er:"), "§ 5", "Nytt er:\na) ah\nb) be\nc) se", "Andre.");
    }

    /** § 14-23 a nr. 1 in LOV-2002-12-13-83: the text above the list is there only to say where nr. 1 stands. */
    @Test
    void itemWithTheTextAboveItsList() {
        assertLedd(change(withList(), "! § 5 første ledd bokstav b skal lyde:", "Dette er", "b) ny"), "§ 5", "Dette er:\na) ah\nb) ny\nc) se", "Andre.");
    }

    /** § 2-38 of LOV-1999-03-26-14, new in LOV-2004-12-10-77: (4) has a paragraph after its list, and later changes came one ledd off. */
    @Test
    void newProvisionWithTextAfterAList() {
        Consolidated result = change(threeLedd(), "! § 5 skal lyde:", "§ 5 Ny", "(1) Som nær regnes:", "a) ah", "Betydelig er minst ti prosent.", "(2) To:", "a) ah",
                "når det er avtalt.");
        assertLedd(result, "§ 5", "Som nær regnes:\na) ah\nBetydelig er minst ti prosent.", "To:\na) ah\nnår det er avtalt.");
        result = change(twoChapters(), "! Nytt kapittel 3 skal lyde:", "! Kapittel 3. Regning", "§ 15 Ny", "(1) Som nær regnes:", "a) ah", "Betydelig er minst ti prosent.");
        assertLedd(result, "§ 15", "Som nær regnes:\na) ah\nBetydelig er minst ti prosent.");
    }

    /** Chapter 11 of LOV-1995-08-25-57: its new §§ stood last in chapter 10, and went away when that was replaced. */
    @Test
    void provisionGoesToTheChapterInItsNumber() {
        StructuredLaw law = law(new Chapter("Kapittel 10. Tvist", 1), provision("§ 10-1", null, new Unit("Ti.")));
        law.chapters.add(new Chapter("Kapittel 11. Reisegaranti", 1));
        law.chapters.add(new Chapter("Kapittel 12. Slutt", 1));
        law.chapters.get(2).provisions.add(provision("§ 12-2", null, new Unit("Tolv.")));
        Consolidated result = change(law, "! Ny § 11-1 skal lyde:", "§ 11-1 Garanti", "x", "! Ny § 12-1 skal lyde:", "§ 12-1 Før", "x", "! Ny § 11-2 skal lyde:", "§ 11-2 Krav", "x");
        assertEquals(Arrays.asList("[§ 10-1]", "[§ 11-1. Garanti, § 11-2. Krav]", "[§ 12-1. Før, § 12-2]"),
                result.law.chapters.stream().map(c -> c.provisions.toString()).collect(Collectors.toList()));
    }

    /** The same chapter in LOV-1995-12-22-84: its heading and its §§ are instructions of their own. */
    @Test
    void newChapterTakesTheProvisionsWithItsNumber() {
        StructuredLaw law = law(new Chapter("Kapittel 10. Tvist", 1), provision("§ 10-1", null, new Unit("Ti.")));
        Consolidated result = change(law, "! Nytt kapittel 11 skal lyde:", "! Kapittel 11 Reisegaranti", "! Ny § 11-1 skal lyde:", "§ 11-1 Garanti", "x");
        assertOutline(result, "Kapittel 10. Tvist: § 10-1", "Kapittel 11 Reisegaranti: § 11-1");
    }

    /** Kap. 7 of alkoholloven in LOV-1997-05-16-28: only the heading is quoted, and § 7-2 is not repealed. */
    @Test
    void chapterTextWithoutProvisions() {
        StructuredLaw law = law(new Chapter("Kapittel 7. Gebyrer", 1), provision("§ 7-1", null, new Unit("En.")), provision("§ 7-2", null, new Unit("To.")));
        Consolidated result = change(law, "! Kap. 7 skal lyde:", "! Kapittel 7. Avgifter", "! § 7-1 skal lyde:", "§ 7-1 Avgift", "Ny.");
        assertNotApplied(result, "the text of chapter 7 has no §§");
        assertOutline(result, "Kapittel 7. Gebyrer: § 7-1, § 7-2");
    }

    /** LOV-2021-06-11-78: § 51 is the first § of the last chapter, before and after. */
    @Test
    void movedProvisionKeepsItsHeading() {
        StructuredLaw law = chapters(law(new Chapter("Kapittel 1. Straff", 1), provision("§ 1", null, new Unit("En."))),
                law(new Chapter("Kapittel 2. Slutt", 1), provision("§ 2", null, new Unit("To.")), provision("§ 3", null, new Unit("Tre."))));
        assertOutline(change(law, "! Nåværende §§ 2 og 3 blir §§ 3 og 4."), "Kapittel 1. Straff: § 1", "Kapittel 2. Slutt: § 3, § 4");
    }

    /** Sameloven in LOV-1990-12-21-78: the §§ go with their chapter, and the new chapter 3 comes before them. */
    @Test
    void movedProvisionsStayInTheMovedChapter() {
        StructuredLaw law = chapters(law(new Chapter("Kapittel 2. Ting", 1), provision("§ 2-1", null, new Unit("En."))),
                law(new Chapter("Kapittel 3. Slutt", 1), provision("§ 3-1", null, new Unit("To."))));
        Consolidated result = change(law, "! Nåværende kapittel 3 blir nytt kapittel 4.", "! Nåværende § 3-1 blir ny § 4-1.");
        assertOutline(result, "Kapittel 2. Ting: § 2-1", "Kapittel 4. Slutt: § 4-1");
    }

    @Test
    void provisionMovedToAnotherChapter() {
        StructuredLaw law = chapters(law(new Chapter("Kapittel 1. En", 1), provision("§ 1", null, new Unit("En.")), provision("§ 2", null, new Unit("To."))),
                law(new Chapter("Kapittel 2. To", 1), provision("§ 4", null, new Unit("Fire."))));
        assertOutline(change(law, "! § 2 blir § 3 i kapittel 2."), "Kapittel 1. En: § 1", "Kapittel 2. To: § 3, § 4");
    }

    /** LOV-2015-04-10-17 repeals chapters 2 to 6 of LOV-2005-06-10-44, and gives their numbers to other §§. */
    @Test
    void repealedChapterGetsNewProvisions() {
        StructuredLaw law = chapters(law(new Chapter("Kapittel 2. Gammelt", 1), provision("§ 2-1", null, new Unit("Gammel.")), provision("§ 2-2", null, new Unit("Gammel."))),
                law(new Chapter("Kapittel 7. Pensjon", 1), provision("§ 7-2", null, new Unit("Flyttes."))));
        Consolidated result = change(law, "! Kapittel 2 oppheves.", "! Kapittel 2 overskriften skal lyde:", "Kapittel 2. Nytt",
                "! Ny § 2-1 skal lyde:", "§ 2-1 En", "Ny.", "! Nåværende § 7-2 blir ny § 2-2.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 2. Nytt: § 2-1, § 2-2", "Kapittel 7. Pensjon: ");
        assertLedd(result, "§ 2-2", "Flyttes.");
        assertFalse(result.toString().contains("opphevet"), result.toString());
    }

    @Test
    void provisionMovedOutOfARepealedChapter() {
        StructuredLaw law = chapters(law(new Chapter("Kapittel 2. Gammelt", 1), provision("§ 2-1", null, new Unit("Gammel.")), provision("§ 2-2", null, new Unit("Flyttes."))),
                law(new Chapter("Kapittel 7. Pensjon", 1), provision("§ 7-1", null, new Unit("En."))));
        Consolidated result = change(law, "! Kapittel 2 oppheves.", "! Nåværende § 2-2 blir ny § 7-2.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 2. Gammelt: ", "Kapittel 7. Pensjon: § 7-1, § 7-2");
    }

    /** § 14 of LOV-1985-12-20-108 became § 9, and there was one. */
    @Test
    void movedProvisionStaysOnlyWhenItsNumberIsFree() {
        StructuredLaw law = chapters(law(new Chapter("Kapittel 1. En", 1), provision("§ 9", null, new Unit("Ni."))),
                law(new Chapter("Kapittel 2. To", 1), provision("§ 7", null, new Unit("Sju.")), provision("§ 14", null, new Unit("Fjorten."))));
        assertNotApplied(change(law, "! § 14 blir § 9."), "there is a § 9 already");
    }

    /** LOV-1992-04-10-41: §§ 7-1 and 7-2 did not get new numbers with their chapter. */
    @Test
    void chapterThatMovesWithoutItsProvisions() {
        StructuredLaw law = law(new Chapter("Kapittel 7. Slutt", 1), provision("§ 7-1", null, new Unit("En.")));
        Consolidated result = change(law, "! Kapittel 7 blir nytt kapittel 8.", "! Kapittel 7 skal lyde:", "! Kapittel 7. Nytt", "§ 7-1 Ny", "Ny.");
        assertNotApplied(result, "the §§ of chapter 7 keep their numbers", "a move of chapter 7 was left out");
        assertLedd(result, "§ 7-1", "En.");
    }

    /** LOV-2010-02-19-5 changes an instruction in LOV-2009-06-05-32. The § 19-9 that moves is the one in folketrygdloven. */
    @Test
    void moveInALawThatChangesOthers() {
        StructuredLaw law = law(new Chapter("I", 1), provision("§ 19-9", null, new Unit("Ny tekst.")));
        law.name = "Lov om endringer i testloven";
        assertNotApplied(change(law, "! Någjeldende § 19-9 blir ny § 19-18."), "the law quotes a new § 19-9, and the move may be about the old one");
        law.name = "Lov om testing og om endringer i andre lover";
        assertNotApplied(change(law, "! Någjeldende § 19-9 blir ny § 19-18."));
    }

    /** Kjøpsloven § 85 in LOV-2002-06-21-34: which ledd is the third when the move of the ledd is left out? */
    @Test
    void editNextToAMoveThatIsLeftOut() {
        Consolidated result = change(threeLedd(), "! § 5 første ledd oppheves.", "! § 5 fjerde ledd oppheves.", "! § 5 tredje ledd første punktum skal lyde:", "Ny.");
        assertNotApplied(result, "§ 5 has no ledd 4", "§ 5 has no ledd 4", "another change of § 5 was left out");
        assertNotApplied(change(threeLedd(), "! § 5 første ledd femte punktum oppheves.", "! § 5 tredje ledd første punktum skal lyde:", "Ny."),
                "§ 5 ledd 1 has no punktum 5");
    }

    /** Kjøpsloven § 85 in LOV-2002-06-21-34: the act is read from the start, so after the moves "tredje ledd" is the new one. */
    @Test
    void editInALeddAfterItsMove() {
        Consolidated result = change(threeLedd(), "! § 5 første ledd oppheves. Nåværende annet og tredje ledd blir første og annet ledd.", "! § 5 annet ledd første punktum skal lyde:", "Ny.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Andre.", "Ny.");
    }

    @Test
    void editInALeddBeforeItsMove() {
        Consolidated result = change(threeLedd(), "! § 5 annet ledd første punktum skal lyde:", "Ny.", "! § 5 første ledd oppheves. Nåværende annet og tredje ledd blir første og annet ledd.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Ny.", "Tredje.");
    }

    /** Finansavtaleloven § 5-6 in LOV-1999-01-15-2: the last ledd got a number that was not there before. */
    @Test
    void editInALeddThatIsNotThereBeforeTheMove() {
        Consolidated result = change(threeLedd(), "! § 5 nytt første ledd skal lyde:", "Null.", "! § 5 fjerde ledd nytt annet punktum skal lyde:", "Mer.",
                "! § 5 nåværende første til tredje ledd blir annet til fjerde ledd.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Null.", "En. To. Tre.", "Andre.", "Tredje. Mer.");
    }

    /** One move of the ledd stands before the change, and one after it. */
    @Test
    void editInALeddBetweenItsMoves() {
        Consolidated result = change(threeLedd(), "! § 5 første ledd oppheves.", "! § 5 nåværende tredje ledd blir annet ledd.", "! § 5 annet ledd første punktum skal lyde:", "Ny.",
                "! § 5 nåværende annet ledd blir første ledd.");
        assertNotApplied(result, "the old or the new ledd 2 in § 5?");
        assertLedd(result, "§ 5", "Andre.", "Tredje.");
    }

    /** The ledd has moved, and then the items in it move too. */
    @Test
    void editInAnItemAfterItsMoveInALeddThatMoved() {
        Consolidated result = change(withList(), "! § 5 nytt første ledd skal lyde:", "Null.", "! § 5 nåværende første og annet ledd blir annet og tredje ledd.",
                "! § 5 annet ledd bokstav a oppheves.", "! § 5 annet ledd nåværende bokstav b blir bokstav a.", "! § 5 annet ledd bokstav a første punktum skal lyde:", "Ny.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Null.", "Dette er:\na) Ny.\nc) se", "Andre.");
    }

    /** LOV-2022-02-18-5: read as "bokstav a bokstav b blir bokstav a", which is no move into bokstav a's own list. */
    @Test
    void itemsThatMoveOutOfAnItem() {
        Consolidated result = change(law(new Chapter(null, 0), provision("§ 5", null, withList().provision("5").ledd.get(0))),
                "! I ny § 5 oppheves bokstav a. Nåværende bokstav b og c blir ny bokstav a og b.");
        assertEquals("moves to another place", result.notApplied.get(0).why);
    }

    /** "Nåværende tredje ledd" is the old one, but it stands after the moves. "Nytt" is the new one, also before them. */
    @Test
    void editThatSaysOldOrNewLedd() {
        String[] moves = {"! § 5 nytt første ledd skal lyde:", "Null.", "! § 5 nåværende første til tredje ledd blir annet til fjerde ledd."};
        assertNotApplied(change(threeLedd(), moves[0], moves[1], moves[2], "! § 5 nåværende tredje ledd første punktum skal lyde:", "Ny."), "the old or the new ledd 3 in § 5?");
        Consolidated result = change(threeLedd(), moves[0], moves[1], "! § 5 nytt tredje ledd første punktum skal lyde:", "Ny.", moves[2]);
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Null.", "En. To. Tre.", "Ny.", "Tredje.");
    }

    private static StructuredLaw threeRules() {
        return law(new Chapter(null, 0), provision("§ 5", null, new Unit("Søknaden sendes kommunen."), new Unit("Departementet fastsetter gebyrer."),
                new Unit("Vedtaket påklages innen fristen.")));
    }

    /** Skatteloven § 8-15 in LOV-2000-04-14-30: after the moves the number is the new one. */
    @Test
    void newTextForALeddThatMovedThere() {
        Consolidated result = change(threeRules(), "! § 5 nytt første ledd skal lyde:", "Loven gjelder gårder.", "! Nåværende første til tredje ledd blir annet til fjerde ledd.",
                "! § 5 tredje ledd skal lyde:", "Departementet fastsetter gebyrer og avgifter.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Loven gjelder gårder.", "Søknaden sendes kommunen.", "Departementet fastsetter gebyrer og avgifter.", "Vedtaket påklages innen fristen.");
    }

    @Test
    void newTextForALeddBeforeItMoves() {
        Consolidated result = change(threeRules(), "! § 5 nytt første ledd skal lyde:", "Loven gjelder gårder.", "! § 5 annet ledd skal lyde:", "Departementet fastsetter gebyrer og avgifter.",
                "! Nåværende første til tredje ledd blir annet til fjerde ledd.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Loven gjelder gårder.", "Søknaden sendes kommunen.", "Departementet fastsetter gebyrer og avgifter.", "Vedtaket påklages innen fristen.");
    }

    /** LOV-1999-01-29-6 § 9 in LOV-2021-05-28-47: "nytt fjerde ledd" is the third one with its new number, as its text shows. */
    @Test
    void newTextForALeddWithANewNumber() {
        String[] lines = {"! § 5 nytt første ledd skal lyde:", "Loven gjelder gårder.", "! Nåværende første til tredje ledd blir annet til nytt fjerde ledd.",
                "! § 5 nytt fjerde ledd skal lyde:", "Vedtaket påklages innen fristen på tre uker."};
        Consolidated result = change(threeRules(), lines);
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Loven gjelder gårder.", "Søknaden sendes kommunen.", "Departementet fastsetter gebyrer.", "Vedtaket påklages innen fristen på tre uker.");
        lines[4] = "Kongen kan gi nærmere regler.";
        String why = "ledd 3 became 5, not 4";
        assertNotApplied(change(threeRules(), lines), why, why, why, why, why);
    }

    /** Straffeloven § 58 in LOV-2015-06-19-65: the line itself says which sentence it is, though another move comes after it. */
    @Test
    void sentenceThatMovesAndGetsANewText() {
        Consolidated result = change(threeLedd(), "! § 5 første ledd nytt annet punktum skal lyde:", "Ny.", "! Nåværende annet punktum blir tredje punktum, og skal lyde:", "Omskrevet.",
                "! Nåværende tredje punktum blir fjerde punktum.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "En. Ny. Omskrevet. Tre.", "Andre.", "Tredje.");
    }

    /** The order says the old annet ledd, and the text the one that comes there. */
    @Test
    void newTextThatIsLikeTheOtherLedd() {
        String why = "the old or the new ledd 2?";
        assertNotApplied(change(threeRules(), "! § 5 nytt første ledd skal lyde:", "Loven gjelder gårder.", "! § 5 annet ledd skal lyde:", "Søknaden sendes kommunen skriftlig.",
                "! Nåværende første til tredje ledd blir annet til fjerde ledd."), why, why, why, why, why);
    }

    /** LOV-2000-01-14-5, § 2-5 "første ledd første punktum og andre ledd skal lyde:" has one paragraph for each ledd. */
    @Test
    void oneParagraphForEachLedd() {
        assertLedd(change(threeLedd(), "! § 5 første ledd annet og tredje punktum og annet ledd skal lyde:", "Ny to. Ny tre.", "Nytt ledd."),
                "§ 5", "En. Ny to. Ny tre.", "Nytt ledd.", "Tredje.");
        assertLedd(change(withList(), "! § 5 første ledd bokstav b og nytt tredje ledd skal lyde:", "b) ny be", "Nytt ledd."),
                "§ 5", withList().provision("5").ledd.get(0).allText().replace("b) be", "b) ny be"), "Andre.", "Nytt ledd.");
        assertWhy("2 places, 1 texts", "! § 5 første ledd første punktum og annet ledd skal lyde:", "Bare en.");
        assertWhy("1 places, 2 sentences", "! § 5 første ledd nytt fjerde punktum og nytt fjerde ledd skal lyde:", "Tre. Fire.", "Nytt ledd.");
        assertWhy("2 places, 1 sentences", "! § 5 første ledd annet og tredje punktum og annet ledd skal lyde:", "Bare en.", "Nytt ledd.");
    }

    /** LOV-2000-06-16-41: the § comes last in the line, and the line before is about another §. */
    @Test
    void headingAndLeddOfAProvision() {
        Consolidated result = change(threeLedd(), "! Overskriften og første ledd første punktum i § 5 skal lyde:", "! § 5. Oppgaver", "Ny en.");
        assertEquals("Oppgaver", result.law.provision("5").title);
        assertLedd(result, "§ 5", "Ny en. To. Tre.", "Andre.", "Tredje.");
        assertWhy("not understood", "! § 5 første ledd og overskriften skal lyde:", "Ny en.", "Oppgaver");
    }

    /** LOV-1999-01-15-2, aksjeloven § 7-2: the ledd that should move in were left out, and the heading got lost. */
    @Test
    void headingOfARepealedProvision() {
        assertNotApplied(change(threeLedd(), "! § 5 oppheves.", "! § 5 overskriften skal lyde:", "Ny."), "§ 5 is repealed by the same act");
    }

    /** LOV-2009-06-05-32, § 3-16: bokstav a was read as the place of the sentence, or the other way round, and one of them got lost. */
    @Test
    void sentenceAndItemBesideEachOther() {
        assertWhy("not understood", "! § 5 første ledd første punktum og bokstav a skal lyde:", "Nytt er:", "a) ny ah");
        assertWhy("not understood", "! § 5 første ledd bokstav a og annet punktum skal lyde:", "a) ny. To.");
    }

    /** LOV-2022-05-20-29, § 65 a "første ledd innledningen og bokstav a skal lyde:" */
    @Test
    void introductionAndItems() {
        assertLedd(change(withList(), "! § 5 første ledd innledningen og bokstav a og c skal lyde:", "Nytt er:", "a) ny ah", "c) ny se"),
                "§ 5", "Nytt er:\na) ny ah\nb) be\nc) ny se", "Andre.");
        assertWhy("a, c wanted, a, b given", "! § 5 første ledd innledningen og bokstav a og c skal lyde:", "Nytt er:", "a) ny ah", "b) ny be");
        assertWhy("no introduction with a list", "! § 5 første ledd innledningen og bokstav a skal lyde:", "Nytt er: a) ny ah");
    }

    private static void assertWhy(String why, String... lines) {
        assertEquals(why, Pages.changes(lines).unknown.get(0).why);
    }

    /** LOV-2026-06-12-28, straffeloven § 68: our ledd are one ahead of the act's, and the text is like another ledd than the two. */
    @Test
    void textForAMovedLeddThatIsLikeAnother() {
        StructuredLaw law = law(new Chapter(null, 0), provision("§ 5", null, new Unit("Inndragning kan foretas."), new Unit("Vurderingen legger vekt."), new Unit("Samtlige lovbrudd foreligger."), new Unit("Beviser kreves.")));
        String[] moves = {"! § 5 første ledd oppheves.", "! Nåværende annet til fjerde ledd blir første til tredje ledd."};
        assertLedd(change(law.copy(), moves[0], moves[1], "! § 5 annet ledd skal lyde:", "Samtlige lovbrudd finnes."),
                "§ 5", "Vurderingen legger vekt.", "Samtlige lovbrudd finnes.", "Beviser kreves.");
        assertNotApplied(change(law, moves[0], moves[1], "! § 5 annet ledd skal lyde:", "Beviser kreves alltid."), Collections.nCopies(5, "the text is like ledd 4, not ledd 3 or 2").toArray(new String[0]));
    }

    /** LOV-2021-05-28-51, aksjeloven § 5-16: "(2)" is the number of the ledd, and no part of its first sentence. */
    @Test
    void newFirstSentenceInALeddWithANumber() {
        StructuredLaw law = law(new Chapter(null, 0), provision("§ 5", null, new Unit("(1) En."), new Unit("(2) To. Tre.")));
        assertLedd(change(law.copy(), "! § 5 annet ledd nytt første punktum skal lyde:", "Ny.", "! Nåværende første og annet punktum blir annet og tredje punktum."),
                "§ 5", "(1) En.", "(2) Ny. To. Tre.");
        assertLedd(change(law.copy(), "! § 5 annet ledd første punktum oppheves."), "§ 5", "(1) En.", "(2) Tre.");
        assertLedd(change(law, "! § 5 annet ledd første punktum skal lyde:", "(2) Ny."), "§ 5", "(1) En.", "(2) Ny. Tre.");
    }

    @Test
    void lastLeddAfterMoves() {
        assertNotApplied(change(threeLedd(), "! § 5 nytt første ledd skal lyde:", "Ny.", "! Nåværende første til tredje ledd blir annet til fjerde ledd.", "! § 5 siste ledd skal lyde:", "Helt ny."), Collections.nCopies(5, "which is the last ledd?").toArray(new String[0]));
    }

    @Test
    void twoTextsForTheSameMovedLedd() {
        assertNotApplied(change(threeLedd(), "! § 5 annet ledd skal lyde:", "Andre er ny.", "! § 5 nytt første ledd skal lyde:", "Ny.",
                "! Nåværende første til tredje ledd blir annet til fjerde ledd.", "! § 5 tredje ledd skal lyde:", "Andre igjen."), Collections.nCopies(6, "two texts for ledd 2").toArray(new String[0]));
    }

    /** LOV-2019-06-21-68, § 20-5: "Det samme gjelder ..." after the list is the end of the ledd, and no other ledd. */
    @Test
    void textAfterTheListOfALedd() {
        String[] lines = {"! § 5 første ledd skal lyde:", "Tillatelse kreves ikke når", "a) tiltaket er lite", "b) tiltaket er kort", "! Det samme gjelder skilt."};
        Consolidated result = change(threeLedd(), lines);
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Tillatelse kreves ikke når\na) tiltaket er lite\nb) tiltaket er kort\nDet samme gjelder skilt.", "Andre.", "Tredje.");
        for (String other : Arrays.asList("! § 6 fjerde ledd held opp å gjelde.", "! 12. Endring i vegloven.", "! II.", "! Nåværende annet ledd bli nytt tredje ledd.")) {
            lines[4] = other;
            assertEquals("1 places, 2 texts", Pages.changes(lines).unknown.get(0).why, other);
        }
    }

    @Test
    void textAfterTheListOfOneOfTwoLedd() {
        assertLedd(change(threeLedd(), "! § 5 første og annet ledd skal lyde:", "Tillatelse kreves ikke når", "a) tiltaket er lite", "Det samme gjelder skilt.", "Ny."),
                "§ 5", "Tillatelse kreves ikke når\na) tiltaket er lite\nDet samme gjelder skilt.", "Ny.", "Tredje.");
        assertEquals("3 places, 4 texts", Pages.changes("! § 5 første til tredje ledd skal lyde:", "Tillatelse kreves ikke når", "a) tiltaket er lite", "Det samme gjelder skilt.",
                "Unntak er", "a) veg", "Ny.").unknown.get(0).why);
    }

    /** The law has the old text after the list as a ledd of its own: with the new text it would stand there twice. */
    @Test
    void textAfterTheListThatTheLawCountsAsALedd() {
        Unit list = withList().provision("5").ledd.get(0);
        StructuredLaw law = law(new Chapter(null, 0), provision("§ 5", null, list, new Unit("Det samme gjelder skilt langs veger."), new Unit("Andre.")));
        assertNotApplied(change(law, "! § 5 første ledd skal lyde:", "Tillatelse kreves ikke når", "a) tiltaket er lite", "Det samme gjelder skilt langs riksveger."),
                "ledd 2 may be the end of ledd 1");
    }

    /** LOV-2020-05-20-42, § 39: the act puts the old last ledd at the end of the first one, and does not say so. */
    @Test
    void textAfterTheListThatIsTheLastLedd() {
        StructuredLaw law = law(new Chapter(null, 0), provision("§ 5", null, withList().provision("5").ledd.get(0), new Unit("Andre."), new Unit("Vedtak gjelder bare innen fylket dersom ikke annet fremgår.")));
        String[] lines = {"! § 5 første ledd skal lyde:", "Tillatelse kreves ikke når", "a) tiltaket er lite", "Vedtak etter a gjelder bare innen fylket dersom ikke annet fremgår."};
        assertNotApplied(change(law.copy(), lines), "ledd 3 may be the end of ledd 1");
        lines[3] = "Øvrige vedtak gjelder dersom kommunen har samtykket.";
        assertNotApplied(change(law.copy(), lines));
        assertNotApplied(change(law, "! § 5 første ledd skal lyde:", "Tillatelse kreves ikke når", "a) tiltaket er lite", "Vedtak etter a gjelder bare innen fylket dersom ikke annet fremgår.", "! § 5 tredje ledd oppheves."));
    }

    /** LOV-2006-06-30-37, § 37: "femte ledd" is what we have as the end of the fourth one. */
    @Test
    void newTextLikeTheEndOfTheLeddBefore() {
        Unit first = withList().provision("5").ledd.get(0).copy();
        first.after = new Unit("Fingeravtrykk behandles etter avtale mellom Norge og Danmark.");
        StructuredLaw law = law(new Chapter(null, 0), provision("§ 5", null, first, new Unit("Politiet har tilgang til registeret.")));
        assertNotApplied(change(law, "! § 5 annet ledd skal lyde:", "Fingeravtrykk behandles etter avtale mellom Norge og Island."), "ledd 2 may be the end of ledd 1");
    }

    /** LOV-2020-05-26-53: § 6 should have become § 10, so a later "§ 6 blir § 7" is about another §. */
    @Test
    void moveOfAProvisionThatShouldHaveMovedBefore() {
        StructuredLaw law = law(new Chapter("Kapittel 1. En", 1), provision("§ 6", null, new Unit("Slutt.")), provision("§ 10", null, new Unit("Ti.")));
        Consolidated result = Consolidator.consolidate(law, Arrays.asList(read("LOV-2010-12-10-72", Pages.TEST_LAW, "! § 6 blir § 10."),
                read("LOV-2011-01-01-1", Pages.TEST_LAW, "! § 6 blir § 7.")), null);
        assertNotApplied(result, "there is a § 10 already", "an earlier move of § 6 was left out");
    }

    @Test
    void insertItemInTheMiddle() {
        Consolidated result = change(withList(), "! § 5 første ledd ny bokstav b skal lyde:", "b) ny", "! Nåværende bokstav b og c blir bokstav c og d.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Dette er:\na) ah\nb) ny\nc) be\nd) se", "Andre.");
        assertNotApplied(change(withList(), "! § 5 første ledd ny bokstav b skal lyde:", "b) ny"), "there is a bokstav b already");
    }

    // ---- §

    @Test
    void replaceProvision() {
        Consolidated result = change(threeLedd(), "! § 5 skal lyde:", "§ 5 Ny tittel", "Alt nytt.");
        assertEquals("Ny tittel", result.law.provision("5").title);
        assertLedd(result, "§ 5", "Alt nytt.");
        assertEquals("Virkeområde", change(threeLedd(), "! § 5 overskriften skal lyde:", "§ 5 Virkeområde").law.provision("5").title);
    }

    @Test
    void insertProvisionInOrder() {
        assertOutline(change(threeLedd(), "! Ny § 5 a skal lyde:", "Nytt."), "null: § 5, § 5 a, § 6");
        assertOutline(change(threeLedd(), "! Ny § 10 skal lyde:", "Nytt."), "null: § 5, § 6, § 10");
    }

    @Test
    void repealAndRenumberProvision() {
        Consolidated result = change(threeLedd(), "! § 5 oppheves.", "! § 6 blir § 5.");
        assertOutline(result, "null: § 5");
        assertLedd(result, "§ 5", "Seks.");
        result = change(threeLedd(), "! Nåværende § 6 blir ny § 7 og skal lyde:", "Ny.");
        assertOutline(result, "null: § 5, § 7");
        assertLedd(result, "§ 7", "Ny.");
    }

    /** It stays where it is, so its text is as uncertain as the one that has the number. */
    @Test
    void provisionThatCouldNotMove() {
        Consolidated result = change(threeLedd(), "! Nåværende § 5 blir § 6.");
        assertNotApplied(result, "there is a § 6 already");
        assertEquals(Collections.singletonList("LOV-2000-01-01-1"), result.law.provision("5").uncertain);
        assertEquals(Collections.singletonList("LOV-2000-01-01-1"), result.law.provision("6").uncertain);
    }

    @Test
    void listOfProvisionsMayHaveNewOnes() {
        Announcement a = read("LOV-2000-01-01-1", "I lov 1. februar 1990 nr. 7 om testing skal følgende bestemmelser lyde:",
                "§ 5 Ny tittel", "Nytt.", "§ 7 Helt ny", "Sju.");
        Consolidated result = Consolidator.consolidate(threeLedd(), Collections.singletonList(a), null);
        assertNotApplied(result);
        assertOutline(result, "null: § 5, § 6, § 7");
    }

    @Test
    void wordsInOneSentence() {
        assertLedd(change(threeLedd(), "! I § 5 første ledd annet punktum endres «To» til «Neste»."), "§ 5", "En. Neste. Tre.", "Andre.", "Tredje.");
        StructuredLaw law = withList();
        law.provision("5").ledd.get(0).text = "Ah og be. Dette er:";
        assertLedd(change(law, "! I § 5 første ledd annet punktum endres «be» til «bok»."), "§ 5", "Ah og be. Dette er:\na) ah\nb) bok\nc) se", "Andre.");
    }

    /** LOV-2023-06-16-41: "§ 2 annet ledd annet punktum bokstav a skal lyde:" */
    @Test
    void listInOneSentence() {
        StructuredLaw law = withList();
        law.provision("5").ledd.get(0).text = "Ah og be. Dette er:";
        assertLedd(change(law.copy(), "! § 5 første ledd annet punktum bokstav b skal lyde:", "b) ny"), "§ 5", "Ah og be. Dette er:\na) ah\nb) ny\nc) se", "Andre.");
        assertLedd(change(law.copy(), "! § 5 første ledd annet punktum bokstav b annet punktum skal lyde:", "Ny."), "§ 5", "Ah og be. Dette er:\na) ah\nb) be\nc) se", "Andre.");
        assertLedd(change(law.copy(), "! § 5 første ledd annet punktum bokstav b oppheves."), "§ 5", "Ah og be. Dette er:\na) ah\nc) se", "Andre.");
        assertLedd(change(law.copy(), "! § 5 første ledd annet punktum innledningen skal lyde:", "Det er:"), "§ 5", "Ah og be. Det er:\na) ah\nb) be\nc) se", "Andre.");
        assertNotApplied(change(law.copy(), "! § 5 første ledd første punktum bokstav b skal lyde:", "b) ny"), "§ 5 ledd 1 punktum 1 has no bokstav b");
    }

    /** LOV-2019-12-20-108 made "Finnmark fylkesting" to "Troms og Finnmark fylkesting", not to "Troms og Troms og Finnmark fylkesting". */
    @Test
    void newWordsWithTheOldOnesInThem() {
        assertLedd(change(threeLedd(), "! I § 5 annet ledd endres «Andre» til «Den Andre»."), "§ 5", "En. To. Tre.", "Den Andre.", "Tredje.");
    }

    /** "endres ordene «namsmann» og «namsmannen»" is for the §§ that have one of them, also first in a sentence. */
    @Test
    void severalWordsInOnePlace() {
        Consolidated result = change(law(new Chapter(null, 0), provision("§ 5", null, new Unit("Namsmannen bestemmer. En namsmannen."))),
                "! I § 5 skal ordene «namsmann» og «namsmannen» endres til henholdsvis «namsfogd» og «namsfogden».");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Namsfogden bestemmer. En namsfogden.");
        assertNotApplied(change(threeLedd(), "! I § 5 skal ordene «namsmann» og «namsmannen» endres til henholdsvis «namsfogd» og «namsfogden»."),
                "«namsmann», «namsmannen» is not there", "«namsmann», «namsmannen» is not there");
    }

    @Test
    void words() {
        assertLedd(change(threeLedd(), "! I § 5 annet ledd endres «Andre» til «Neste»."), "§ 5", "En. To. Tre.", "Neste.", "Tredje.");
        assertEquals("Mål", change(threeLedd(), "! I § 5 overskriften endres «Formål» til «Mål».").law.provision("5").title);
        assertNotApplied(change(threeLedd(), "! I § 5 annet ledd endres «finnes ikke» til «Neste»."), "«finnes ikke» is not there");
    }

    /** LOV-2018-03-23-2: §§ 20-1 to 20-8 become 20A-1 to 20A-8 with their chapter. The law quotes another one with higher numbers after it. */
    @Test
    void provisionsFollowTheirChapterToANumberWithALetter() {
        StructuredLaw law = law(new Chapter("Kapittel 20. Tiltak", 1), provision("§ 20-1", null, new Unit("En.")), provision("§ 20-2", null, new Unit("To.")));
        Chapter last = new Chapter("Kapittel 21. Slutt", 1);
        last.provisions.add(provision("§ 21-1", null, new Unit("Slutt.")));
        last.provisions.add(provision("§ 8-1", null, new Unit("Sitat.")));
        law.chapters.add(last);
        Consolidated result = change(law, "! Nåværende kapittel 20 blir nytt kapittel 20A.", "! Nåværende §§ 20-1 til 20-2 blir nye §§ 20A-1 til 20A-2.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 20A. Tiltak: § 20A-1, § 20A-2", "Kapittel 21. Slutt: § 21-1, § 8-1");
    }

    /** LOV-2023-06-16-40: § 27 has become § 31 when § 26 becomes § 30, and that is not the old § 31. */
    @Test
    void provisionsThatHaveMovedKeepTheirOrder() {
        StructuredLaw law = law(new Chapter("Kapittel 8", 1), provision("§ 26", null, new Unit("A.")), provision("§ 26 a", null, new Unit("B.")), provision("§ 27", null, new Unit("C.")),
                provision("§ 28", null, new Unit("D.")));
        Consolidated result = change(law, "! Noverande § 26 a blir ny § 29.", "! Noverande §§ 26, 27 og 28 blir nye §§ 30 til 32.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 8: § 29, § 30, § 31, § 32");
    }

    /** LOV-2023-11-24-84: chapter 8 gets a new text up to § 83, and its § 66 becomes § 84. */
    @Test
    void movedProvisionStaysWhenItsChapterGetsNewText() {
        StructuredLaw law = law(new Chapter("Kapittel 8. Straff", 1), provision("§ 65", null, new Unit("Gammel.")), provision("§ 66", "Straff", new Unit("Bot.")));
        Consolidated result = change(law, "! Kapittel 8 skal lyde:", "# Kapittel 8. Refselse og straff", "§ 65. Refselse", "Ny.", "§ 66. Vilkår", "Ny.",
                "! Nåværende § 66 blir § 84.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 8. Refselse og straff: § 65, § 66, § 84");
    }

    /** LOV-2018-06-15-35: chapter 17 becomes 21 in a line we do not understand, and the new § 17-2 is not the old one. */
    @Test
    void changeInAChapterWithAMoveThatIsNotUnderstood() {
        StructuredLaw law = law(new Chapter("Kapittel 17. Sanksjoner", 1), provision("§ 17-2", null, new Unit("Vinningsavståelse.")));
        Chapter other = new Chapter("Kapittel 3. Krav", 1);
        other.provisions.add(provision("§ 3-1", null, new Unit("Krav.")));
        law.chapters.add(0, other);
        Consolidated result = Consolidator.consolidate(law, Collections.singletonList(read("LOV-2000-01-01-1", Pages.TEST_LAW,
                "! Nåværende del 5 blir ny del 8.", "! I ny del 8 blir nåværende kapittel 15 til 17 nytt kapittel 19 til 21.",
                "! § 17-2 skal lyde:", "§ 17-2 Myndighet", "Tilsyn.", "! § 3-1 første ledd skal lyde:", "Nye krav.")), null);
        assertLedd(result, "§ 17-2", "Vinningsavståelse.");
        assertLedd(result, "§ 3-1", "Nye krav.");
        assertNotApplied(result, "a move of the chapter of § 17-2 was not understood", "not understood", "not understood");
        assertEquals(Collections.singletonList("LOV-2000-01-01-1"), result.law.provision("17-2").uncertain);
    }

    /** LOV-2024-06-25-70 */
    @Test
    void headingWithoutItsRomanNumber() {
        for (String name : new String[]{"Kapittel VI. Tjenesten", "Kap. VI. Tjenesten"}) {
            Consolidated result = change(law(new Chapter(name, 1), provision("§ 5", null, new Unit("En."))), "! Overskriften til kapittel VI skal lyde:", "Fartøysjefen");
            assertOutline(result, name.replace("Tjenesten", "Fartøysjefen") + ": § 5");
        }
    }

    /** LOV-2025-06-20-64: §§ 7-11 to 7-13 are moved, and there are two § 7-11. Then none of them is moved. */
    @Test
    void movesInOneLineGoTogether() {
        StructuredLaw law = law(new Chapter(null, 0), provision("§ 1", null, new Unit("En.")), provision("§ 1", null, new Unit("Sitat.")),
                provision("§ 2", null, new Unit("To.")), provision("§ 7", null, new Unit("Sju.")));
        Consolidated result = change(law, "! Nåværende §§ 1 og 2 blir §§ 2 og 3.", "! Nåværende § 7 blir § 8.");
        assertNotApplied(result, "several § 1", "another move in the same line was left out");
        assertOutline(result, "null: § 1, § 1, § 2, § 8");
        assertEquals(Collections.singletonList("LOV-2000-01-01-1"), result.law.provision("2").uncertain);
    }

    private static StructuredLaw threeProvisions() {
        return law(new Chapter(null, 0), provision("§ 4", null, new Unit("Fire."), new Unit("Mer.")), provision("§ 5", null, new Unit("Fem.")),
                provision("§ 6", null, new Unit("Seks."), new Unit("Mer.")));
    }

    /** LOV-2020-05-20-42: "Gjeldende § 41 oppheves. Gjeldende § 42 blir § 41." and then "§ 41 første ledd skal lyde:" */
    @Test
    void changeInTheProvisionThatGotTheNumber() {
        Consolidated result = change(threeProvisions(), "! Gjeldende § 5 oppheves. Gjeldende § 6 blir § 5.", "! § 5 annet ledd skal lyde:", "Ny.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Seks.", "Ny.");
    }

    /** LOV-2003-01-10-1: there was no § 9, so it is the one that comes. */
    @Test
    void changeInAProvisionWithANewNumberBeforeItsMove() {
        Consolidated result = change(threeProvisions(), "! § 9 annet ledd skal lyde:", "Ny.", "! Nåværende § 6 blir § 9.");
        assertNotApplied(result);
        assertLedd(result, "§ 9", "Seks.", "Ny.");
    }

    /** LOV-2022-02-18-5: "I ny § 11-1 skal første ledd lyde:" */
    @Test
    void changeInTheNewProvisionByName() {
        Consolidated result = change(threeProvisions(), "! I ny § 5 skal første ledd lyde:", "Ny.", "! Nåværende § 5 blir § 7.", "! Nåværende § 4 blir ny § 5.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Ny.", "Mer.");
        assertLedd(result, "§ 7", "Fem.");
    }

    /** LOV-2022-02-18-5: "Ny § 3-1 første ledd", between the moves */
    @Test
    void changeInTheNewProvisionByNameBetweenTheMoves() {
        Consolidated result = change(threeProvisions(), "! Nåværende § 5 blir § 7.", "! Ny § 5 første ledd skal lyde:", "Ny.", "! Nåværende § 4 blir ny § 5.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Ny.", "Mer.");
    }

    /** LOV-2020-06-23-98: the line moves the § and changes it, and another § comes to its old number. */
    @Test
    void changeInTheLineThatMovesTheProvision() {
        Consolidated result = change(threeProvisions(), "! § 4 oppheves.", "! Nåværende § 5 blir ny § 4. Første ledd skal lyde:", "Ny.", "! Nåværende § 6 blir § 5.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Seks.", "Mer.");
        assertLedd(result, "§ 4", "Ny.");
    }

    @Test
    void changeBeforeTheNumberGoesToAnother() {
        Consolidated result = change(threeProvisions(), "! § 5 første ledd skal lyde:", "Ny.", "! Nåværende § 5 blir § 7.", "! Nåværende § 4 blir § 5.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Fire.", "Mer.");
        assertLedd(result, "§ 7", "Ny.");
    }

    @Test
    void changeBetweenTheMovesOfANumber() {
        Consolidated result = change(threeProvisions(), "! Nåværende § 5 blir § 7.", "! § 5 første ledd skal lyde:", "Ny.", "! Nåværende § 4 blir § 5.");
        assertNotApplied(result, "the old or the new § 5?");
        assertLedd(result, "§ 5", "Fire.", "Mer.");
        assertLedd(result, "§ 7", "Fem.");
    }

    @Test
    void changeInAProvisionWhoseMoveWasLeftOut() {
        Consolidated result = change(threeProvisions(), "! Nåværende § 8 blir § 9.", "! § 9 første ledd skal lyde:", "Ny.");
        assertNotApplied(result, "no § 8", "a move to § 9 was left out");
    }

    /** LOV-2016-05-27-14 in LOV-1996-11-29-68: "Nåværende § 3-1 blir § 3-2 og overskriften skal lyde:" is not understood. */
    @Test
    void changeInAProvisionThatAMoveWeDoNotUnderstandGoesTo() {
        Consolidated result = Consolidator.consolidate(threeProvisions(), Collections.singletonList(Pages.changes(
                "! Nåværende § 4 blir § 5 og tabellen skal lyde:", "! § 5 første ledd skal lyde:", "Ny.", "! § 6 første ledd skal lyde:", "Ny.")), null);
        assertNotApplied(result, "a move to § 5 was not understood", "not understood");
        assertLedd(result, "§ 5", "Fem.");
        assertLedd(result, "§ 6", "Ny.", "Mer.");
    }

    /** A law with a convention in it has two § 5: we cannot know which, so both are marked. */
    @Test
    void severalWithTheSameNumber() {
        StructuredLaw law = threeLedd();
        law.chapters.get(0).provisions.add(provision("§ 5", "I konvensjonen", new Unit("En.")));
        Consolidated result = change(law, "! § 5 annet ledd skal lyde:", "Ny.");
        assertNotApplied(result, "several § 5");
        assertEquals(2, result.law.chapters.get(0).provisions.stream().filter(p -> p.uncertain.contains("LOV-2000-01-01-1")).count());
    }

    // ---- Chapters

    @Test
    void replaceChapter() {
        Consolidated result = change(twoChapters(), "! Kapittel 2 skal lyde:", "! Kapittel 2. Ny slutt", "§ 8 Åtte", "Ett.", "To.",
                "! I. Del", "§ 10 Ti", "Tre.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 1. Formål: § 1", "Kapittel 2. Ny slutt: § 8", "I. Del: § 10");
        assertLedd(result, "§ 8", "Ett.", "To.");
        assertEquals(result.law.chapters.get(1), result.law.chapters.get(2).parent);
    }

    /** Folketrygdloven chapter 4 in LOV-1998-06-18-38 starts with "Bestemmelser om - formål står i § 4-1". */
    @Test
    void textBeforeTheFirstProvisionOfAChapter() {
        Consolidated result = change(twoChapters(), "! Kapittel 2 skal lyde:", "! Kapittel 2. Ny slutt", "Bestemmelser om", "a) formål står i § 8", "b) klage står i § 10",
                "§ 8 Åtte", "Ett.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 1. Formål: § 1", "Kapittel 2. Ny slutt: § 8");
        assertEquals(Collections.singletonList("Bestemmelser om\na) formål står i § 8\nb) klage står i § 10"),
                result.law.chapters.get(1).texts.stream().map(Unit::allText).collect(Collectors.toList()));
        assertLedd(result, "§ 8", "Ett.");
    }

    /** LOV-2001-06-15-82, chapter 5A: older pages have "§ 5A-1. (Systemansvaret)" as a line of its own, and no header. */
    @Test
    void provisionHeadersThatAreLinesInAChapter() {
        Consolidated result = change(twoChapters(), "! Nytt kapittel 3A skal lyde:", "! Kapittel 3A. Ansvar", "! § 3A-1. (Ansvaret)", "Ett.", "To.", "! I. Del", "! § 3A-2 a. Klage", "Tre.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 1. Formål: § 1", "Kapittel 2. Slutt: § 8, § 9", "Kapittel 3A. Ansvar: § 3A-1", "I. Del: § 3A-2 a");
        assertEquals("(Ansvaret)", result.law.provision("3a-1").title);
        assertLedd(result, "§ 3A-1", "Ett.", "To.");
        assertNotApplied(change(twoChapters(), "! Nytt kapittel 3 skal lyde:", "! Kapittel 3. Ansvar", "! § 10. Ansvaret", "! § 9. Klage", "Tre."), "§ 10 has no text");
    }

    /** Folketrygdloven § 14-16: LOV-2006-06-16-21 still changes the old §, as the chapter from LOV-2006-04-21-10 is not in force yet. */
    @Test
    void changeOfTheTextFromBeforeTheNewOne() {
        String old = "Adopsjonspenger kan ytes gradert dersom begge foreldrene arbeider deltid gjennom stønadsperioden";
        StructuredLaw law = law(new Chapter("Kapittel 1. Stønad", 1), provision("§ 5", null, new Unit(old + "."), new Unit("Andre.")));
        for (String[] whole : new String[][]{{"! § 5 skal lyde:"}, {"! Kapittel 1 skal lyde:", "! Kapittel 1. Stønad"}}) {
            List<String> first = new ArrayList<>(Arrays.asList(whole));
            first.add(0, Pages.TEST_LAW);
            first.addAll(Arrays.asList("§ 5 Fem", "Foreldrepenger følger arbeidstakerens uttak.", "To."));
            Announcement written = read("LOV-2010-12-10-72", first.toArray(new String[0]));
            Consolidated result = Consolidator.consolidate(law.copy(), Arrays.asList(written,
                    read("LOV-2011-01-01-1", Pages.TEST_LAW, "! § 5 første ledd skal lyde:", old + " samlet.", "! § 5 annet ledd skal lyde:", "Ny to.")), null);
            assertNotApplied(result, "it changes the text § 5 had before it was written anew", "another change of § 5 was left out");
            assertLedd(result, "§ 5", "Foreldrepenger følger arbeidstakerens uttak.", "To.");
            assertNotApplied(Consolidator.consolidate(law.copy(), Arrays.asList(written,
                    read("LOV-2011-01-01-1", Pages.TEST_LAW, "! § 5 første ledd skal lyde:", old + " samlet.", "! Nåværende første og annet ledd blir annet og tredje ledd.")), null));
            assertNotApplied(Consolidator.consolidate(law.copy(), Arrays.asList(written, read("LOV-2011-01-01-1", Pages.TEST_LAW, "! § 5 første ledd skal lyde:", "Adopsjonspenger kan ytes.")), null));
        }
    }

    /** Folketrygdloven chapter 9 in LOV-1997-12-19-99: "Nytt kapittel 9" is the old one rewritten, when all the old §§ are in it. */
    @Test
    void newChapterInTheOldOnesPlace() {
        Consolidated result = change(twoChapters(), "! Nytt kapittel 2 skal lyde:", "! Kapittel 2. Ny slutt", "§ 8 Åtte", "Ny åtte.", "§ 9 Ni", "Ny ni.", "§ 10 Ti", "Ti.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 1. Formål: § 1", "Kapittel 2. Ny slutt: § 8, § 9, § 10");
        assertLedd(result, "§ 8", "Ny åtte.");
        assertNotApplied(change(twoChapters(), "! Nytt kapittel 2 skal lyde:", "! Kapittel 2. Ny slutt", "§ 8 Åtte", "Ny åtte."), "there is a § 8 already");
    }

    /** LOV-2004-07-02-60 and LOV-2002-12-20-107: "Kapittel IV A" and "Kapittel II a" of politiloven. */
    @Test
    void newChapterWithARomanNumberAndALetter() {
        StructuredLaw law = law(new Chapter("Kapittel I. Formål", 1), provision("§ 1", null, new Unit("En.")));
        law.chapters.add(new Chapter("Kapittel II. Regler", 1));
        law.chapters.get(1).provisions.add(provision("§ 2", null, new Unit("To.")));
        Consolidated result = change(law, "! Nytt kapittel I A skal lyde:", "! Kapittel I A. Fører", "§ 1 a Krav", "x", "! Nytt kapittel II a skal lyde:", "! Kapittel II a – regler om identitet",
                "§ 2 a Navn", "y");
        assertNotApplied(result);
        result = change(result.law, "! I kapittel I A skal ny § 1 b lyde:", "§ 1 b Alder", "z");
        assertNotApplied(result);
        assertOutline(result, "Kapittel I. Formål: § 1", "Kapittel I A. Fører: § 1 a, § 1 b", "Kapittel II. Regler: § 2", "Kapittel II a – regler om identitet: § 2 a");
    }

    /** LOV-2004-07-02-60: the line about the §§ is not the text of the new chapter. */
    @Test
    void newChapterThatGathersProvisions() {
        Consolidated result = Consolidator.consolidate(twoChapters(), Collections.singletonList(read("LOV-2010-12-10-72", Pages.TEST_LAW,
                "! Nytt kapittel I A skal lyde:", "! Kapittel I A. Tjenesten", "! § 8 og § 9 samles i nytt kapittel I A.")), null);
        assertNotApplied(result, "not understood");
        assertTrue(result.law.chapters.stream().allMatch(c -> c.texts.isEmpty()));
    }

    /** LOV-1997-12-19-99: legemiddelloven gets "Kap. VIII a", and "Ny § 25a skal lyde:" on a line of its own. */
    @Test
    void newChapterWithItsProvisionsOnTheNextLines() {
        Consolidated result = change(twoChapters(), "! Nytt kapittel 1 a skal lyde:", "! Kapittel 1 a. Stoffer", "! Ny § 1 a skal lyde:", "x", "! Ny § 1 b skal lyde:", "y", "! § 8 skal lyde:", "z", "! Ny § 10 skal lyde:", "w");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 1. Formål: § 1", "Kapittel 1 a. Stoffer: § 1 a, § 1 b", "Kapittel 2. Slutt: § 8, § 9, § 10");
        assertOutline(change(twoChapters(), "! Ny § 1 a skal lyde:", "x", "! Nytt kapittel 1 a skal lyde:", "! Kapittel 1 a. Stoffer"), "Kapittel 1. Formål: § 1, § 1 a", "Kapittel 1 a. Stoffer: ", "Kapittel 2. Slutt: § 8, § 9");
    }

    /** LOV-1996-06-07-25: § 9 and § 11 a of verdipapirhandelloven stand in the chapters 2 and 2 a, and become § 2-1 and § 2a-1. */
    @Test
    void provisionThatGetsTheNumberOfItsChapter() {
        Consolidated result = change(twoChapters(), "! § 1 blir ny § 1-1.", "! § 8 blir ny § 2-1.", "! § 9 blir ny § 2-2.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 1. Formål: § 1-1", "Kapittel 2. Slutt: § 2-1, § 2-2");
    }

    /** LOV-2020-06-19-91: chapter V A of barnehageloven becomes VII, the old VII becomes XI, and "§§ 19 a til 19 j blir nye §§ 31 til 40 i kapittel VII". */
    @Test
    void provisionsThatMoveWithinAChapterThatGetsTheNumberOfAnother() {
        StructuredLaw law = twoChapters();
        Chapter third = new Chapter("Kapittel 3. Ikrafttredelse", 1);
        third.provisions.add(provision("§ 12", null, new Unit("Tolv.")));
        law.chapters.add(third);
        Consolidated result = change(law, "! Nåværende kapittel 3 blir kapittel 5.", "! Nåværende kapittel 2 blir kapittel 3.", "! Nåværende § 12 blir ny § 40 i kapittel 5.",
                "! Nåværende §§ 8 og 9 blir nye §§ 31 og 32 i kapittel 3.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 1. Formål: § 1", "Kapittel 3. Slutt: § 31, § 32", "Kapittel 5. Ikrafttredelse: § 40");
    }

    /** LOV-2023-06-16-44: the old chapter 19 of skatteloven moves, in a line that is not understood. */
    @Test
    void newChapterForOneThatMovesInAnUnreadLine() {
        assertNotApplied(Consolidator.consolidate(twoChapters(), Collections.singletonList(read("LOV-2010-12-10-72", Pages.TEST_LAW,
                "! Nytt kapittel 2 skal lyde:", "! Kapittel 2. Ny", "§ 8 Åtte", "Ny.", "§ 9 Ni", "Ny.",
                "! Nåværende kapittel 2 og 3 blir nytt kapittel 3 og kapittel 4. Tilhørende paragrafer omnummereres tilsvarende.")), null),
                "a move of chapter 2 was not understood", "not understood");
    }

    /** Straffegjennomføringsloven has a chapter 3 A from LOV-2021-12-17-149, which was in force for a time, and one from LOV-2023-06-20-78. */
    @Test
    void oldChapterBesideANewOneWithItsNumberIsUncertain() {
        Consolidated result = change(twoChapters(), "! Nytt kapittel 2 skal lyde:", "! Kapittel 2. Ny", "§ 7 Sju", "Ny.");
        assertNotApplied(result);
        assertEquals(Collections.singletonList("LOV-2000-01-01-1"), result.law.provision("8").uncertain);
        assertEquals(Collections.emptyList(), result.law.provision("7").uncertain);
        assertEquals(Collections.emptyList(), result.law.provision("1").uncertain);
    }

    /** Folketrygdloven has its chapters inside "Del I", "Del II" ...: "Kapittel 11 A" stood after chapter 26. */
    @Test
    void newChapterInALawWithParts() {
        StructuredLaw law = new StructuredLaw("LOV-1990-02-01-7", "Testloven");
        for (int part = 0; part < 2; part++) {
            Chapter del = new Chapter(part == 0 ? "Del I Start" : "Del II Slutt", 1);
            law.chapters.add(del);
            for (int number = part * 2 + 1; number <= part * 2 + 2; number++) {
                Chapter chapter = new Chapter("Kapittel " + number, 2);
                chapter.parent = del;
                chapter.provisions.add(provision("§ " + number + "-1", null, new Unit("x")));
                law.chapters.add(chapter);
            }
        }
        Consolidated result = change(law.copy(), "! Nytt kapittel 2 A skal lyde:", "! Kapittel 2 A. Nytt", "§ 2-7 Sju", "y", "! I. Mer", "§ 2-8 Åtte", "z");
        assertNotApplied(result);
        assertOutline(result, "Del I Start: ", "Kapittel 1: § 1-1", "Kapittel 2: § 2-1", "Kapittel 2 A. Nytt: § 2-7", "I. Mer: § 2-8", "Del II Slutt: ", "Kapittel 3: § 3-1", "Kapittel 4: § 4-1");
        assertEquals(result.law.chapters.get(0), result.law.chapters.get(3).parent);
        law.chapters.add(new Chapter("Kapittel 1 Endringer i andre lover", 1));
        assertOutline(change(law, "! Nytt kapittel 2 A skal lyde:", "! Kapittel 2 A. Nytt", "§ 2-7 Sju", "y"), "Del I Start: ", "Kapittel 1: § 1-1", "Kapittel 2: § 2-1",
                "Kapittel 2 A. Nytt: § 2-7", "Del II Slutt: ", "Kapittel 3: § 3-1", "Kapittel 4: § 4-1", "Kapittel 1 Endringer i andre lover: ");
    }

    /** Plan- og bygningsloven left out chapters 16-18 and 20-33, and LOV-2009-05-08-27 gave them, some in a new "Del". */
    @Test
    void severalChaptersWhereTheLawHasNone() {
        StructuredLaw law = new StructuredLaw("LOV-1990-02-01-7", "Testloven");
        for (String line : new String[]{"Første del: Start", "Kapittel 1 En", "Tredje del: Slutt", "Kapittel 5 Fem"}) {
            Chapter chapter = new Chapter(line, line.startsWith("Kap") ? 2 : 1);
            chapter.parent = chapter.level == 2 ? law.chapters.get(law.chapters.size() - 1) : null;
            law.chapters.add(chapter);
        }
        law.chapters.get(1).provisions.add(provision("§ 1-1", null, new Unit("x")));
        law.chapters.get(3).provisions.add(provision("§ 5-1", null, new Unit("x")));
        String[] lines = {"! Kapitlene 2-4 skal lyde:", "! Første del: Start", "! Kapittel 2 To", "§ 2-1 To", "y", "! Andre del: Midt", "! Kapittel 3 Tre", "§ 3-1 Tre", "y",
                "! Kapittel 4 Fire", "§ 4-1 Fire", "y"};
        Consolidated result = change(law.copy(), lines);
        assertNotApplied(result);
        assertOutline(result, "Første del: Start: ", "Kapittel 1 En: § 1-1", "Kapittel 2 To: § 2-1", "Andre del: Midt: ", "Kapittel 3 Tre: § 3-1", "Kapittel 4 Fire: § 4-1",
                "Tredje del: Slutt: ", "Kapittel 5 Fem: § 5-1");
        assertEquals("Andre del: Midt", result.law.chapters.get(5).parent.name);
        assertNotApplied(change(law.copy(), "! Kapittel 6 skal lyde:", "! Kapittel 6 Seks", "§ 6-1 Seks", "y"), "no chapter 6");
        assertNotApplied(change(law.copy(), "! I lov 1. februar 1990 nr. 7 om test skal nytt midlertidig kapittel 2 lyde:", "! Kapittel 2 To", "§ 2-1 To", "y"), "no chapter 2");
        assertNotApplied(change(law.copy(), "! Kapittel 2 skal lyde:", "! Tredje del: Slutt", "! Kapittel 2 To", "§ 2-1 To", "y"), "chapter 2 is not beside the others of Tredje del: Slutt");
    }

    /** Straffeloven was passed with an empty "Annen del". LOV-2008-03-07-4 gave chapters 16-20, and LOV-2009-06-19-74 21-31. */
    @Test
    void chaptersOfAnEmptyPart() {
        StructuredLaw law = new StructuredLaw("LOV-1990-02-01-7", "Testloven");
        for (String line : new String[]{"Første del. Alminnelige regler", "Kapittel 1. En", "Annen del", "Tredje del. Slutt"}) {
            Chapter chapter = new Chapter(line, line.startsWith("Kap") ? 2 : 1);
            chapter.parent = chapter.level == 2 ? law.chapters.get(0) : null;
            law.chapters.add(chapter);
        }
        law.chapters.get(1).provisions.add(provision("§ 1", null, new Unit("x")));
        law.chapters.get(3).provisions.add(provision("§ 401", null, new Unit("x")));
        Announcement whole = read("LOV-2010-12-10-72", Pages.TEST_LAW, "! Annen del skal lyde:", "! Annen del. Handlingene", "! Kapittel 2. To", "§ 101 To", "y", "! Kapittel 3. Tre", "§ 102 Tre", "y");
        assertEquals(Collections.emptyList(), whole.unknown);
        Announcement more = read("LOV-2011-01-01-1", Pages.TEST_LAW, "! Nye kapitler 4 til 5 plasseres i annen del, og skal lyde:", "! Kapittel 4. Fire", "§ 103 Fire", "y", "! Kapittel 5. Fem", "§ 104 Fem", "y");
        assertEquals(Collections.emptyList(), more.unknown);
        Consolidated result = Consolidator.consolidate(law.copy(), Arrays.asList(whole, more), null);
        assertNotApplied(result);
        assertOutline(result, "Første del. Alminnelige regler: ", "Kapittel 1. En: § 1", "Annen del. Handlingene: ", "Kapittel 2. To: § 101", "Kapittel 3. Tre: § 102", "Kapittel 4. Fire: § 103",
                "Kapittel 5. Fem: § 104", "Tredje del. Slutt: § 401");
        assertEquals("Annen del. Handlingene", result.law.chapters.get(6).parent.name);
        assertOutline(Consolidator.consolidate(law.copy(), Collections.singletonList(more), null), "Første del. Alminnelige regler: ", "Kapittel 1. En: § 1", "Annen del: ",
                "Kapittel 4. Fire: § 103", "Kapittel 5. Fem: § 104", "Tredje del. Slutt: § 401");
        law.chapters.get(3).provisions.add(provision("§ 101", null, new Unit("x")));
        assertNotApplied(Consolidator.consolidate(law.copy(), Collections.singletonList(whole), null), "there is a § 101 already", "the first chapter of its part was left out");
    }

    /** LOV-2008-03-07-4 and LOV-2009-06-19-74: the old §§ 101 and 102 of straffeloven make room for the new ones. */
    @Test
    void movesWithWordsBetween() {
        StructuredLaw law = law(new Chapter("Kapittel 1", 1), provision("§ 101", null, new Unit("x")), provision("§ 102", null, new Unit("y")));
        Consolidated result = change(law, "! § 101 i lov 1. februar 1990 nr. 7 blir § 401, og skal lyde slik:", "§ 401 Ny", "Ny x.",
                "! De delene av § 102 i lov 1. februar 1990 nr. 7 som ikke allerede er satt i kraft, blir § 402, og skal lyde slik:", "§ 402 Ny", "Ny y.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 1: § 401, § 402");
        Announcement own = read("LOV-2011-01-01-1", Pages.TEST_LAW, "! Nåværende § 401 blir § 411 som innleder tredje del og som skal lyde:", "= § 411 Ny", "Nyere x.",
                "! 3. I lov 13. juni 1975 nr. 39 om utlevering av lovbrytere mv. skal § 9 annet punktum lyde:", "Z.",
                "! Nåværende § 402 blir § 412 og skal lyde:", "§ 412 Ny", "Nyere y.");
        assertEquals(Collections.emptyList(), own.unknown);
        assertEquals(Collections.emptyList(), own.amendments.get(0).madeIn);
        assertEquals(2, own.amendments.get(2).madeIn.size());
        result = Consolidator.consolidate(result.law, Collections.singletonList(own), null);
        assertNotApplied(result);
        assertOutline(result, "Kapittel 1: § 411, § 412");
        assertEquals("Ny", result.law.provision("411").title);
        assertLedd(result, "§ 411", "Nyere x.");
    }

    /** LOV-2008-03-07-4: the line was a heading in chapter 20 of straffeloven. */
    @Test
    void openingWithANameWeDoNotKnowIsNotText() {
        Consolidated result = change(twoChapters(), "! Kapittel 2 skal lyde:", "! Kapittel 2. Ny", "§ 8 Åtte", "x", "! I straffeloven 2005 tredje del gjøres følgende endringer:",
                "! § 1 i lov 1. februar 1990 nr. 7 blir § 4, og skal lyde slik:", "§ 4 Ny", "Ny fire.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 1. Formål: § 4", "Kapittel 2. Ny: § 8");
    }

    /** LOV-2000-06-23-56 gives "§ 3-4 (Medisinsk-faglig rådgivning)", which LOV-1999-07-02-64 had made § 3-5. */
    @Test
    void textOfAProvisionThatHasMoved() {
        StructuredLaw law = law(new Chapter("Kapittel 3", 1), provision("§ 3-4", "Medisinsk-faglig rådgivning", new Unit("Kommunen skal ha en eller flere leger til å utføre medisinsk-faglige oppgaver innen helsetjenesten, herunder miljørettet helsevern og beredskap")));
        Announcement moves = read("LOV-2010-12-10-72", Pages.TEST_LAW, "! Nåværende § 3-4 blir ny § 3-5.", "! Ny § 3-4 skal lyde:", "§ 3-4 Taushetsplikt", "Enhver som utfører tjeneste, har taushetsplikt etter forvaltningsloven.");
        assertNotApplied(Consolidator.consolidate(law.copy(), Arrays.asList(moves, read("LOV-2011-01-01-1", Pages.TEST_LAW, "! § 3-4 skal lyde:", "! § 3-4 (Medisinsk-faglig rådgivning)",
                "Kommunen ansetter leger.")), null), "the text is of § 3-5");
        Consolidated result = Consolidator.consolidate(law, Arrays.asList(moves, read("LOV-2011-01-01-1", Pages.TEST_LAW, "! § 3-4 skal lyde:", "§ 3-4 Medisinsk-faglig rådgivning",
                "Kommunen skal ha en eller flere kommuneleger til å utføre medisinsk-faglige oppgaver innen helsetjenesten, herunder miljørettet helsevern og beredskap.")), null);
        assertNotApplied(result, "the text is of § 3-5");
        assertEquals("Taushetsplikt", result.law.provision("3-4").title);
    }

    /** LOV-1992-09-18-105: "§ 10 (Valg av tilflyttingskommune) skal lyde:", and then only the text. */
    @Test
    void titleInTheInstruction() {
        Consolidated result = change(twoChapters(), "! § 8 (Valg av kommune) skal lyde:", "x", "! Ny § 10 Godkjenning av former skal lyde:", "y", "! § 9 skal lyde:", "z");
        assertNotApplied(result);
        assertEquals("(Valg av kommune)", result.law.provision("8").title);
        assertEquals("Godkjenning av former", result.law.provision("10").title);
    }

    /** Eiendomsmeglingsloven 1989 § 2-5 has "(1) (2)" as one list, and "første ledd skal lyde:" took both ledd. */
    @Test
    void leddThatAreAList() {
        Unit list = new Unit("");
        list.items.add(new Unit("1", "Foretaket skal stille sikkerhet."));
        list.items.add(new Unit("2", "Departementet kan godta annen sikkerhet."));
        StructuredLaw law = law(new Chapter("Kapittel 2", 1), provision("§ 2-5", null, list));
        Consolidated result = change(law.copy(), "! § 2-5 første ledd skal lyde:", "Ny.");
        assertNotApplied(result);
        assertLedd(result, "§ 2-5", "Ny.", "Departementet kan godta annen sikkerhet.");
        result = change(law.copy(), "! § 2-5 første ledd nr. 2 skal lyde:", "2) Ny.");
        assertNotApplied(result);
        assertEquals("Ny.", result.law.provision("2-5").ledd.get(0).items.get(1).text);
        list.items.get(0).items.add(new Unit("1", "bank"));
        list.items.get(0).items.add(new Unit("2", "advokat"));
        result = change(law(new Chapter("Kapittel 2", 1), provision("§ 2-5", null, list)), "! § 2-5 første ledd nr. 2 skal lyde:", "2) Ny.");
        assertNotApplied(result);
        assertEquals("Ny.", result.law.provision("2-5").ledd.get(0).items.get(1).text);
        assertEquals("Departementet kan godta annen sikkerhet.", result.law.provision("2-5").ledd.get(1).text);
    }

    /** In LOV-2008-03-07-4 the first line for § 102 comes after changes of other laws. */
    @Test
    void moveThatNamesItsLaw() {
        Announcement read = read("LOV-2010-12-10-72", "! I lov 2. mars 1991 nr. 8 om noe annet skal § 3 lyde:", "§ 3 Tre", "x",
                "! De delene av § 102 i lov 1. februar 1990 nr. 7 som ikke allerede er satt i kraft, blir § 402, og skal lyde slik:", "§ 402 Ny", "Ny y.");
        assertEquals("LOV-1990-02-01-7", read.amendments.get(1).lawId);
        assertEquals("102", read.amendments.get(1).operation.place.get(0).value);
    }

    /** LOV-2022-06-17-69: "Kapittel 1-7 skal lyde:", and LOV-2009-06-19-46: "Nye kapitler 2b og 2c skal lyde:" */
    @Test
    void severalChaptersInOneLine() {
        assertOutline(change(twoChapters(), "! Kapittel 1-2 skal lyde:", "! Kapittel 1. Ny", "§ 1 En", "x", "! Kapittel 2. Nyere", "§ 8 Åtte", "x"),
                "Kapittel 1. Ny: § 1", "Kapittel 2. Nyere: § 8");
        assertOutline(change(twoChapters(), "! Nye kapitler 1a og 1b skal lyde:", "! Kapittel 1a. Ny", "§ 2 To", "x", "! Kapittel 1b. Nyere", "§ 3 Tre", "x"),
                "Kapittel 1. Formål: § 1", "Kapittel 1a. Ny: § 2", "Kapittel 1b. Nyere: § 3", "Kapittel 2. Slutt: § 8, § 9");
    }

    @Test
    void insertChapterAndRenumber() {
        Consolidated result = change(twoChapters(), "! Nytt kapittel 2 skal lyde:", "! Kapittel 2. Nytt", "§ 5 Fem", "Fem.",
                "! Nåværende kapittel 2 blir nytt kapittel 3.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 1. Formål: § 1", "Kapittel 2. Nytt: § 5", "Kapittel 3. Slutt: § 8, § 9");
    }

    @Test
    void newPartOfChapter() {
        Consolidated result = change(twoChapters(), "! I kapittel 2 skal nytt avsnitt II lyde:", "! II. Mer", "§ 10 Ti", "Ti.", "§ 11 Elleve", "Elleve.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 1. Formål: § 1", "Kapittel 2. Slutt: § 8, § 9, § 10, § 11");
        assertEquals("II. Mer", result.law.provision("10").headingBefore);
    }

    @Test
    void provisionThatIsInAnotherChapter() {
        assertNotApplied(change(twoChapters(), "! Nytt kapittel 3 skal lyde:", "! Kapittel 3. Nytt", "§ 8 Åtte", "x"), "there is a § 8 already");
    }

    /** Skatteloven in LOV-2026-12-18-87: an earlier move was not read, so there is no chapter 21 to move. */
    @Test
    void moveOfSeveralChaptersIsAppliedWholeOrNotAtAll() {
        Consolidated result = change(twoChapters(), "! Nåværende kapittel 2 og kapittel 3 blir kapittel 3 og nytt kapittel 4.");
        assertNotApplied(result, "no chapter 3", "no chapter 3");
        assertOutline(result, "Kapittel 1. Formål: § 1", "Kapittel 2. Slutt: § 8, § 9");
        result = change(twoChapters(), "! Nåværende kapittel 1 og 2 blir kapittel 2 og nytt kapittel 3.");
        assertNotApplied(result);
        assertOutline(result, "Kapittel 2. Formål: § 1", "Kapittel 3. Slutt: § 8, § 9");
    }

    /** Seen in LOV-2020-06-23-98: the places are those before the change, also when the chapters move down. */
    @Test
    void chaptersMoveDown() {
        for (String[] lines : new String[][]{
                {"! Nåværende kapittel 1 og 2 blir kapittel 0 og 1."},
                {"! Nåværende kapittel 1 blir kapittel 0.", "! Nåværende kapittel 2 blir kapittel 1."}}) {
            Consolidated result = change(twoChapters(), lines);
            assertNotApplied(result);
            assertOutline(result, "Kapittel 0. Formål: § 1", "Kapittel 1. Slutt: § 8, § 9");
        }
    }

    /** Skatteloven again: "Kapittel 20 skal lyde" must not replace the old chapter 20 that did not move away. */
    @Test
    void newTextForAChapterWhoseMoveWasLeftOut() {
        Consolidated result = change(twoChapters(), "! Kapittel 2 skal lyde:", "! Kapittel 2. Nytt", "§ 5 Fem", "Fem.",
                "! Nåværende kapittel 2 og kapittel 3 blir kapittel 3 og nytt kapittel 4.");
        assertNotApplied(result, "a move of chapter 2 was left out", "no chapter 3", "no chapter 3");
        assertOutline(result, "Kapittel 1. Formål: § 1", "Kapittel 2. Slutt: § 8, § 9");
    }

    /** Seen in LOV-2013-06-21-55: the heading of a new chapter 3 is not for the old one, which becomes chapter 4. */
    @Test
    void headingOfANewChapterIsNotForTheOldOneWithItsNumber() {
        for (String line : new String[]{"! I nytt kapittel 2 skal kapitteloverskriften lyde:", "! Overskriften til nytt kapittel 2 skal lyde:"}) {
            Consolidated result = change(twoChapters(), line, "Kapittel 2. Nytt", "! Nåværende kapittel 2 blir nytt kapittel 3.");
            assertNotApplied(result, "the heading is for a new chapter 2");
            assertOutline(result, "Kapittel 1. Formål: § 1", "Kapittel 3. Slutt: § 8, § 9");
        }
        assertOutline(change(twoChapters(), "! I kapittel 2 skal kapitteloverskriften lyde:", "Kapittel 2. Nytt"),
                "Kapittel 1. Formål: § 1", "Kapittel 2. Nytt: § 8, § 9");
    }

    // ---- Several announcements

    private static Announcement newSix(String lawId, String text, String law) {
        return read(lawId, "I lov " + law + " om noe gjøres følgende endringer:", "! § 6 skal lyde:", text);
    }

    @Test
    void onlyThisLawAndInOrder() {
        Consolidated result = Consolidator.consolidate(threeLedd(), Arrays.asList(
                newSix("LOV-2002-01-01-1", "Sist.", "1. februar 1990 nr. 7"),
                newSix("LOV-2001-01-01-10", "Midt.", "1. februar 1990 nr. 7"),
                newSix("LOV-2001-01-01-9", "Først.", "1. februar 1990 nr. 7"),
                newSix("LOV-2003-01-01-1", "Annen lov.", "2. mai 1991 nr. 3")), null);
        assertLedd(result, "§ 6", "Sist.");
        assertEquals(Arrays.asList("LOV-2001-01-01-9", "LOV-2001-01-01-10", "LOV-2002-01-01-1"),
                result.applied.stream().map(c -> c.changedBy).collect(Collectors.toList()));
    }

    @Test
    void upToADay() {
        List<Announcement> a = Collections.singletonList(read("LOV-2002-01-01-1", Pages.TEST_LAW, "! § 6 oppheves."));
        assertOutline(Consolidator.consolidate(threeLedd(), a, "2001-12-31"), "null: § 5, § 6");
        assertOutline(Consolidator.consolidate(threeLedd(), a, "2002-01-01"), "null: § 5");
    }

    @Test
    void inForce() {
        assertEquals("2002-07-01", inForce("Loven trer i kraft 1. juli 2002."));
        assertEquals("Kongen", inForce("Loven trer i kraft fra den tid Kongen bestemmer."));
        assertEquals("2000-01-01", inForce("Endringene under I trer i kraft straks."));
        assertEquals("null", inForce("Endringene under II trer i kraft straks."));
        assertEquals("null", inForce("Endringen i § 6 trer i kraft 1. juli 2002, resten 1. januar 2003."));
    }

    private static String inForce(String line) {
        return String.valueOf(change(threeLedd(), "! § 6 oppheves.", "# III", line).applied.get(0).inForce);
    }

    @Test
    void unknownMakesItIncomplete() {
        Announcement a = Pages.changes("! § 6 tabellen skal lyde:", "x");
        Consolidated result = Consolidator.consolidate(threeLedd(), Collections.singletonList(a), null);
        assertNotApplied(result, "not understood");
        assertFalse(result.isComplete());
    }

    @Test
    void listedAsChangedButNothingRead() {
        Announcement a = new Announcement("LOV-2002-01-01-1", "Lov om endringer i lover", Arrays.asList("LOV-1980-01-01-1", LAW));
        assertNotApplied(Consolidator.consolidate(threeLedd(), Collections.singletonList(a), null), "listed as changed, but no change was read");
    }

    @Test
    void repealedLaw() {
        Announcement a = read("LOV-2002-01-01-1", "Fra samme tid oppheves lov 1. februar 1990 nr. 7 om testing.");
        assertEquals("LOV-2002-01-01-1", Consolidator.consolidate(threeLedd(), Collections.singletonList(a), null).repealedBy);
    }

    // ---- After a change that was left out

    /** Skatteloven § 10-40: as announced, and with a rewrite in 2005 that is not read. */
    private static Consolidated afterRewriteNotRead(String... lines) {
        StructuredLaw law = law(new Chapter(null, 0),
                provision("§ 10-39", null, new Unit("Før."), new Unit("Mer.")),
                provision("§ 10-40", "Virkeområde", new Unit("En."), new Unit("To."), new Unit("Tre.")),
                provision("§ 10-43", null, new Unit("Gammel."), new Unit("Også gammel.")));
        return Consolidator.consolidate(law, Arrays.asList(
                read("LOV-2005-06-17-74", Pages.TEST_LAW, "! §§ 10-40 til 10-48 med deloverskrift skal lyde:", "Ny tekst."),
                read("LOV-2024-06-25-61", withTestLaw(lines))), null);
    }

    private static String[] withTestLaw(String... lines) {
        List<String> all = new ArrayList<>(Arrays.asList(lines));
        all.add(0, Pages.TEST_LAW);
        return all.toArray(new String[0]);
    }

    @Test
    void editByPositionAfterRewriteThatWasLeftOut() {
        Consolidated result = afterRewriteNotRead("! § 10-40 andre ledd skal lyde:", "Ny.");
        assertNotApplied(result, "not understood", "an earlier change of § 10-40 was left out");
        assertLedd(result, "§ 10-40", "En.", "To.", "Tre.");
    }

    @Test
    void editByPositionIsReadAgainWhenTheWholeProvisionIsReplaced() {
        Consolidated result = afterRewriteNotRead("! § 10-43 skal lyde:", "§ 10-43 Ny", "Ny første.", "Ny andre.");
        Announcement later = read("LOV-2025-01-01-1", Pages.TEST_LAW, "! § 10-43 andre ledd skal lyde:", "Nyere.");
        result = Consolidator.consolidate(result.law, Collections.singletonList(later), null);
        assertNotApplied(result);
        assertLedd(result, "§ 10-43", "Ny første.", "Nyere.");
    }

    @Test
    void whatDoesNotGoByPositionIsStillAppliedAfterAChangeThatWasLeftOut() {
        Consolidated result = afterRewriteNotRead("! § 10-40 overskriften skal lyde:", "Nytt navn", "! I § 10-40 erstattes «Tre» med «3».",
                "! § 10-39 andre ledd skal lyde:", "Ny.");
        assertNotApplied(result, "not understood");
        assertEquals("Nytt navn", result.law.provision("10-40").title);
        assertLedd(result, "§ 10-40", "En.", "To.", "3.");
        assertLedd(result, "§ 10-39", "Før.", "Ny.");
    }

    @Test
    void provisionsOfAnUnreadChangeAreMarkedUncertain() {
        Consolidated result = afterRewriteNotRead("! § 10-40 overskriften skal lyde:", "Nytt navn");
        assertEquals(Collections.singletonList("LOV-2005-06-17-74"), result.law.provision("10-43").uncertain);
        assertEquals(Collections.emptyList(), result.law.provision("10-39").uncertain);
    }

    /** Seen in LOV-2010-06-25-41: "§ 5 tabellen skal lyde:", then "Sjette ledd skal lyde:". */
    @Test
    void unreadLineWithoutProvisionIsAboutTheOneBefore() {
        Consolidated result = Consolidator.consolidate(threeLedd(), Arrays.asList(
                read("LOV-2010-12-10-72", Pages.TEST_LAW, "! § 5 annet ledd skal lyde:", "Ny.", "! Tredje ledd tabellen skal lyde:", "x"),
                read("LOV-2011-01-01-1", Pages.TEST_LAW, "! § 5 tredje ledd skal lyde:", "Ny.")), null);
        assertNotApplied(result, "not understood", "an earlier change of § 5 was left out");
    }

    @Test
    void provisionsInTheTextOfAnUnreadChange() {
        Consolidated result = Consolidator.consolidate(threeLedd(), Arrays.asList(
                read("LOV-2010-12-10-72", Pages.TEST_LAW, "! Første del med tabell skal lyde:", "§ 5 Navn", "x"),
                read("LOV-2011-01-01-1", Pages.TEST_LAW, "! § 5 tredje ledd skal lyde:", "Ny.")), null);
        assertNotApplied(result, "not understood", "an earlier change of § 5 was left out");
    }

    /** § 15-11 in LOV-2009-06-19-39: the old one would be lost. */
    @Test
    void newTextWhereAnUnreadMoveTakesTheOldOneAway() {
        String move = "! Nåværende annet ledd blir nytt tredje ledd foran det andre.";
        Consolidated result = Consolidator.consolidate(threeLedd(), Collections.singletonList(
                read("LOV-2010-12-10-72", Pages.TEST_LAW, "! § 5 annet ledd skal lyde:", "Ny.", move, "! § 6 første ledd skal lyde:", "Ny.")), null);
        assertNotApplied(result, "a move in § 5 was not understood", "not understood");
        assertLedd(result, "§ 5", "En. To. Tre.", "Andre.", "Tredje.");
    }

    /** § 2-38 of LOV-1999-03-26-14 in LOV-2008-06-27-60: bokstav k was lost. */
    @Test
    void newBokstavWhereAnUnreadMoveTakesTheOldOneAway() {
        String move = "! Nåværende første ledd bokstav a blir ny bokstav b foran det andre.";
        Consolidated result = Consolidator.consolidate(threeLedd(), Collections.singletonList(
                read("LOV-2010-12-10-72", Pages.TEST_LAW, "! § 5 første ledd skal lyde:", "Ny.", move)), null);
        assertNotApplied(result, "a move in § 5 was not understood", "not understood");
    }

    @Test
    void provisionsOfAChapterThatWasLeftOut() {
        Consolidated result = Consolidator.consolidate(twoChapters(), Arrays.asList(
                read("LOV-2010-12-10-72", Pages.TEST_LAW, "! Kapittel 2 skal lyde:", "! Kapittel 2. Ny slutt", "§ 1 En", "x", "§ 8 Åtte", "y"),
                read("LOV-2011-01-01-1", Pages.TEST_LAW, "! § 9 første ledd skal lyde:", "Ny.", "! § 1 første ledd skal lyde:", "Ny.")), null);
        assertNotApplied(result, "there is a § 1 already", "an earlier change of § 9 was left out", "an earlier change of § 1 was left out");
    }

    /** Other words, or another heading, do not move a ledd: later changes still find their place. */
    @Test
    void editAfterWordsThatWereLeftOut() {
        Consolidated result = Consolidator.consolidate(threeLedd(), Arrays.asList(
                read("LOV-2010-12-10-72", Pages.TEST_LAW, "! I § 5 annet ledd endres «finnes ikke» til «Neste».", "! § 6 overskriften oppheves.",
                        "! I § 5 endres ordet «Andre» her og der til «Neste»."),
                read("LOV-2011-01-01-1", Pages.TEST_LAW, "! § 5 tredje ledd skal lyde:", "Ny.", "! § 6 første ledd skal lyde:", "Ny.")), null);
        assertNotApplied(result, "«finnes ikke» is not there", "repeal of a heading", "not understood");
        assertLedd(result, "§ 5", "En. To. Tre.", "Andre.", "Ny.");
        assertEquals(Collections.singletonList("LOV-2010-12-10-72"), result.law.provision("5").uncertain);
    }

    /** Not only words: a ledd or a sentence goes away too. */
    @Test
    void editAfterRemovalThatWasLeftOut() {
        for (String line : Arrays.asList("! I § 5 strykes første ledd her og der, og i annet ledd endres «Andre» til «Neste».",
                "! § 5 første ledd fjernes, og i annet ledd endres «Andre» her og der til «Neste».",
                "! I § 5 går første ledd ut, og i annet ledd endres «Andre» her og der til «Neste».")) {
            Consolidated result = Consolidator.consolidate(threeLedd(), Arrays.asList(
                    read("LOV-2010-12-10-72", Pages.TEST_LAW, line),
                    read("LOV-2011-01-01-1", Pages.TEST_LAW, "! § 5 tredje ledd skal lyde:", "Ny.")), null);
            assertNotApplied(result, "not understood", "an earlier change of § 5 was left out");
        }
    }

    /** LOV-2017-12-19-114: "§ 7 annet ledd skal lyde:" in a § with one ledd. The word "nytt" is missing. */
    @Test
    void nextLeddWithoutTheWordNew() {
        assertLedd(change(threeLedd(), "! § 5 fjerde ledd skal lyde:", "Ny."), "§ 5", "En. To. Tre.", "Andre.", "Tredje.", "Ny.");
        assertLedd(change(threeLedd(), "! § 5 tredje til femte ledd skal lyde:", "A.", "B.", "C."), "§ 5", "En. To. Tre.", "Andre.", "A.", "B.", "C.");
        assertNotApplied(change(threeLedd(), "! § 5 femte ledd skal lyde:", "Ny."), "§ 5 has no ledd 5");
        assertNotApplied(change(threeLedd(), "! § 5 annet ledd oppheves.", "! § 5 fjerde ledd skal lyde:", "Ny."), "§ 5 has no ledd 4", "§ 5 has no ledd 4");
    }

    /** LOV-2006-05-19-16: its item 23 is about another law, and we took § 13 for that of item 22. */
    @Test
    void nextLeddInAnotherProvisionThanTheActMeans() {
        StructuredLaw law = law(new Chapter(null, 0), provision("§ 13", null, new Unit("Foretaket skal være registrert i Foretaksregisteret innen tre måneder.")));
        assertNotApplied(change(law, "! § 13 første og annet ledd skal lyde:", "Enhver har rett til å få miljøinformasjon fra et offentlig organ.",
                "Organet bestemmer hvordan informasjonen gjøres kjent."), "§ 13 has no ledd 2", "§ 13 has no ledd 2");
    }

    /** LOV-2023-06-16-36: the old ledd is there, after a new one. */
    @Test
    void nextLeddWhenTheOldOneIsPushedDown() {
        StructuredLaw law = law(new Chapter(null, 0), provision("§ 13", null, new Unit("Foretaket skal være registrert i Foretaksregisteret innen tre måneder.")));
        assertLedd(change(law, "! § 13 første og annet ledd skal lyde:", "Enhver har rett til å få miljøinformasjon fra et offentlig organ.",
                "Foretaket skal være registrert i Foretaksregisteret innen to måneder."),
                "§ 13", "Enhver har rett til å få miljøinformasjon fra et offentlig organ.", "Foretaket skal være registrert i Foretaksregisteret innen to måneder.");
    }

    /** LOV-2020-05-20-42: ledd 3 is one of the new § 41. */
    @Test
    void nextLeddWhenTheNumberGetsAnotherProvision() {
        StructuredLaw law = law(new Chapter(null, 0), provision("§ 41", null, new Unit("En.")), provision("§ 42", null, new Unit("To."), new Unit("Tre.")));
        assertNotApplied(change(law, "! § 41 annet ledd skal lyde:", "Ny.", "! Gjeldende § 41 oppheves. Gjeldende § 42 blir § 41."), "§ 41 has no ledd 2");
    }

    /** LOV-1992-04-10-42: the list of § 9-3 is split here, and its nr. 2 stands under a later ledd. */
    @Test
    void nextNumberThatStartsAnotherList() {
        Unit first = new Unit("Fordringer:");
        first.items.add(new Unit("1", "Lønn."));
        Unit second = new Unit("Lønn forfaller hver måned.");
        second.items.add(new Unit("2", "Feriepenger."));
        second.items.add(new Unit("3", "Pensjon."));
        assertNotApplied(change(law(new Chapter(null, 0), provision("§ 5", null, first, second)), "! § 5 første ledd nr. 2 skal lyde:", "2. Feriepenger for fjoråret."),
                "§ 5 ledd 1 has no nr 2");
    }

    /** Its text is somewhere else, or we could not read it. */
    @Test
    void firstLeddOfAnEmptyProvision() {
        assertNotApplied(change(law(new Chapter(null, 0), provision("§ 5", null)), "! § 5 første ledd skal lyde:", "Ny."), "§ 5 has no ledd 1");
    }

    /** LOV-2016-06-17-58: "bokstav d til f skal lyde:" in a list that ends with d. */
    @Test
    void nextLetterWithoutTheWordNew() {
        List<String> more = change(withList(), "! § 5 første ledd bokstav b til d skal lyde:", "b) B", "c) C", "d) D")
                .law.provision("5").ledd.get(0).items.stream().map(i -> i.marker + " " + i.text).collect(Collectors.toList());
        assertEquals(Arrays.asList("a ah", "b B", "c C", "d D"), more);
        assertNotApplied(change(withList(), "! § 5 første ledd bokstav e skal lyde:", "e) E"), "§ 5 ledd 1 has no bokstav e");
        assertNotApplied(change(threeLedd(), "! § 5 første ledd bokstav a skal lyde:", "a) A"), "§ 5 ledd 1 has no bokstav a");
        assertNotApplied(change(withList(), "! § 5 første ledd bokstav b oppheves.", "! § 5 første ledd bokstav d skal lyde:", "d) D"),
                "§ 5 ledd 1 has no bokstav d", "§ 5 ledd 1 has no bokstav d");
    }

    /** The act counts otherwise than we do: its fourth ledd is the third one here. */
    @Test
    void nextLeddThatIsLikeOneThatIsThere() {
        StructuredLaw law = law(new Chapter(null, 0), provision("§ 5", null, new Unit("En."), new Unit("Departementet kan gi forskrift om gebyr for behandling av søknader.")));
        assertNotApplied(change(law, "! § 5 tredje ledd skal lyde:", "Departementet kan gi forskrift om gebyr og avgift for behandling av søknader."), "§ 5 has no ledd 3");
    }

    /** Words with a full stop can make one sentence two. */
    @Test
    void editAfterSentencesThatWereLeftOut() {
        Consolidated result = Consolidator.consolidate(threeLedd(), Arrays.asList(
                read("LOV-2010-12-10-72", Pages.TEST_LAW, "! I § 5 første ledd endres «finnes ikke» til «Neste. Og neste».",
                        "! I § 6 endres ordet «To.» her og der til «Neste»."),
                read("LOV-2011-01-01-1", Pages.TEST_LAW, "! § 5 første ledd tredje punktum skal lyde:", "Ny.", "! § 6 første ledd skal lyde:", "Ny.")), null);
        assertNotApplied(result, "«finnes ikke» is not there", "not understood",
                "an earlier change of § 5 was left out", "an earlier change of § 6 was left out");
    }

    /** LOV-2010-02-19-5 gave §§ 19-18 and 19-20 other words in LOV-2009-06-05-32, before that took effect. */
    @Test
    void amendingLawThatWasChangedItself() {
        Announcement first = read("LOV-2010-12-10-72", Pages.TEST_LAW, "! § 5 første ledd skal lyde:", "Ny.");
        Announcement second = AnnouncementReader.read(Pages.page("Lov om endringer", "I lov 10. desember 2010 nr. 72 om endringer i testloven gjøres følgende endringer:",
                "! § 5 første ledd skal lyde:", "Nyere."), "LOV-2011-01-01-1", Collections.emptyMap());
        Consolidated result = Consolidator.consolidate(threeLedd(), Arrays.asList(first, second), null);
        assertNotApplied(result, "it changes LOV-2010-12-10-72, which changed the same §");
        assertEquals(Collections.singletonList("LOV-2011-01-01-1"), result.law.provision("5").uncertain);
        assertEquals(Collections.emptyList(), result.law.provision("6").uncertain);
    }

    /** LOV-2017-12-19-115: "§ 44 nr. 1 oppheves." in LOV-2017-06-16-51 took back the change that nr. 1 made in LOV-1992-09-25-107 § 48. */
    @Test
    void changeInANewLawThatWasTakenBack() {
        Announcement first = AnnouncementReader.read(Pages.page("Lov om likestilling", "# Kapittel 7", "= § 44. Endringer i andre lover",
                "Fra den tid loven trer i kraft, gjøres følgende endringer i andre lover:", "! 1. Lov 1. februar 1990 nr. 7 om testing:", "! § 5 første ledd skal lyde:", "Ny.",
                "! 2. Lov 3. februar 1990 nr. 9 om annet § 1 første ledd skal lyde:", "Ny.", "! 3. Lov 1. februar 1990 nr. 7 om testing:", "! § 6 første ledd skal lyde:", "Ny."),
                "LOV-2010-12-10-72", Collections.emptyMap());
        Announcement second = AnnouncementReader.read(Pages.page("Lov om endringer", "I lov 10. desember 2010 nr. 72 om likestilling gjøres følgende endringer:",
                "! § 44 nr. 1 oppheves.", "! § 5 oppheves.", "! § 44 annet ledd skal lyde:", "Ny."), "LOV-2011-01-01-1", Collections.emptyMap());
        Consolidated result = Consolidator.consolidate(threeLedd(), Arrays.asList(first, second), null);
        assertNotApplied(result, "it changes § 44 of LOV-2010-12-10-72, which changed § 5");
        assertEquals(Collections.singletonList("LOV-2011-01-01-1"), result.law.provision("5").uncertain);
        assertEquals(Collections.emptyList(), result.law.provision("6").uncertain);
    }

    /** LOV-2005-06-17-94 changed a word in LOV-2003-06-06-39 § 14-12 nr. 8, which had changed many §§ of LOV-1992-06-26-86. */
    @Test
    void wordsInAChangeThatANewLawMade() {
        Announcement first = AnnouncementReader.read(Pages.page("Lov om burettslag", "# Kapittel 14", "= § 14-12. Endringer i andre lover",
                "Fra den tid loven trer i kraft, gjøres følgende endringer i andre lover:", "! 1. I lov 1. februar 1990 nr. 7 om testing gjøres følgende endringer:",
                "! § 5 første ledd skal lyde:", "Et register.", "! § 6 første ledd skal lyde:", "En bok."), "LOV-2010-12-10-72", Collections.emptyMap());
        Announcement second = AnnouncementReader.read(Pages.page("Lov om endringer", "I lov 10. desember 2010 nr. 72 om burettslag gjøres følgende endringer:",
                "! I § 14-12 nr. 1 skal ordet «register» erstattes med «arkiv»."), "LOV-2011-01-01-1", Collections.emptyMap());
        Consolidated result = Consolidator.consolidate(threeLedd(), Arrays.asList(first, second), null);
        assertNotApplied(result, "it changes § 14-12 of LOV-2010-12-10-72, which changed § 5");
        assertEquals(Collections.emptyList(), result.law.provision("6").uncertain);
    }

    // ---- A real law

    /**
     * The law of 2001 with the amending law of 2009, which moves §§ 12 and 13 to numbers that are taken, without a
     * word on what was there.
     */
    @Test
    void realVaktvirksomhetsloven() {
        StructuredLaw law = Pages.realPage("LOV-2001-01-05-1").law("LOV-2001-01-05-1");
        Consolidated result = Consolidator.consolidate(law, Collections.singletonList(real("LOV-2009-06-19-85")), null);
        assertEquals(Arrays.asList("Nåværende § 12 blir § 14. (there is a § 14 already)", "Nåværende § 13 blir § 15. (there is a § 15 already)"),
                result.notApplied.stream().map(c -> c.instruction + " (" + c.why + ")").collect(Collectors.toList()));
        assertEquals("Lov 5. januar 2001 nr. 1 om vaktvirksomhet (vaktvirksomhetsloven)", result.law.name);
        assertEquals("Formål", result.law.provision("1").title);
        assertEquals(4, result.law.provision("1").ledd.get(0).items.size());
        String text = result.toString();
        assertTrue(text.contains("IKKE FULLSTENDIG: 2 endringer er ikke satt inn"), text);
        assertTrue(text.contains("§ 1. Formål\nFormålet med denne loven er å\n  a) ivareta rettssikkerheten"), text);
    }

    /** Seen in LOV-2005-06-17-79. */
    @Test
    void printsItemWithoutMarker() {
        StructuredLaw law = withList();
        law.provision("5").ledd.get(0).items.get(1).marker = null;
        assertTrue(Consolidator.consolidate(law, Collections.emptyList(), null).toString().contains("  a) ah\n  be\n  c) se"));
    }

    private static void assertLedd(Consolidated result, String name, String... expected) {
        assertEquals(Arrays.asList(expected), result.law.provision(Provision.number(name)).ledd.stream().map(Unit::allText).collect(Collectors.toList()));
    }

    private static void assertNotApplied(Consolidated result, String... why) {
        assertEquals(Arrays.asList(why), result.notApplied.stream().map(c -> c.why).collect(Collectors.toList()));
    }

    private static void assertOutline(Consolidated result, String... expected) {
        assertEquals(Arrays.asList(expected), result.law.chapters.stream()
                .map(c -> c.name + ": " + c.provisions.stream().map(p -> p.name).collect(Collectors.joining(", "))).collect(Collectors.toList()));
    }

    @Test
    void headingWithoutNumberRetainsChapterAddress() {
        StructuredLaw original = law(new Chapter("Kapittel 12 Statens helsepersonellnemnd og Apotekklagenemnd", 1),
                provision("§ 68", null, new Unit("Nemnda.")));
        Consolidated result = change(original, "! Overskrifta til kapittel 12 skal lyde:",
                "Statens helsepersonellnemnd og Apotekklagenemnda");
        assertOutline(result, "Kapittel 12 Statens helsepersonellnemnd og Apotekklagenemnda: § 68");
    }

    @Test
    void ambiguousChapterSuffixIsNotApplied() {
        StructuredLaw original = law(new Chapter("Kapittel 12 Tittel", 1), provision("§ 68", null, new Unit("Tekst.")));
        assertNotApplied(change(original, "! Overskrifta til kapittel 12 skal lyde:", "E-signatur"),
                "ambiguous chapter number");
    }

    @Test
    void dottedChapterStillAcceptsLaterInsertions() {
        StructuredLaw original = law(new Chapter("Kapittel 9. Andre bestemmelser", 1),
                provision("§ 27", null, new Unit("Avskrifter.")));
        Consolidated result = change(original, "! Overskriften til kapittel 9 skal lyde:", "Forskjellige bestemmelser",
                "! I kapittel 9 skal ny § 27 b lyde:",
                "For klage til namsretten i saker etter gjeldsordningsloven betales rettsgebyret.");
        assertOutline(result, "Kapittel 9. Forskjellige bestemmelser: § 27, § 27 b");
    }

    @Test
    void quotedChapterNameCarriesItsOwnNumber() {
        StructuredLaw original = law(new Chapter("Kapittel 7 Sanksjoner", 1),
                provision("§ 29", null, new Unit("Gebyr.")));
        Consolidated result = change(original, "! I kapittel 7 skal kapitteloverskriften lyde: «Kapittel 7 Sanksjoner og tvangsmulkt»");
        assertOutline(result, "Kapittel 7 Sanksjoner og tvangsmulkt: § 29");
    }

    @Test
    void rewriteMovedParagraphInRepealedSlot() {
        StructuredLaw original = law(new Chapter(null, 0), provision("§ 15-4", null,
                new Unit("En."), new Unit("To."), new Unit("Tre."), new Unit("Fire."), new Unit("Fem."), new Unit("Seks.")));
        String text = "Er en av ektefellene avgått ved døden i inntektsåret, og ektefellens inntekt skattlegges særskilt";
        Consolidated result = change(original,
                "! § 15-4 annet til fjerde ledd oppheves. Nåværende femte ledd blir annet ledd og skal lyde:",
                text, "! § 15-4 nåværende sjette ledd blir tredje ledd.");
        assertNotApplied(result);
        assertLedd(result, "§ 15-4", "En.", text, "Seks.");
    }

    /** Is "fjerde ledd" the old fourth or the new one? Nothing says. */
    @Test
    void newTextForALeddThatGetsAnotherNumber() {
        String down = "ledd 3 became 2: old or new number?";
        assertNotApplied(change(threeLedd(), "! § 5 første ledd oppheves.", "! § 5 tredje ledd skal lyde:", "Ny."), down, down);
        String up = "ledd 3 became 4: old or new number?";
        assertNotApplied(change(threeLedd(), "! § 5 nytt annet ledd skal lyde:", "Ny.", "! § 5 tredje ledd skal lyde:", "Ny."), up, up);
        assertLedd(change(threeLedd(), "! § 5 tredje ledd oppheves.", "! § 5 annet ledd skal lyde:", "Ny."), "§ 5", "En. To. Tre.", "Ny.");
    }

    @Test
    void moveCannotDisplaceAnUnrepealedParagraph() {
        Consolidated result = change(threeLedd(), "! § 5 nåværende annet ledd blir første ledd og skal lyde:", "Ny.");
        assertLedd(result, "§ 5", "En. To. Tre.", "Andre.", "Tredje.");
        assertTrue(result.applied.isEmpty());
    }

    @Test
    void conflictingRewritesOfSameSourceAreOmitted() {
        Consolidated result = change(threeLedd(), "! § 5 første og annet ledd oppheves.",
                "! § 5 nåværende tredje ledd blir første ledd og skal lyde:", "Første.",
                "! § 5 nåværende tredje ledd blir annet ledd og skal lyde:", "Andre.");
        assertTrue(result.applied.isEmpty());
        assertLedd(result, "§ 5", "En. To. Tre.", "Andre.", "Tredje.");
    }

    @Test
    void repeatedIdenticalMoveIsNotAConflict() {
        Consolidated result = change(threeLedd(), "! § 5 første ledd oppheves.",
                "! § 5 nåværende annet ledd blir første ledd og skal lyde:", "Ny.",
                "! § 5 nåværende annet og tredje ledd blir første og annet ledd.");
        assertNotApplied(result);
        assertLedd(result, "§ 5", "Ny.", "Tredje.");
    }

    @Test
    void rewriteInsideAnExplicitMoveChain() {
        StructuredLaw original = law(new Chapter(null, 0), provision("§ 7-20", null,
                new Unit("1"), new Unit("2"), new Unit("3"), new Unit("4"), new Unit("5"),
                new Unit("6"), new Unit("7"), new Unit("8"), new Unit("9"), new Unit("10")));
        Consolidated result = change(original, "! § 7-20 nytt femte ledd skal lyde:", "Ved utlegg i aksjer",
                "! § 7-20 nåværende niende ledd blir nytt tiende ledd og skal lyde:", "Ved utlegg i andre formuesgoder",
                "! § 7-20 nåværende femte til tiende ledd blir nye sjette til ellevte ledd.");
        assertLedd(result, "§ 7-20", "1", "2", "3", "4", "Ved utlegg i aksjer", "5", "6", "7", "8",
                "Ved utlegg i andre formuesgoder", "10");
        assertNotApplied(result);
    }

    @Test
    void reciprocalMovesSwapOnlyTheNamedParagraphs() {
        StructuredLaw original = law(new Chapter(null, 0), provision("§ 4-12", null,
                new Unit("En."), new Unit("(2) To."), new Unit("Tre."), new Unit("Fire.")));
        String text = "Foretaket kan likevel beslutte at ved medregning av tjenestetid";
        Consolidated result = change(original, "! § 4-12 nåværende tredje ledd blir annet ledd og skal lyde:",
                text, "! Nåværende annet ledd blir tredje ledd.");
        assertNotApplied(result);
        assertLedd(result, "§ 4-12", "En.", text, "(3) To.", "Fire.");
    }
}
