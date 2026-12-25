package no.law.amendment;

import no.law.text.LawPage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Announcement pages for the tests: real ones, and small ones written as lovdata.no writes them. */
class Pages {
    static final String TEST_LAW = "I lov 1. februar 1990 nr. 7 om testing (testloven) gjøres følgende endringer:";

    static Announcement real(String lawId) {
        return AnnouncementReader.read(realPage(lawId), lawId, Collections.emptyMap());
    }

    static LawPage realPage(String lawId) {
        try {
            return LawPage.read(new String(Files.readAllBytes(Paths.get("src/test/resources/lovtidend/" + lawId + ".html")), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** An announcement that changes the test law. */
    static Announcement changes(String... lines) {
        String[] all = new String[lines.length + 1];
        all[0] = TEST_LAW;
        System.arraycopy(lines, 0, all, 1, lines.length);
        return read("LOV-2000-01-01-1", all);
    }

    static Announcement read(String lawId, String... lines) {
        return AnnouncementReader.read(page("Lov om endringer i testloven", lines), lawId, Collections.emptyMap());
    }

    /**
     * Lines: "! text" an instruction, "§ 5 Title" the header of a quoted §, "a) text" an item in a list, "(1) text" a numbered ledd, "# II" a part,
     * "= § 44 Title" a § of the act itself, up to the next part, else a ledd. Part I starts by itself, unless the first line is "# ".
     */
    static LawPage page(String title, String... lines) {
        StringBuilder out = new StringBuilder("<div id=\"documentMeta\"><h1>" + title + "</h1></div><div id=\"documentBody\">");
        boolean partOpen = false;
        if (!lines[0].startsWith("# ") && !lines[0].startsWith("% ")) {
            out.append("<div class=\"kapittel\"><h2>I</h2>");
            partOpen = true;
        }
        for (String line : lines) {
            Matcher header = Pattern.compile("^(§ [\\d-]+(?: [a-z](?= |$))?) ?(.*)").matcher(line);
            if (line.startsWith("= ")) {
                out.append("<div class=\"morTag_p paragraf\"><h3 class=\"paragrafHeader\">").append(line.substring(2)).append("</h3>");
                partOpen = true;
            } else if (line.startsWith("# ")) {
                out.append(partOpen ? "</div>" : "").append("<div class=\"kapittel\"><h2>").append(line.substring(2)).append("</h2>");
                partOpen = true;
            } else if (line.startsWith("! ") || line.startsWith("% ")) { // "% " before part I
                out.append("<p class=\"morTag_am avsnitt\">").append(line.substring(2)).append("</p>");
            } else if (header.matches()) {
                out.append("<div class=\"display-only paragraf\"><a data-id=\"x\">").append(header.group(1)).append("</a>. <em>")
                        .append(header.group(2)).append("</em></div>");
            } else if (line.matches("^\\w\\) .*")) {
                out.append("<table data-level=\"1\" class=\"listeItem\"><tr><td class=\"listeitemNummer\">").append(line, 0, 2)
                        .append("</td><td>").append(line.substring(3)).append("</td></tr></table>");
            } else if (line.matches("^\\(\\d\\) .*")) {
                out.append("<table class=\"numeral\"><tr><td><span class=\"avsnittNummer\">").append(line, 0, 3).append("</span>").append(line.substring(3))
                        .append("</td></tr></table>");
            } else {
                out.append("<p class=\"morTag_a avsnitt\">").append(line).append("</p>");
            }
        }
        return LawPage.read(out + (partOpen ? "</div>" : "") + "</div>");
    }
}
