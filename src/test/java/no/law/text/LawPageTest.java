package no.law.text;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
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

    @Test
    void continuationBetweenConsecutiveNumberedParagraphs() {
        String first = "<table class='numeral'><tr><td><span class='avsnittNummer'>(3)</span>Bestemmelsene"
                + "</td></tr></table><table class='listeItem' data-level='1'><tr><td class='listeitemNummer'>a)</td>"
                + "<td>mellom arbeidsgiver og arbeidstaker</td></tr></table>"
                + "<p class='morTag_m no-text-indent marg'>Slik avtale kan bare inngås dersom arbeidstaker sikres</p>";
        String next = "<table class='numeral'><tr><td><span class='avsnittNummer'>(4)</span>Arbeidsfri</td></tr></table>";
        assertEquals(3, law(provision(first + next)).provision("5").ledd.size());
        first = first.replace("(3)", "(1)");
        next = next.replace("(4)", "(2)");
        Provision p = law(provision(first + next)).provision("5");
        assertEquals(2, p.ledd.size());
        assertEquals("Slik avtale kan bare inngås dersom arbeidstaker sikres", p.ledd.get(0).after.text);
        assertEquals("2", p.ledd.get(1).marker);
        assertEquals(3, law(provision(first + next.replace("(2)", "(5)"))).provision("5").ledd.size());
    }
}
