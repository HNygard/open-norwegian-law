package no.law.amendment;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** From a folder of announcements, as norsk-lovtidend has them, to the law as it reads. */
public class ConsolidateTest {
    private Path cache;
    private int code;

    @BeforeEach
    void pages() throws IOException {
        cache = Files.createTempDirectory("lovtidend");
        copy("LOV-2001-01-05-1", "2001/LTI-lov/2001-01-05-1.html");
        copy("LOV-2009-06-19-85", "2009/LTI-lov/2009-06-19-85.html");
        copy("LOV-1999-12-10-83", "1999/LTI-lov/1999-12-10-83.html");
    }

    @AfterEach
    void removePages() throws IOException {
        try (Stream<Path> files = Files.walk(cache)) {
            files.sorted(Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
        }
    }

    private void copy(String fixture, String to) throws IOException {
        Files.createDirectories(cache.resolve(to).getParent());
        Files.copy(Paths.get("src/test/resources/lovtidend/" + fixture + ".html"), cache.resolve(to));
    }

    private String run(String... args) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        code = Consolidate.run(args, new PrintStream(out, true, "UTF-8"));
        return out.toString("UTF-8");
    }

    @Test
    void findsTheAmendingLaws() throws IOException {
        String text = run(cache.toString(), "LOV-2001-01-05-1");
        assertEquals(0, code);
        assertTrue(text.startsWith("Lov 5. januar 2001 nr. 1 om vaktvirksomhet (vaktvirksomhetsloven)\n"), text);
        assertTrue(text.contains("LOV-2009-06-19-85: Nåværende § 12 blir § 14. (there is a § 14 already)"), text);
        assertFalse(text.contains("LOV-1999-12-10-83"), text);
    }

    @Test
    void upToADay() throws IOException {
        assertFalse(run(cache.toString(), "LOV-2001-01-05-1", "2008-12-31").contains("LOV-2009-06-19-85"));
    }

    /** Some years have the start of each page in LTI-lov and the whole of it in LTI-lov-full. */
    @Test
    void wholePageIsPreferred() throws IOException {
        Files.createDirectories(cache.resolve("2001/LTI-lov-full"));
        Files.move(cache.resolve("2001/LTI-lov/2001-01-05-1.html"), cache.resolve("2001/LTI-lov-full/2001-01-05-1.html"));
        Files.write(cache.resolve("2001/LTI-lov/2001-01-05-1.html"), "<div id='documentBody'></div>".getBytes("UTF-8"));
        assertTrue(run(cache.toString(), "LOV-2001-01-05-1").contains("§ 1. Formål"));
    }

    @Test
    void wrongUse() throws IOException {
        assertTrue(run(cache.toString(), "LOV-1700-01-01-1").contains("LOV-1700-01-01-1 is not in"));
        assertEquals(1, code);
        assertTrue(run("one").contains("Usage"));
        assertEquals(1, code);
    }

    /** A page named *_old.html is an older copy, not a law of its own. */
    @Test
    void ignoresOldPages() throws IOException {
        Files.createDirectories(cache.resolve("2015/LTI-lov"));
        Files.copy(Paths.get("src/test/resources/lovtidend/LOV-2001-01-05-1.html"),
                cache.resolve("2015/LTI-lov/2015-05-07-25_old.html"));
        assertFalse(Consolidate.pages(cache).containsKey("LOV-2015-05-07-25_old"),
                "_old pages must not become laws");
    }
}
