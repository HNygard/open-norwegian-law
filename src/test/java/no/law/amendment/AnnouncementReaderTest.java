package no.law.amendment;

import no.law.text.Block;
import no.law.text.LawPage;
import no.law.text.Unit;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import static no.law.amendment.Pages.changes;
import static no.law.amendment.Pages.page;
import static no.law.amendment.Pages.read;
import static no.law.amendment.Pages.real;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AnnouncementReaderTest {
    @Test
    void singleRepeal() {
        assertAmendments(read("LOV-2025-06-20-99", "! Følgende lov oppheves:",
                "! Lov 6. desember 2002 nr. 72 kapittel II oppheves."));
        assertAmendments(read("LOV-2025-06-20-99", "! Følgende lov oppheves:",
                "! Lov 6. desember 2002 nr. 72 og lov 19. juni 2020 nr. 80."));
        assertAmendments(read("LOV-2025-06-20-99", "! Følgende lov oppheves:",
                "! Lov 6. desember 2002 nr. 72 om folkehøyskoler (folkehøyskoleloven).",
                "! Lov 19. juni 2020 nr. 80 om Eldreombudet."), "LOV-2002-12-06-72: repeal_law ");
    }

    @Test
    void quotedChapterHeading() {
        assertTexts(changes("! Kapittel 3 overskriften skal lyde:", "# Kapittel 3.1 Innledning"));
        assertTexts(changes("! Kapittel 3 overskriften skal lyde:", "# Kapittel 3AB Innledning"));
        assertTexts(changes("! Kapittel II overskriften skal lyde:", "# II. Ikrafttredelse"));
        assertTexts(changes("! Kapittel 3 overskriften skal lyde:", "# Kapittel 3. Utvidet barnetrygd"),
                "replace kapittel 3/overskrift = Kapittel 3. Utvidet barnetrygd");
        assertTexts(changes("! Kapittel 3 overskriften skal lyde:", "# Kapittel 4. Samtykke til deltakelse i forskning"));
    }

    // ---- Real announcements

    @Test
    void realOneSentence() {
        Announcement a = real("LOV-1999-12-10-83");
        assertUnknown(a);
        assertAmendments(a, "LOV-1981-03-13-6: replace § 16/ledd 1/punktum 1");
        Amendment only = a.amendments.get(0);
        assertEquals("I", only.part);
        assertEquals("§ 16 første ledd første punktum skal lyde:", only.instruction);
        assertTrue(only.unit.text.startsWith("I tillatelse etter loven eller forskrift"), only.unit.text);
        assertInForce(a, "II: 2000-01-01");
    }

    @Test
    void realRepealAndRenumber() {
        Announcement a = real("LOV-2004-12-10-78");
        assertUnknown(a);
        assertEquals(Arrays.asList(
                "I LOV-1975-06-13-35: replace § 3/bokstav c/ledd 5",
                "II LOV-1975-06-13-35: repeal § 3/bokstav c/ledd 6",
                "II LOV-1975-06-13-35: repeal § 3/bokstav c/ledd 7",
                "II LOV-1975-06-13-35: renumber § 3/bokstav c/ledd 8 -> § 3/bokstav c/ledd 6",
                "II LOV-1975-06-13-35: insert § 3/bokstav f/ledd 5"
        ), list(a.amendments.subList(0, 5), x -> x.part + " " + x));
    }

    @Test
    void realWholeProvision() {
        Amendment whole = real("LOV-2024-06-21-51").amendments.stream()
                .filter(a -> Place.toString(a.operation.place).equals("§ 21-8")).findFirst().get();
        assertEquals("§ 21-8. Offentliggjøring av valgresultater og prognoser på valgdagen", whole.provision.toString());
        assertEquals(2, whole.provision.ledd.get(0).items.size());
    }

    /** "I lov ... skal følgende bestemmelser lyde:" and then the new §§ themselves. */
    @Test
    void realListOfWholeProvisions() {
        Announcement a = real("LOV-2009-06-19-85");
        assertEquals(Arrays.asList("LOV-1997-06-13-55", "LOV-2001-01-05-1"), a.changedLaws);
        List<Amendment> mine = a.amendments.stream().filter(x -> x.lawId.equals("LOV-2001-01-05-1")).collect(Collectors.toList());
        assertEquals(Arrays.asList("replace tittel", "replace § 1", "replace § 2", "replace § 3"),
                list(mine.subList(0, 4), x -> x.operation.toString()));
        assertEquals(Arrays.asList("a", "b", "c", "d"), list(mine.get(1).provision.ledd.get(0).items, i -> i.marker));
    }

    @Test
    void realChangesAtTheEndOfNewLaw() {
        Announcement a = real("LOV-2006-05-19-16");
        assertTrue(a.newLaw);
        assertEquals(Arrays.asList(
                "LOV-1915-08-13-5: replace § 33b/ledd 1/punktum 1",
                "LOV-1915-08-13-5: replace § 55i/ledd 1",
                "LOV-1915-08-13-5: replace § 238/ledd 1",
                "LOV-1925-07-17-11: replace § 32"
        ), list(a.amendments.subList(0, 4), Amendment::toString));
    }

    // ---- Which text

    @Test
    void textOfProvision() {
        Amendment a = changes("! § 5 skal lyde:", "§ 5 Formål", "Første ledd:", "a) en", "b) to", "Andre ledd.").amendments.get(0);
        assertEquals("LOV-1990-02-01-7: replace § 5", a.toString());
        assertEquals("§ 5. Formål", a.provision.toString());
        assertEquals(Arrays.asList("Første ledd:\na) en\nb) to", "Andre ledd."), list(a.provision.ledd, Unit::allText));
    }

    @Test
    void textOfProvisionWithoutHeader() {
        Amendment a = changes("! § 5 skal lyde:", "Ett ledd.", "Ett til.").amendments.get(0);
        assertEquals("§ 5", a.provision.toString());
        assertEquals(Arrays.asList("Ett ledd.", "Ett til."), list(a.provision.ledd, Unit::allText));
    }

    /** § 15-13 in LOV-1996-12-20-104: the title is a line of its own. */
    @Test
    void titleOfProvisionWithoutHeader() {
        for (String title : Arrays.asList("! Særregler om immaterialrettigheter", "! § 5. Særregler om immaterialrettigheter")) {
            Amendment a = changes("! § 5 skal lyde:", title, "Ett ledd.", "Ett til.").amendments.get(0);
            assertEquals("§ 5. Særregler om immaterialrettigheter", a.provision.toString());
            assertEquals(Arrays.asList("Ett ledd.", "Ett til."), list(a.provision.ledd, Unit::allText));
        }
        assertEquals("§ 5. Avtale om leie.", changes("! § 5 skal lyde:", "! § 5. Avtale om leie.", "Ett ledd.").amendments.get(0).provision.toString());
        assertEquals("§ 5. Lån m.v.", changes("! § 5 skal lyde:", "! Lån m.v.", "Ett ledd.").amendments.get(0).provision.toString());
        Amendment ownSentence = changes("! § 5 skal lyde:", "! Dette er en setning.", "Ett til.").amendments.get(0);
        assertEquals("§ 5", ownSentence.provision.toString());
        assertEquals(2, ownSentence.provision.ledd.size());
    }

    @Test
    void oneTextForEachPlace() {
        assertTexts(changes("! § 5 annet og nytt tredje ledd skal lyde:", "To.", "Tre."),
                "replace § 5/ledd 2 = To.", "insert § 5/ledd 3 = Tre.");
        assertTexts(changes("! § 5 første og annet punktum skal lyde:", "Dette er en. Dette er to."),
                "replace § 5/punktum 1 = Dette er en.", "replace § 5/punktum 2 = Dette er to.");
        assertTexts(changes("! § 5 bokstav b og ny bokstav c skal lyde:", "b) to", "c) tre"),
                "replace § 5/bokstav b = to", "insert § 5/bokstav c = tre");
        assertTexts(changes("! § 5 overskriften og første ledd skal lyde:", "§ 5 Ny tittel", "Ett."),
                "replace § 5/overskrift = Ny tittel", "replace § 5/ledd 1 = Ett.");
    }

    @Test
    void wrongNumberOfTexts() {
        Announcement a = changes("! § 5 annet og tredje ledd skal lyde:", "Bare en.");
        assertAmendments(a);
        assertUnknown(a, "LOV-1990-02-01-7: § 5 annet og tredje ledd skal lyde: (2 places, 1 texts)");
        assertEquals("Bare en.", a.unknown.get(0).text);
    }

    /** The list is the text of the instruction before it, also when another text came first. */
    @Test
    void listRightAfterInstruction() {
        assertTexts(changes("! § 4 første ledd skal lyde:", "Et ledd.", "! § 5 bokstav b skal lyde:", "b) to"),
                "replace § 4/ledd 1 = Et ledd.", "replace § 5/bokstav b = to");
    }

    @Test
    void textOnTheSameLine() {
        Announcement a = changes("! § 5 overskriften skal lyde: § 5. Ny tittel", "! Ny § 6 a skal lyde: § 6 a. Lisens", "Ett ledd.",
                "! § 7 første ledd skal lyde: Alt.");
        assertUnknown(a);
        assertAmendments(a, "LOV-1990-02-01-7: replace § 5/overskrift", "LOV-1990-02-01-7: insert § 6a", "LOV-1990-02-01-7: replace § 7/ledd 1");
        assertEquals("Ny tittel", a.amendments.get(0).unit.text);
        assertEquals("§ 6 a. Lisens", a.amendments.get(1).provision.toString());
        assertEquals(Collections.singletonList("Ett ledd."), list(a.amendments.get(1).provision.ledd, Unit::allText));
        assertEquals("Alt.", a.amendments.get(2).unit.text);
    }

    @Test
    void severalChapters() {
        Announcement a = changes("! Kapittel 2 og 3 skal lyde:", "! Kapittel 2. To", "§ 4 Fire", "F.", "! Kapittel 3. Tre", "§ 5 Fem", "G.");
        assertAmendments(a, "LOV-1990-02-01-7: replace kapittel 2", "LOV-1990-02-01-7: replace kapittel 3");
        assertEquals(Arrays.asList("TEXT Kapittel 2. To", "PROVISION § 4. Fire", "TEXT F."), list(a.amendments.get(0).blocks, Block::toString));
        assertEquals(Arrays.asList("TEXT Kapittel 3. Tre", "PROVISION § 5. Fem", "TEXT G."), list(a.amendments.get(1).blocks, Block::toString));
    }

    /** Quoted text is set as a ledd, an instruction is not. */
    @Test
    void lawTextThatLooksLikeAnInstruction() {
        assertAmendments(changes("! § 5 skal lyde:", "Kapittel 3 oppheves."), "LOV-1990-02-01-7: replace § 5");
    }

    /** Seen in LOV-1996-06-21-36: the page has the next instruction and its § inside the § before. */
    @Test
    void instructionInsideQuotedProvision() {
        LawPage page = LawPage.read("<div id='documentMeta'><h1>Lov om endringer i testloven</h1></div><div id='documentBody'>"
                + "<p>" + Pages.TEST_LAW + "</p><p>Ny § 5 skal lyde:</p>"
                + "<div class='display-only paragraf'><a>§ 5</a>. <em>Fem</em><p class='morTag_a'>Ett ledd.</p><p>§ 7 skal lyde:</p>"
                + "<div class='display-only paragraf'><a>§ 7</a>. <em>Sju</em><p class='morTag_a'>Et annet.</p></div></div></div>");
        Announcement a = AnnouncementReader.read(page, "LOV-2000-01-01-1", Collections.emptyMap());
        assertAmendments(a, "LOV-1990-02-01-7: insert § 5", "LOV-1990-02-01-7: replace § 7");
        assertEquals(Collections.singletonList("Ett ledd."), list(a.amendments.get(0).provision.ledd, Unit::allText));
        assertEquals("§ 7. Sju", a.amendments.get(1).provision.toString());
    }

    /** Seen in LOV-2022-01-28-3: the next instruction is inside the quoted §, with nothing after it but a ledd. */
    @Test
    void instructionAsLastLinesOfQuotedProvision() {
        LawPage page = LawPage.read("<div id='documentMeta'><h1>Lov om endringer i testloven</h1></div><div id='documentBody'>"
                + "<p>" + Pages.TEST_LAW + "</p><p>Ny § 6 a skal lyde:</p>"
                + "<div class='display-only paragraf'><a>§ 6 a</a>. <em>Seks</em><p class='morTag_a'>Ett ledd.</p>"
                + "<p>§ 7 første ledd skal lyde:</p><p class='morTag_a'>Et annet.</p></div></div>");
        Announcement a = AnnouncementReader.read(page, "LOV-2000-01-01-1", Collections.emptyMap());
        assertAmendments(a, "LOV-1990-02-01-7: insert § 6a", "LOV-1990-02-01-7: replace § 7/ledd 1");
        assertEquals(Collections.singletonList("Ett ledd."), list(a.amendments.get(0).provision.ledd, Unit::allText));
        assertEquals("Et annet.", a.amendments.get(1).unit.allText());
    }

    /** LOV-2018-06-15-35, LOV-2022-11-25-86: the page says what is an instruction (morTag_am), also when we do not understand it. */
    @Test
    void instructionThatIsNotUnderstoodInsideQuotedProvision() {
        for (String line : new String[]{"Nåværende del 5 blir ny del 8.", "I innholdsfortegnelsen i kapittel 4 skal nytt andre strekpunkt lyde:"}) {
            Announcement a = AnnouncementReader.read(LawPage.read("<div id='documentMeta'><h1>Lov om endringer i testloven</h1></div><div id='documentBody'>"
                    + "<p>" + Pages.TEST_LAW + "</p><p>§ 5 skal lyde:</p><div class='display-only paragraf'><a>§ 5</a>. <em>Fem</em><p class='morTag_a'>Ett ledd.</p>"
                    + "<p class='morTag_am avsnitt'>" + line + "</p><p class='morTag_am avsnitt'>§ 7 oppheves. Nåværende § 8 blir § 7.</p></div></div>"),
                    "LOV-2000-01-01-1", Collections.emptyMap());
            assertAmendments(a, "LOV-1990-02-01-7: replace § 5", "LOV-1990-02-01-7: repeal § 7", "LOV-1990-02-01-7: renumber § 8 -> § 7");
            assertEquals(Collections.singletonList("Ett ledd."), list(a.amendments.get(0).provision.ledd, Unit::allText));
            assertEquals(Collections.singletonList(line), list(a.unknown, u -> u.instruction));
        }
    }

    /** LOV-2021-06-18-135: a ledd with that class. */
    @Test
    void lawTextMarkedAsAnInstruction() {
        Announcement a = AnnouncementReader.read(LawPage.read("<div id='documentMeta'><h1>Lov om endringer i testloven</h1></div><div id='documentBody'>"
                + "<p>" + Pages.TEST_LAW + "</p><p>§ 5 skal lyde:</p><div class='display-only paragraf'><a>§ 5</a>. <em>Fem</em><p class='morTag_a'>Ett ledd.</p>"
                + "<p class='morTag_am avsnitt'>Tilsvarende gjelder for pelsdyroppdrettere som leide anlegg.</p></div></div>"), "LOV-2000-01-01-1", Collections.emptyMap());
        assertEquals(2, a.amendments.get(0).provision.ledd.size());
    }

    /** LOV-2025-12-22-119: that is no law called "Deloverskriften til testloven". */
    @Test
    void headingInALawCalledByName() {
        Announcement a = AnnouncementReader.read(Pages.page("Lov om endringer i ymse lover", Pages.TEST_LAW, "! Deloverskriften til testloven §§ 5 til 6 skal lyde:",
                "# Ny overskrift", "! § 7 oppheves."), "LOV-2000-01-01-1", Collections.singletonMap("testloven", "LOV-1990-02-01-7"));
        assertAmendments(a, "LOV-1990-02-01-7: repeal § 7");
    }

    // ---- What is not understood is said, with its text

    @Test
    void unknownInstruction() {
        Announcement a = changes("! § 5 annet ledd tabellen skal lyde:", "En tabell.", "! § 6 oppheves.");
        assertUnknown(a, "LOV-1990-02-01-7: § 5 annet ledd tabellen skal lyde: (not understood)");
        assertEquals("En tabell.", a.unknown.get(0).text);
        assertAmendments(a, "LOV-1990-02-01-7: repeal § 6");
    }

    /** LOV-2021-06-11-80, after a new bokstav q. */
    @Test
    void unknownRepealIsNotTakenAsText() {
        String line = "I § 7-2 blir tredje ledd sletta. Noverande fjerde og femte ledd blir nye tredje og fjerde ledd.";
        Announcement a = changes("! § 5 bokstav q skal lyde:", "q) ku", "! " + line);
        assertTexts(a, "replace § 5/bokstav q = ku");
        assertUnknown(a, "LOV-1990-02-01-7: " + line + " (not understood)");
    }

    @Test
    void unknownMoveIsNotTakenAsText() {
        Announcement a = changes("! § 5 bokstav s skal lyde:", "s) es", "! Nåværende bokstav s flyttes og blir bokstav t.");
        assertTexts(a, "replace § 5/bokstav s = es");
        assertUnknown(a, "LOV-1990-02-01-7: Nåværende bokstav s flyttes og blir bokstav t. (not understood)");
    }

    // ---- Which law

    /** LOV-2024-06-21-42 for LOV-1998-07-17-56: the heading in the text is no new part of the announcement. */
    @Test
    void lawStaysTheSameAfterAChapterHeading() {
        Announcement a = AnnouncementReader.read(page("Lov om endringer i flere lover", "# II",
                "I lov 17. juli 1998 nr. 56 om årsregnskap gjøres følgende endringer:", "! Kapittel 3 overskriften skal lyde:",
                "# Kapittel 3. Årsregnskap", "! § 3-1 første ledd skal lyde:", "Nytt.", "# III", "! § 4 oppheves."),
                "LOV-2000-01-01-1", Collections.emptyMap());
        assertAmendments(a, "LOV-1998-07-17-56: replace kapittel 3/overskrift", "LOV-1998-07-17-56: replace § 3-1/ledd 1");
        assertEquals("II", a.amendments.get(1).part);
        assertUnknown(a, "null: § 4 oppheves. (which law?)");
    }

    @Test
    void lawAndInstructionInOneLine() {
        assertTexts(read("LOV-2000-01-01-1", "I lov 1. februar 1990 nr. 7 om testing skal § 5 første ledd lyde:", "Nytt."),
                "replace § 5/ledd 1 = Nytt.");
    }

    /** The law is for all the parts, until a part names another. */
    @Test
    void lawNamedBeforePartOne() {
        assertAmendments(read("LOV-2000-01-01-1", "% " + Pages.TEST_LAW, "# I", "! § 5 oppheves.", "# II", "! § 6 oppheves.", "# III",
                "I lov 3. mai 1985 nr. 9 om annet gjøres følgende endringer:", "! § 7 oppheves.", "# IV", "! § 8 oppheves."),
                "LOV-1990-02-01-7: repeal § 5", "LOV-1990-02-01-7: repeal § 6", "LOV-1985-05-03-9: repeal § 7", "LOV-1990-02-01-7: repeal § 8");
    }

    @Test
    void lawAsHeading() {
        assertAmendments(AnnouncementReader.read(page("Lov om noe nytt", "Fra samme tid gjøres følgende endringer i andre lover:",
                "! 1. Lov 26 mai 1866 om Politivæsenet", "! § 4 oppheves.", "! 2. Lov 3. mai 1985 nr. 9 om annet", "! Loven oppheves."),
                "LOV-2000-01-01-1", Collections.emptyMap()),
                "LOV-1866-05-26: repeal § 4", "LOV-1985-05-03-9: repeal_law ");
    }

    /** Chapter 8b in LOV-2003-12-19-121 has such a ledd. */
    @Test
    void leddThatStartsWithALawIsNoHeading() {
        Announcement a = changes("! § 5 skal lyde:", "§ 5 Premie", "Ett.", "Lov 24. mars 2000 nr. 16 om foretakspensjon § 9-3 gjelder tilsvarende.", "Tre.",
                "! § 6 oppheves.");
        assertAmendments(a, "LOV-1990-02-01-7: replace § 5", "LOV-1990-02-01-7: repeal § 6");
        assertEquals(3, a.amendments.get(0).provision.ledd.size());
    }

    /** LOV-2015-06-19-65: the changes of militær straffelov went into straffeloven, the law before. */
    @Test
    void lawNamedAfterTheOpening() {
        for (String line : Arrays.asList(
                "Med virkning fra den tid straffeloven 2005 trer i kraft gjøres følgende endringer i lov 22. mai 1902 nr. 13 militær straffelov:",
                "Frå same tidspunkt blir det gjort følgjande endringar i lov 22. mai 1902 nr. 13 om noko:",
                "Fra samme tid gjøres disse endringer i lov av 22. mai 1902 nr. 13 om noe annet:")) {
            assertAmendments(changes("! § 5 oppheves.", "! " + line, "! § 1 oppheves."), "LOV-1990-02-01-7: repeal § 5", "LOV-1902-05-22-13: repeal § 1");
        }
    }

    @Test
    void lawByNameAndDate() {
        for (String law : Arrays.asList("I straffeloven 22. mai 1902 nr. 10", "I Almindelig borgerlig Straffelov av 22. mai 1902 nr. 10",
                "I Alminnelig borgerlig Straffelov 22. mai 1902 nr. 10 (straffeloven)")) {
            assertAmendments(read("LOV-2000-01-01-1", law + " gjøres følgende endringer:", "! § 5 oppheves."), "LOV-1902-05-22-10: repeal § 5");
        }
    }

    @Test
    void lawByNameOnly() {
        String[] lines = {"I straffeprosessloven gjøres følgende endringer:", "! § 5 oppheves."};
        assertAmendments(AnnouncementReader.read(page("Lov om endringer i lover", lines), "LOV-2000-01-01-1",
                Collections.singletonMap("straffeprosessloven", "LOV-1981-05-22-25")), "LOV-1981-05-22-25: repeal § 5");
        assertUnknown(read("LOV-2000-01-01-1", lines), "null: § 5 oppheves. (which law?)");
    }

    @Test
    void repealInTheLawLine() {
        assertAmendments(read("LOV-2000-01-01-1", "3. I lov av 23. oktober 1959 nr. 3 om oreigning av fast eigedom oppheves § 30 nr. 8.",
                "4. Lov av 20. desember 1974 nr. 68 om veifraktavtaler endres slik:", "! § 2 oppheves."),
                "LOV-1959-10-23-3: repeal § 30/nr 8", "LOV-1974-12-20-68: repeal § 2");
    }

    /** § 10-4 in LOV-2009-06-19-60: the move was printed as the end of the new § 10-4. */
    @Test
    void currentProvisionThatMovesIsNoLawText() {
        Announcement a = changes("! § 5 skal lyde:", "§ 5 Ny", "Ett.", "! Gjeldende § 5 om sletting av opplysninger blir § 6.");
        assertAmendments(a, "LOV-1990-02-01-7: replace § 5");
        assertEquals(1, a.amendments.get(0).provision.ledd.size());
        assertUnknown(a, "LOV-1990-02-01-7: Gjeldende § 5 om sletting av opplysninger blir § 6. (not understood)");
    }

    /** From LOV-2003-06-20-45, no. 109: not the law of the line before, and not its §. */
    @Test
    void lawLineThatIsNotUnderstoodStillNamesTheLaw() {
        Announcement a = read("LOV-2000-01-01-1", "! 1. I lov 25. september 1992 nr. 107 skal § 29 lyde:", "§ 29. Tittel", "Tekst.",
                "! 2. I lov 27. november 1992 nr. 113 om endringer i enkelte lover skal II nr. 2 tredje ledd lyde:", "Ny tekst.",
                "! § 4 oppheves.");
        assertAmendments(a, "LOV-1992-09-25-107: replace § 29", "LOV-1992-11-27-113: repeal § 4");
        assertUnknown(a, "LOV-1992-11-27-113: 2. I lov 27. november 1992 nr. 113 om endringer i enkelte lover skal II nr. 2 tredje ledd lyde: (not understood)");
        assertTrue(a.unknown.get(0).provisions.isEmpty());
    }

    @Test
    void theLineBeforeGivesTheProvision() {
        assertTexts(changes("! I § 5 gjøres følgende endringer:", "! Annet ledd oppheves.", "! Nytt tredje ledd skal lyde:", "Tre."),
                "repeal § 5/ledd 2", "insert § 5/ledd 3 = Tre.");
    }

    // ---- Repealed laws

    /** Seen in LOV-2005-06-17-102 and LOV-2008-03-07-4. */
    @Test
    void repealedPartOfLaw() {
        for (String line : new String[]{
                "Fra samme tid oppheves kapittel 5 i lov 3. mai 1985 nr. 9 om gammelt.",
                "I lov 3. mai 1985 nr. 9 om endringer i andre lover oppheves del VII.",
                "I lov 3. mai 1985 nr. 9 oppheves del IV og V annet punktum.",
                "I lov 3. mai 1985 nr. 9 om smittevern oppheves nr. 2 i lovens del II."}) {
            Announcement a = read("LOV-2000-01-01-1", line);
            assertTrue(a.amendments.stream().noneMatch(m -> m.operation.action == Operation.Action.REPEAL_LAW), line);
            assertEquals(1, a.amendments.size() + a.unknown.size(), line);
            assertEquals("LOV-1985-05-03-9", a.unknown.isEmpty() ? a.amendments.get(0).lawId : a.unknown.get(0).lawId, line);
        }
    }

    /** Seen in LOV-2016-04-22-3: the law named is only where the ledd came from. */
    @Test
    void repealedLeddThatAnotherLawAdded() {
        Announcement a = read("LOV-2000-01-01-1", Pages.TEST_LAW, "! § 5 skal lyde:", "En.",
                "! Fjerde ledd vedtatt ved lov 6. juni 2003 nr. 39 oppheves.");
        assertAmendments(a, "LOV-1990-02-01-7: replace § 5");
        assertEquals("LOV-1990-02-01-7", a.unknown.get(0).lawId);
    }

    /** Seen in LOV-2016-06-17-71. */
    @Test
    void listOfRepealedLawsEndsAtTheNextList() {
        assertAmendments(read("LOV-2000-01-01-1", "! Følgende lover oppheves:", "! Lov 3. mai 1985 nr. 9 om gammelt.",
                "! Endringer i følgende lov:", "! Lov 1. februar 1990 nr. 7 om testing."), "LOV-1985-05-03-9: repeal_law ");
    }

    @Test
    void repealedLaw() {
        assertAmendments(read("LOV-2000-01-01-1", "Fra samme tid oppheves lov 3. mai 1985 nr. 9 om gammelt."), "LOV-1985-05-03-9: repeal_law ");
    }

    @Test
    void listOfRepealedLaws() {
        Announcement a = read("LOV-2000-01-01-1", "! Følgende lover oppheves:", "! 1", "Lov 14. juni 1921 om kjøpstadens grenser.",
                "Tilleggslov 9. juli 1948 nr. 8 til midlertidig lov 5. september 1945 om tiltak.",
                "Forordning 23. august 1672 om kirkens forsvarere.", "! 2", "Lov 7. juni 1946 nr. 2 § 5 om annet.", "! 3",
                "Lov 20. august 1915 om Skien.");
        assertAmendments(a, "LOV-1921-06-14: repeal_law ", "LOV-1948-07-09-8: repeal_law ", "LOV-1915-08-20: repeal_law ");
        assertEquals(Arrays.asList("Forordning 23. august 1672 om kirkens forsvarere.", "Lov 7. juni 1946 nr. 2 § 5 om annet."),
                list(a.unknown, u -> u.instruction));
    }

    @Test
    void changedLawAfterTheListIsNotRepealed() {
        assertAmendments(read("LOV-2000-01-01-1", "! Følgende lover oppheves:", "Lov 14. juni 1921 om kjøpstadens grenser.",
                "! 1. I lov 20. juli 1893 nr. 2 om Stranding gjøres følgende endringer:", "! § 5 oppheves."),
                "LOV-1921-06-14: repeal_law ", "LOV-1893-07-20-2: repeal § 5");
    }

    // ---- When

    @Test
    void inForce() {
        assertInForce(changes("# II", "Loven trer i kraft 1. juli 2001."), "II: 2001-07-01");
        assertInForce(changes("# II", "Loven trer i kraft straks."), "II: 2000-01-01");
        assertInForce(changes("# II", "Lova tek til å gjelde frå den tid Kongen fastset."), "II: Kongen");
        assertInForce(changes("# II", "Endringene under I trer i kraft straks."), "II [I]: 2000-01-01");
    }

    /** More than one date, or only for some §§: for a reader, not a guess. */
    @Test
    void inForceInParts() {
        Announcement a = changes("# II", "Endringen i § 6 trer i kraft 1. juli 2002, resten 1. januar 2003.");
        assertEquals(1, a.inForce.size());
        assertNull(a.inForce.get(0).date);
        assertNull(a.inForce.get(0).decidedBy);
    }

    private static <T> List<String> list(List<T> from, Function<T, String> show) {
        return from.stream().map(show).collect(Collectors.toList());
    }

    private static void assertAmendments(Announcement a, String... expected) {
        assertEquals(Arrays.asList(expected), list(a.amendments, Amendment::toString));
    }

    private static void assertTexts(Announcement a, String... expected) {
        assertEquals(Arrays.asList(expected), list(a.amendments, x -> x.operation + (x.unit == null ? "" : " = " + x.unit.allText())));
    }

    private static void assertUnknown(Announcement a, String... expected) {
        assertEquals(Arrays.asList(expected), list(a.unknown, Announcement.Unknown::toString));
    }

    private static void assertInForce(Announcement a, String... expected) {
        assertEquals(Arrays.asList(expected), list(a.inForce, f -> f.part + (f.parts.isEmpty() ? "" : " " + f.parts) + ": "
                + (f.date != null ? f.date : f.decidedBy)));
    }

    @Test
    void nynorskOpeningSwitchesToDesignAct() {
        assertAmendments(read("LOV-2012-06-22-58", Pages.TEST_LAW,
                "5. I lov 14. mars 2003 nr. 15 om beskyttelse av design blir følgjande endringar gjorde:",
                "! § 36 skal lyde:", "§ 36 Klage over avgjørelse i Patentstyret", "Avgjørelsen i Patentstyret av en designsøknad"),
                "LOV-2003-03-14-15: replace § 36");
    }

    @Test
    void desseEndringaneOpensHealthPersonnelAct() {
        assertAmendments(read("LOV-2003-06-20-45", Pages.TEST_LAW,
                "122. I lov 2. juli 1999 nr. 64 om helsepersonell m.v. blir desse endringane gjort:",
                "! § 12 andre ledd andre punktum skal lyde:", "Videre skal"),
                "LOV-1999-07-02-64: replace § 12/ledd 2/punktum 2");
    }

    /** As in LOV-1993-06-11-90, LOV-2011-11-25-43, LOV-1987-01-16-10, LOV-2013-06-14-44, LOV-1983-04-08-16, LOV-1998-06-18-38 and others. */
    @Test
    void otherWaysToOpenTheChangesOfALaw() {
        for (String opening : new String[]{"blir følgjande endring gjort:", "blir følgjande endring gjord:", "blir desse endringane gjorde:",
                "vert desse endringane gjort:", "blir endret slik at:", "endrast:", "vert det gjort føljande endringar:", "vert det gjort fylgjande endringar:",
                "vert det elles gjort følgjande endringar:", "gjøres følgende forandringer:", "gjøres følgene endring:", "gjøres følge endringer:",
                "gjøres følgende endinger:", "gjøres følgende endringer som trer i kraft samtidig med loven for øvrig:",
                "gjøres følgende endringer.", "blir det følgende endringer:", "skal"}) {
            assertAmendments(read("LOV-1993-06-11-90", "9. I lov av 3. juni 1983 nr. 54 om tannhelsetjenesten " + opening, "! § 5 første ledd skal lyde:", "Ny."),
                    "LOV-1983-06-03-54: replace § 5/ledd 1");
        }
    }

    /** LOV-2005-06-17-84: "24." is not part of the text of "23.", and what comes after it is about the law it names. */
    @Test
    void changesOfTheChangesInALaw() {
        Announcement out = read("LOV-2005-06-17-84", "! 23. I nr. 33 skal endringen i plan- og bygningslov 14. juni 1985 nr. 77 § 59 annet ledd lyde:", "Ny.",
                "24. I nr. 34 gjøres følgende endringer i endringene i lov 26. juni 1992 nr. 86 om tvangsfullbyrdelse:", "! Endringen av § 2-2 første ledd skal lyde:", "Ny.");
        assertAmendments(out, "LOV-1985-06-14-77: replace § 59/ledd 2");
        assertEquals("LOV-1992-06-26-86", out.unknown.get(0).lawId);
    }

    /** LOV-2014-06-20-24, LOV-2019-12-20-110, LOV-2009-12-11-112, LOV-1992-01-24-11: the changes are in the act, not in the law that act changes. */
    @Test
    void openingOfTheChangesInAPartOfAnAct() {
        String act = "I lov 5. juni 2009 nr. 32 om endringer i folketrygdloven (ny alderspensjon) ";
        for (String opening : new String[]{"gjøres følgende endringer i del I:", "gjøres i del II følgende endringer:", "vert gjort følgjande endringar i del I:",
                "gjøres følgende endringer under lovens del IV:", "gjøres følgende endringer i overgangsreglene:", "gjøres disse endringene i loven del II:",
                "gjøres i avsnitt I følgende endringer i endringene i lov 28. februar 1997 nr. 19 om folketrygd:",
                "gjøres i avsnitt II om endringer i lov 2. juli 1999 nr. 64 om helsepersonell m.v. følgende endring:"}) {
            Announcement a = read("LOV-2009-12-11-112", act + opening, "! Endringen av § 19-8 skal lyde:", "Ny.", "! § 19-9 oppheves.");
            assertAmendments(a, "LOV-2009-06-05-32: repeal § 19-9");
            assertUnknown(a, "LOV-2009-06-05-32: Endringen av § 19-8 skal lyde: (not understood)");
        }
    }

    /** LOV-1991-07-04-49 */
    @Test
    void rulesOfALawThatShallRead() {
        assertAmendments(read("LOV-1991-07-04-49", "I vegtrafikklova av 18. juni 1965 nr. 4 skal følgjande reglar lyde:", "! § 1 første ledd:", "Denne."),
                "LOV-1965-06-18-4: replace § 1/ledd 1");
    }

    /** LOV-1993-05-28-51: the line that opens has a list of changes. */
    @Test
    void openingWithAListOfChanges() {
        Announcement a = read("LOV-1993-05-28-51", "I lov 21. juni 1974 nr. 55 om videregående opplæring gjøres følgende endringer:",
                "a) I § 37 endres ordet «regler» til «forskrifter».", "b) ordet «undervisning» endres til «opplæring» overalt.", "! § 1 skal lyde:", "§ 1 Område", "Ny.");
        assertAmendments(a, "LOV-1974-06-21-55: replace_words § 37: «regler» -> «forskrifter»", "LOV-1974-06-21-55: replace § 1");
        assertUnknown(a, "LOV-1974-06-21-55: ordet «undervisning» endres til «opplæring» overalt. (not understood)");
    }

    /** LOV-2017-04-21-16: here the list is the new text. */
    @Test
    void lawLineWithTheNewTextInAList() {
        Announcement a = read("LOV-2017-04-21-16", "I lov 19. juni 1997 nr. 82 om pass skal § 5 tredje ledd bokstav e lyde:", "e) vilkårene er til stede;");
        assertUnknown(a);
        assertAmendments(a, "LOV-1997-06-19-82: replace § 5/ledd 3/bokstav e");
        assertEquals("vilkårene er til stede;", a.amendments.get(0).unit.text);
    }

    /** LOV-1994-03-11-3: not the whole law. */
    @Test
    void repealedProvisionsInAList() {
        Announcement a = read("LOV-1994-03-11-3", "I lov av 26. juni 1992 nr. 86 om tvangsfullbyrdelse oppheves følgende bestemmelser:", "a) § 11-16 sjette ledd", "b) vedlegget", "! § 5 oppheves.");
        assertAmendments(a, "LOV-1992-06-26-86: repeal § 11-16/ledd 6", "LOV-1992-06-26-86: repeal § 5");
        assertUnknown(a, "LOV-1992-06-26-86: vedlegget (not understood)");
    }

    /** LOV-1992-06-05-51, LOV-2001-12-14-98 and others */
    @Test
    void lawNameWithAColon() {
        assertAmendments(read("LOV-1992-06-05-51", "2. Lov av 27. mai 1932 nr. 3 om chekker:", "! § 54 skal lyde:", "Ny.",
                "Lov 13. august 1915 nr. 5 om domstolene (domstolloven):", "! § 5 oppheves."),
                "LOV-1932-05-27-3: replace § 54", "LOV-1915-08-13-5: repeal § 5");
    }

    /** LOV-1992-06-05-51: the date stands after the name. */
    @Test
    void lawNameWithTheDateLast() {
        assertAmendments(read("LOV-1992-06-05-51", "8. Lov av 8. juni 1984 nr. 58 om gjeldsforhandling og konkurs (konkursloven):", "! § 142 femte ledd skal lyde:", "Ny.",
                "9. Lov om tilsattes representasjon i offentlige virksomheters styrende organer av 5. juni 1981 nr. 45:", "! § 1 annet ledd skal lyde:", "Ny."),
                "LOV-1984-06-08-58: replace § 142/ledd 5", "LOV-1981-06-05-45: replace § 1/ledd 2");
    }

    /** "Lov om midlertidig tillegg til lov av 10. juni 1988 nr. 40 ..." is another law than the one of 1988. */
    @Test
    void lawAboutAnotherLawWithItsDateLast() {
        assertAmendments(read("LOV-2001-12-14-98", "Lov om midlertidig tillegg til lov av 10. juni 1988 nr. 40 om finansieringsvirksomhet:", "! § 3 oppheves."));
    }

    /** LOV-2001-12-14-98: the act of 2001 changes the act of 1915, and what is changed here is the act of 2001. */
    @Test
    void lawNameInAPartAboutAnAmendingAct() {
        assertAmendments(read("LOV-2001-12-14-98", "I lov 15. juni 2001 nr. 62 om endringer i domstolloven m.m. gjøres følgende endringer:", "Lov 13. august 1915 nr. 5 om domstolene:",
                "! § 10 oppheves.", "# II", "1. I lov 15. juni 2001 nr. 63 om endringer i straffeprosessloven gjøres følgende endringer:", "! § 4 oppheves.",
                "2. Lov 13. august 1915 nr. 5 om domstolene:", "! § 11 oppheves."),
                "LOV-2001-06-15-62: repeal § 10", "LOV-2001-06-15-63: repeal § 4", "LOV-1915-08-13-5: repeal § 11");
    }

    /** LOV-1999-03-26-17: the page has the numbered names of the laws in lists, that look like a part of the text before them. */
    @Test
    void lawNameInAListAfterTheTextBeforeIt() {
        Announcement a = read("LOV-1999-03-26-17", "Fra samme tidspunkt gjøres følgende endringer i andre lover:", "1) Lov av 13. august 1915 nr. 6 om rettergangsmåten i tvistemål",
                "! § 23 første ledd skal lyde:", "Søksmål.", "2) Lov av 4. februar 1960 nr. 2 om borettslag", "! § 34 skal lyde:", "§ 34 Leie", "Husleieloven gjelder.",
                "3) Lov av 7. juli 1967 nr. 13 om husleieregulering", "! § 3 første ledd nr. 4 skal lyde:", "4) leieavtale.", "5) Lov av 13. juni 1980 nr. 35 om fri rettshjelp",
                "! § 5 oppheves.");
        assertAmendments(a, "LOV-1915-08-13-6: replace § 23/ledd 1", "LOV-1960-02-04-2: replace § 34", "LOV-1967-07-07-13: replace § 3/ledd 1/nr 4",
                "LOV-1980-06-13-35: repeal § 5");
        assertEquals("[]", a.amendments.get(0).unit.items.toString());
        assertEquals("[]", a.amendments.get(1).provision.ledd.get(0).items.toString());
        assertUnknown(a);
    }

    /** LOV-2000-06-23-56: "§ 2-1 nytt fjerde ledd:" after the name, without "skal lyde". */
    @Test
    void lawNameInAListBeforeAPlaceOnly() {
        assertAmendments(Pages.changes("! § 5 første ledd skal lyde:", "Søksmål.", "7) Lov 2. juli 1999 nr. 61 om spesialisthelsetjenesten m.m.",
                "! § 2-1 nytt fjerde ledd:", "Fylkeskommunen plikter."), "LOV-1990-02-01-7: replace § 5/ledd 1", "LOV-1999-07-02-61: insert § 2-1/ledd 4");
    }

    @Test
    void listOfLawsInANewText() {
        Announcement a = Pages.changes("! § 5 første ledd skal lyde:", "Loven gjelder ikke for:", "1) Lov av 13. august 1915 nr. 6 om tvistemål", "2) Lov av 4. februar 1960 nr. 2 om borettslag",
                "! § 6 oppheves.");
        assertAmendments(a, "LOV-1990-02-01-7: replace § 5/ledd 1", "LOV-1990-02-01-7: repeal § 6");
        assertEquals(2, a.amendments.get(0).unit.items.size());
    }

    @Test
    void oneLawInAListInANewText() {
        Announcement a = Pages.changes("! § 5 første ledd skal lyde:", "Loven gjelder ikke for:", "a) Lov av 13. august 1915 nr. 6 om tvistemål", "! § 6 oppheves.");
        assertAmendments(a, "LOV-1990-02-01-7: replace § 5/ledd 1", "LOV-1990-02-01-7: repeal § 6");
        assertEquals(1, a.amendments.get(0).unit.items.size());
    }

    /** LOV-1994-08-05-55, LOV-1984-06-08-60 */
    @Test
    void lawNameWithANumberWithoutADot() {
        for (String number : new String[]{"II", "IV.", "3"}) {
            assertAmendments(Pages.changes("! " + number + " Lov av 3. mai 1913 nr. 2 om likbrænding", "! § 5 oppheves."), "LOV-1913-05-03-2: repeal § 5");
        }
    }

    /** LOV-1991-07-20-54: "I lov av 18. august 1911 nr. 8 om skatt av formue og inntekt (skatteloven)", and then "Skatteloven § 15". */
    @Test
    void lawCalledByTheNameTheActGaveIt() {
        assertAmendments(read("LOV-1991-07-20-54", "I lov av 18. august 1911 nr. 8 om skatt (skatteloven) gjøres følgende endringer:", "! Skatteloven § 15 første ledd oppheves.", "! § 16 oppheves.",
                "# II", "I lov 13. juni 1980 nr. 24 om ligningsforvaltning (ligningsloven) gjøres følgende endringer:", "! Likningslova § 3-13 oppheves.", "! Skatteloven § 17 oppheves."),
                "LOV-1911-08-18-8: repeal § 15/ledd 1", "LOV-1911-08-18-8: repeal § 16", "LOV-1980-06-13-24: repeal § 3-13", "LOV-1911-08-18-8: repeal § 17");
    }

    /** Two laws were called skatteloven: the one we are in, else none. */
    @Test
    void twoLawsWithTheSameName() {
        assertAmendments(read("LOV-1999-12-17-93", "I lov 18. august 1911 nr. 8 om skatt (skatteloven) gjøres følgende endringer:", "! Skatteloven § 15 oppheves.",
                "# II", "I lov 26. mars 1999 nr. 14 om skatt (skatteloven) gjøres følgende endringer:", "! Skatteloven § 5-1 oppheves.",
                "# III", "I lov 13. juni 1980 nr. 24 om ligningsforvaltning (ligningsloven) gjøres følgende endringer:", "! Skatteloven § 5-2 oppheves."),
                "LOV-1911-08-18-8: repeal § 15", "LOV-1999-03-26-14: repeal § 5-1");
    }

    /** LOV-2013-06-21-73: "Likningslova § 5-5" in a part about an act that changed it is a change of that act. */
    @Test
    void lawCalledByNameInAPartAboutAnAmendingAct() {
        assertAmendments(read("LOV-2013-06-21-73", "I lov 13. juni 1980 nr. 24 om ligningsforvaltning (ligningsloven) skal § 1-1 oppheves.",
                "# II", "I lov 26. april 2013 nr. 16 om endringer i ligningsloven gjer ein følgjande endringar:", "! Likningslova § 5-5 oppheves."),
                "LOV-1980-06-13-24: repeal § 1-1", "LOV-2013-04-26-16: repeal § 5-5");
    }

    /** LOV-2014-06-20-24: "Endringen", and on the next line the change it is about. */
    @Test
    void lineThatOnlySaysEndringen() {
        Announcement out = read("LOV-2014-06-20-24", "I lov 16. desember 2011 nr. 59 om endringer i folketrygdloven gjøres følgende endringer:", "! Ny § 12-20 skal lyde:", "§ 12-20 Straff",
                "En person har ikke rett.", "! Endringen", "! «Nåværende § 12-14 blir § 12-18 og skal lyde:");
        assertEquals("[En person har ikke rett.]", out.amendments.get(0).provision.ledd.toString());
    }

    /** LOV-2017-12-19-129: a rule about when § 10-21 takes effect, and not the § itself. */
    @Test
    void overgangsregelToAProvisionOfALawCalledByName() {
        for (String line : Arrays.asList("Overgangsregler til skatteloven § 10-21 skal lyde:", "VIII Overgangsreglane til skatteloven § 10-21 skal lyde:")) {
            Announcement out = read("LOV-2017-12-19-129", "I lov 20. desember 2016 nr. 111 om endring i lov 26. mars 1999 nr. 14 om skatt (skatteloven) gjøres følgende endring:",
                    "! " + line, "Loven trer i kraft straks.");
            assertAmendments(out);
            assertUnknown(out, "LOV-2016-12-20-111: " + line + " (not understood)");
            assertFalse(out.unknown.get(0).provisions.contains("10-21"));
        }
    }

    /** A ledd may name a law and end with a colon. */
    @Test
    void lawNameWithAColonInTheTextOfAProvision() {
        assertAmendments(Pages.changes("! § 5 skal lyde:", "Lov 13. august 1915 nr. 5 om domstolene gjelder med disse unntakene:", "Ny.", "! § 6 oppheves."),
                "LOV-1990-02-01-7: replace § 5", "LOV-1990-02-01-7: repeal § 6");
    }

    @Test
    void repealOfAnAmendmentEndsPreviousProvision() {
        String next = "4) I lov av 26. juni 1992 nr. 86 om tvangsfullbyrdelse og midlertidig sikring "
                + "(tvangsfullbyrdelsesloven), § 16-3 nr. 98 oppheves endringen i lov av 10. februar 1967 "
                + "om behandlingsmåten i forvaltningssaker (forvaltningsloven) § 4 første ledd.";
        Announcement a = read("LOV-1992-07-17-99", Pages.TEST_LAW, "! I kapittel 9 skal ny § 27 b lyde:",
                "For klage til namsretten i saker etter gjeldsordningsloven betales rettsgebyret.",
                "For salg etter tvangsfullbyrdelseslovens regler i henhold til gjeldsordningsloven § 4-6 betales ikke gebyr.",
                "! " + next);
        assertEquals(2, a.amendments.get(0).provision.ledd.size());
        assertUnknown(a, "LOV-1992-06-26-86: " + next + " (not understood)");
    }

    /** Chapter 19 of finansforetaksloven in LOV-2018-03-23-2. */
    @Test
    void numberedHeadingsInsideTheTextOfAChapter() {
        Announcement a = changes("! Kapittel 2 skal lyde:", "# Kapittel 2. Garanti", "# I. Innskudd", "§ 2-1 En", "x", "# II. Fond", "§ 2-2 To", "y",
                "! § 5 oppheves.", "# II. Ikrafttredelse", "! Loven trer i kraft straks.");
        assertAmendments(a, "LOV-1990-02-01-7: replace kapittel 2", "LOV-1990-02-01-7: repeal § 5");
        assertEquals(Arrays.asList("Kapittel 2. Garanti", "I. Innskudd", "II. Fond"), a.amendments.get(0).blocks.stream()
                .filter(b -> b.type == Block.Type.HEADING).map(Block::text).collect(Collectors.toList()));
        assertEquals(1, a.inForce.size());
    }

    @Test
    void earlierIsThePresentOne() {
        assertAmendments(changes("! § 5 nytt andre ledd skal lyde:", "Ny.", "Tidlegare andre og tredje ledd blir nytt tredje og fjerde ledd."),
                "LOV-1990-02-01-7: insert § 5/ledd 2", "LOV-1990-02-01-7: renumber § 5/ledd 2 -> § 5/ledd 3", "LOV-1990-02-01-7: renumber § 5/ledd 3 -> § 5/ledd 4");
        assertAmendments(changes("! § 5 nytt andre ledd skal lyde:", "Ny.", "Tidligere annet ledd blir nytt tredje ledd."),
                "LOV-1990-02-01-7: insert § 5/ledd 2", "LOV-1990-02-01-7: renumber § 5/ledd 2 -> § 5/ledd 3");
        assertAmendments(changes("! § 5 nytt andre ledd skal lyde:", "Ny.", "Noværande § 5 andre ledd blir nytt tredje ledd."),
                "LOV-1990-02-01-7: insert § 5/ledd 2", "LOV-1990-02-01-7: renumber § 5/ledd 2 -> § 5/ledd 3");
        assertAmendments(changes("! § 5 nytt andre ledd skal lyde:", "Tidligere bestemmelser blir gjeldende i andre ledd."), "LOV-1990-02-01-7: insert § 5/ledd 2");
    }

    /** The places stand on the line, on the next one, one on each line, or in a list. */
    @Test
    void wordsReplacedInTheFollowingPlaces() {
        String first = "LOV-1990-02-01-7: replace_words § 5: «a» -> «b»";
        String second = "LOV-1990-02-01-7: replace_words § 6/ledd 2: «a» -> «b»";
        String next = "LOV-1990-02-01-7: repeal § 7";
        assertAmendments(changes("! I følgende bestemmelser erstattes «a» med «b»: § 5 og § 6 annet ledd.", "! § 7 oppheves."), first, second, next);
        assertAmendments(changes("! I følgende bestemmelser skal ordet «a» endres til «b»:", "! § 5 og § 6 annet ledd (to steder).", "! § 7 oppheves."), first, second, next);
        assertAmendments(changes("! I følgjande paragrafar blir benevnelsen «a» endret til «b»:", "! § 5", "! § 6 annet ledd", "! § 7 oppheves."), first, second, next);
        assertAmendments(changes("! Følgende steder endres ordet «a» til ordet «b»:", "a) § 5", "b) § 6 annet ledd", "! § 7 oppheves."), first, second, next);
        Announcement unknown = changes("! Følgende steder endres ordet «a» til ordet «b»:", "! § 5", "! § 6 her og der", "! § 7 oppheves.");
        assertAmendments(unknown, first, next);
        assertEquals(1, unknown.unknown.size());
        assertTrue(unknown.unknown.get(0).provisions.contains("6"));
    }

    @Test
    void chapterIntroducedByItsOwnHeading() {
        String start = "<div id='documentMeta'><h1>Lov om endringer</h1></div><div id='documentBody'>"
                + "<p class='morTag_am'>I lov av 10. juni 1988 nr. 40 om finansieringsvirksomhet gjøres følgende endringer:</p>"
                + "<p class='morTag_am'>Nytt kapittel 2a. Finanskonsern</p>";
        String section = "<div class='display-only paragraf'><h3 class='paragrafHeader'>"
                + "<span class='paragrafValue'>§ 2a-1.</span><span class='paragrafTittel'>Anvendelsesområde m.v.</span>"
                + "</h3><p class='morTag_a'>Bestemmelsene i dette kapittel gjelder finanskonsern.</p></div>";
        String end = "<div class='kapittel'><h2>II.</h2></div></div>";
        String subheading = "<div class='kapittel'><h3>I. Konsesjon</h3></div>";
        Announcement a = AnnouncementReader.read(LawPage.read(start + section + subheading
                + section.replace("2a-1", "2a-2") + end), "LOV-1991-12-06-79", Collections.emptyMap());
        assertAmendments(a, "LOV-1988-06-10-40: insert kapittel 2a");
        assertEquals(4, a.amendments.get(0).blocks.size());
        assertAmendments(AnnouncementReader.read(LawPage.read(start + section + section.replace("2a-1", "3-1")
                + end), "LOV-1991-12-06-79", Collections.emptyMap()));
    }

    /** LOV-2018-06-15-35, LOV-2014-06-20-24, LOV-2006-12-15-88: the heading is the new text, and the next line is about the same law. */
    @Test
    void headingThatIsTheNewText() {
        for (String[] lines : new String[][]{
                {"! Del 1. overskriften skal lyde:", "# Del 1. Formål, virkeområde og sentrale definisjoner"},
                {"! Kapitel IV overskriften skal lyde:", "# Kapitel IV. Samordning"},
                {"! I kapittel 3 skal overskriften til avsnitt IV lyde:", "# IV. Lån fra aksjeeiere"},
                {"! Deloverskrift IV i kapittel 3 skal lyde:", "# IV. Tilleggspensjon til gjenlevende ektefelle"},
                {"! Kapittel III Overskriften skal lyde:", "# Kapittel 3. Vern for foretaksnavn"},
                {"! Kapittel 3 overskriften skal lyde:", "# Kapittel 4. En annen"},
                {"! Ny kapitteloverskrift før § 15 skal lyde:", "# Kapittel 3 Forskjellige bestemmelser"}}) {
            Announcement a = changesInMoreThanOneLaw(lines[0], lines[1], "! § 5 oppheves.", "# II", "! § 6 oppheves.");
            assertEquals("LOV-1990-02-01-7", a.amendments.get(a.amendments.size() - 1).lawId, lines[0]);
            assertEquals("§ 5 oppheves.", a.amendments.get(a.amendments.size() - 1).instruction);
            assertEquals("§ 6 oppheves.", a.unknown.get(a.unknown.size() - 1).instruction);
        }
    }

    /** LOV-2018-06-15-35: we do not understand the line, but the chapters after it are its text, and not a new law. */
    @Test
    void chaptersAfterALineThatIsNotUnderstood() {
        Announcement a = changesInMoreThanOneLaw("! Etter kapittel 10 skal del 4 til 6 lyde:", "# Del 4. Regulerte markeder", "# Kapittel 11. Krav", "§ 11-1 Lov", "En.",
                "# Del 5. Rapportering", "§ 12-1 Mer", "To.", "! § 5 oppheves.", "# II", "! § 6 oppheves.");
        assertAmendments(a, "LOV-1990-02-01-7: repeal § 5");
        assertEquals(Arrays.asList("Etter kapittel 10 skal del 4 til 6 lyde:", "§ 6 oppheves."), list(a.unknown, u -> u.instruction));
        assertEquals("LOV-1990-02-01-7", a.unknown.get(0).lawId);
        assertEquals(false, a.newLaw);
    }

    /** LOV-2003-09-05-91: the chapters get Arabic numbers. */
    @Test
    void headingWithTheSameNumberInAnotherWay() {
        assertTexts(changes("! Kapittel III Overskriften skal lyde:", "# Kapittel 3. Vern for foretaksnavn"),
                "replace kapittel III/overskrift = Kapittel 3. Vern for foretaksnavn");
        assertTexts(changes("! Kapittel 3 overskriften skal lyde:", "# Kapittel 4. En annen"));
    }

    /** The law is not in the title, so a new part has none before it names one. */
    private static Announcement changesInMoreThanOneLaw(String... lines) {
        List<String> all = new ArrayList<>(Arrays.asList(lines));
        all.add(0, Pages.TEST_LAW);
        return AnnouncementReader.read(Pages.page("Lov om endringer i ymse lover", all.toArray(new String[0])), "LOV-2000-01-01-1", Collections.emptyMap());
    }

    /** LOV-2020-12-18-139: "loven" is the law it changes, not a law with that name. */
    @Test
    void placeInTheLawItself() {
        assertAmendments(changes("! I innledningen til loven gjøres følgende endringer:", "! «Kapittel 1. En» endres til «Kapittel 1. To»", "! § 5 oppheves."),
                "LOV-1990-02-01-7: repeal § 5");
    }

    /** § 4 of LOV-2015-06-19-65: the line that opens the changes is a ledd of the announced law's own §. */
    @Test
    void lawNamedAfterTheOpeningInAnOwnProvision() {
        String html = "<div id='documentMeta'><h1>Lov om ikraftsetting</h1></div><div id='documentBody'>"
                + "<div class='paragraf'><h2 class='paragrafHeader'><span class='paragrafValue'>§ 3.</span></h2>"
                + "<p class='avsnitt'>Fra samme tid gjøres følgende endringer i lov 1. februar 1990 nr. 7:</p><p class='marg'>§ 5 oppheves.</p></div>"
                + "<div class='paragraf'><h2 class='paragrafHeader'><span class='paragrafValue'>§ 4.</span></h2>"
                + "<p class='avsnitt'>Med virkning fra den tid straffeloven 2005 trer i kraft gjøres følgende endringer i lov 22. mai 1902 nr. 13 militær straffelov:</p>"
                + "<p class='marg'>§ 1 oppheves.</p></div>"
                + "<div class='kapittel'><h2>Anden Del. Militære Lovbrud.</h2><p class='marg'>§ 34 oppheves.</p></div>"
                + "<div class='kapittel'><h2>II. Straff</h2><p class='marg'>§ 35 oppheves.</p></div></div>";
        assertAmendments(AnnouncementReader.read(LawPage.read(html), "LOV-2015-06-19-65", Collections.emptyMap()),
                "LOV-1990-02-01-7: repeal § 5", "LOV-1902-05-22-13: repeal § 1", "LOV-1902-05-22-13: repeal § 34", "LOV-1902-05-22-13: repeal § 35");
    }

    /** At the end of LOV-2010-03-26-8: the corrections are in the announced law. */
    @Test
    void correctionsAfterTheProvisions() {
        String html = "<div id='documentMeta'><h1>Lov om testing</h1></div><div id='documentBody'>"
                + "<div class='paragraf'><h2 class='paragrafHeader'><span class='paragrafValue'>§ 3.</span></h2>"
                + "<p class='avsnitt'>Fra samme tid gjøres følgende endringer i lov 1. februar 1990 nr. 7:</p><p class='marg'>§ 5 oppheves.</p></div>"
                + "<div class='kapittel'><h2>Rettelser</h2><p class='marg'>§ 11 første ledd skal lyde:</p><p class='avsnitt'>Rettet.</p></div></div>";
        assertAmendments(AnnouncementReader.read(LawPage.read(html), "LOV-2010-03-26-8", Collections.emptyMap()), "LOV-1990-02-01-7: repeal § 5");
    }
}
