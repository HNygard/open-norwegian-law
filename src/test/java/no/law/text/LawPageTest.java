package no.law.text;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class LawPageTest {
    private static StructuredLaw law(String body) {
        return LawPage.read("<div id='documentMeta'><h1>Lov om testing</h1></div><div id='documentBody'>" + body + "</div>").law("LOV-1990-02-01-7");
    }

    private static String provision(String content) {
        return "<div class='paragraf' data-name='§5'><span class='paragrafValue'>§ 5</span>" + content + "</div>";
    }

    /** Laws of the 1990s: the title of a § is the first paragraph in it. */
    @Test
    void titleSetAsParagraph() {
        Provision provision = law(provision("<p class='marg'>Formål</p><p class='morTag_a'>En.</p><p class='morTag_a'>To.</p>")).provision("5");
        assertEquals("§ 5. Formål", provision.toString());
        assertEquals(Arrays.asList("En.", "To."), provision.ledd.stream().map(Unit::allText).collect(Collectors.toList()));
    }

    /** § 4A-8 in LOV-2015-05-07-25: the change of another law stands right after the quoted ledd, in the same element. */
    @Test
    void changeAfterTheTextOfAQuotedProvision() {
        String change = "<p class='morTag_a'>Lov 9. februar 1973 nr. 6 opphevast.</p>";
        String quoted = "<div class='display-only paragraf'><h3 class='paragrafHeader'>§ 4A-8. <em>Reservasjonsrett</em></h3>";
        assertEquals(Arrays.asList("PROVISION § 4A-8. Reservasjonsrett", "TEXT Lov 9. februar 1973 nr. 6 opphevast."),
                blocks(quoted + "<p class='morTag_a'>Helsepersonell kan reservere seg.</p>" + change + "</div>"));
        assertEquals("OWN_PROVISION § 4A-8", blocks(quoted + change + "</div>").get(0));
    }

    /** § 7-5 in LOV-2022-03-11-8: the repeals after it were printed as its last ledd. */
    @Test
    void repealsAndMovesAfterTheTextOfAQuotedProvision() {
        String quoted = "<div class='display-only paragraf'><h3 class='paragrafHeader'>§ 7-5. <em>Fritak</em></h3><p class='morTag_a avsnitt'>En.</p>";
        for (String line : Arrays.asList("Nåværende § 7-8 oppheves.", "Nåværende § 7-9 blir § 7-8.", "§ 7-10 oppheves.", "§ 12 annet og tredje ledd oppheves.",
                "§ 7-11 blir oppheva.", "Nåværende §§ 11 og 12 blir nye §§ 12 og 13.",
                "Kapittel 2 oppheves.", "Kapittel 2 kapitteloverskriften skal lyde:", "Nåværende kapittel 6 blir nytt kapittel 7.", "Overskriften til kapittel 4 skal lyde:")) {
            assertEquals(Arrays.asList("PROVISION § 7-5. Fritak", "TEXT " + line), blocks(quoted + "<p class='morTag_am avsnitt'>" + line + "</p></div>"));
        }
    }

    private static List<String> blocks(String body) {
        return LawPage.read("<div id='documentMeta'><h1>Lov</h1></div><div id='documentBody'>" + body + "</div>")
                .blocks(line -> line.endsWith("opphevast.")).stream().map(Block::toString).collect(Collectors.toList());
    }

    @Test
    void firstSentenceIsNotATitle() {
        Provision provision = law(provision("<p class='marg'>Dette gjelder.</p><p class='morTag_a'>En.</p>")).provision("5");
        assertEquals("§ 5", provision.toString());
        assertEquals(2, provision.ledd.size());
    }

    @Test
    void chaptersInChapters() {
        StructuredLaw law = law("<div class='kapittel'><h2>Kapittel 1. Først</h2><div class='kapittel'><h3>I. Del</h3>"
                + provision("<p class='morTag_a'>En.</p>") + "</div></div><div class='kapittel'><h2>Kapittel 2. Sist</h2><p>Tekst.</p></div>");
        assertEquals(Arrays.asList("Kapittel 1. Først 0 null", "I. Del 1 Kapittel 1. Først", "Kapittel 2. Sist 0 null"), law.chapters.stream()
                .map(c -> c.name + " " + c.provisions.size() + " " + (c.parent == null ? null : c.parent.name)).collect(Collectors.toList()));
        assertEquals("Tekst.", law.chapters.get(2).texts.get(0).text);
    }

    /** § 16-2 of LOV-2015-04-10-17: "(3) ... a) ... b) ..." and then a closing sentence of (3). It is not ledd 4. */
    @Test
    void paragraphWithoutNumberAfterTheListOfANumberedLedd() {
        String list = "<table class='listeItem' data-level='1'><tr><td class='listeitemNummer'>a)</td><td>formålet er kontroll</td></tr></table>";
        String closing = "<p class='morTag_a avsnitt'>Det kan bare skje etter vedtak.</p>";
        assertEquals(Arrays.asList("1", "2 +"), ledd(numbered(1) + numbered(2) + list + closing));
        assertEquals(Arrays.asList("1 +", "2"), ledd(numbered(1) + list + closing + numbered(2)));
        assertEquals(Arrays.asList("1", "null", "3"), ledd(numbered(1) + list + closing + numbered(3)));
        assertEquals(Arrays.asList("1", "2", "null"), ledd(numbered(1) + numbered(2) + closing));
        assertEquals(Arrays.asList("1", "null", "null", "2"), ledd(numbered(1) + list + closing + closing + numbered(2)));
    }

    private static final String LIST = "<table class='listeItem' data-level='1'><tr><td class='listeitemNummer'>a)</td><td>kreditt</td></tr></table>";

    /** § 4-2 of LOV-2024-01-12-1: the text of bokstav b is in two paragraphs, both as far in as the list. */
    @Test
    void paragraphInsideAListItem() {
        Provision provision = law(provision(numbered(1) + LIST + "<p class='morTag_na leftMargin_1 avsnitt'>Valget foretas årlig.</p>" + numbered(2))).provision("5");
        assertEquals(Arrays.asList("Ledd 1\na) kreditt\nValget foretas årlig.", "Ledd 2"), provision.ledd.stream().map(Unit::allText).collect(Collectors.toList()));
        assertEquals("Valget foretas årlig.", provision.ledd.get(0).items.get(0).after.text);
    }

    /** § 9 a in LOV-1994-06-24-40: the sentence goes on after its list. */
    @Test
    void sentenceThatGoesOnAfterAList() {
        assertEquals(Arrays.asList("null +", "null"), ledd("<p class='avsnitt'>Partene kan velge for:</p>" + LIST
                + "<p class='marg'>såfremt avtalen gjelder for virksomheten.</p><p class='avsnitt'>Når noe annet er avtalt, gjelder det.</p>"));
        assertEquals(Arrays.asList("null", "null"), ledd("<p class='avsnitt'>Partene kan velge for:</p>" + LIST + "<p class='marg'>Ikke for andre.</p>"));
    }

    /** § 5 of LOV-2005-05-20-28: "... a) ... b) ..., når handlingene: 1) ... 2) ..." is one ledd. */
    @Test
    void listInWhatGoesOnAfterAList() {
        Provision provision = law(provision("<p class='avsnitt'>Loven gjelder handlinger</p>" + LIST + "<p class='marg'>når handlingene:</p>" + LIST
                + "<p class='avsnitt'>To.</p>")).provision("5");
        assertEquals(Arrays.asList("Loven gjelder handlinger\na) kreditt\nnår handlingene:\na) kreditt", "To."),
                provision.ledd.stream().map(Unit::allText).collect(Collectors.toList()));
    }

    private static String numbered(int number) {
        return "<table class='numeral'><tr><td><span class='avsnittNummer'>(" + number + ")</span> Ledd " + number + "</td></tr></table>";
    }

    /** The number of each ledd, and + when it goes on after its list. */
    private static List<String> ledd(String content) {
        return law(provision(content)).provision("5").ledd.stream().map(l -> l.marker + (l.after == null ? "" : " +")).collect(Collectors.toList());
    }

    @Test
    void emptyHeading() {
        StructuredLaw law = law("<div class='kapittel'><h2> </h2>" + provision("<p class='morTag_a'>En.</p>") + "</div>");
        assertNull(law.chapters.get(0).name);
        assertEquals("En.", law.provision("5").ledd.get(0).text);
    }

    @Test
    void sentences() {
        assertEquals(Arrays.asList("Se nr. 5 og jf. § 3 bokstav a.", "Kongen gir forskrift 13. mai mv. (loven).", "I 2020.", "Slutt"),
                Sentences.split("Se nr. 5 og jf. § 3 bokstav a. Kongen gir forskrift 13. mai mv. (loven). I 2020. Slutt"));
    }

    @Test
    void separateMarkedTitleBeforeFirstLedd() {
        Provision p = law(provision("<span class=' paragrafTittel '><em>Lønnsopplysninger mv.</em></span>"
                + "<p class='morTag_a avsnitt'>Den som selv eller gjennom andre</p>")).provision("5");
        assertEquals("Lønnsopplysninger mv.", p.title);
        assertEquals(1, p.ledd.size());
    }

    @Test
    void quotedProvisionKeepsTheFullMarkedAddress() {
        String html = "<div id='documentMeta'><h1>Lov om endringer</h1></div><div id='documentBody'><div class='morTag_xp display-only paragraf'>"
                + "<h3 class='paragrafHeader'><span class='paragrafValue'>§ 2a-1.</span>"
                + "<span class='paragrafTittel'>Anvendelsesområde m.v.</span></h3>"
                + "<p class='morTag_a'>Bestemmelsene i dette kapittel gjelder finanskonsern.</p></div></div>";
        Provision p = LawPage.read(html).blocks(s -> false).get(0).provision;
        assertEquals("2a-1", p.number());
        assertEquals("Anvendelsesområde m.v.", p.title);
    }

    @Test
    void combinedMarkerStillSplitsTitleFromNumber() {
        String html = "<div id='documentMeta'><h1>Lov om endringer</h1></div><div id='documentBody'>"
                + "<div class='display-only paragraf'><h3 class='paragrafHeader'>"
                + "<span class='paragrafValue'>§ 10-23 a Tjenesteyting overfor profesjonelle kunder</span>"
                + "</h3></div></div>";
        Provision p = LawPage.read(html).blocks(s -> false).get(0).provision;
        assertEquals("10-23a", p.number());
    }

    @Test
    void compoundAddressInLinkedHeading() {
        String html = "<div id='documentMeta'><h1>Lov om endringer</h1></div><div id='documentBody'>"
                + "<div class='morTag_pp display-only paragraf'><a data-id='lov/1988-06-10-40/§2a-8'>§ 2a-8</a>. "
                + "<em>Transaksjoner mellom foretakene i et finanskonsern mv.</em></div></div>";
        Provision p = LawPage.read(html).blocks(s -> false).get(0).provision;
        assertEquals("Transaksjoner mellom foretakene i et finanskonsern mv.", p.title);
        assertEquals("2a-8", p.number());
    }
}
