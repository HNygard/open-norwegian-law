package no.law.text;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class SentencesTest {
    /** The first from § 25 of helseregisterloven, the others from other announced laws. */
    @Test
    void severalPlacesEndASentence() {
        assertSentences(2, "Sletting kan skje etter arkivloven §§ 9 og 18. Hvis dokumentet gir et misvisende bilde, skal det slettes.");
        assertSentences(2, "Det gjelder etter domstolloven §§ 169 til 171. Kan forkynnelse ikke skje, utsettes saken.");
        assertSentences(2, "Det følger av § 3-16, jf. §§ 3-19 og 3-20. Egenkapital regnes med.");
        assertSentences(2, "Det gjelder forvaltningsloven §§ 13 til 13 e. Overtredelse straffes.");
        assertSentences(2, "Det gjelder også første ledd nr. 1 og 2. Reglene i nr. 3 til 6 gjelder ikke.");
        assertSentences(2, "Som nevnt i annet ledd nr 1 til 4. Gjør noen dette, er det forbudt.");
        assertSentences(2, "Etter § 1 bokstavene a, b og c. Kongen kan gi regler.");
    }

    @Test
    void chapterAndNumberWithLetterEndASentence() {
        assertSentences(2, "Loven gjelder ikke for partrederier etter sjøloven kap. 3. Den gjelder heller ikke for samarbeidsavtaler."); // LOV-1985-06-21-83 § 1-1
        assertSentences(1, "Reglene i kap. 3 og kap. IV gjelder.");
        assertSentences(2, "Ytelser gis etter kapittel 12. Barnepensjonen faller bort.");
        assertSentences(2, "Full pensjon etter kapittel 8 eller 11. Det gjelder ikke andre.");
        assertSentences(2, "Avskrivning skjer etter satsene i § 44 A-7. Ved salg gjelder andre regler.");
        assertSentences(2, "Medlemmet har rett til dagsats, jf. § 2a-3. Dersom satsen settes ned, faller den bort.");
    }

    @Test
    void numbersInsideASentence() {
        assertSentences(1, "Det gjelder lov 13. mai 1988 nr. 26 og 13. Mai er ikke med.");
        assertSentences(1, "Loven gjelder etter jf. § 3 og jf. Grunnloven.");
        assertSentences(1, "Fristen er 1. og 15. Januar.");
    }

    private static void assertSentences(int count, String text) {
        assertEquals(count, Sentences.split(text).size(), text);
    }

    /** § 6-50 in LOV-2001-06-15-59 */
    @Test
    void lawNameBeforeAProvision() {
        assertEquals(Arrays.asList("Som følger av lov om stiftelser m.m. § 14 og 15.", "Den må søke."),
                Sentences.split("Som følger av lov om stiftelser m.m. § 14 og 15. Den må søke."));
        assertEquals(Arrays.asList("Det gjelder varer mv.", "Kongen kan gi regler."), Sentences.split("Det gjelder varer mv. Kongen kan gi regler."));
    }
}
