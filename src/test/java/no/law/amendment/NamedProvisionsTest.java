package no.law.amendment;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class NamedProvisionsTest {
    private static final List<String> LAW = Arrays.asList("3", "5", "5a", "5b", "5c", "6", "9", "10", "10-40", "10-41", "10-41a", "10-48", "10-49", "42");

    @Test
    void lists() {
        assertNamed("Nye §§ 5 og 6, § 9 og nytt annet ledd skal lyde:", "5", "6", "9");
        assertNamed("I § 42 i kapittel 6 skal tabellen lyde:", "42");
        assertNamed("Første del skal lyde:");
        assertNamed("§§ 5 a, b og c med tabell skal lyde:", "5a", "5b", "5c");
        assertNamed("§ 5 bokstav a og b tabell", "5");
    }

    /** LOV-2018-04-20-12 and others. */
    @Test
    void placesBetweenTheNumbers() {
        assertNamed("I §§ 3 femte ledd, 5 a tredje ledd bokstav a og b, 9 og 42 første og annet ledd erstattes «x» med «y».", "3", "5a", "9", "42");
        assertNamed("I §§ 5 nr. 2 og 42 annet ledd annet punktum utgår ordet «x».", "5", "42");
        assertNamed("§ 5 annet ledd og 9 personer", "5");
    }

    /** LOV-2010-09-03-56 in LOV-2005-06-17-101 */
    @Test
    void notThoseOfAnotherLaw() {
        assertNamed("§ 42 nr. 9 om endring av §§ 5 og 9 i lov 21. desember 1979 nr. 77 om jordskifte o.a. oppheves.", "42");
        assertNamed("§ 5 om endring av § 9 i lova her skal lyde:", "5", "9");
        assertNamed("I lovens del IV skal endringen av § 5 første ledd i lov 16. desember 2011 nr. 60 om pensjon lyde:", "5");
    }

    @Test
    void ranges() {
        assertNamed("§§ 10-40 til 10-48 med deloverskrift skal lyde:", "10-40", "10-41", "10-41a", "10-48");
        assertNamed("§§ 10-40 – 10-48 med deloverskrift skal lyde:", "10-40", "10-41", "10-41a", "10-48");
        assertNamed("§§ 5–9 med tabell", "5", "5a", "5b", "5c", "6", "9");
    }

    @Test
    void letterInsideTheNumber() {
        List<String> law = Arrays.asList("2", "2a", "2a-1", "2a-2", "2a-3", "2a-4", "3a-1", "11a-1a");
        assertNamed(law, "§ 2a-2 nye bokstaver f, g, h og i skal lyde:", "2a-2");
        assertNamed(law, "§ 3 A-1 med tabell", "3a-1");
        assertNamed(law, "§ 11 A-1 a med tabell", "11a-1a");
        assertNamed(law, "§§ 2a-2 til 2a-4 med tabell", "2a-2", "2a-3", "2a-4");
    }

    private static void assertNamed(String line, String... expected) {
        assertNamed(LAW, line, expected);
    }

    private static void assertNamed(List<String> law, String line, String... expected) {
        NamedProvisions named = NamedProvisions.in(line);
        assertEquals(Arrays.asList(expected), law.stream().filter(named::contains).collect(Collectors.toList()), line);
    }
}
