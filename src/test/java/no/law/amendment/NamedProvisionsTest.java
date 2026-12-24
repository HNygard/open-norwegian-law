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

    @Test
    void ranges() {
        assertNamed("§§ 10-40 til 10-48 med deloverskrift skal lyde:", "10-40", "10-41", "10-41a", "10-48");
        assertNamed("§§ 10-40 – 10-48 med deloverskrift skal lyde:", "10-40", "10-41", "10-41a", "10-48");
        assertNamed("§§ 5–9 med tabell", "5", "5a", "5b", "5c", "6", "9");
    }

    private static void assertNamed(String line, String... expected) {
        NamedProvisions named = NamedProvisions.in(line);
        assertEquals(Arrays.asList(expected), LAW.stream().filter(named::contains).collect(Collectors.toList()), line);
    }
}
