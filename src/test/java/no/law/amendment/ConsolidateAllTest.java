package no.law.amendment;

import no.law.text.Chapter;
import no.law.text.Provision;
import no.law.text.StructuredLaw;
import no.law.text.Unit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** All laws in a norsk-lovtidend cache consolidated to one file each by year, plus a summary. */
public class ConsolidateAllTest {
    private Path cache;
    private Path out;

    @BeforeEach
    void folders() throws IOException {
        cache = Files.createTempDirectory("lovtidend");
        out = Files.createTempDirectory("konsolidert");
        copy("LOV-2001-01-05-1", "2001/LTI-lov/2001-01-05-1.html");
        copy("LOV-2009-06-19-85", "2009/LTI-lov/2009-06-19-85.html");
        copy("LOV-1999-12-10-83", "1999/LTI-lov/1999-12-10-83.html");
    }

    @AfterEach
    void removeFolders() throws IOException {
        for (Path folder : new Path[]{cache, out}) {
            try (Stream<Path> files = Files.walk(folder)) {
                files.sorted(Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
            }
        }
    }

    private void copy(String fixture, String to) throws IOException {
        Files.createDirectories(cache.resolve(to).getParent());
        Files.copy(Paths.get("src/test/resources/lovtidend/" + fixture + ".html"), cache.resolve(to));
    }

    private String read(String relativePath) throws IOException {
        return new String(Files.readAllBytes(out.resolve(relativePath)), StandardCharsets.UTF_8);
    }

    /** All files under out/, as relative paths, sorted. */
    private List<String> files() throws IOException {
        try (Stream<Path> walk = Files.walk(out)) {
            return walk.filter(Files::isRegularFile)
                    .map(p -> out.relativize(p).toString())
                    .sorted()
                    .collect(Collectors.toList());
        }
    }

    @Test
    void oneFilePerLawByYearPlusSummary() throws IOException {
        assertEquals(0, ConsolidateAll.run(new String[]{cache.toString(), out.toString()}));
        assertEquals(List.of(
                "2001/LOV-2001-01-05-1.txt",
                "SUMMARY.md",
                "endringslover/1999/LOV-1999-12-10-83.txt",
                "endringslover/2009/LOV-2009-06-19-85.txt"), files());
    }

    @Test
    void amendingLawsGoToEndringslover() throws IOException {
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        assertTrue(Files.exists(out.resolve("endringslover/1999/LOV-1999-12-10-83.txt")),
                "LOV-1999-12-10-83 is an amending law");
        assertTrue(Files.exists(out.resolve("endringslover/2009/LOV-2009-06-19-85.txt")),
                "LOV-2009-06-19-85 is an amending law");
        assertFalse(Files.exists(out.resolve("1999/LOV-1999-12-10-83.txt")),
                "amending law should not be in the year folder");
    }

    @Test
    void realLawsStayInYearFolder() throws IOException {
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        assertTrue(Files.exists(out.resolve("2001/LOV-2001-01-05-1.txt")),
                "LOV-2001-01-05-1 (vaktvirksomhetsloven) is a real law");
        assertFalse(Files.exists(out.resolve("endringslover/2001/LOV-2001-01-05-1.txt")),
                "real law should not be in endringslover");
    }

    @Test
    void summaryCountsAmendingVsRealLaws() throws IOException {
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        String summary = read("SUMMARY.md");
        assertTrue(summary.contains("Endringslover: 2"), summary);
        assertTrue(summary.contains("Andre lover: 1"), summary);
    }

    @Test
    void headerSaysItIsNotOfficial() throws IOException {
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        String text = read("2001/LOV-2001-01-05-1.txt");
        assertTrue(text.startsWith("Egen konsolidering fra Norsk Lovtidend, ikke offisiell.\n"), text);
    }

    @Test
    void headerNamesTheLawAndDateRange() throws IOException {
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        String text = read("2001/LOV-2001-01-05-1.txt");
        assertTrue(text.contains("Lov: LOV-2001-01-05-1\n"), text);
        assertTrue(text.contains("Kunngjort: 2001-01-05\n"), text);
    }

    @Test
    void headerListsAmendingLawsApplied() throws IOException {
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        String text = read("2001/LOV-2001-01-05-1.txt");
        assertTrue(text.contains("LOV-2009-06-19-85"), text);
    }

    @Test
    void lawWithoutAmendmentsSaysSo() throws IOException {
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        String text = read("endringslover/1999/LOV-1999-12-10-83.txt");
        assertTrue(text.contains("Ingen endringer funnet."), text);
    }

    @Test
    void incompleteLawSaysIkkeFullstendig() throws IOException {
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        String text = read("2001/LOV-2001-01-05-1.txt");
        assertTrue(text.contains("IKKE FULLSTENDIG"), text);
        assertTrue(text.contains("there is a § 14 already"), text);
    }

    @Test
    void summaryHasCounts() throws IOException {
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        String summary = read("SUMMARY.md");
        assertTrue(summary.contains("Lover konsolidert: 3"), summary);
        assertTrue(summary.contains("Med endringer:"), summary);
        assertTrue(summary.contains("Endringer satt inn:"), summary);
        assertTrue(summary.contains("Endringer utelatt:"), summary);
    }

    @Test
    void summaryHasPerYearLines() throws IOException {
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        String summary = read("SUMMARY.md");
        assertTrue(summary.contains("| År | Lover | Fullstendige | Ikke fullstendige |"), summary);
        assertTrue(summary.contains("| 1999 |"), summary);
        assertTrue(summary.contains("| 2001 |"), summary);
        assertTrue(summary.contains("| 2009 |"), summary);
    }

    @Test
    void summaryExplainsWhatCompleteMeans() throws IOException {
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        String summary = read("SUMMARY.md");
        assertTrue(summary.contains("ikke sjekket mot offisiell tekst"), summary);
    }

    @Test
    void summaryHasTableOfReasons() throws IOException {
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        String summary = read("SUMMARY.md");
        assertTrue(summary.contains("| Grunn | Antall | Eksempler"), summary);
        assertTrue(summary.contains("there is a § X already | 2 | LOV-2001-01-05-1"), summary);
    }

    @Test
    void deterministic() throws IOException {
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        List<String> first = files().stream().map(name -> {
            try {
                return read(name);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }).collect(Collectors.toList());
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        List<String> second = files().stream().map(name -> {
            try {
                return read(name);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }).collect(Collectors.toList());
        assertEquals(first, second);
    }

    @Test
    void wrongUse() throws IOException {
        assertEquals(1, ConsolidateAll.run(new String[]{"one"}));
        assertEquals(1, ConsolidateAll.run(new String[]{cache.toString(), out.toString(), "extra"}));
    }

    // ---- Review findings

    /** A law whose every found change was left out still names the amending laws in its header. */
    @Test
    void headerListsAmendingLawsWhenAllChangesLeftOut() {
        StructuredLaw law = new StructuredLaw("LOV-1990-02-01-7", "Lov om testing");
        Chapter chapter = new Chapter(null, 0);
        Provision provision = new Provision("§ 5", null);
        provision.ledd.add(new Unit("En."));
        chapter.provisions.add(provision);
        law.chapters.add(chapter);
        Announcement a = Pages.changes("! § 99 skal lyde:", "Ny.");
        Consolidated result = Consolidator.consolidate(law, List.of(a), null);
        assertTrue(result.applied.isEmpty(), "test setup: no change applied");
        assertFalse(result.notApplied.isEmpty(), "test setup: some change left out");
        String text = ConsolidateAll.lawFile(result);
        assertFalse(text.contains("Ingen endringer funnet."), "header must not say no changes when some were left out:\n" + text);
        assertTrue(text.contains("LOV-2000-01-01-1"), "header must name the amending law:\n" + text);
    }

    /** The latest change date covers left-out changes too, not only applied ones. */
    @Test
    void sisteEndringCoversLeftOutChanges() {
        StructuredLaw law = new StructuredLaw("LOV-1990-02-01-7", "Lov om testing");
        Chapter chapter = new Chapter(null, 0);
        Provision provision = new Provision("§ 5", null);
        provision.ledd.add(new Unit("En."));
        chapter.provisions.add(provision);
        law.chapters.add(chapter);
        Announcement a = Pages.read("LOV-2025-06-20-40", Pages.TEST_LAW, "! § 99 skal lyde:", "Ny.");
        Consolidated result = Consolidator.consolidate(law, List.of(a), null);
        assertTrue(result.applied.isEmpty(), "test setup: no change applied");
        String text = ConsolidateAll.lawFile(result);
        assertTrue(text.contains("Siste endring: 2025-06-20"), "Siste endring must cover left-out changes:\n" + text);
    }

    /** Stale files from a previous run are removed, including from year folders and endringslover/. */
    @Test
    void removesStaleFiles() throws IOException {
        Files.createDirectories(out.resolve("1700"));
        Files.write(out.resolve("1700/LOV-1700-01-01-1.txt"), "stale".getBytes(StandardCharsets.UTF_8));
        Files.createDirectories(out.resolve("endringslover/1700"));
        Files.write(out.resolve("endringslover/1700/LOV-1700-01-01-2.txt"), "stale".getBytes(StandardCharsets.UTF_8));
        Files.write(out.resolve("LOV-1800-01-01-1.txt"), "stale at top level".getBytes(StandardCharsets.UTF_8));
        ConsolidateAll.run(new String[]{cache.toString(), out.toString()});
        assertFalse(Files.exists(out.resolve("1700/LOV-1700-01-01-1.txt")), "stale file in year folder should be removed");
        assertFalse(Files.exists(out.resolve("1700")), "empty year folder should be removed");
        assertFalse(Files.exists(out.resolve("endringslover/1700/LOV-1700-01-01-2.txt")),
                "stale file in endringslover should be removed");
        assertFalse(Files.exists(out.resolve("endringslover/1700")), "empty endringslover year folder should be removed");
        assertFalse(Files.exists(out.resolve("LOV-1800-01-01-1.txt")), "stale file at top level should be removed");
    }

    @Test
    void countsPatternsUsingTheBodyForMissingInstructions() {
        Omissions groups = new Omissions();
        for (String why : List.of("ledd 4 became 6, not 5", "1 places, 2 texts", "§ 9a-3 has no ledd 4",
                "not understood", "listed as changed, but no change was read")) {
            groups.add("LOV-2001-01-05-1", new Consolidated.Change("LOV-2021-05-07-34",
                    "§ 1-2 første ledd ny bokstav i til l skal lyde:", null, why),
                    "<div id=documentBody>Endringar i følgjande lover:</div>");
        }
        for (String key : List.of("ledd N became M, not K", "N places, M texts", "§ X has no ledd N",
                "Bokstav", "Felles lovliste")) {
            assertTrue(groups.toString().contains("| " + key + " | 1 |"), groups.toString());
        }
    }

    @Test
    void preservesBareSectionSignsAndPrefersSpecificReferences() {
        Omissions groups = new Omissions();
        String source = "<div id=documentBody><p><a data-id='lov/2000-03-24-16'>Lov av 24. mars 2000 nr. 16</a></p>"
                + "<p><a data-id='lov/2000-03-24-16'>lov 24. mars 2000 nr. 16</a> § 1-2 andre ledd bokstav a</p></div>";
        for (String why : List.of("text before the first § of the chapter", "no § 5 A", "no chapter 5B",
                "listed as changed, but no change was read")) {
            groups.add("LOV-2000-03-24-16", new Consolidated.Change("LOV-2003-09-05-91", "", null, why), source);
        }
        for (String key : List.of("text before the first § of the chapter", "no § X", "no chapter X", "Bokstav")) {
            assertTrue(groups.toString().contains("| " + key + " | 1 |"), groups.toString());
        }
    }
}
